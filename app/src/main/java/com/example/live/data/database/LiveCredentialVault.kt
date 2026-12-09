package com.example.live.data.database

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.LivePlaybackPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.liveVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "beyond_live_vault"
)

data class XtreamCredentials(
    val serverUrl: String,
    val username: String,
    val password: String
)

data class SupabaseConfig(
    val url: String = "",
    val anonKey: String = ""
) {
    val cleanAnonKey: String
        get() = anonKey
            .trim()
            .replace(Regex("^(?:SUPABASE_ANON_KEY|ANON_KEY)\\s*=\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
            .trim('"', '\'')
            .replace(Regex("\\s+"), "")

    val isJwtKey: Boolean
        get() {
            val k = cleanAnonKey
            return k.startsWith("eyJ") && k.count { it == '.' } == 2
        }

    val baseUrl: String
        get() {
            var cleaned = url
                .trim()
                .replace(Regex("^(?:SUPABASE_URL|NEXT_PUBLIC_SUPABASE_URL)\\s*=\\s*", RegexOption.IGNORE_CASE), "")
                .trim()
                .trim('"', '\'')
                .replace(Regex("\\s+"), "")
                .trimEnd('/')

            // Handle accidental paste of Supabase dashboard URL: https://supabase.com/dashboard/project/<ref>
            val dashMatch = Regex("^https?://(?:app\\.)?supabase\\.com/dashboard/project/([a-z0-9]{20})(?:/.*)?$", RegexOption.IGNORE_CASE)
                .find(cleaned)
            if (dashMatch != null) {
                cleaned = "https://${dashMatch.groupValues[1].lowercase()}.supabase.co"
            }

            // Handle bare 20-char project ref
            if (Regex("^[a-z0-9]{20}$").matches(cleaned)) {
                cleaned = "https://$cleaned.supabase.co"
            }

            if (cleaned.isNotBlank() &&
                !cleaned.startsWith("http://", ignoreCase = true) &&
                !cleaned.startsWith("https://", ignoreCase = true) &&
                cleaned.contains('.')
            ) {
                cleaned = "https://$cleaned"
            }

            // Strip any accidental /rest/v1, /functions/v1, or trailing path back to scheme://authority
            val uri = runCatching { java.net.URI(cleaned) }.getOrNull()
            if (uri != null && !uri.scheme.isNullOrBlank() && !uri.authority.isNullOrBlank()) {
                return "${uri.scheme.lowercase()}://${uri.authority}"
            }
            return cleaned
        }

    val isConfigured: Boolean
        get() = (baseUrl.startsWith("http://", ignoreCase = true) ||
            baseUrl.startsWith("https://", ignoreCase = true)) &&
            cleanAnonKey.isNotBlank()
}

class LiveCredentialVault(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "beyond_live_aes_gcm_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val IV_LENGTH_BYTES = 12

        private val KEY_THESPORTSDB_KEY = stringPreferencesKey("enc_thesportsdb_key")
        private val KEY_PREF_USER_AGENT = stringPreferencesKey("pref_user_agent")
        private val KEY_PREF_AUTO_RECONNECT = booleanPreferencesKey("pref_auto_reconnect")
        private val KEY_PREF_ENABLE_PIP = booleanPreferencesKey("pref_enable_pip")
        private val KEY_PREF_XTREAM_FORMAT = stringPreferencesKey("pref_xtream_format")
        private val KEY_PREF_LAST_CHANNEL = stringPreferencesKey("pref_last_channel_id")
        private val KEY_PUBLIC_IPTV_DISMISSED = booleanPreferencesKey("public_iptv_dismissed")
        private val KEY_LAST_EPG_SYNC_MS = longPreferencesKey("last_epg_sync_ms")
        private val KEY_FAVORITE_COMPETITIONS = stringPreferencesKey("favorite_competitions_csv")
        private val KEY_FAVORITE_COMPETITIONS_INIT = booleanPreferencesKey("favorite_competitions_initialized")
        private val KEY_FAVORITE_TEAMS = stringPreferencesKey("favorite_teams_csv")
        private val KEY_LOCAL_CATALOG_VERSION = intPreferencesKey("local_catalog_sync_version")

        val DEFAULT_STARRED_COMPETITIONS: Set<CompetitionCategory> = setOf(
            CompetitionCategory.LA_LIGA,
            CompetitionCategory.PREMIER_LEAGUE,
            CompetitionCategory.CHAMPIONS_LEAGUE,
            CompetitionCategory.SAUDI_PRO_LEAGUE
        )

        private fun xtreamCredKey(providerId: String) = stringPreferencesKey("enc_xtream_$providerId")
        private fun headerSecretKey(providerId: String) = stringPreferencesKey("enc_headers_$providerId")

        internal fun sanitizeSecretValue(raw: String?): String {
            var trimmed = raw?.trim()?.trim('"', '\'').orEmpty()
            trimmed = trimmed.replace(
                Regex("^(?:SUPABASE_URL|SUPABASE_ANON_KEY|NEXT_PUBLIC_SUPABASE_URL)\\s*=\\s*", RegexOption.IGNORE_CASE),
                ""
            ).trim().trim('"', '\'')
            return if (
                trimmed.isEmpty() ||
                trimmed.endsWith("_DEFAULT_VALUE") ||
                trimmed.startsWith("YOUR_", ignoreCase = true) ||
                trimmed.equals("null", ignoreCase = true)
            ) {
                ""
            } else {
                trimmed
            }
        }
    }

    val playbackPreferences: Flow<LivePlaybackPreferences> = context.liveVaultDataStore.data.map { prefs ->
        LivePlaybackPreferences(
            defaultUserAgent = prefs[KEY_PREF_USER_AGENT]?.takeIf { it.isNotBlank() }
                ?: LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT,
            autoReconnect = prefs[KEY_PREF_AUTO_RECONNECT] ?: true,
            enablePip = prefs[KEY_PREF_ENABLE_PIP] ?: true,
            xtreamStreamFormat = prefs[KEY_PREF_XTREAM_FORMAT] ?: "m3u8",
            lastSelectedChannelId = prefs[KEY_PREF_LAST_CHANNEL]
        )
    }

    val favoriteCompetitionsFlow: Flow<Set<CompetitionCategory>> = context.liveVaultDataStore.data.map { prefs ->
        val initialized = prefs[KEY_FAVORITE_COMPETITIONS_INIT] ?: false
        val raw = prefs[KEY_FAVORITE_COMPETITIONS].orEmpty()
        if (!initialized && raw.isBlank()) {
            DEFAULT_STARRED_COMPETITIONS
        } else if (raw.isBlank()) {
            emptySet()
        } else {
            raw.split(",")
                .mapNotNull { token ->
                    CompetitionCategory.entries.firstOrNull {
                        it.name == token.trim() &&
                            it != CompetitionCategory.ALL &&
                            it != CompetitionCategory.OTHER
                    }
                }
                .toSet()
        }
    }

    val favoriteTeamsFlow: Flow<Set<String>> = context.liveVaultDataStore.data.map { prefs ->
        prefs[KEY_FAVORITE_TEAMS].orEmpty()
            .split("|")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()
    }

    suspend fun toggleFavoriteCompetition(category: CompetitionCategory) {
        if (category == CompetitionCategory.ALL || category == CompetitionCategory.OTHER) return
        context.liveVaultDataStore.edit { prefs ->
            val initialized = prefs[KEY_FAVORITE_COMPETITIONS_INIT] ?: false
            val raw = prefs[KEY_FAVORITE_COMPETITIONS].orEmpty()
            val current = if (!initialized && raw.isBlank()) {
                DEFAULT_STARRED_COMPETITIONS.map { it.name }.toMutableSet()
            } else {
                raw.split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toMutableSet()
            }
            if (!current.add(category.name)) {
                current.remove(category.name)
            }
            prefs[KEY_FAVORITE_COMPETITIONS_INIT] = true
            if (current.isEmpty()) {
                prefs.remove(KEY_FAVORITE_COMPETITIONS)
            } else {
                prefs[KEY_FAVORITE_COMPETITIONS] = current.joinToString(",")
            }
        }
    }

    suspend fun toggleFavoriteTeam(teamName: String) {
        val clean = teamName.replace("|", " ").trim()
        if (clean.isBlank()) return
        context.liveVaultDataStore.edit { prefs ->
            val current = prefs[KEY_FAVORITE_TEAMS].orEmpty()
                .split("|")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toMutableList()
            val existingIndex = current.indexOfFirst { it.equals(clean, ignoreCase = true) }
            if (existingIndex >= 0) {
                current.removeAt(existingIndex)
            } else {
                current.add(clean)
            }
            if (current.isEmpty()) {
                prefs.remove(KEY_FAVORITE_TEAMS)
            } else {
                prefs[KEY_FAVORITE_TEAMS] = current.joinToString("|")
            }
        }
    }

    fun getSupabaseConfig(): SupabaseConfig {
        val url = sanitizeSecretValue(BuildConfig.SUPABASE_URL)
        val anonKey = sanitizeSecretValue(BuildConfig.SUPABASE_ANON_KEY)
        return SupabaseConfig(url = url, anonKey = anonKey)
    }

    fun isSupabaseConfigured(): Boolean = getSupabaseConfig().isConfigured

    fun getFootballApiBaseUrl(): String = sanitizeSecretValue(BuildConfig.FOOTBALL_API_BASE_URL)

    fun getRapidApiKey(): String = sanitizeSecretValue(BuildConfig.RAPIDAPI_KEY)

    fun getOneXApiKey(): String =
        sanitizeSecretValue(BuildConfig.ONEXAPI_STREAM_API_KEY).ifBlank { getRapidApiKey() }

    fun getHighlightlyApiKey(): String =
        sanitizeSecretValue(BuildConfig.HIGHLIGHTLY_API_KEY).ifBlank { getRapidApiKey() }

    fun getYouTubeApiKey(): String =
        sanitizeSecretValue(BuildConfig.YOUTUBE_API_KEY)

    val hasTheSportsDbKeyFlow: Flow<Boolean> = context.liveVaultDataStore.data.map { prefs ->
        !prefs[KEY_THESPORTSDB_KEY].isNullOrBlank() || sanitizeSecretValue(BuildConfig.THESPORTSDB_API_KEY).isNotBlank()
    }

    suspend fun getTheSportsDbApiKey(): String = getSecret(KEY_THESPORTSDB_KEY, sanitizeSecretValue(BuildConfig.THESPORTSDB_API_KEY))

    suspend fun setTheSportsDbApiKey(apiKey: String) = setSecret(KEY_THESPORTSDB_KEY, apiKey)

    private suspend fun getSecret(
        prefKey: Preferences.Key<String>,
        fallbackBuildConfigValue: String
    ): String {
        val prefs = context.liveVaultDataStore.data.first()
        val storedEncrypted = prefs[prefKey]
        val decrypted = storedEncrypted?.let { decryptSafe(it) }.orEmpty()
        return sanitizeSecretValue(decrypted).ifBlank { fallbackBuildConfigValue }
    }

    private suspend fun setSecret(
        prefKey: Preferences.Key<String>,
        secretValue: String
    ) {
        val trimmed = secretValue.trim()
        context.liveVaultDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(prefKey)
            } else {
                prefs[prefKey] = encryptSafe(trimmed)
            }
        }
    }

    suspend fun saveXtreamCredentials(providerId: String, credentials: XtreamCredentials) {
        val json = JSONObject().apply {
            put("serverUrl", credentials.serverUrl.trim())
            put("username", credentials.username.trim())
            put("password", credentials.password)
        }.toString()
        context.liveVaultDataStore.edit { prefs ->
            prefs[xtreamCredKey(providerId)] = encryptSafe(json)
        }
    }

    suspend fun getXtreamCredentials(providerId: String): XtreamCredentials? {
        val prefs = context.liveVaultDataStore.data.first()
        val raw = prefs[xtreamCredKey(providerId)] ?: return null
        val jsonStr = decryptSafe(raw)
        if (jsonStr.isBlank()) return null
        return try {
            val obj = JSONObject(jsonStr)
            XtreamCredentials(
                serverUrl = obj.optString("serverUrl"),
                username = obj.optString("username"),
                password = obj.optString("password")
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveProviderHeaders(providerId: String, headers: Map<String, String>) {
        val json = JSONObject().apply {
            headers.forEach { (k, v) -> put(k, v) }
        }.toString()
        context.liveVaultDataStore.edit { prefs ->
            if (headers.isEmpty()) {
                prefs.remove(headerSecretKey(providerId))
            } else {
                prefs[headerSecretKey(providerId)] = encryptSafe(json)
            }
        }
    }

    suspend fun getProviderHeaders(providerId: String): Map<String, String> {
        val prefs = context.liveVaultDataStore.data.first()
        val raw = prefs[headerSecretKey(providerId)] ?: return emptyMap()
        val jsonStr = decryptSafe(raw)
        if (jsonStr.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(jsonStr)
            buildMap {
                obj.keys().forEach { key ->
                    put(key, obj.optString(key))
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun deleteProviderSecrets(providerId: String) {
        context.liveVaultDataStore.edit { prefs ->
            prefs.remove(xtreamCredKey(providerId))
            prefs.remove(headerSecretKey(providerId))
        }
    }

    suspend fun updatePlaybackPreferences(
        defaultUserAgent: String? = null,
        autoReconnect: Boolean? = null,
        enablePip: Boolean? = null,
        xtreamStreamFormat: String? = null,
        lastSelectedChannelId: String? = null
    ) {
        context.liveVaultDataStore.edit { prefs ->
            if (defaultUserAgent != null) {
                prefs[KEY_PREF_USER_AGENT] = defaultUserAgent.trim()
                    .ifBlank { LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT }
            }
            if (autoReconnect != null) prefs[KEY_PREF_AUTO_RECONNECT] = autoReconnect
            if (enablePip != null) prefs[KEY_PREF_ENABLE_PIP] = enablePip
            if (xtreamStreamFormat != null) prefs[KEY_PREF_XTREAM_FORMAT] = xtreamStreamFormat
            if (lastSelectedChannelId != null) prefs[KEY_PREF_LAST_CHANNEL] = lastSelectedChannelId
        }
    }

    suspend fun isPublicIptvDismissed(): Boolean {
        return context.liveVaultDataStore.data.first()[KEY_PUBLIC_IPTV_DISMISSED] ?: false
    }

    suspend fun setPublicIptvDismissed(dismissed: Boolean) {
        context.liveVaultDataStore.edit { prefs ->
            prefs[KEY_PUBLIC_IPTV_DISMISSED] = dismissed
        }
    }

    suspend fun getLastEpgSyncMs(): Long {
        return context.liveVaultDataStore.data.first()[KEY_LAST_EPG_SYNC_MS] ?: 0L
    }

    suspend fun setLastEpgSyncMs(timestampMs: Long) {
        context.liveVaultDataStore.edit { prefs ->
            prefs[KEY_LAST_EPG_SYNC_MS] = timestampMs
        }
    }

    suspend fun getLocalCatalogVersion(): Int {
        return context.liveVaultDataStore.data.first()[KEY_LOCAL_CATALOG_VERSION] ?: 0
    }

    suspend fun setLocalCatalogVersion(version: Int) {
        context.liveVaultDataStore.edit { prefs ->
            prefs[KEY_LOCAL_CATALOG_VERSION] = version
        }
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    private fun encryptSafe(plaintext: String): String {
        val secretKey = getOrCreateKeystoreSecretKey()
        if (secretKey == null) {
            return "b64:" + Base64.encodeToString(plaintext.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            "ks:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Throwable) {
            "b64:" + Base64.encodeToString(plaintext.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        }
    }

    private fun decryptSafe(payload: String): String {
        return try {
            when {
                payload.startsWith("ks:") -> {
                    val combined = Base64.decode(payload.removePrefix("ks:"), Base64.NO_WRAP)
                    if (combined.size <= IV_LENGTH_BYTES) return ""
                    val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
                    val ciphertext = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
                    val secretKey = getOrCreateKeystoreSecretKey() ?: return ""
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                    String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
                }
                payload.startsWith("b64:") -> {
                    val raw = Base64.decode(payload.removePrefix("b64:"), Base64.NO_WRAP)
                    String(raw, StandardCharsets.UTF_8)
                }
                else -> ""
            }
        } catch (_: Throwable) {
            ""
        }
    }
}
