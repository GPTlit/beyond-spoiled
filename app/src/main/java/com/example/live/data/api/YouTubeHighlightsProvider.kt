package com.example.live.data.api

import com.example.BeyondApplication
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchStatus
import com.example.live.data.repositories.FootballMatchEnricher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class HighlightVideoCandidate(
    val videoId: String,
    val channelId: String,
    val title: String,
    val description: String = "",
    val publishedAtMs: Long = 0L,
    val thumbnailUrl: String? = null,
    val durationLabel: String? = null,
    val embeddable: Boolean = true,
    val isVerifiedOfficial: Boolean = true
)

/**
 * Discovers verified football match highlights using completely free, API-key-free pipelines:
 * 1) Direct official YouTube Atom RSS XML feeds (youtube-rss-api pattern)
 * 2) Direct zero-key `ytInitialData` HTML/JSON extraction on approved channel /videos & restricted searches (ytscrape pattern)
 * 3) Optional Data API v3 enrichment only when an optional key is supplied
 * 4) Rate-limit circuit breaker, token-bucket pacing, and strict verified-channel filtering.
 *
 * Never displays unrelated videos or falsely marks unapproved sources as verified.
 */
class YouTubeHighlightsProvider(
    private val apiKeyProvider: () -> String = { "" },
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 5L,
        readTimeoutSec = 8L
    ),
    private val rssBaseUrl: String = DEFAULT_RSS_BASE_URL,
    private val webBaseUrl: String = DEFAULT_WEB_BASE_URL,
    private val dataApiBaseUrl: String = DEFAULT_DATA_API_BASE_URL,
    private val oEmbedBaseUrl: String = DEFAULT_OEMBED_BASE_URL,
    private val approvedChannels: List<ApprovedHighlightChannel> = ApprovedYouTubeHighlightChannels.CURATED_CHANNELS,
    private val verifyEmbedViaOEmbed: Boolean = true,
    private val minScrapeSpacingMs: Long = 450L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val DEFAULT_RSS_BASE_URL = "https://www.youtube.com/feeds/videos.xml"
        const val DEFAULT_WEB_BASE_URL = "https://www.youtube.com"
        const val DEFAULT_DATA_API_BASE_URL = "https://www.googleapis.com/youtube/v3"
        const val DEFAULT_OEMBED_BASE_URL = "https://www.youtube.com/oembed"

        private const val FEED_CACHE_TTL_MS = 15 * 60_000L
        private const val SEARCH_CACHE_TTL_MS = 20 * 60_000L
        private const val SCRAPE_COOLDOWN_MS = 10 * 60_000L
        private const val MATCH_CONFIDENCE_THRESHOLD = 0.72
        private const val MAX_CONCURRENT_CHANNELS = 3

        private val WATCH_PARAM_REGEX = Regex("(?:v=|/embed/|/shorts/|youtu\\.be/)([A-Za-z0-9_-]{11})")
        private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
        private val ISO_DURATION_REGEX = Regex("^PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?$")
        private val SCORE_REGEX = Regex("\\b(\\d{1,2})\\s*[-:]\\s*(\\d{1,2})\\b")

        private val YT_INITIAL_DATA_PATTERNS = listOf(
            Regex("var\\s+ytInitialData\\s*=\\s*(\\{.*?\\});</script>", setOf(RegexOption.DOT_MATCHES_ALL)),
            Regex("window\\[\"ytInitialData\"\\]\\s*=\\s*(\\{.*?\\});</script>", setOf(RegexOption.DOT_MATCHES_ALL)),
            Regex("ytInitialData\"?\\s*=\\s*(\\{.*?\\});\\s*(?:var|window|</script>)", setOf(RegexOption.DOT_MATCHES_ALL))
        )

        private val POSITIVE_HIGHLIGHT_KEYWORDS = listOf(
            "highlights", "extended highlights", "match highlights", "full highlights",
            "mini match", "all goals", "goals and highlights", "goals & highlights",
            "recap", "resume", "resumen", "temps forts", "sintesi", "ملخص", "أهداف", "اهداف"
        )

        private val REJECTED_NOISE_KEYWORDS = listOf(
            "watchalong", "watch along", "press conference", "presser", "podcast",
            "preview", "prediction", "predicted", "reaction", "fan cam", "fancam",
            "training", "behind the scenes", "tunnel cam", "inside view", "debate",
            "post match reaction", "pre match", "tactics", "analysis show", "quiz",
            "top 10", "compilation", "unseen", "interview", "fifa 24", "fifa 25",
            "fc 24", "fc 25", "fc 26", "efootball", "pes ", "gaming"
        )

        private val BLOCKED_BRAND_TOKENS = Regex(
            "(?:\\s*[|\\-/•]+\\s*(?:youtube|official highlights|highlightly|fotmob|1xapi|rapidapi|github|world-cup-tracker|bein sports|sky sports|nbc sports|espn|dazn|cbs sports golazo|ytscrape|youtube-rss-api).*)$",
            RegexOption.IGNORE_CASE
        )

        private val FORBIDDEN_UI_TERMS = Regex(
            "(youtube|youtu\\.be|data api|oembed|rss|highlightly|fotmob|1xapi|rapidapi|github|vaastav|fantasy|ytscrape)",
            RegexOption.IGNORE_CASE
        )

        fun extractYouTubeVideoId(urlOrId: String?): String? {
            val raw = urlOrId?.trim().orEmpty()
            if (raw.isBlank()) return null
            if (VIDEO_ID_REGEX.matches(raw)) return raw
            return WATCH_PARAM_REGEX.find(raw)?.groupValues?.getOrNull(1)
        }

        fun formatIso8601Duration(isoDuration: String?): String? {
            val raw = isoDuration?.trim().orEmpty()
            if (raw.isBlank()) return null
            val match = ISO_DURATION_REGEX.matchEntire(raw) ?: return null
            val hours = match.groupValues[1].toIntOrNull() ?: 0
            val minutes = match.groupValues[2].toIntOrNull() ?: 0
            val seconds = match.groupValues[3].toIntOrNull() ?: 0
            if (hours == 0 && minutes == 0 && seconds == 0) return null
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }

    private data class CachedChannelFeed(
        val candidates: List<HighlightVideoCandidate>,
        val expiresAtMs: Long
    )

    private val channelFeedCache = ConcurrentHashMap<String, CachedChannelFeed>()
    private val searchQueryCache = ConcurrentHashMap<String, CachedChannelFeed>()
    private val fetchSemaphore = Semaphore(MAX_CONCURRENT_CHANNELS)
    private val scrapeRateMutex = Mutex()
    @Volatile
    private var lastScrapeRequestMs: Long = 0L
    @Volatile
    private var scrapeCooldownUntilMs: Long = 0L

    suspend fun discoverHighlightsForMatch(match: FootballMatch): List<MatchHighlightClip> {
        if (match.status != MatchStatus.FINISHED) return emptyList()
        if (match.homeTeam.name.isBlank() || match.awayTeam.name.isBlank()) return emptyList()

        val channelsToCheck = ApprovedYouTubeHighlightChannels.selectChannelsForMatch(
            match = match,
            maxChannels = 6,
            channels = approvedChannels
        )
        if (channelsToCheck.isEmpty()) return emptyList()

        val channelCandidates = coroutineScope {
            channelsToCheck.map { ch ->
                async(Dispatchers.IO) {
                    fetchSemaphore.withPermit {
                        fetchApprovedChannelVideos(ch)
                    }
                }
            }.awaitAll().flatten()
        }

        val verifiedFirst = matchHighlightsForFixture(match, channelCandidates)
        if (verifiedFirst.isNotEmpty()) {
            return verifyAndBuildClips(match, verifiedFirst)
        }

        // Secondary zero-key fallback (ytscrape search mode restricted strictly to approved verified channels)
        val searchCandidates = fetchVerifiedSearchHighlights(match)
        val matchedSearch = matchHighlightsForFixture(match, searchCandidates)
        if (matchedSearch.isEmpty()) return emptyList()

        return verifyAndBuildClips(match, matchedSearch)
    }

    private suspend fun verifyAndBuildClips(
        match: FootballMatch,
        candidates: List<HighlightVideoCandidate>
    ): List<MatchHighlightClip> {
        // Strictly enforce verified official channel whitelist
        val officiallyVerifiedOnly = candidates.filter { cand ->
            cand.isVerifiedOfficial && ApprovedYouTubeHighlightChannels.isApprovedChannel(cand.channelId, approvedChannels)
        }
        if (officiallyVerifiedOnly.isEmpty()) return emptyList()

        val verified = if (verifyEmbedViaOEmbed && apiKeyProvider().isBlank()) {
            coroutineScope {
                officiallyVerifiedOnly.take(4).map { cand ->
                    async(Dispatchers.IO) {
                        val embedOk = checkVideoEmbeddableViaOEmbed(cand.videoId)
                        if (embedOk) cand else null
                    }
                }.awaitAll().filterNotNull()
            }
        } else {
            officiallyVerifiedOnly.filter { it.embeddable }.take(4)
        }

        val unique = verified.distinctBy { it.videoId }
        return unique.mapIndexed { index, cand ->
            val cleanTitle = sanitizeClipTitle(cand.title, match)
            val summary = buildEditorialSummary(match, cand.durationLabel)
            val thumb = cand.thumbnailUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: "https://i.ytimg.com/vi/${cand.videoId}/hqdefault.jpg"
            MatchHighlightClip(
                id = "yt_${match.id}_${cand.videoId}_$index",
                title = cleanTitle,
                videoUrl = "https://www.youtube.com/embed/${cand.videoId}",
                thumbnailUrl = thumb,
                minute = "Verified Highlights",
                isEmbedOnly = true,
                durationLabel = cand.durationLabel,
                descriptionSummary = summary,
                publishedAtMs = cand.publishedAtMs.takeIf { it > 0L },
                youtubeVideoId = cand.videoId
            )
        }
    }

    internal suspend fun fetchApprovedChannelVideos(
        channel: ApprovedHighlightChannel
    ): List<HighlightVideoCandidate> = withContext(Dispatchers.IO) {
        val now = clockMs()
        channelFeedCache[channel.channelId]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return@withContext cached.candidates
        }

        val apiKey = apiKeyProvider().trim()
        val apiCandidates = if (apiKey.isNotBlank()) {
            fetchViaYouTubeDataApi(channel, apiKey)
        } else {
            emptyList()
        }

        val merged = if (apiCandidates.isNotEmpty()) {
            apiCandidates
        } else {
            // Free API-key-free pipeline: Atom RSS (youtube-rss-api pattern) + ytInitialData /videos scrape (ytscrape pattern)
            val rssList = fetchViaAtomRss(channel.channelId)
            val scrapedList = fetchViaYtScrapeChannelVideos(channel)
            mergeRssAndScraped(rssList, scrapedList, channel.channelId)
        }.map { cand ->
            cand.copy(
                isVerifiedOfficial = channel.isOfficialVerified &&
                    ApprovedYouTubeHighlightChannels.isApprovedChannel(cand.channelId, approvedChannels)
            )
        }

        if (merged.isNotEmpty()) {
            channelFeedCache[channel.channelId] = CachedChannelFeed(
                candidates = merged,
                expiresAtMs = now + FEED_CACHE_TTL_MS
            )
        }
        merged
    }

    internal fun mergeRssAndScraped(
        rssList: List<HighlightVideoCandidate>,
        scrapedList: List<HighlightVideoCandidate>,
        expectedChannelId: String
    ): List<HighlightVideoCandidate> {
        if (rssList.isEmpty()) return scrapedList
        if (scrapedList.isEmpty()) return rssList

        val scrapedById = scrapedList.associateBy { it.videoId }
        val merged = LinkedHashMap<String, HighlightVideoCandidate>()
        for (rss in rssList) {
            val extra = scrapedById[rss.videoId]
            merged[rss.videoId] = rss.copy(
                channelId = expectedChannelId,
                durationLabel = extra?.durationLabel ?: rss.durationLabel,
                thumbnailUrl = extra?.thumbnailUrl ?: rss.thumbnailUrl,
                description = rss.description.ifBlank { extra?.description.orEmpty() },
                publishedAtMs = if (rss.publishedAtMs > 0L) rss.publishedAtMs else (extra?.publishedAtMs ?: 0L)
            )
        }
        for (sc in scrapedList) {
            if (!merged.containsKey(sc.videoId)) {
                merged[sc.videoId] = sc.copy(channelId = expectedChannelId)
            }
        }
        return merged.values.toList()
    }

    private suspend fun fetchVerifiedSearchHighlights(
        match: FootballMatch
    ): List<HighlightVideoCandidate> = withContext(Dispatchers.IO) {
        val now = clockMs()
        if (now < scrapeCooldownUntilMs) return@withContext emptyList()

        val query = "${match.homeTeam.name} ${match.awayTeam.name} highlights"
            .trim()
            .replace(Regex("\\s+"), " ")
        val cacheKey = query.lowercase(Locale.US)
        searchQueryCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return@withContext cached.candidates
        }

        val url = "$webBaseUrl/results".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("search_query", query)
            ?.build()
            ?.toString()
            ?: return@withContext emptyList()

        val html = executeRateLimitedScrapeGet(url) ?: return@withContext emptyList()
        val allowedIds = approvedChannels
            .filter { it.isOfficialVerified }
            .map { it.channelId }
            .toSet()

        val parsed = parseYtInitialDataVideosHtml(
            rawHtml = html,
            forcedChannelId = null,
            allowedChannelIds = allowedIds
        )
        if (parsed.isNotEmpty()) {
            searchQueryCache[cacheKey] = CachedChannelFeed(
                candidates = parsed,
                expiresAtMs = now + SEARCH_CACHE_TTL_MS
            )
        }
        parsed
    }

    internal suspend fun fetchViaYtScrapeChannelVideos(
        channel: ApprovedHighlightChannel
    ): List<HighlightVideoCandidate> = withContext(Dispatchers.IO) {
        if (clockMs() < scrapeCooldownUntilMs) return@withContext emptyList()
        val channelUrl = "$webBaseUrl/channel/${channel.channelId}/videos"
        val html = executeRateLimitedScrapeGet(channelUrl) ?: return@withContext emptyList()
        parseYtInitialDataVideosHtml(
            rawHtml = html,
            forcedChannelId = channel.channelId,
            allowedChannelIds = setOf(channel.channelId)
        )
    }

    /**
     * Parses `ytInitialData` embedded JSON from YouTube HTML pages (ytscrape approach).
     * Extracts `videoRenderer` / `gridVideoRenderer` / `richItemRenderer` objects with
     * duration labels, relative publish times, thumbnails, and channel IDs.
     * Any item without an approved `channelId` is discarded when `forcedChannelId` is null.
     */
    internal fun parseYtInitialDataVideosHtml(
        rawHtml: String,
        forcedChannelId: String?,
        allowedChannelIds: Set<String>
    ): List<HighlightVideoCandidate> {
        if (rawHtml.isBlank()) return emptyList()
        val jsonText = extractYtInitialDataJson(rawHtml) ?: return emptyList()
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val out = LinkedHashMap<String, HighlightVideoCandidate>()
        collectVideoRenderersRecursive(
            node = root,
            forcedChannelId = forcedChannelId,
            allowedChannelIds = allowedChannelIds,
            nowMs = clockMs(),
            out = out
        )
        return out.values.toList()
    }

    internal fun extractYtInitialDataJson(rawHtml: String): String? {
        for (pattern in YT_INITIAL_DATA_PATTERNS) {
            val found = pattern.find(rawHtml)?.groupValues?.getOrNull(1)?.trim()
            if (!found.isNullOrBlank() && found.startsWith("{")) {
                return found
            }
        }
        val marker = "ytInitialData"
        val idx = rawHtml.indexOf(marker)
        if (idx < 0) return null
        val eqIdx = rawHtml.indexOf('=', idx)
        if (eqIdx < 0) return null
        val braceStart = rawHtml.indexOf('{', eqIdx)
        if (braceStart < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        for (i in braceStart until rawHtml.length) {
            val ch = rawHtml[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return rawHtml.substring(braceStart, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    private fun collectVideoRenderersRecursive(
        node: Any?,
        forcedChannelId: String?,
        allowedChannelIds: Set<String>,
        nowMs: Long,
        out: MutableMap<String, HighlightVideoCandidate>
    ) {
        if (out.size >= 40) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                    ?: node.optJSONObject("gridVideoRenderer")
                if (renderer != null) {
                    parseSingleVideoRenderer(
                        renderer = renderer,
                        forcedChannelId = forcedChannelId,
                        allowedChannelIds = allowedChannelIds,
                        nowMs = nowMs
                    )?.let { cand ->
                        out.putIfAbsent(cand.videoId, cand)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "videoRenderer" || key == "gridVideoRenderer") continue
                    collectVideoRenderersRecursive(
                        node = node.opt(key),
                        forcedChannelId = forcedChannelId,
                        allowedChannelIds = allowedChannelIds,
                        nowMs = nowMs,
                        out = out
                    )
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderersRecursive(
                        node = node.opt(i),
                        forcedChannelId = forcedChannelId,
                        allowedChannelIds = allowedChannelIds,
                        nowMs = nowMs,
                        out = out
                    )
                }
            }
        }
    }

    private fun parseSingleVideoRenderer(
        renderer: JSONObject,
        forcedChannelId: String?,
        allowedChannelIds: Set<String>,
        nowMs: Long
    ): HighlightVideoCandidate? {
        val videoId = renderer.optString("videoId").trim()
        if (!VIDEO_ID_REGEX.matches(videoId)) return null

        val extractedChannelId = extractRendererChannelId(renderer)
        val channelId = forcedChannelId ?: extractedChannelId
        if (channelId.isNullOrBlank() || channelId !in allowedChannelIds) return null

        val title = readTextRuns(renderer.optJSONObject("title")).trim()
        if (title.isBlank()) return null

        val description = readTextRuns(renderer.optJSONObject("descriptionSnippet")).trim()
        val lengthText = readTextRuns(renderer.optJSONObject("lengthText")).trim().takeIf { it.isNotBlank() }
        val publishedText = readTextRuns(renderer.optJSONObject("publishedTimeText")).trim()
        val publishedAtMs = parseRelativePublishedTimeMs(publishedText, nowMs)

        val thumbArr = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        var bestThumb: String? = null
        if (thumbArr != null && thumbArr.length() > 0) {
            bestThumb = thumbArr.optJSONObject(thumbArr.length() - 1)?.optString("url")
                ?.trim()
                ?.takeIf { it.startsWith("http", ignoreCase = true) }
        }

        return HighlightVideoCandidate(
            videoId = videoId,
            channelId = channelId,
            title = title,
            description = description,
            publishedAtMs = publishedAtMs,
            thumbnailUrl = bestThumb ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            durationLabel = lengthText,
            embeddable = true,
            isVerifiedOfficial = true
        )
    }

    private fun extractRendererChannelId(renderer: JSONObject): String? {
        val ownerRuns = renderer.optJSONObject("ownerText")?.optJSONArray("runs")
            ?: renderer.optJSONObject("longBylineText")?.optJSONArray("runs")
            ?: renderer.optJSONObject("shortBylineText")?.optJSONArray("runs")
        if (ownerRuns != null) {
            for (i in 0 until ownerRuns.length()) {
                val browseId = ownerRuns.optJSONObject(i)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    ?.trim()
                if (!browseId.isNullOrBlank() && browseId.startsWith("UC")) {
                    return browseId
                }
            }
        }
        val thumbRuns = renderer.optJSONObject("channelThumbnailSupportedRenderers")
            ?.optJSONObject("channelThumbnailWithLinkRenderer")
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            ?.trim()
        if (!thumbRuns.isNullOrBlank() && thumbRuns.startsWith("UC")) {
            return thumbRuns
        }
        return null
    }

    private fun readTextRuns(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText").trim()
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
    }

    internal fun parseRelativePublishedTimeMs(text: String, nowMs: Long): Long {
        if (text.isBlank()) return 0L
        val lower = text.lowercase(Locale.US)
        if (lower.contains("just now")) return nowMs
        val m = Regex("(\\d+)\\s+(second|minute|hour|day|week|month|year)").find(lower) ?: return 0L
        val amount = m.groupValues[1].toLongOrNull() ?: return 0L
        val unitMs = when (m.groupValues[2]) {
            "second" -> 1_000L
            "minute" -> 60_000L
            "hour" -> 3_600_000L
            "day" -> 86_400_000L
            "week" -> 7 * 86_400_000L
            "month" -> 30 * 86_400_000L
            "year" -> 365 * 86_400_000L
            else -> 0L
        }
        return if (unitMs > 0L) (nowMs - amount * unitMs).coerceAtLeast(0L) else 0L
    }

    private fun fetchViaYouTubeDataApi(
        channel: ApprovedHighlightChannel,
        apiKey: String
    ): List<HighlightVideoCandidate> {
        val playlistUrl = "$dataApiBaseUrl/playlistItems".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("part", "snippet,contentDetails")
            ?.addQueryParameter("playlistId", channel.uploadsPlaylistId)
            ?.addQueryParameter("maxResults", "20")
            ?.addQueryParameter("key", apiKey)
            ?.build()
            ?.toString()
            ?: return emptyList()

        val playlistRaw = executeGet(playlistUrl) ?: return emptyList()
        val basicList = parsePlaylistItemsJson(playlistRaw, channel.channelId)
        if (basicList.isEmpty()) return emptyList()

        val idsCsv = basicList.joinToString(",") { it.videoId }
        val videosUrl = "$dataApiBaseUrl/videos".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("part", "snippet,contentDetails,status")
            ?.addQueryParameter("id", idsCsv)
            ?.addQueryParameter("key", apiKey)
            ?.build()
            ?.toString()
            ?: return basicList

        val videosRaw = executeGet(videosUrl) ?: return basicList
        val detailsMap = parseVideoDetailsJson(videosRaw)
        return basicList.mapNotNull { item ->
            val det = detailsMap[item.videoId]
            if (det != null && !det.embeddable) return@mapNotNull null
            if (det != null) {
                item.copy(
                    description = det.description.ifBlank { item.description },
                    durationLabel = det.durationLabel ?: item.durationLabel,
                    thumbnailUrl = det.thumbnailUrl ?: item.thumbnailUrl,
                    embeddable = det.embeddable
                )
            } else {
                item
            }
        }
    }

    private fun fetchViaAtomRss(channelId: String): List<HighlightVideoCandidate> {
        val url = rssBaseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("channel_id", channelId)
            ?.build()
            ?.toString()
            ?: return emptyList()
        val xml = executeGet(url) ?: return emptyList()
        return parseAtomFeedXml(xml, channelId)
    }

    private fun checkVideoEmbeddableViaOEmbed(videoId: String): Boolean {
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val url = oEmbedBaseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("url", watchUrl)
            ?.addQueryParameter("format", "json")
            ?.build()
            ?.toString()
            ?: return true

        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    in 200..299 -> true
                    401, 403, 404 -> false // Owner disabled embedding or video deleted/private
                    else -> true // Do not discard due to transient rate limit
                }
            }
        }.getOrDefault(true)
    }

    internal fun parseAtomFeedXml(
        rawXml: String,
        fallbackChannelId: String
    ): List<HighlightVideoCandidate> {
        if (rawXml.isBlank()) return emptyList()
        val out = mutableListOf<HighlightVideoCandidate>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(rawXml))

            var inEntry = false
            var videoId = ""
            var channelId = fallbackChannelId
            var title = ""
            var description = ""
            var publishedStr = ""
            var updatedStr = ""
            var thumbnailUrl: String? = null

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name?.lowercase(Locale.US).orEmpty()
                        when (tag) {
                            "entry" -> {
                                inEntry = true
                                videoId = ""
                                channelId = fallbackChannelId
                                title = ""
                                description = ""
                                publishedStr = ""
                                updatedStr = ""
                                thumbnailUrl = null
                            }
                            "yt:videoid" -> if (inEntry) videoId = parser.nextText().trim()
                            "yt:channelid" -> if (inEntry) channelId = parser.nextText().trim().ifBlank { fallbackChannelId }
                            "title" -> if (inEntry && title.isBlank()) title = parser.nextText().trim()
                            "media:title" -> if (inEntry && title.isBlank()) title = parser.nextText().trim()
                            "media:description" -> if (inEntry) description = parser.nextText().trim()
                            "published" -> if (inEntry) publishedStr = parser.nextText().trim()
                            "updated" -> if (inEntry && updatedStr.isBlank()) updatedStr = parser.nextText().trim()
                            "media:thumbnail" -> if (inEntry) {
                                val thumbAttr = parser.getAttributeValue(null, "url")?.trim()
                                if (!thumbAttr.isNullOrBlank()) thumbnailUrl = thumbAttr
                            }
                            "link" -> if (inEntry && videoId.isBlank()) {
                                val href = parser.getAttributeValue(null, "href").orEmpty()
                                extractYouTubeVideoId(href)?.let { videoId = it }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("entry", ignoreCase = true) && inEntry) {
                            inEntry = false
                            val tsStr = publishedStr.ifBlank { updatedStr }
                            if (VIDEO_ID_REGEX.matches(videoId) && title.isNotBlank()) {
                                out.add(
                                    HighlightVideoCandidate(
                                        videoId = videoId,
                                        channelId = channelId,
                                        title = title,
                                        description = description,
                                        publishedAtMs = parseIsoTimestampMs(tsStr),
                                        thumbnailUrl = thumbnailUrl ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                                        embeddable = true,
                                        isVerifiedOfficial = ApprovedYouTubeHighlightChannels.isApprovedChannel(
                                            channelId,
                                            approvedChannels
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }
        return out
    }

    internal fun parsePlaylistItemsJson(
        rawJson: String,
        fallbackChannelId: String
    ): List<HighlightVideoCandidate> {
        return runCatching {
            val root = JSONObject(rawJson)
            val items = root.optJSONArray("items") ?: return emptyList()
            buildList {
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val snippet = obj.optJSONObject("snippet") ?: continue
                    val contentDetails = obj.optJSONObject("contentDetails")
                    val resourceId = snippet.optJSONObject("resourceId")
                    val videoId = contentDetails?.optString("videoId").orEmpty()
                        .ifBlank { resourceId?.optString("videoId").orEmpty() }
                        .trim()
                    if (!VIDEO_ID_REGEX.matches(videoId)) continue

                    val title = snippet.optString("title").trim()
                    if (title.isBlank() || title.equals("Private video", ignoreCase = true) ||
                        title.equals("Deleted video", ignoreCase = true)
                    ) {
                        continue
                    }

                    val published = contentDetails?.optString("videoPublishedAt").orEmpty()
                        .ifBlank { snippet.optString("publishedAt") }
                    val thumb = selectBestThumbnail(snippet.optJSONObject("thumbnails"))
                        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                    val resolvedChId = snippet.optString("channelId").ifBlank { fallbackChannelId }

                    add(
                        HighlightVideoCandidate(
                            videoId = videoId,
                            channelId = resolvedChId,
                            title = title,
                            description = snippet.optString("description").trim(),
                            publishedAtMs = parseIsoTimestampMs(published),
                            thumbnailUrl = thumb,
                            embeddable = true,
                            isVerifiedOfficial = ApprovedYouTubeHighlightChannels.isApprovedChannel(
                                resolvedChId,
                                approvedChannels
                            )
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseVideoDetailsJson(rawJson: String): Map<String, HighlightVideoCandidate> {
        val map = LinkedHashMap<String, HighlightVideoCandidate>()
        runCatching {
            val root = JSONObject(rawJson)
            val items = root.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (!VIDEO_ID_REGEX.matches(id)) continue

                val snippet = obj.optJSONObject("snippet")
                val contentDetails = obj.optJSONObject("contentDetails")
                val status = obj.optJSONObject("status")

                val privacyStatus = status?.optString("privacyStatus").orEmpty()
                val embeddableFlag = status?.optBoolean("embeddable", true) ?: true
                val isPublic = privacyStatus.isBlank() || privacyStatus.equals("public", ignoreCase = true)

                val durIso = contentDetails?.optString("duration")
                val durationLabel = formatIso8601Duration(durIso)
                val thumb = selectBestThumbnail(snippet?.optJSONObject("thumbnails"))
                val chId = snippet?.optString("channelId").orEmpty()

                map[id] = HighlightVideoCandidate(
                    videoId = id,
                    channelId = chId,
                    title = snippet?.optString("title").orEmpty(),
                    description = snippet?.optString("description").orEmpty(),
                    publishedAtMs = parseIsoTimestampMs(snippet?.optString("publishedAt").orEmpty()),
                    thumbnailUrl = thumb,
                    durationLabel = durationLabel,
                    embeddable = embeddableFlag && isPublic,
                    isVerifiedOfficial = ApprovedYouTubeHighlightChannels.isApprovedChannel(chId, approvedChannels)
                )
            }
        }
        return map
    }

    internal fun matchHighlightsForFixture(
        match: FootballMatch,
        candidates: List<HighlightVideoCandidate>,
        minConfidence: Double = MATCH_CONFIDENCE_THRESHOLD
    ): List<HighlightVideoCandidate> {
        if (candidates.isEmpty()) return emptyList()

        val scored = candidates.mapNotNull { cand ->
            val score = scoreCandidateForMatch(match, cand)
            if (score >= minConfidence) cand to score else null
        }.sortedByDescending { it.second }

        return scored.distinctBy { it.first.videoId }.map { it.first }
    }

    internal fun scoreCandidateForMatch(
        match: FootballMatch,
        cand: HighlightVideoCandidate
    ): Double {
        if (!cand.embeddable) return 0.0
        if (!cand.isVerifiedOfficial) return 0.0
        if (!ApprovedYouTubeHighlightChannels.isApprovedChannel(cand.channelId, approvedChannels)) return 0.0

        val titleLower = normalizeText(cand.title)
        val combinedText = normalizeText("${cand.title} ${cand.description.take(400)}")

        val hasPositiveHighlight = POSITIVE_HIGHLIGHT_KEYWORDS.any { combinedText.contains(it) }
        if (!hasPositiveHighlight) return 0.0

        val isNoisyNonHighlight = REJECTED_NOISE_KEYWORDS.any { titleLower.contains(it) }
        if (isNoisyNonHighlight) return 0.0

        // Kickoff time window check: highlights post after kickoff and within 4 days
        if (match.kickoffEpochSeconds > 0L && cand.publishedAtMs > 0L) {
            val kickoffMs = match.kickoffEpochSeconds * 1000L
            val minAllowed = kickoffMs - 2 * 3600_000L
            val maxAllowed = kickoffMs + 96 * 3600_000L
            if (cand.publishedAtMs < minAllowed || cand.publishedAtMs > maxAllowed) {
                return 0.0
            }
        }

        val homeMatch = teamMentionConfidence(match.homeTeam.name, titleLower, combinedText)
        val awayMatch = teamMentionConfidence(match.awayTeam.name, titleLower, combinedText)
        if (homeMatch < 0.72 || awayMatch < 0.72) return 0.0

        // Reject if title states an explicit scoreline that contradicts finished scores
        if (match.homeScore != null && match.awayScore != null) {
            val scoreMatch = SCORE_REGEX.find(cand.title)
            if (scoreMatch != null) {
                val a = scoreMatch.groupValues[1].toIntOrNull()
                val b = scoreMatch.groupValues[2].toIntOrNull()
                if (a != null && b != null) {
                    val matchesOrder = (a == match.homeScore && b == match.awayScore) ||
                        (a == match.awayScore && b == match.homeScore)
                    if (!matchesOrder) return 0.0
                }
            }
        }

        var confidence = (homeMatch + awayMatch) / 2.0
        if (titleLower.contains("extended highlights")) confidence += 0.08
        else if (titleLower.contains("highlights")) confidence += 0.05

        val compNorm = normalizeText(match.competitionName)
        val compShortNorm = normalizeText(match.competitionCategory.shortName)
        if ((compNorm.length >= 4 && combinedText.contains(compNorm)) ||
            (compShortNorm.length >= 3 && combinedText.contains(compShortNorm))
        ) {
            confidence += 0.06
        }

        val tierBonus = ApprovedYouTubeHighlightChannels.findChannel(cand.channelId, approvedChannels)
            ?.let { it.tier.rankBonus / 1000.0 }
            ?: 0.0

        return (confidence + tierBonus).coerceAtMost(1.0)
    }

    private fun teamMentionConfidence(
        teamName: String,
        titleNorm: String,
        combinedNorm: String
    ): Double {
        val variants = buildTeamSearchVariants(teamName)
        if (variants.isEmpty()) return 0.0

        var best = 0.0
        for (variant in variants) {
            if (variant.length < 3) continue
            val regex = Regex("\\b${Regex.escape(variant)}\\b")
            when {
                regex.containsMatchIn(titleNorm) -> best = maxOf(best, 0.95)
                regex.containsMatchIn(combinedNorm) -> best = maxOf(best, 0.80)
                variant.length >= 6 && titleNorm.contains(variant) -> best = maxOf(best, 0.85)
            }
        }

        if (best >= 0.72) return best

        val chunks = titleNorm.split(Regex("\\b(?:vs|v|x|-)\\b"))
        for (chunk in chunks) {
            val s = FootballMatchEnricher.teamMatchScore(teamName, chunk)
            if (s > best) best = s
        }
        return best
    }

    private fun buildTeamSearchVariants(rawTeamName: String): Set<String> {
        val norm = normalizeText(rawTeamName)
        val tokens = norm.split(" ").filter {
            it.length >= 3 && it !in setOf("fc", "cf", "sc", "ac", "as", "afc", "club", "real", "cd", "ud")
        }
        return buildSet {
            add(norm)
            if (tokens.isNotEmpty()) {
                add(tokens.joinToString(" "))
                val primary = tokens.maxByOrNull { it.length }
                if (primary != null && primary.length >= 4) add(primary)
            }
            when {
                norm.contains("manchester united") -> {
                    add("man united"); add("man utd"); add("mufc")
                }
                norm.contains("manchester city") -> {
                    add("man city"); add("mcfc")
                }
                norm.contains("paris saint germain") || norm.contains("paris sg") -> {
                    add("psg"); add("paris")
                }
                norm.contains("tottenham") -> {
                    add("spurs"); add("tottenham")
                }
                norm.contains("barcelona") -> add("barca")
                norm.contains("atletico madrid") -> add("atletico")
                norm.contains("bayern") -> add("bayern")
                norm.contains("inter") && norm.contains("milan") -> add("inter")
                norm.contains("wolverhampton") -> add("wolves")
                norm.contains("brighton") -> add("brighton")
                norm.contains("newcastle") -> add("newcastle")
                norm.contains("nottingham") -> add("forest")
                norm.contains("al hilal") -> add("al hilal")
                norm.contains("al nassr") -> add("al nassr")
                norm.contains("al ittihad") -> add("al ittihad")
                norm.contains("al ahli") -> add("al ahli")
            }
        }
    }

    private fun sanitizeClipTitle(rawTitle: String, match: FootballMatch): String {
        val stripped = rawTitle
            .replace(BLOCKED_BRAND_TOKENS, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        val fallback = "${match.homeTeam.name} vs ${match.awayTeam.name} · Match Highlights"
        if (stripped.isBlank() || FORBIDDEN_UI_TERMS.containsMatchIn(stripped)) {
            return fallback
        }
        return stripped
    }

    private fun buildEditorialSummary(match: FootballMatch, durationLabel: String?): String {
        val scorePart = if (match.homeScore != null && match.awayScore != null) {
            "${match.homeTeam.name} ${match.homeScore}-${match.awayScore} ${match.awayTeam.name}"
        } else {
            "${match.homeTeam.name} vs ${match.awayTeam.name}"
        }
        val base = "$scorePart · ${match.competitionName}"
        return if (!durationLabel.isNullOrBlank()) "$base · $durationLabel" else base
    }

    private fun normalizeText(raw: String): String {
        return Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.US)
            .replace("&", " and ")
            .replace("'", "")
            .replace("-", " ")
            .replace(Regex("[^\\p{L}\\p{N}\\s:]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun selectBestThumbnail(thumbsObj: JSONObject?): String? {
        if (thumbsObj == null) return null
        val keys = listOf("maxres", "standard", "high", "medium", "default")
        for (k in keys) {
            val url = thumbsObj.optJSONObject(k)?.optString("url")?.trim()
            if (!url.isNullOrBlank() && url.startsWith("http", ignoreCase = true)) {
                return url
            }
        }
        return null
    }

    private fun parseIsoTimestampMs(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val date: Date? = fmt.parse(raw.trim())
                if (date != null) return date.time
            }
        }
        return 0L
    }

    private suspend fun executeRateLimitedScrapeGet(url: String): String? {
        if (url.toHttpUrlOrNull() == null) return null
        scrapeRateMutex.withLock {
            val now = clockMs()
            if (now < scrapeCooldownUntilMs) return null
            val waitMs = minScrapeSpacingMs - (now - lastScrapeRequestMs)
            if (waitMs > 0L) {
                delay(waitMs)
            }
            lastScrapeRequestMs = clockMs()
        }
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 429 || resp.code == 403 || resp.code == 503) {
                    scrapeCooldownUntilMs = clockMs() + SCRAPE_COOLDOWN_MS
                    return@use null
                }
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun executeGet(url: String): String? {
        if (url.toHttpUrlOrNull() == null) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json, application/atom+xml, application/xml, text/xml")
                .header("User-Agent", "BeyondFootball/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
