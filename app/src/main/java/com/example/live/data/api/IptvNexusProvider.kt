package com.example.live.data.api

import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

data class IptvNexusResult(
    val channels: List<LiveChannel>,
    val endpointsUsed: List<String>,
    val error: String? = null
)

/**
 * Integrates IPTV Nexus (`dearbulut/iptv` - https://dearbulut.github.io/iptv)
 * using sharded language/category/country endpoints instead of repeatedly fetching
 * the full global database.
 */
class IptvNexusProvider(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    companion object {
        const val REPO_LABEL = "dearbulut/iptv"
        const val DEFAULT_BASE_URL = "https://dearbulut.github.io/iptv"

        private val ARAB_COUNTRY_SHARDS = listOf(
            "tn", "mr", "ma", "dz", "eg", "sa", "iq", "kw", "qa", "ae"
        )
    }

    suspend fun fetchCuratedChannels(
        providerId: String = GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID
    ): IptvNexusResult = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        val shardUrls = buildList {
            add("$cleanBase/api/v1/by-language/ara.json" to Pair<String?, String?>(null, "ara"))
            add("$cleanBase/api/v1/by-category/sports.json" to Pair<String?, String?>(null, null))
            ARAB_COUNTRY_SHARDS.forEach { cc ->
                add("$cleanBase/api/v1/by-country/$cc.json" to Pair(cc.uppercase(Locale.US), "ara"))
            }
        }

        val usedEndpoints = mutableListOf<String>()
        val collected = ArrayList<LiveChannel>(512)
        val errors = mutableListOf<String>()

        val jsonBatches = coroutineScope {
            shardUrls.map { (url, hints) ->
                async(Dispatchers.IO) {
                    val body = fetchText(url)
                    if (body == null) {
                        url to emptyList()
                    } else {
                        url to parseNexusJson(
                            jsonText = body,
                            providerId = providerId,
                            defaultCountryCode = hints.first,
                            defaultLanguageCode = hints.second
                        )
                    }
                }
            }.awaitAll()
        }

        jsonBatches.forEach { (url, list) ->
            if (list.isNotEmpty()) {
                usedEndpoints.add(url)
                collected.addAll(list)
            }
        }

        // Supplemental curated playlist endpoints if API returned few/no entries
        if (collected.isEmpty()) {
            val m3uFallbacks = listOf(
                "$cleanBase/playlists/best.m3u",
                "$cleanBase/playlists/online.m3u",
                "$cleanBase/playlists/category/sports.m3u",
                "$cleanBase/playlists/language/ara.m3u"
            )
            m3uFallbacks.forEach { m3uUrl ->
                val text = fetchText(m3uUrl)
                if (!text.isNullOrBlank()) {
                    val parsed = M3uParser.parseText(
                        content = text,
                        providerId = providerId,
                        sourceRepo = REPO_LABEL,
                        defaultLanguageCode = if (m3uUrl.contains("/ara.m3u")) "ara" else null
                    )
                    if (parsed.isNotEmpty()) {
                        usedEndpoints.add(m3uUrl)
                        collected.addAll(parsed)
                    }
                }
            }
        }

        if (collected.isEmpty()) {
            errors.add("No streams parsed from $REPO_LABEL sharded API/playlists")
        }

        IptvNexusResult(
            channels = collected,
            endpointsUsed = usedEndpoints.distinct(),
            error = errors.firstOrNull()
        )
    }

    internal fun parseNexusJson(
        jsonText: String,
        providerId: String,
        defaultCountryCode: String? = null,
        defaultLanguageCode: String? = null
    ): List<LiveChannel> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val itemsArray: JSONArray = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            trimmed.startsWith("{") -> {
                val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
                root.optJSONArray("channels")
                    ?: root.optJSONArray("data")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONArray("streams")
                    ?: return emptyList()
            }
            else -> return emptyList()
        }

        val out = ArrayList<LiveChannel>(itemsArray.length())
        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.optJSONObject(i) ?: continue
            val isNsfw = obj.optBoolean("is_nsfw", false)
            if (isNsfw) continue

            val name = obj.optString("name").trim().ifBlank { obj.optString("title").trim() }
            if (name.isBlank()) continue

            val altNamesArr = obj.optJSONArray("alt_names")
            val nativeName = obj.optString("native_name").trim()
                .ifBlank { obj.optString("arabic_name").trim() }
                .ifBlank { altNamesArr?.optString(0)?.trim().orEmpty() }
                .takeIf { it.isNotBlank() && !it.equals(name, ignoreCase = true) }

            val rawCountry = obj.optString("country").trim().ifBlank { defaultCountryCode.orEmpty() }
            val langsArr = obj.optJSONArray("languages")
            val rawLang = obj.optString("language").trim()
                .ifBlank { langsArr?.optString(0)?.trim().orEmpty() }
                .ifBlank { defaultLanguageCode.orEmpty() }
            val catsArr = obj.optJSONArray("categories")
            val rawCategory = obj.optString("category").trim()
                .ifBlank { catsArr?.optString(0)?.trim().orEmpty() }
                .ifBlank { "General" }

            val tvgId = obj.optString("tvg_id").trim()
                .ifBlank { obj.optString("epg_id").trim() }
                .ifBlank { obj.optString("id").trim() }
                .takeIf { it.isNotBlank() }

            val logoUrl = obj.optString("logo").trim()
                .ifBlank { obj.optString("logo_url").trim() }
                .takeIf { it.isNotBlank() }

            val channelHealthRaw = (obj.optString("status") + " " + obj.optString("health")).lowercase(Locale.US)
            val countryCode = ArabicSportsCatalog.normalizeCountryCode(rawCountry, tvgId, rawCategory, name)
            val langCode = ArabicSportsCatalog.normalizeLanguageCode(rawLang, name, nativeName)
            val isArabic = ArabicSportsCatalog.detectIsArabic(name, nativeName, langCode, countryCode, rawCategory, tvgId)
            val finalLang = langCode ?: if (isArabic) "ara" else null

            val isSports = M3uParser.looksLikeSports(rawCategory, name) || rawCategory.equals("sports", ignoreCase = true)
            val isFootball = M3uParser.looksLikeFootball(rawCategory, name)
            val category = ArabicSportsCatalog.inferChannelCategory(name, rawCategory, isSports, isFootball)

            val nestedStreams = obj.optJSONArray("streams")
            if (nestedStreams != null && nestedStreams.length() > 0) {
                for (j in 0 until nestedStreams.length()) {
                    val st = nestedStreams.optJSONObject(j) ?: continue
                    val streamUrl = st.optString("url").trim().ifBlank { st.optString("stream_url").trim() }
                    if (streamUrl.isBlank()) continue

                    val streamHealth = (st.optString("status") + " " + st.optString("health") + " " + channelHealthRaw).lowercase(Locale.US)
                    val (format, defaultStatus) = ArabicSportsCatalog.classifyStreamUrl(streamUrl)
                    val initialStatus = when {
                        defaultStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED -> ArabicSportsCatalog.STATUS_UNSUPPORTED
                        streamHealth.contains("offline") || streamHealth.contains("dead") || streamHealth.contains("down") ->
                            ArabicSportsCatalog.STATUS_UNAVAILABLE
                        else -> defaultStatus
                    }

                    out.add(
                        LiveChannel(
                            id = stableId(providerId, name, streamUrl),
                            providerId = providerId,
                            name = name,
                            originalName = nativeName,
                            logoUrl = logoUrl,
                            streamUrl = streamUrl,
                            category = category,
                            countryCode = countryCode,
                            countryName = ArabicSportsCatalog.countryDisplayName(countryCode),
                            languageCode = finalLang,
                            languageName = ArabicSportsCatalog.languageDisplayName(finalLang),
                            streamFormat = format,
                            sourceRepo = REPO_LABEL,
                            playbackStatus = initialStatus,
                            isArabic = isArabic,
                            tvgId = tvgId,
                            isSports = isSports,
                            isFootball = isFootball,
                            userAgent = st.optString("user_agent").trim().takeIf { it.isNotBlank() },
                            referer = (st.optString("referrer").ifBlank { st.optString("referer") }).trim().takeIf { it.isNotBlank() }
                        )
                    )
                }
            } else {
                val directUrl = obj.optString("url").trim().ifBlank { obj.optString("stream_url").trim() }
                if (directUrl.isNotBlank()) {
                    val (format, defaultStatus) = ArabicSportsCatalog.classifyStreamUrl(directUrl)
                    val initialStatus = when {
                        defaultStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED -> ArabicSportsCatalog.STATUS_UNSUPPORTED
                        channelHealthRaw.contains("offline") || channelHealthRaw.contains("dead") || channelHealthRaw.contains("down") ->
                            ArabicSportsCatalog.STATUS_UNAVAILABLE
                        else -> defaultStatus
                    }
                    out.add(
                        LiveChannel(
                            id = stableId(providerId, name, directUrl),
                            providerId = providerId,
                            name = name,
                            originalName = nativeName,
                            logoUrl = logoUrl,
                            streamUrl = directUrl,
                            category = category,
                            countryCode = countryCode,
                            countryName = ArabicSportsCatalog.countryDisplayName(countryCode),
                            languageCode = finalLang,
                            languageName = ArabicSportsCatalog.languageDisplayName(finalLang),
                            streamFormat = format,
                            sourceRepo = REPO_LABEL,
                            playbackStatus = initialStatus,
                            isArabic = isArabic,
                            tvgId = tvgId,
                            isSports = isSports,
                            isFootball = isFootball,
                            userAgent = obj.optString("user_agent").trim().takeIf { it.isNotBlank() },
                            referer = (obj.optString("referrer").ifBlank { obj.optString("referer") }).trim().takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
        return out
    }

    private fun fetchText(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BeyondLive/1.0 (Android; NexusDiscovery)")
                .header("Accept", "application/json, text/plain, audio/x-mpegurl, */*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun stableId(providerId: String, name: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$providerId|nexus|$name|$url".toByteArray())
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "ch_nx_$hex"
    }
}
