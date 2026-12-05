package com.example.live.data.api

import com.example.BeyondApplication
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchLiveStreamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

class OneXApiStreamingProvider(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val apiKeyProvider: () -> String = { "" },
    private val rapidApiHost: String = DEFAULT_RAPIDAPI_HOST,
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 3L,
        readTimeoutSec = 4L
    )
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://football-live-streaming-api.p.rapidapi.com"
        const val DEFAULT_RAPIDAPI_HOST = "football-live-streaming-api.p.rapidapi.com"
        private const val CANDIDATE_CACHE_TTL_MS = 45_000L
        private val BLOCKED_BRAND_REGEX = Regex(
            "(1xapi|rapidapi|highlightly|github|football-live-streaming)",
            RegexOption.IGNORE_CASE
        )
    }

    private data class CachedDayPayload(
        val candidates: List<ExternalFixtureCandidate>,
        val streamsByExternalId: Map<String, List<MatchLiveStreamSource>>,
        val expiresAtMs: Long
    )

    private val dayCache = ConcurrentHashMap<String, CachedDayPayload>()
    private val streamsCache = ConcurrentHashMap<String, List<MatchLiveStreamSource>>()

    fun isConfigured(): Boolean {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) return false
        val isDefaultRapidApi = cleanBase.contains("rapidapi.com", ignoreCase = true)
        return if (isDefaultRapidApi) apiKeyProvider().trim().isNotBlank() else true
    }

    suspend fun fetchCandidateFixtures(
        dateKey: String,
        isLive: Boolean
    ): List<ExternalFixtureCandidate> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val ddmmyyyy = toDdMmYyyy(dateKey)
        val cacheKey = "${ddmmyyyy}_$isLive"
        val now = System.currentTimeMillis()
        dayCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return@withContext cached.candidates
        }

        val endpoints = buildList {
            if (isLive) add("$baseUrl/matches?status=live&page=1")
            if (ddmmyyyy.length == 8) add("$baseUrl/matches?date=$ddmmyyyy&page=1")
            if (isEmpty()) add("$baseUrl/matches?page=1")
        }.distinct()

        val parsedPairs = coroutineScope {
            endpoints.map { url ->
                async(Dispatchers.IO) {
                    val raw = executeGet(url) ?: return@async emptyList()
                    parseMatchesWithStreams(raw)
                }
            }.awaitAll().flatten()
        }

        if (parsedPairs.isEmpty()) return@withContext emptyList()

        val candidates = ArrayList<ExternalFixtureCandidate>(parsedPairs.size)
        val byId = HashMap<String, List<MatchLiveStreamSource>>(parsedPairs.size)
        for ((cand, streams) in parsedPairs) {
            if (!byId.containsKey(cand.id)) {
                candidates.add(cand)
                byId[cand.id] = streams
                streamsCache[cand.id] = streams
            } else if ((byId[cand.id]?.size ?: 0) < streams.size) {
                byId[cand.id] = streams
                streamsCache[cand.id] = streams
            }
        }

        dayCache[cacheKey] = CachedDayPayload(
            candidates = candidates,
            streamsByExternalId = byId,
            expiresAtMs = now + CANDIDATE_CACHE_TTL_MS
        )
        candidates
    }

    suspend fun fetchMatchStreamsBundle(
        externalMatchId: String,
        targetMatch: FootballMatch
    ): MatchDetailBundle? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val cachedStreams = streamsCache[externalMatchId].orEmpty()
        if (cachedStreams.isNotEmpty()) {
            return@withContext MatchDetailBundle(
                matchId = targetMatch.id,
                liveStreams = cachedStreams
            )
        }
        val candidates = fetchCandidateFixtures(targetMatch.dateKey, targetMatch.isLive)
        if (candidates.isEmpty()) return@withContext null
        val retryStreams = streamsCache[externalMatchId].orEmpty()
        if (retryStreams.isEmpty()) return@withContext null
        MatchDetailBundle(
            matchId = targetMatch.id,
            liveStreams = retryStreams
        )
    }

    internal fun parseMatchesWithStreams(
        rawJson: String
    ): List<Pair<ExternalFixtureCandidate, List<MatchLiveStreamSource>>> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()

            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("matches")
                    ?: root.optJSONArray("data")
                    ?: root.optJSONObject("data")?.optJSONArray("matches")
                    ?: JSONArray()
            }

            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val homeName = obj.optString("home_team_name")
                        .ifBlank { obj.optJSONObject("home_team")?.optString("name").orEmpty() }
                        .ifBlank { obj.optJSONObject("home")?.optString("name").orEmpty() }
                        .ifBlank { obj.optString("homeName") }
                        .trim()
                    val awayName = obj.optString("away_team_name")
                        .ifBlank { obj.optJSONObject("away_team")?.optString("name").orEmpty() }
                        .ifBlank { obj.optJSONObject("away")?.optString("name").orEmpty() }
                        .ifBlank { obj.optString("awayName") }
                        .trim()
                    if (homeName.isBlank() || awayName.isBlank()) continue

                    val kickoffSec = parseKickoffSeconds(obj)
                    val explicitId = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                        ?: obj.optString("match_id").takeIf { it.isNotBlank() }
                        ?: "ox_${kickoffSec}_${homeName.lowercase(Locale.US)}_${awayName.lowercase(Locale.US)}"
                    val league = obj.optString("league_name")
                        .ifBlank { obj.optString("competition_name") }
                        .ifBlank { obj.optString("league") }

                    val streams = parseServersArray(
                        obj.optJSONArray("servers")
                            ?: obj.optJSONArray("streams")
                            ?: obj.optJSONArray("links"),
                        matchKey = explicitId
                    )
                    if (streams.isNotEmpty()) {
                        add(
                            ExternalFixtureCandidate(
                                id = explicitId,
                                homeName = homeName,
                                awayName = awayName,
                                kickoffEpochSeconds = kickoffSec,
                                leagueName = league
                            ) to streams
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseServersArray(arr: JSONArray?, matchKey: String): List<MatchLiveStreamSource> {
        if (arr == null) return emptyList()
        val seenUrls = HashSet<String>()
        val result = ArrayList<MatchLiveStreamSource>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawUrl = obj.optString("url")
                .ifBlank { obj.optString("stream_url") }
                .ifBlank { obj.optString("src") }
                .trim()
            if (!rawUrl.startsWith("http://", ignoreCase = true) &&
                !rawUrl.startsWith("https://", ignoreCase = true)
            ) {
                continue
            }

            val (cleanUrl, drmScheme, drmLicenseUrl) = splitDrmPipeSuffix(rawUrl)
            if (!seenUrls.add(cleanUrl)) continue

            val headerObj = obj.optJSONObject("header") ?: obj.optJSONObject("headers")
            val headersMap = LinkedHashMap<String, String>()
            var ua: String? = null
            var referer: String? = null
            var origin: String? = null

            if (headerObj != null) {
                headerObj.keys().forEach { k ->
                    val v = headerObj.optString(k).trim()
                    if (v.isNotBlank() && !v.equals("null", ignoreCase = true)) {
                        when {
                            k.equals("user-agent", ignoreCase = true) -> ua = v
                            k.equals("referer", ignoreCase = true) || k.equals("referrer", ignoreCase = true) -> {
                                referer = v
                                headersMap["Referer"] = v
                            }
                            k.equals("origin", ignoreCase = true) -> {
                                origin = v
                                headersMap["Origin"] = v
                            }
                            else -> headersMap[k] = v
                        }
                    }
                }
            }

            val rawType = obj.optString("type").lowercase(Locale.US)
            val streamType = when {
                cleanUrl.contains(".mpd", ignoreCase = true) || rawType.contains("drm") -> "DASH"
                cleanUrl.contains(".flv", ignoreCase = true) -> "FLV"
                else -> "HLS"
            }

            val sanitizedLabel = sanitizeStreamLabel(
                rawName = obj.optString("name"),
                index = result.size + 1,
                streamType = streamType
            )

            result.add(
                MatchLiveStreamSource(
                    id = "oxs_${matchKey}_${result.size + 1}",
                    label = sanitizedLabel,
                    streamUrl = cleanUrl,
                    streamType = streamType,
                    userAgent = ua,
                    referer = referer,
                    origin = origin,
                    headers = headersMap,
                    drmLicenseUrl = drmLicenseUrl,
                    drmScheme = drmScheme
                )
            )
        }
        return result
    }

    private fun splitDrmPipeSuffix(rawUrl: String): Triple<String, String?, String?> {
        val pipeIdx = rawUrl.indexOf('|')
        if (pipeIdx <= 0) return Triple(rawUrl, null, null)
        val baseUrl = rawUrl.substring(0, pipeIdx).trim()
        val queryPart = rawUrl.substring(pipeIdx + 1).trim()
        var drmScheme: String? = null
        var drmLicense: String? = null
        queryPart.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val key = pair.substring(0, eq).trim().lowercase(Locale.US)
                val value = runCatching {
                    URLDecoder.decode(pair.substring(eq + 1).trim(), "UTF-8")
                }.getOrDefault(pair.substring(eq + 1).trim())
                when (key) {
                    "drmscheme" -> if (value.isNotBlank()) drmScheme = value.lowercase(Locale.US)
                    "drmlicense" -> if (value.isNotBlank()) drmLicense = value
                }
            }
        }
        return Triple(baseUrl, drmScheme, drmLicense)
    }

    private fun sanitizeStreamLabel(rawName: String, index: Int, streamType: String): String {
        val cleaned = rawName.trim()
            .replace(BLOCKED_BRAND_REGEX, "")
            .replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.length >= 3) {
            "$cleaned · $streamType"
        } else {
            "Live Stream $index · $streamType"
        }
    }

    private fun parseKickoffSeconds(obj: JSONObject): Long {
        val rawTime = obj.opt("match_time")?.toString()?.trim().orEmpty()
        rawTime.toLongOrNull()?.let { num ->
            return if (num > 10_000_000_000L) num / 1000L else num
        }
        val iso = obj.optString("utc_time")
            .ifBlank { obj.optString("kickoff") }
            .ifBlank { obj.optString("date") }
        if (iso.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (p in patterns) {
            runCatching {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed: Date? = fmt.parse(iso)
                if (parsed != null) return parsed.time / 1000L
            }
        }
        return 0L
    }

    private fun toDdMmYyyy(dateKey: String): String {
        val parts = dateKey.trim().split("-")
        return if (parts.size == 3 && parts[0].length == 4) {
            "${parts[2].padStart(2, '0')}${parts[1].padStart(2, '0')}${parts[0]}"
        } else {
            dateKey.replace("-", "").trim()
        }
    }

    private fun executeGet(url: String): String? {
        if (url.toHttpUrlOrNull() == null) return null
        val key = apiKeyProvider().trim()
        return runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BeyondLive/1.0")
            if (key.isNotBlank()) {
                reqBuilder.header("X-RapidAPI-Key", key)
                if (rapidApiHost.isNotBlank()) {
                    reqBuilder.header("X-RapidAPI-Host", rapidApiHost)
                }
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
