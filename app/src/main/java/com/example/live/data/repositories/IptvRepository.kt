package com.example.live.data.repositories

import android.content.Context
import android.net.Uri
import com.example.BeyondApplication
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.ExtendedLiveSportsProvider
import com.example.live.data.api.GitHubIptvDiscoveryService
import com.example.live.data.api.ImportedPriorityChannelsProvider
import com.example.live.data.api.PublicIptvOrgProvider
import com.example.live.data.api.StreamValidationResult
import com.example.live.data.api.StreamValidationService
import com.example.live.data.api.SupabaseChannelSearchResult
import com.example.live.data.api.SupabaseDirectoryStats
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.api.XtreamApiService
import com.example.live.data.database.ChannelMappingDao
import com.example.live.data.database.ChannelMappingEntity
import com.example.live.data.database.ChannelSourceDao
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.database.EpgProgrammeDao
import com.example.live.data.database.LiveChannelDao
import com.example.live.data.database.LiveChannelEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.LiveProviderDao
import com.example.live.data.database.LiveProviderEntity
import com.example.live.data.database.RepoSyncDiagnosticDao
import com.example.live.data.database.RepoSyncDiagnosticEntity
import com.example.live.data.database.UnifiedChannelDao
import com.example.live.data.database.UnifiedChannelEntity
import com.example.live.data.database.XtreamCredentials
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.models.LiveProvider
import com.example.live.data.models.ProviderType
import com.example.live.data.models.RepoSyncDiagnostic
import com.example.live.data.parsers.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import androidx.sqlite.db.SimpleSQLiteQuery
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class LocalDirectoryPage(
    val channels: List<LiveChannel>,
    val totalCount: Int,
    val hasMore: Boolean
)

class IptvRepository(
    private val context: Context,
    private val providerDao: LiveProviderDao,
    private val channelDao: LiveChannelDao,
    private val mappingDao: ChannelMappingDao,
    val credentialVault: LiveCredentialVault,
    private val unifiedChannelDao: UnifiedChannelDao = LiveDatabase.getInstance(context).unifiedChannelDao(),
    private val channelSourceDao: ChannelSourceDao = LiveDatabase.getInstance(context).channelSourceDao(),
    private val diagnosticDao: RepoSyncDiagnosticDao = LiveDatabase.getInstance(context).repoSyncDiagnosticDao(),
    private val xtreamApiService: XtreamApiService = XtreamApiService(),
    private val publicIptvOrgProvider: PublicIptvOrgProvider = PublicIptvOrgProvider(),
    private val githubDiscoveryService: GitHubIptvDiscoveryService = GitHubIptvDiscoveryService(),
    private val streamValidationService: StreamValidationService = StreamValidationService(),
    private val supabaseClient: SupabaseRestClient = SupabaseRestClient(credentialVault),
    private val epgDao: EpgProgrammeDao = LiveDatabase.getInstance(context).epgProgrammeDao(),
    private val httpClient: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 15L,
        readTimeoutSec = 35L
    )
) {
    companion object {
        const val CMS_PROVIDER_ID = "prov_beyond_cms"
        const val CMS_SOURCE_REPO = "Beyond CMS"
        private const val DEPRECATED_GIST_PROVIDER_ID = "prov_featured_bein_gist"
        private const val MAX_LOCAL_PRIORITY_CHANNELS = 450
        private const val LOCAL_CATALOG_VERSION = 2
    }

    private val _directoryStats = MutableStateFlow<SupabaseDirectoryStats?>(null)
    val directoryStats: StateFlow<SupabaseDirectoryStats?> = _directoryStats.asStateFlow()

    private val _serverEpgMap = MutableStateFlow<Map<String, NowNextEpg>>(emptyMap())
    val serverEpgMap: StateFlow<Map<String, NowNextEpg>> = _serverEpgMap.asStateFlow()

    fun isSupabaseHybridActive(): Boolean = supabaseClient.isConfigured()

    fun isSupabaseRemoteDirectoryPopulated(): Boolean =
        (_directoryStats.value?.totalActive ?: 0) > 0

    val providers: Flow<List<LiveProvider>> = providerDao.observeProviders()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val activeChannels: Flow<List<LiveChannel>> = channelDao.observeActiveChannels()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val activeChannelCountFlow: Flow<Int> = channelDao.observeActiveChannelCount()

    val distinctCategoriesFlow: Flow<List<String>> = channelDao.observeDistinctCategories()

    val distinctLanguagesFlow: Flow<List<String>> = channelDao.observeDistinctLanguages()

    val priorityBroadcastChannels: Flow<List<LiveChannel>> = channelDao.observePriorityAndBroadcastChannels(limit = 800)
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val mappings: Flow<List<ChannelMapping>> = mappingDao.observeMappings()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val playbackPreferences: Flow<LivePlaybackPreferences> = credentialVault.playbackPreferences

    val unifiedChannels: Flow<List<UnifiedChannelEntity>> = unifiedChannelDao.observeUnifiedChannels()

    val channelSources: Flow<List<ChannelSourceEntity>> = channelSourceDao.observeAllSources()

    val repoDiagnostics: Flow<List<RepoSyncDiagnostic>> = diagnosticDao.observeDiagnostics()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    suspend fun purgeDeprecatedGistData() = withContext(Dispatchers.IO) {
        channelDao.deleteChannelsForProvider(DEPRECATED_GIST_PROVIDER_ID)
        providerDao.deleteProvider(DEPRECATED_GIST_PROVIDER_ID)
        credentialVault.deleteProviderSecrets(DEPRECATED_GIST_PROVIDER_ID)
        channelSourceDao.deleteSourcesByRepo("featured_bein_gist")
    }

    suspend fun addRemoteM3uProvider(
        name: String,
        url: String,
        customHeaders: Map<String, String> = emptyMap()
    ): Result<Int> = withContext(Dispatchers.IO) {
        val providerId = "prov_m3u_${UUID.randomUUID().toString().take(8)}"
        val trimmedUrl = url.trim()
        val providerEntity = LiveProviderEntity(
            id = providerId,
            name = name.trim().ifBlank { "M3U Playlist" },
            type = ProviderType.M3U_URL.name,
            url = trimmedUrl,
            isEnabled = true
        )
        if (customHeaders.isNotEmpty()) {
            credentialVault.saveProviderHeaders(providerId, customHeaders)
        }
        providerDao.upsertProvider(providerEntity)
        refreshProvider(providerId)
    }

    suspend fun importLocalM3uPlaylist(
        name: String,
        uri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val providerId = "prov_local_${UUID.randomUUID().toString().take(8)}"
            val sourceLabel = name.trim().ifBlank { "Local M3U" }
            val parsed = context.contentResolver.openInputStream(uri)?.use { stream ->
                M3uParser.parse(stream, providerId, sourceRepo = sourceLabel)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file"))

            if (parsed.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No valid channel streams found in M3U file"))
            }

            providerDao.upsertProvider(
                LiveProviderEntity(
                    id = providerId,
                    name = sourceLabel,
                    type = ProviderType.M3U_LOCAL.name,
                    url = uri.toString(),
                    isEnabled = true,
                    channelCount = parsed.size,
                    lastRefreshedMs = System.currentTimeMillis()
                )
            )
            parsed.map { it.toEntity() }.chunked(500).forEach { chunk ->
                channelDao.insertChannels(chunk)
            }
            syncSourcesForChannels(sourceLabel, parsed)
            Result.success(parsed.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addXtreamProvider(
        name: String,
        serverUrl: String,
        username: String,
        password: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val providerId = "prov_xt_${UUID.randomUUID().toString().take(8)}"
        credentialVault.saveXtreamCredentials(
            providerId = providerId,
            credentials = XtreamCredentials(serverUrl.trim(), username.trim(), password)
        )
        providerDao.upsertProvider(
            LiveProviderEntity(
                id = providerId,
                name = name.trim().ifBlank { "Xtream IPTV" },
                type = ProviderType.XTREAM.name,
                url = serverUrl.trim(),
                isEnabled = true
            )
        )
        refreshProvider(providerId)
    }

    suspend fun addManualChannel(
        channelName: String,
        streamUrl: String,
        logoUrl: String? = null,
        category: String = "Sports",
        userAgent: String? = null,
        referer: String? = null,
        customHeaders: Map<String, String> = emptyMap()
    ): Result<LiveChannel> = withContext(Dispatchers.IO) {
        val manualProviderId = "prov_manual_local"
        val existingManual = providerDao.getProvider(manualProviderId)
        if (existingManual == null) {
            providerDao.upsertProvider(
                LiveProviderEntity(
                    id = manualProviderId,
                    name = "Manual Channels",
                    type = ProviderType.MANUAL.name,
                    url = "",
                    isEnabled = true,
                    lastRefreshedMs = System.currentTimeMillis()
                )
            )
        }

        val cleanUrl = streamUrl.trim()
        val cleanName = channelName.trim()
        if (cleanName.isBlank() || cleanUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Channel name and stream URL are required"))
        }

        val (streamFormat, playbackStatus) = ArabicSportsCatalog.classifyStreamUrl(cleanUrl)
        val isSports = M3uParser.looksLikeSports(category, cleanName)
        val isFootball = M3uParser.looksLikeFootball(category, cleanName)
        val countryCode = ArabicSportsCatalog.normalizeCountryCode(null, null, category, cleanName)
        val isArabic = ArabicSportsCatalog.detectIsArabic(cleanName, null, null, countryCode, category, null)
        val langCode = if (isArabic) "ara" else null

        val channel = LiveChannel(
            id = "ch_manual_${UUID.randomUUID().toString().take(10)}",
            providerId = manualProviderId,
            name = cleanName,
            originalName = cleanName.takeIf { ArabicSportsCatalog.containsArabicScript(it) },
            logoUrl = logoUrl?.trim()?.takeIf { it.isNotBlank() },
            streamUrl = cleanUrl,
            category = category.trim().ifBlank { "General" },
            countryCode = countryCode,
            countryName = ArabicSportsCatalog.countryDisplayName(countryCode),
            languageCode = langCode,
            languageName = ArabicSportsCatalog.languageDisplayName(langCode),
            streamFormat = streamFormat,
            sourceRepo = "Manual",
            playbackStatus = playbackStatus,
            isArabic = isArabic,
            isSports = isSports || category.equals("Sports", ignoreCase = true) || category.equals("Football", ignoreCase = true),
            isFootball = isFootball || category.equals("Football", ignoreCase = true),
            userAgent = userAgent?.trim()?.takeIf { it.isNotBlank() },
            referer = referer?.trim()?.takeIf { it.isNotBlank() },
            headers = customHeaders
        )
        channelDao.upsertChannel(channel.toEntity())
        syncSourcesForChannels("Manual", listOf(channel))
        val total = channelDao.getChannelsForProvider(manualProviderId).size
        providerDao.upsertProvider(
            LiveProviderEntity(
                id = manualProviderId,
                name = "Manual Channels",
                type = ProviderType.MANUAL.name,
                url = "",
                isEnabled = existingManual?.isEnabled ?: true,
                channelCount = total,
                lastRefreshedMs = System.currentTimeMillis()
            )
        )
        Result.success(channel)
    }

    suspend fun refreshProvider(providerId: String): Result<Int> = withContext(Dispatchers.IO) {
        val provider = providerDao.getProvider(providerId)
            ?: return@withContext Result.failure(IllegalStateException("Provider not found"))

        val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
        val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }

        return@withContext when (runCatching { ProviderType.valueOf(provider.type) }.getOrNull()) {
            ProviderType.M3U_URL -> {
                if (provider.id == GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID) {
                    return@withContext syncCuratedArabicAndSportsRepos(forceRefresh = true)
                }
                try {
                    val headers = credentialVault.getProviderHeaders(providerId)
                    val reqBuilder = Request.Builder()
                        .url(provider.url)
                        .header("User-Agent", headers["User-Agent"] ?: LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT)
                    headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
                        .forEach { (k, v) -> reqBuilder.header(k, v) }

                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            val err = "HTTP ${resp.code}"
                            providerDao.upsertProvider(provider.copy(lastError = err))
                            return@withContext Result.failure(IllegalStateException(err))
                        }
                        val bodyStream = resp.body?.byteStream()
                            ?: return@withContext Result.failure(IllegalStateException("Empty M3U response"))
                        val parsed = M3uParser.parse(bodyStream, providerId, sourceRepo = provider.name)
                        saveParsedChannelsPreservingUserState(provider, parsed, favoriteIds, historyMap)
                        syncSourcesForChannels(provider.name, parsed)
                        Result.success(parsed.size)
                    }
                } catch (e: Exception) {
                    providerDao.upsertProvider(provider.copy(lastError = e.message ?: "Refresh failed"))
                    Result.failure(e)
                }
            }
            ProviderType.XTREAM -> {
                val creds = credentialVault.getXtreamCredentials(providerId)
                    ?: return@withContext Result.failure(IllegalStateException("Missing encrypted Xtream credentials"))
                val format = credentialVault.playbackPreferences.first().xtreamStreamFormat
                val res = xtreamApiService.fetchLiveChannels(providerId, creds, format)
                if (res.isSuccess) {
                    val channels = res.getOrDefault(emptyList())
                    saveParsedChannelsPreservingUserState(provider, channels, favoriteIds, historyMap)
                    syncSourcesForChannels("Xtream", channels)
                    Result.success(channels.size)
                } else {
                    val msg = res.exceptionOrNull()?.message ?: "Xtream sync failed"
                    providerDao.upsertProvider(provider.copy(lastError = msg))
                    Result.failure(res.exceptionOrNull() ?: IllegalStateException(msg))
                }
            }
            ProviderType.PUBLIC_API -> {
                if (supabaseClient.isConfigured() && provider.id == SupabaseRestClient.SUPABASE_PRIORITY_PROVIDER_ID) {
                    val supRes = syncSupabasePriorityChannels(forceRefresh = true)
                    if (supRes.isSuccess && (supRes.getOrDefault(0) > 0 || (_directoryStats.value?.totalActive ?: 0) > 0)) {
                        return@withContext supRes
                    }
                }
                refreshLocalPublicIptvProvider(provider, favoriteIds, historyMap)
            }
            ProviderType.M3U_LOCAL, ProviderType.MANUAL, null -> {
                val count = channelDao.getChannelsForProvider(providerId).size
                providerDao.upsertProvider(
                    provider.copy(channelCount = count, lastRefreshedMs = System.currentTimeMillis(), lastError = null)
                )
                Result.success(count)
            }
        }
    }

    private suspend fun refreshLocalPublicIptvProvider(
        provider: LiveProviderEntity,
        favoriteIds: Set<String>? = null,
        historyMap: Map<String, Long>? = null
    ): Result<Int> {
        val resolvedFavorites = favoriteIds ?: channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
        val resolvedHistory = historyMap ?: channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
        val res = publicIptvOrgProvider.fetchPublicChannels()
        return if (res.isSuccess) {
            val allPublic = res.getOrDefault(emptyList())
            saveParsedChannelsPreservingUserState(provider, allPublic, resolvedFavorites, resolvedHistory)
            syncSourcesForChannels(GitHubIptvDiscoveryService.REPO_IPTV_ORG, allPublic.take(1_500))
            Result.success(allPublic.size)
        } else {
            val msg = res.exceptionOrNull()?.message ?: "Public IPTV sync failed"
            providerDao.upsertProvider(provider.copy(lastError = msg))
            Result.failure(res.exceptionOrNull() ?: IllegalStateException(msg))
        }
    }

    suspend fun queryLocalDirectoryPage(
        query: String = "",
        category: String = "All",
        region: String = "All Regions",
        language: String = "All Languages",
        limit: Int = 60,
        offset: Int = 0
    ): LocalDirectoryPage = withContext(Dispatchers.IO) {
        val cat = category.trim()
        val reg = region.trim()
        val lang = language.trim()
        val q = query.trim().lowercase(Locale.US)

        val allowNonPlayableByDefault = cat.equals("Unavailable", ignoreCase = true) ||
            cat.equals("Favorites", ignoreCase = true) ||
            cat.equals("Recent", ignoreCase = true)

        val whereClauses = ArrayList<String>(8)
        val args = ArrayList<Any>(16)

        whereClauses.add("p.isEnabled = 1")
        if (!allowNonPlayableByDefault) {
            whereClauses.add("c.playbackStatus != 'UNSUPPORTED'")
        }

        fun appendRegionSql(targetRegion: String) {
            when {
                targetRegion.equals("All Regions", ignoreCase = true) || targetRegion.isBlank() -> Unit
                targetRegion.equals("Other Arabic Countries", ignoreCase = true) -> {
                    whereClauses.add(
                        "(c.isArabic = 1 AND (c.countryCode IS NULL OR UPPER(c.countryCode) NOT IN ('TN','MR','MA','DZ','EG','SA','IQ','KW','QA','AE')))"
                    )
                }
                targetRegion.equals("International TV", ignoreCase = true) -> {
                    whereClauses.add("c.isArabic = 0")
                }
                else -> {
                    val code = when (targetRegion.lowercase(Locale.US)) {
                        "tunisia" -> "TN"
                        "mauritania" -> "MR"
                        "morocco" -> "MA"
                        "algeria" -> "DZ"
                        "egypt" -> "EG"
                        "saudi arabia" -> "SA"
                        "iraq" -> "IQ"
                        "kuwait" -> "KW"
                        "qatar" -> "QA"
                        "uae" -> "AE"
                        else -> null
                    }
                    if (code != null) {
                        whereClauses.add("(UPPER(COALESCE(c.countryCode,'')) = ? OR LOWER(COALESCE(c.countryName,'')) = LOWER(?))")
                        args.add(code)
                        args.add(targetRegion)
                    } else {
                        whereClauses.add("LOWER(COALESCE(c.countryName,'')) = LOWER(?)")
                        args.add(targetRegion)
                    }
                }
            }
        }

        when {
            cat.isBlank() || cat.equals("All", ignoreCase = true) -> Unit
            cat.equals("Arabic Sports", ignoreCase = true) -> {
                whereClauses.add(
                    "(c.isArabic = 1 AND (c.isSports = 1 OR c.isFootball = 1 OR LOWER(c.name) LIKE '%bein%' OR LOWER(c.name) LIKE '%thmany%' OR LOWER(c.name) LIKE '%thamany%' OR LOWER(c.name) LIKE '%aso%' OR LOWER(c.name) LIKE '%falcone%'))"
                )
            }
            cat.equals("International Sports", ignoreCase = true) -> {
                whereClauses.add("(c.isArabic = 0 AND (c.isSports = 1 OR c.isFootball = 1))")
            }
            cat.equals("Working", ignoreCase = true) -> {
                whereClauses.add("c.playbackStatus = 'WORKING'")
            }
            cat.equals("Unavailable", ignoreCase = true) -> {
                whereClauses.add("(c.playbackStatus = 'UNAVAILABLE' OR c.playbackStatus = 'UNSUPPORTED' OR UPPER(c.streamFormat) IN ('OFFICIAL_LINK','UNSUPPORTED'))")
            }
            cat.equals("Football", ignoreCase = true) -> {
                whereClauses.add("c.isFootball = 1")
            }
            cat.equals("Sports", ignoreCase = true) -> {
                whereClauses.add("(c.isSports = 1 OR c.isFootball = 1)")
            }
            cat.equals("Favorites", ignoreCase = true) -> {
                whereClauses.add("c.isFavorite = 1")
            }
            cat.equals("Recent", ignoreCase = true) -> {
                whereClauses.add("c.lastWatchedAtMs > 0")
            }
            ArabicSportsCatalog.COUNTRY_REGION_FILTERS.any { it.equals(cat, ignoreCase = true) } -> {
                appendRegionSql(cat)
            }
            else -> {
                whereClauses.add("LOWER(c.category) = LOWER(?)")
                args.add(cat)
            }
        }

        appendRegionSql(reg)

        when {
            lang.isBlank() || lang.equals("All Languages", ignoreCase = true) -> Unit
            lang.equals("Arabic", ignoreCase = true) -> {
                whereClauses.add("(c.isArabic = 1 OR LOWER(COALESCE(c.languageCode,'')) IN ('ara','ar') OR LOWER(COALESCE(c.languageName,'')) = 'arabic')")
            }
            lang.equals("English", ignoreCase = true) -> {
                whereClauses.add("(LOWER(COALESCE(c.languageCode,'')) IN ('eng','en') OR LOWER(COALESCE(c.languageName,'')) = 'english')")
            }
            lang.equals("French", ignoreCase = true) -> {
                whereClauses.add("(LOWER(COALESCE(c.languageCode,'')) IN ('fra','fre','fr') OR LOWER(COALESCE(c.languageName,'')) = 'french')")
            }
            lang.equals("Spanish", ignoreCase = true) -> {
                whereClauses.add("(LOWER(COALESCE(c.languageCode,'')) IN ('spa','es') OR LOWER(COALESCE(c.languageName,'')) = 'spanish')")
            }
            else -> {
                whereClauses.add("(LOWER(COALESCE(c.languageName,'')) = LOWER(?) OR LOWER(COALESCE(c.languageCode,'')) = LOWER(?))")
                args.add(lang)
                args.add(lang)
            }
        }

        if (q.isNotEmpty()) {
            val like = "%$q%"
            whereClauses.add(
                "(LOWER(c.name) LIKE ? OR LOWER(COALESCE(c.originalName,'')) LIKE ? OR LOWER(c.category) LIKE ? OR LOWER(COALESCE(c.countryName,'')) LIKE ? OR LOWER(COALESCE(c.languageName,'')) LIKE ? OR LOWER(c.sourceRepo) LIKE ? OR LOWER(COALESCE(c.tvgId,'')) LIKE ?)"
            )
            repeat(7) { args.add(like) }
        }

        val whereSql = whereClauses.joinToString(" AND ")
        val countSql = "SELECT COUNT(*) FROM live_channels c INNER JOIN live_providers p ON c.providerId = p.id WHERE $whereSql"
        val totalCount = channelDao.countChannelsRaw(SimpleSQLiteQuery(countSql, args.toTypedArray()))

        val selectArgs = ArrayList<Any>(args.size + 6)
        selectArgs.addAll(args)

        val orderSql = when {
            q.isNotEmpty() -> {
                val prefixLike = "$q%"
                val wordLike = "% $q%"
                selectArgs.add(q)
                selectArgs.add(q)
                selectArgs.add(prefixLike)
                selectArgs.add(prefixLike)
                selectArgs.add(wordLike)
                selectArgs.add(wordLike)
                """
                CASE
                    WHEN LOWER(c.name) = ? OR LOWER(COALESCE(c.originalName,'')) = ? THEN 0
                    WHEN LOWER(c.name) LIKE ? OR LOWER(COALESCE(c.originalName,'')) LIKE ? THEN 1
                    WHEN LOWER(c.name) LIKE ? OR LOWER(COALESCE(c.originalName,'')) LIKE ? THEN 2
                    ELSE 3
                END ASC,
                CASE c.providerId
                    WHEN '${ImportedPriorityChannelsProvider.PROVIDER_ID}' THEN 0
                    WHEN '${ExtendedLiveSportsProvider.PROVIDER_ID}' THEN 1
                    ELSE 2
                END ASC,
                c.isFavorite DESC,
                CASE c.playbackStatus WHEN 'WORKING' THEN 0 WHEN 'UNVERIFIED' THEN 1 WHEN 'UNAVAILABLE' THEN 2 ELSE 3 END ASC,
                CASE WHEN c.logoUrl IS NOT NULL AND c.logoUrl != '' THEN 0 ELSE 1 END ASC,
                c.name ASC
                """.trimIndent()
            }
            cat.equals("Recent", ignoreCase = true) -> "c.lastWatchedAtMs DESC, c.name ASC"
            cat.equals("Favorites", ignoreCase = true) -> "c.name ASC"
            else -> {
                """
                CASE c.providerId
                    WHEN '${ImportedPriorityChannelsProvider.PROVIDER_ID}' THEN 0
                    WHEN '${ExtendedLiveSportsProvider.PROVIDER_ID}' THEN 1
                    WHEN '${SupabaseRestClient.SUPABASE_PRIORITY_PROVIDER_ID}' THEN 2
                    ELSE 3
                END ASC,
                c.isFavorite DESC,
                CASE WHEN c.lastWatchedAtMs > 0 THEN 0 ELSE 1 END ASC,
                CASE c.playbackStatus WHEN 'WORKING' THEN 0 WHEN 'UNVERIFIED' THEN 1 WHEN 'UNAVAILABLE' THEN 2 ELSE 3 END ASC,
                c.isArabic DESC,
                c.isFootball DESC,
                c.isSports DESC,
                CASE WHEN c.logoUrl IS NOT NULL AND c.logoUrl != '' THEN 0 ELSE 1 END ASC,
                c.name ASC
                """.trimIndent()
            }
        }

        val clampedLimit = limit.coerceIn(1, 200)
        val clampedOffset = offset.coerceAtLeast(0)
        selectArgs.add(clampedLimit)
        selectArgs.add(clampedOffset)

        val selectSql = "SELECT c.* FROM live_channels c INNER JOIN live_providers p ON c.providerId = p.id WHERE $whereSql ORDER BY $orderSql LIMIT ? OFFSET ?"
        val rawEntities = channelDao.queryChannelsRaw(SimpleSQLiteQuery(selectSql, selectArgs.toTypedArray()))
        val mapped = rawEntities.map { it.toDomain() }

        val ordered = if (clampedOffset == 0 && q.isEmpty() && mapped.isNotEmpty()) {
            val priorityHead = mapped.filter {
                it.providerId == ImportedPriorityChannelsProvider.PROVIDER_ID ||
                    it.providerId == ExtendedLiveSportsProvider.PROVIDER_ID
            }
            if (priorityHead.isNotEmpty()) {
                val tail = mapped.filterNot {
                    it.providerId == ImportedPriorityChannelsProvider.PROVIDER_ID ||
                        it.providerId == ExtendedLiveSportsProvider.PROVIDER_ID
                }
                ArabicSportsCatalog.sortHighlightedChannels(priorityHead) + tail
            } else {
                mapped
            }
        } else {
            mapped
        }

        LocalDirectoryPage(
            channels = ordered,
            totalCount = totalCount,
            hasMore = clampedOffset + ordered.size < totalCount
        )
    }

    suspend fun searchAdminAllLocalChannels(
        query: String,
        limit: Int = 80
    ): List<LiveChannel> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase(Locale.US)
        val clamped = limit.coerceIn(1, 200)
        val sql: String
        val args: Array<Any>
        if (q.isEmpty()) {
            sql = """
                SELECT c.* FROM live_channels c
                INNER JOIN live_providers p ON c.providerId = p.id
                WHERE p.isEnabled = 1 AND c.playbackStatus != 'UNSUPPORTED'
                ORDER BY
                    CASE WHEN c.providerId = '$CMS_PROVIDER_ID' THEN 0 ELSE 1 END ASC,
                    c.isArabic DESC,
                    c.isFootball DESC,
                    c.isSports DESC,
                    c.name ASC
                LIMIT ?
            """.trimIndent()
            args = arrayOf(clamped)
        } else {
            val like = "%$q%"
            sql = """
                SELECT c.* FROM live_channels c
                INNER JOIN live_providers p ON c.providerId = p.id
                WHERE p.isEnabled = 1
                  AND (LOWER(c.name) LIKE ? OR LOWER(COALESCE(c.originalName, '')) LIKE ? OR LOWER(c.category) LIKE ?)
                ORDER BY
                    CASE WHEN c.providerId = '$CMS_PROVIDER_ID' THEN 0 ELSE 1 END ASC,
                    CASE WHEN LOWER(c.name) = ? THEN 0 WHEN LOWER(c.name) LIKE ? THEN 1 ELSE 2 END ASC,
                    c.isSports DESC,
                    c.name ASC
                LIMIT ?
            """.trimIndent()
            args = arrayOf(like, like, like, q, "$q%", clamped)
        }
        channelDao.queryChannelsRaw(SimpleSQLiteQuery(sql, args)).map { it.toDomain() }
    }

    suspend fun syncSupabasePriorityChannels(forceRefresh: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        if (!supabaseClient.isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
        }
        val providerId = SupabaseRestClient.SUPABASE_PRIORITY_PROVIDER_ID
        val existing = providerDao.getProvider(providerId)
        val freshEnough = !forceRefresh && existing != null && existing.channelCount > 0 &&
            (System.currentTimeMillis() - existing.lastRefreshedMs) < 3 * 60 * 60_000L
        if (freshEnough) {
            val stats = refreshDirectoryStats()
            if ((stats?.totalActive ?: 0) > 0 || existing!!.channelCount > 0) {
                return@withContext Result.success(existing!!.channelCount)
            }
        }

        val res = supabaseClient.fetchPriorityChannels(limit = MAX_LOCAL_PRIORITY_CHANNELS)
        if (res.isFailure) {
            return@withContext Result.failure(res.exceptionOrNull() ?: IllegalStateException("Supabase priority sync failed"))
        }
        val payload = res.getOrThrow()
        val priorityChannels = payload.channels.map { it.channel }
        val stats = supabaseClient.fetchDirectoryStats().getOrNull()
        val hasRemoteDirectory = priorityChannels.isNotEmpty() || (stats?.totalActive ?: 0) > 0

        if (!hasRemoteDirectory) {
            // Remote Supabase tables are empty (never populated) — preserve local ~31k directory cleanly
            if (existing != null) {
                channelDao.deleteChannelsForProvider(providerId)
                providerDao.deleteProvider(providerId)
            }
            _directoryStats.value = null
            return@withContext Result.failure(IllegalStateException("Supabase remote channel directory is empty"))
        }

        // Remote Supabase directory is actively populated — clear bloated local bulk copies
        channelDao.deleteChannelsForProvider(PublicIptvOrgProvider.PUBLIC_PROVIDER_ID)
        providerDao.deleteProvider(PublicIptvOrgProvider.PUBLIC_PROVIDER_ID)
        channelDao.deleteChannelsForProvider(GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)
        providerDao.deleteProvider(GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)

        val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
        val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
        val providerEntity = LiveProviderEntity(
            id = providerId,
            name = SupabaseRestClient.SUPABASE_PRIORITY_PROVIDER_NAME,
            type = ProviderType.PUBLIC_API.name,
            url = credentialVault.getSupabaseConfig().baseUrl,
            isEnabled = existing?.isEnabled ?: true
        )
        saveParsedChannelsPreservingUserState(providerEntity, priorityChannels, favoriteIds, historyMap)
        syncSourcesForChannels("Supabase Priority", priorityChannels)

        // Persist server-processed Now/Next & upcoming EPG metadata without wiping cached XMLTV schedules
        val epgEntities = payload.channels.flatMap { item ->
            buildList {
                item.nowNextEpg?.nowPlaying?.let(::add)
                item.nowNextEpg?.nextUp?.let(::add)
                addAll(item.nowNextEpg?.upcomingSchedule.orEmpty())
            }
        }.distinctBy { it.id }
        if (epgEntities.isNotEmpty()) {
            epgDao.insertAll(epgEntities)
        }
        val serverEpg = buildMap {
            payload.channels.forEach { item ->
                item.nowNextEpg?.let { put(item.channel.id, it) }
            }
        }
        if (serverEpg.isNotEmpty()) {
            _serverEpgMap.value = _serverEpgMap.value + serverEpg
        }

        if (stats != null) {
            _directoryStats.value = stats
        }

        diagnosticDao.upsertDiagnostics(
            listOf(
                RepoSyncDiagnosticEntity(
                    repoId = "supabase_hybrid",
                    repoLabel = "Supabase Hybrid IPTV & EPG",
                    endpointsCsv = credentialVault.getSupabaseConfig().baseUrl,
                    status = "OK",
                    discoveredCount = stats?.totalActive ?: priorityChannels.size,
                    arabicCount = priorityChannels.count { it.isArabic },
                    sportsCount = priorityChannels.count { it.isSports || it.isFootball },
                    workingCount = stats?.workingCount ?: priorityChannels.count { it.playbackStatus == ArabicSportsCatalog.STATUS_WORKING },
                    lastSyncedMs = System.currentTimeMillis()
                )
            )
        )
        Result.success(priorityChannels.size)
    }

    suspend fun fetchRemoteDirectoryPage(
        query: String = "",
        category: String = "All",
        region: String = "All Regions",
        language: String = "All Languages",
        excludePriority: Boolean = true,
        limit: Int = 40,
        offset: Int = 0
    ): Result<SupabaseChannelSearchResult> = withContext(Dispatchers.IO) {
        if (!supabaseClient.isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
        }
        val res = supabaseClient.searchRemoteChannels(
            query = query,
            category = category,
            region = region,
            language = language,
            excludePriority = excludePriority,
            limit = limit,
            offset = offset
        )
        res.onSuccess { page ->
            val epgUpdates = buildMap {
                page.channels.forEach { item ->
                    item.nowNextEpg?.let { put(item.channel.id, it) }
                }
            }
            if (epgUpdates.isNotEmpty()) {
                _serverEpgMap.value = _serverEpgMap.value + epgUpdates
            }
        }
        res
    }

    suspend fun refreshDirectoryStats(): SupabaseDirectoryStats? = withContext(Dispatchers.IO) {
        if (!supabaseClient.isConfigured()) return@withContext null
        val stats = supabaseClient.fetchDirectoryStats().getOrNull()
        if (stats != null) {
            _directoryStats.value = stats
        }
        stats
    }

    suspend fun syncCuratedArabicAndSportsRepos(forceRefresh: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        purgeDeprecatedGistData()
        if (supabaseClient.isConfigured()) {
            val supRes = syncSupabasePriorityChannels(forceRefresh = forceRefresh)
            if (supRes.isSuccess && (supRes.getOrDefault(0) > 0 || (_directoryStats.value?.totalActive ?: 0) > 0)) {
                return@withContext supRes
            }
        }
        syncCuratedArabicAndSportsReposLocal(forceRefresh = forceRefresh)
    }

    private suspend fun syncCuratedArabicAndSportsReposLocal(forceRefresh: Boolean): Result<Int> {
        val existing = providerDao.getProvider(GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)
        val diagCount = diagnosticDao.getDiagnosticsSnapshot().size
        val catalogVersion = credentialVault.getLocalCatalogVersion()
        val stale = existing == null ||
            diagCount < 6 ||
            catalogVersion < LOCAL_CATALOG_VERSION ||
            (System.currentTimeMillis() - existing.lastRefreshedMs) > 6 * 60 * 60_000L
        if (!forceRefresh && existing != null && existing.channelCount > 0 && !stale) {
            return Result.success(existing.channelCount)
        }

        val bundle = githubDiscoveryService.discoverAll()
        val allDiscoveredChannels = bundle.liveChannels

        if (bundle.unifiedChannels.isNotEmpty()) {
            bundle.unifiedChannels.chunked(250).forEach { chunk ->
                unifiedChannelDao.upsertUnifiedChannels(chunk)
            }
        }
        if (bundle.repoDiagnostics.isNotEmpty()) {
            diagnosticDao.upsertDiagnostics(bundle.repoDiagnostics)
        }
        val existingSources = channelSourceDao.getAllSourcesSnapshot().associateBy { it.streamUrl }
        if (bundle.sources.isNotEmpty()) {
            val merged = bundle.sources.map { fresh ->
                val prev = existingSources[fresh.streamUrl]
                if (prev != null) {
                    fresh.copy(
                        validationStatus = prev.validationStatus,
                        latencyMs = prev.latencyMs,
                        failureReason = prev.failureReason,
                        lastValidatedMs = prev.lastValidatedMs,
                        consecutiveFailures = prev.consecutiveFailures,
                        nextRetryAtMs = prev.nextRetryAtMs
                    )
                } else fresh
            }
            merged.chunked(250).forEach { chunk ->
                channelSourceDao.upsertSources(chunk)
            }
        }

        val healthPreservedChannels = allDiscoveredChannels.map { ch ->
            val prevSrc = existingSources[ch.streamUrl]
            if (prevSrc != null &&
                prevSrc.validationStatus != StreamValidationService.STATUS_UNVERIFIED &&
                ch.playbackStatus != ArabicSportsCatalog.STATUS_UNSUPPORTED
            ) {
                ch.copy(
                    playbackStatus = prevSrc.validationStatus,
                    lastHealthCheckMs = prevSrc.lastValidatedMs,
                    latencyMs = prevSrc.latencyMs
                )
            } else ch
        }

        val providerEntity = LiveProviderEntity(
            id = GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID,
            name = GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_NAME,
            type = ProviderType.M3U_URL.name,
            url = "https://iptv-org.github.io/iptv/categories/sports.m3u",
            isEnabled = existing?.isEnabled ?: true
        )
        val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
        val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
        saveParsedChannelsPreservingUserState(providerEntity, healthPreservedChannels, favoriteIds, historyMap)
        if (healthPreservedChannels.isNotEmpty()) {
            credentialVault.setLocalCatalogVersion(LOCAL_CATALOG_VERSION)
        }
        return Result.success(healthPreservedChannels.size)
    }

    suspend fun syncImportedPriorityChannels(validateStreams: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val providerId = ImportedPriorityChannelsProvider.PROVIDER_ID
            val existingProvider = providerDao.getProvider(providerId)
            val imported = ImportedPriorityChannelsProvider.loadChannels(context)
            val existingSources = channelSourceDao.getAllSourcesSnapshot().associateBy { it.streamUrl }
            val existingChannels = channelDao.getChannelsForProvider(providerId).associateBy { it.id }

            val mergedChannels = imported.map { ch ->
                val prevSrc = existingSources[ch.streamUrl]
                val prevCh = existingChannels[ch.id]
                when {
                    prevSrc != null &&
                        prevSrc.validationStatus != StreamValidationService.STATUS_UNVERIFIED &&
                        ch.playbackStatus != ArabicSportsCatalog.STATUS_UNSUPPORTED -> {
                        ch.copy(
                            playbackStatus = prevSrc.validationStatus,
                            lastHealthCheckMs = prevSrc.lastValidatedMs,
                            latencyMs = prevSrc.latencyMs
                        )
                    }
                    prevCh != null && prevCh.playbackStatus != ArabicSportsCatalog.STATUS_UNVERIFIED -> {
                        ch.copy(
                            playbackStatus = prevCh.playbackStatus,
                            lastHealthCheckMs = prevCh.lastHealthCheckMs,
                            latencyMs = prevCh.latencyMs
                        )
                    }
                    else -> ch
                }
            }

            val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
            val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
            val providerEntity = LiveProviderEntity(
                id = providerId,
                name = ImportedPriorityChannelsProvider.PROVIDER_NAME,
                type = ProviderType.M3U_LOCAL.name,
                url = "asset://${ImportedPriorityChannelsProvider.ASSET_FILENAME}",
                isEnabled = existingProvider?.isEnabled ?: true
            )
            saveParsedChannelsPreservingUserState(providerEntity, mergedChannels, favoriteIds, historyMap)
            syncSourcesForChannels(ImportedPriorityChannelsProvider.SOURCE_REPO, mergedChannels)

            if (validateStreams) {
                val importedSources = channelSourceDao.getAllSourcesSnapshot()
                    .filter { it.sourceRepo == ImportedPriorityChannelsProvider.SOURCE_REPO }
                if (importedSources.isNotEmpty()) {
                    streamValidationService.validateSources(
                        dao = channelSourceDao,
                        sources = importedSources,
                        force = false,
                        channelDao = channelDao
                    )
                }
            }
            mergedChannels.size
        }
    }

    suspend fun syncExtendedLiveChannels(validateStreams: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val providerId = ExtendedLiveSportsProvider.PROVIDER_ID
            val existingProvider = providerDao.getProvider(providerId)
            val loaded = ExtendedLiveSportsProvider.loadChannels()
            val existingSources = channelSourceDao.getAllSourcesSnapshot().associateBy { it.streamUrl }
            val existingChannels = channelDao.getChannelsForProvider(providerId).associateBy { it.id }

            val mergedChannels = loaded.map { ch ->
                val prevSrc = existingSources[ch.streamUrl]
                val prevCh = existingChannels[ch.id]
                when {
                    prevSrc != null &&
                        prevSrc.validationStatus != StreamValidationService.STATUS_UNVERIFIED &&
                        ch.playbackStatus != ArabicSportsCatalog.STATUS_UNSUPPORTED -> {
                        ch.copy(
                            playbackStatus = prevSrc.validationStatus,
                            lastHealthCheckMs = prevSrc.lastValidatedMs,
                            latencyMs = prevSrc.latencyMs
                        )
                    }
                    prevCh != null && prevCh.playbackStatus != ArabicSportsCatalog.STATUS_UNVERIFIED -> {
                        ch.copy(
                            playbackStatus = prevCh.playbackStatus,
                            lastHealthCheckMs = prevCh.lastHealthCheckMs,
                            latencyMs = prevCh.latencyMs
                        )
                    }
                    else -> ch
                }
            }

            val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
            val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
            val providerEntity = LiveProviderEntity(
                id = providerId,
                name = ExtendedLiveSportsProvider.PROVIDER_NAME,
                type = ProviderType.M3U_LOCAL.name,
                url = "builtin://extended-live-pack",
                isEnabled = existingProvider?.isEnabled ?: true
            )
            saveParsedChannelsPreservingUserState(providerEntity, mergedChannels, favoriteIds, historyMap)
            syncSourcesForChannels(ExtendedLiveSportsProvider.SOURCE_REPO, mergedChannels)

            if (validateStreams) {
                val packSources = channelSourceDao.getAllSourcesSnapshot()
                    .filter { it.sourceRepo == ExtendedLiveSportsProvider.SOURCE_REPO }
                if (packSources.isNotEmpty()) {
                    streamValidationService.validateSources(
                        dao = channelSourceDao,
                        sources = packSources,
                        force = false,
                        channelDao = channelDao
                    )
                }
            }
            mergedChannels.size
        }
    }

    suspend fun ensurePublicIptvSourceIfNeeded(forceRestore: Boolean = false): Result<Int>? = withContext(Dispatchers.IO) {
        purgeDeprecatedGistData()
        syncImportedPriorityChannels(validateStreams = false)
        syncExtendedLiveChannels(validateStreams = false)
        if (!forceRestore && credentialVault.isPublicIptvDismissed()) return@withContext null
        if (forceRestore) {
            credentialVault.setPublicIptvDismissed(false)
        }
        if (supabaseClient.isConfigured()) {
            val supRes = syncSupabasePriorityChannels(forceRefresh = forceRestore)
            if (supRes.isSuccess && (supRes.getOrDefault(0) > 0 || (_directoryStats.value?.totalActive ?: 0) > 0)) {
                return@withContext supRes
            }
        }

        val curatedResult = syncCuratedArabicAndSportsReposLocal(forceRefresh = forceRestore)
        val pubId = PublicIptvOrgProvider.PUBLIC_PROVIDER_ID
        val existingPub = providerDao.getProvider(pubId) ?: LiveProviderEntity(
            id = pubId,
            name = PublicIptvOrgProvider.PUBLIC_PROVIDER_NAME,
            type = ProviderType.PUBLIC_API.name,
            url = "https://iptv-org.github.io/iptv/index.m3u",
            isEnabled = true
        ).also { providerDao.upsertProvider(it) }

        val existingCount = channelDao.getProviderChannelCount(pubId)
        val isStale = existingCount < 1_000 ||
            (System.currentTimeMillis() - existingPub.lastRefreshedMs) > 24 * 60 * 60_000L

        if (existingPub.isEnabled && (forceRestore || isStale)) {
            val pubRes = refreshLocalPublicIptvProvider(existingPub)
            if (pubRes.isSuccess) return@withContext pubRes
        }
        curatedResult
    }

    suspend fun validateSportsAndHighlightedSources(
        force: Boolean = true,
        maxToProbe: Int = 20
    ): Map<String, StreamValidationResult> = withContext(Dispatchers.IO) {
        val allSources = channelSourceDao.getAllSourcesSnapshot()
            .filter {
                it.sourceType != "OFFICIAL_LINK" &&
                    it.sourceType != "UNSUPPORTED" &&
                    it.validationStatus != StreamValidationService.STATUS_UNSUPPORTED
            }
        val priorityRepos = setOf(
            ImportedPriorityChannelsProvider.SOURCE_REPO,
            ExtendedLiveSportsProvider.SOURCE_REPO
        )
        val candidates = if (supabaseClient.isConfigured() && isSupabaseRemoteDirectoryPopulated()) {
            // Hybrid mode handles external repo probes server-side, but imported local priority streams run locally
            allSources.filter { it.sourceRepo in priorityRepos }
        } else {
            allSources
        }.sortedWith(
            compareBy<ChannelSourceEntity> { it.sourceRepo !in priorityRepos }
                .thenBy { it.sourceRepo != ImportedPriorityChannelsProvider.SOURCE_REPO }
                .thenBy { it.lastValidatedMs }
        ).take(maxToProbe)
        if (candidates.isEmpty()) return@withContext emptyMap()
        val priorityCandidates = candidates.filter { it.sourceRepo in priorityRepos }
        val otherCandidates = candidates.filter { it.sourceRepo !in priorityRepos }
        val combinedResults = linkedMapOf<String, StreamValidationResult>()
        if (priorityCandidates.isNotEmpty()) {
            combinedResults.putAll(
                streamValidationService.validateSources(
                    dao = channelSourceDao,
                    sources = priorityCandidates,
                    force = force,
                    channelDao = channelDao,
                    preserveUnverifiedOnFailure = true
                )
            )
        }
        if (otherCandidates.isNotEmpty()) {
            combinedResults.putAll(
                streamValidationService.validateSources(
                    dao = channelSourceDao,
                    sources = otherCandidates,
                    force = force,
                    channelDao = channelDao,
                    preserveUnverifiedOnFailure = false
                )
            )
        }
        combinedResults
    }

    suspend fun getAlternateSourcesForChannel(channel: LiveChannel): List<ChannelSourceEntity> =
        withContext(Dispatchers.IO) {
            val canonical = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
            channelSourceDao.getSourcesForCanonical(canonical)
        }

    suspend fun getFailoverSource(
        channel: LiveChannel,
        failedStreamUrl: String
    ): ChannelSourceEntity? = withContext(Dispatchers.IO) {
        val canonical = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
        val candidates = channelSourceDao.getSourcesForCanonical(canonical)
            .filter {
                it.streamUrl != failedStreamUrl &&
                    it.sourceType != "OFFICIAL_LINK" &&
                    it.sourceType != "UNSUPPORTED" &&
                    it.validationStatus != StreamValidationService.STATUS_UNSUPPORTED &&
                    it.validationStatus != StreamValidationService.STATUS_UNAVAILABLE
            }
        candidates.firstOrNull { it.validationStatus == StreamValidationService.STATUS_WORKING }
            ?: candidates.firstOrNull()
    }

    suspend fun markSourceFailed(streamUrl: String, reason: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        channelDao.updateChannelHealthByUrl(streamUrl, StreamValidationService.STATUS_UNAVAILABLE, now, 0L)
        val current = channelSourceDao.getByUrl(streamUrl) ?: return@withContext
        val failures = current.consecutiveFailures + 1
        val backoff = (2 * 60_000L shl (failures - 1).coerceAtMost(7)).coerceAtMost(6 * 60 * 60_000L)
        channelSourceDao.upsertSource(
            current.copy(
                validationStatus = StreamValidationService.STATUS_UNAVAILABLE,
                failureReason = reason,
                lastValidatedMs = now,
                consecutiveFailures = failures,
                nextRetryAtMs = now + backoff
            )
        )
    }

    suspend fun markSourceWorking(streamUrl: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        channelDao.updateChannelHealthByUrl(streamUrl, StreamValidationService.STATUS_WORKING, now, 1L)
        val current = channelSourceDao.getByUrl(streamUrl) ?: return@withContext
        if (current.validationStatus != StreamValidationService.STATUS_WORKING) {
            channelSourceDao.upsertSource(
                current.copy(
                    validationStatus = StreamValidationService.STATUS_WORKING,
                    failureReason = null,
                    lastValidatedMs = now,
                    consecutiveFailures = 0,
                    nextRetryAtMs = 0L
                )
            )
        }
    }

    suspend fun refreshAllEnabledProviders() {
        ensurePublicIptvSourceIfNeeded(forceRestore = false)
        providerDao.getEnabledProviders().forEach { provider ->
            val isPersonal = provider.type == ProviderType.XTREAM.name ||
                (provider.type == ProviderType.M3U_URL.name &&
                    provider.id != GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)
            if (isPersonal) {
                refreshProvider(provider.id)
            }
        }
    }

    suspend fun setProviderEnabled(providerId: String, enabled: Boolean) {
        providerDao.setEnabled(providerId, enabled)
    }

    suspend fun renameProvider(providerId: String, newName: String) {
        val current = providerDao.getProvider(providerId) ?: return
        val trimmed = newName.trim()
        if (trimmed.isNotBlank()) {
            providerDao.upsertProvider(current.copy(name = trimmed))
        }
    }

    suspend fun deleteProvider(providerId: String) {
        if (providerId == PublicIptvOrgProvider.PUBLIC_PROVIDER_ID) {
            credentialVault.setPublicIptvDismissed(true)
        }
        channelDao.deleteChannelsForProvider(providerId)
        providerDao.deleteProvider(providerId)
        credentialVault.deleteProviderSecrets(providerId)
    }

    suspend fun toggleFavorite(channelId: String, currentFavorite: Boolean) {
        channelDao.setFavorite(channelId, !currentFavorite)
    }

    suspend fun markChannelWatched(channelId: String) {
        channelDao.updateLastWatched(channelId, System.currentTimeMillis())
        credentialVault.updatePlaybackPreferences(lastSelectedChannelId = channelId)
    }

    suspend fun saveManualMapping(
        channelId: String,
        matchId: String? = null,
        competitionName: String? = null,
        competitionCategory: CompetitionCategory? = null,
        notes: String? = null
    ) {
        val mapping = ChannelMappingEntity(
            id = "map_${UUID.randomUUID().toString().take(8)}",
            channelId = channelId,
            matchId = matchId,
            competitionName = competitionName?.takeIf { it.isNotBlank() },
            competitionCategory = competitionCategory?.takeIf { it != CompetitionCategory.ALL }?.name,
            notes = notes?.takeIf { it.isNotBlank() },
            createdAtMs = System.currentTimeMillis()
        )
        mappingDao.upsertMapping(mapping)
    }

    suspend fun deleteMapping(mappingId: String) {
        mappingDao.deleteMapping(mappingId)
    }

    suspend fun clearAllChannelCaches() {
        channelDao.clearAllChannels()
    }

    private suspend fun syncSourcesForChannels(repoLabel: String, channels: List<LiveChannel>) {
        if (channels.isEmpty()) return
        val existingMap = channelSourceDao.getAllSourcesSnapshot().associateBy { it.sourceId }
        val newSources = channels.filter { it.streamUrl.startsWith("http", ignoreCase = true) }.map { ch ->
            val canonical = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.tvgId)
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$repoLabel|$canonical|${ch.streamUrl}".toByteArray())
            val sourceId = "src_" + digest.take(8).joinToString("") { "%02x".format(it) }
            val prev = existingMap[sourceId]
            val (fmt, initStatus) = ArabicSportsCatalog.classifyStreamUrl(ch.streamUrl)
            ChannelSourceEntity(
                sourceId = sourceId,
                canonicalChannelId = canonical,
                channelName = ch.name,
                streamUrl = ch.streamUrl,
                audioStreamUrl = ch.audioStreamUrl,
                sourceRepo = repoLabel,
                sourceType = fmt,
                userAgent = ch.userAgent,
                referer = ch.referer,
                validationStatus = if (initStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED) initStatus else (prev?.validationStatus ?: initStatus),
                latencyMs = prev?.latencyMs ?: 0L,
                failureReason = prev?.failureReason,
                lastValidatedMs = prev?.lastValidatedMs ?: 0L,
                consecutiveFailures = prev?.consecutiveFailures ?: 0,
                nextRetryAtMs = prev?.nextRetryAtMs ?: 0L
            )
        }
        if (newSources.isNotEmpty()) {
            newSources.chunked(500).forEach { chunk ->
                channelSourceDao.upsertSources(chunk)
            }
        }
    }

    suspend fun syncCmsChannels(cmsState: com.example.beyond.business.CmsLiveChannelsState) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existingCms = channelDao.getChannelsForProvider(CMS_PROVIDER_ID).associateBy { it.id }
        val existingFavs = channelDao.getFavoriteChannelsSnapshot().associateBy { it.id }
        val existingHistory = channelDao.getWatchedHistorySnapshot().associateBy { it.id }

        val published = cmsState.publishedChannels.filter { it.sources.isNotEmpty() }
        providerDao.upsertProvider(
            LiveProviderEntity(
                id = CMS_PROVIDER_ID,
                name = CMS_SOURCE_REPO,
                type = ProviderType.PUBLIC_API.name,
                url = "supabase://beyond_managed_channels",
                isEnabled = true,
                channelCount = published.size,
                lastRefreshedMs = now
            )
        )

        val entities = published.map { ch ->
            val primarySource = ch.sources.first()
            val roomId = "cms_${ch.id}"
            val prev = existingCms[roomId]
            val fav = prev?.isFavorite ?: (existingFavs[roomId]?.isFavorite == true)
            val watched = maxOf(prev?.lastWatchedAtMs ?: 0L, existingHistory[roomId]?.lastWatchedAtMs ?: 0L)
            val catLower = ch.categoryName.lowercase(Locale.US)
            val nameLower = ch.name.lowercase(Locale.US)
            val isSports = catLower.contains("sport") || catLower.contains("bein") || catLower.contains("football") ||
                nameLower.contains("sport") || nameLower.contains("bein") || nameLower.contains("ssc") || nameLower.contains("alkass")
            val isFootball = catLower.contains("football") || catLower.contains("bein") || nameLower.contains("bein")
            val isArabic = ch.language.equals("Arabic", ignoreCase = true) ||
                ch.countryCode?.uppercase(Locale.US) in setOf("QA", "SA", "AE", "EG", "MA", "MR", "TN", "DZ", "KW", "BH", "OM", "JO", "LB", "IQ", "SY", "LY", "SD", "YE", "PS")
            val headersJsonStr = if (primarySource.headers.isEmpty()) null else JSONObject().apply {
                primarySource.headers.forEach { (k, v) -> put(k, v) }
            }.toString()

            LiveChannelEntity(
                id = roomId,
                providerId = CMS_PROVIDER_ID,
                name = ch.name,
                originalName = ch.name,
                logoUrl = ch.logoUrl,
                streamUrl = primarySource.streamUrl,
                audioStreamUrl = null,
                category = if (ch.categoryId.isNullOrBlank()) "Uncategorized" else ch.categoryName,
                countryCode = ch.countryCode,
                countryName = null,
                languageCode = if (isArabic) "ara" else null,
                languageName = ch.language,
                streamFormat = primarySource.streamType.ifBlank { "HLS" },
                sourceRepo = CMS_SOURCE_REPO,
                playbackStatus = when (primarySource.healthStatus.uppercase(Locale.US)) {
                    "WORKING" -> ArabicSportsCatalog.STATUS_WORKING
                    "UNSTABLE" -> ArabicSportsCatalog.STATUS_WORKING
                    "UNAVAILABLE", "HTML_PAGE" -> ArabicSportsCatalog.STATUS_UNAVAILABLE
                    else -> ArabicSportsCatalog.STATUS_UNVERIFIED
                },
                lastHealthCheckMs = now,
                latencyMs = 0L,
                isArabic = isArabic,
                tvgId = ch.slug.ifBlank { ch.id },
                isSports = isSports,
                isFootball = isFootball,
                isFavorite = fav,
                userAgent = primarySource.userAgent,
                referer = primarySource.referer,
                headersJson = headersJsonStr,
                lastWatchedAtMs = watched
            )
        }

        channelDao.replaceProviderChannels(CMS_PROVIDER_ID, entities)
        channelSourceDao.deleteSourcesByRepo(CMS_SOURCE_REPO)

        val cmsSources = published.flatMap { ch ->
            val canonical = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.slug.ifBlank { ch.id })
            ch.sources.mapIndexed { idx, src ->
                ChannelSourceEntity(
                    sourceId = "cms_src_${src.id.ifBlank { "${ch.id}_$idx" }}",
                    canonicalChannelId = canonical,
                    channelName = ch.name,
                    streamUrl = src.streamUrl,
                    audioStreamUrl = null,
                    sourceRepo = CMS_SOURCE_REPO,
                    sourceType = src.streamType.ifBlank { "HLS" },
                    userAgent = src.userAgent,
                    referer = src.referer,
                    validationStatus = when (src.healthStatus.uppercase(Locale.US)) {
                        "WORKING" -> ArabicSportsCatalog.STATUS_WORKING
                        "UNSTABLE" -> ArabicSportsCatalog.STATUS_WORKING
                        "UNAVAILABLE", "HTML_PAGE" -> ArabicSportsCatalog.STATUS_UNAVAILABLE
                        else -> ArabicSportsCatalog.STATUS_UNVERIFIED
                    },
                    latencyMs = idx.toLong(),
                    lastValidatedMs = now
                )
            }
        }
        if (cmsSources.isNotEmpty()) {
            channelSourceDao.upsertSources(cmsSources)
        }
    }

    private suspend fun saveParsedChannelsPreservingUserState(
        provider: LiveProviderEntity,
        parsed: List<LiveChannel>,
        favoriteIds: Set<String>,
        historyMap: Map<String, Long>
    ) {
        val merged = parsed.map { ch ->
            ch.copy(
                isFavorite = favoriteIds.contains(ch.id),
                lastWatchedAtMs = historyMap[ch.id] ?: 0L
            ).toEntity()
        }
        channelDao.replaceProviderChannels(provider.id, merged)
        providerDao.upsertProvider(
            provider.copy(
                channelCount = merged.size,
                lastRefreshedMs = System.currentTimeMillis(),
                lastError = null
            )
        )
    }

    private fun LiveProviderEntity.toDomain(): LiveProvider = LiveProvider(
        id = id,
        name = name,
        type = runCatching { ProviderType.valueOf(type) }.getOrDefault(ProviderType.M3U_URL),
        url = url,
        isEnabled = isEnabled,
        channelCount = channelCount,
        lastRefreshedMs = lastRefreshedMs,
        lastError = lastError
    )

    private fun RepoSyncDiagnosticEntity.toDomain(): RepoSyncDiagnostic = RepoSyncDiagnostic(
        repoId = repoId,
        repoLabel = repoLabel,
        endpointsUsed = endpointsCsv.lines().filter { it.isNotBlank() },
        status = status,
        discoveredCount = discoveredCount,
        arabicCount = arabicCount,
        sportsCount = sportsCount,
        workingCount = workingCount,
        unavailableCount = unavailableCount,
        unsupportedCount = unsupportedCount,
        errorMessage = errorMessage,
        lastSyncedMs = lastSyncedMs
    )

    private fun LiveChannelEntity.toDomain(): LiveChannel {
        val headersMap = try {
            if (headersJson.isNullOrBlank()) emptyMap()
            else {
                val obj = JSONObject(headersJson)
                buildMap {
                    obj.keys().forEach { k -> put(k, obj.optString(k)) }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
        return LiveChannel(
            id = id,
            providerId = providerId,
            name = name,
            originalName = originalName,
            logoUrl = logoUrl,
            streamUrl = streamUrl,
            audioStreamUrl = audioStreamUrl,
            category = category,
            countryCode = countryCode,
            countryName = countryName,
            languageCode = languageCode,
            languageName = languageName,
            streamFormat = streamFormat,
            sourceRepo = sourceRepo,
            verifiedCompetitions = verifiedCompetitions,
            playbackStatus = playbackStatus,
            lastHealthCheckMs = lastHealthCheckMs,
            latencyMs = latencyMs,
            isArabic = isArabic,
            tvgId = tvgId,
            isSports = isSports,
            isFootball = isFootball,
            isFavorite = isFavorite,
            userAgent = userAgent,
            referer = referer,
            headers = headersMap,
            lastWatchedAtMs = lastWatchedAtMs
        )
    }

    private fun LiveChannel.toEntity(): LiveChannelEntity {
        val headersStr = if (headers.isEmpty()) null else JSONObject().apply {
            headers.forEach { (k, v) -> put(k, v) }
        }.toString()
        return LiveChannelEntity(
            id = id,
            providerId = providerId,
            name = name,
            originalName = originalName,
            logoUrl = logoUrl,
            streamUrl = streamUrl,
            audioStreamUrl = audioStreamUrl,
            category = category,
            countryCode = countryCode,
            countryName = countryName,
            languageCode = languageCode,
            languageName = languageName,
            streamFormat = streamFormat,
            sourceRepo = sourceRepo,
            verifiedCompetitions = verifiedCompetitions,
            playbackStatus = playbackStatus,
            lastHealthCheckMs = lastHealthCheckMs,
            latencyMs = latencyMs,
            isArabic = isArabic,
            tvgId = tvgId,
            isSports = isSports,
            isFootball = isFootball,
            isFavorite = isFavorite,
            userAgent = userAgent,
            referer = referer,
            headersJson = headersStr,
            lastWatchedAtMs = lastWatchedAtMs
        )
    }

    private fun ChannelMappingEntity.toDomain(): ChannelMapping = ChannelMapping(
        id = id,
        channelId = channelId,
        matchId = matchId,
        competitionName = competitionName,
        competitionCategory = competitionCategory?.let { name ->
            runCatching { CompetitionCategory.valueOf(name) }.getOrNull()
        },
        notes = notes,
        createdAtMs = createdAtMs
    )
}
