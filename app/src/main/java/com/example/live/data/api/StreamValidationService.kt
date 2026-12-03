package com.example.live.data.api

import com.example.live.data.database.ChannelSourceDao
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.database.LiveChannelDao
import com.example.live.data.models.LivePlaybackPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

data class StreamValidationResult(
    val status: String, // WORKING, UNSTABLE, UNAVAILABLE, UNSUPPORTED
    val latencyMs: Long,
    val failureReason: String? = null
)

/**
 * Real multi-stage stream health validator:
 * Stage 0: Rejects browser web pages (YouTube/Twitch/.html) as UNSUPPORTED and official:// links as UNAVAILABLE.
 * Stage 1: HTTP GET -> requires 2xx (never marks 403/404/5xx working).
 * Stage 2: Rejects text/html pages or HTML markup disguised as 200 OK.
 * Stage 3: For HLS (#EXTM3U), parses master variants -> media playlist (#EXTINF segments) ->
 * fetches first segment bytes and verifies MPEG-TS sync byte (0x47) or ISO-BMFF (ftyp/moof/mdat).
 * Stage 4: For MPEG-DASH (.mpd / dash+xml), validates <MPD manifest signature.
 * For non-HLS TS/MP4 streams, inspects initial bytes for TS sync (0x47) or MP4/FLV headers.
 */
class StreamValidationService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    companion object {
        const val STATUS_WORKING = "WORKING"
        const val STATUS_UNSTABLE = "UNSTABLE"
        const val STATUS_UNAVAILABLE = "UNAVAILABLE"
        const val STATUS_UNVERIFIED = "UNVERIFIED"
        const val STATUS_UNSUPPORTED = "UNSUPPORTED"
        private const val BASE_BACKOFF_MS = 2 * 60_000L
        private const val MAX_BACKOFF_MS = 6 * 60 * 60_000L
    }

    suspend fun validateSources(
        dao: ChannelSourceDao,
        sources: List<ChannelSourceEntity>,
        force: Boolean = false,
        channelDao: LiveChannelDao? = null
    ): Map<String, StreamValidationResult> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val semaphore = Semaphore(6)
        val results = coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    if (!force && src.nextRetryAtMs > now && src.validationStatus == STATUS_UNAVAILABLE) {
                        return@async src.sourceId to StreamValidationResult(
                            status = src.validationStatus,
                            latencyMs = src.latencyMs,
                            failureReason = src.failureReason
                        )
                    }
                    semaphore.withPermit {
                        val res = validateSingleUrl(src.streamUrl, src.userAgent, src.referer)
                        val checkedAt = System.currentTimeMillis()
                        val failures = if (res.status == STATUS_WORKING) 0 else src.consecutiveFailures + 1
                        val backoffMs = if (failures == 0) 0L else {
                            val shift = (failures - 1).coerceAtMost(7)
                            (BASE_BACKOFF_MS shl shift).coerceAtMost(MAX_BACKOFF_MS)
                        }
                        dao.upsertSource(
                            src.copy(
                                validationStatus = res.status,
                                latencyMs = res.latencyMs,
                                failureReason = res.failureReason,
                                lastValidatedMs = checkedAt,
                                consecutiveFailures = failures,
                                nextRetryAtMs = if (failures == 0) 0L else checkedAt + backoffMs
                            )
                        )
                        channelDao?.updateChannelHealthByUrl(
                            streamUrl = src.streamUrl,
                            status = res.status,
                            checkedAtMs = checkedAt,
                            latencyMs = res.latencyMs
                        )
                        src.sourceId to res
                    }
                }
            }.awaitAll()
        }
        results.toMap()
    }

    fun validateSingleUrl(
        streamUrl: String,
        userAgent: String? = null,
        referer: String? = null
    ): StreamValidationResult {
        val (classifiedFormat, classifiedStatus) = ArabicSportsCatalog.classifyStreamUrl(streamUrl)
        if (classifiedFormat == "OFFICIAL_LINK") {
            return StreamValidationResult(
                status = STATUS_UNAVAILABLE,
                latencyMs = 0L,
                failureReason = "Metadata-only channel listing (no direct stream URL)"
            )
        }
        if (classifiedStatus == STATUS_UNSUPPORTED) {
            return StreamValidationResult(
                status = STATUS_UNSUPPORTED,
                latencyMs = 0L,
                failureReason = "External web page or unsupported protocol (in-app ExoPlayer only)"
            )
        }

        val startMs = System.currentTimeMillis()
        return try {
            val req = buildRequest(streamUrl, userAgent, referer, rangeBytes = null)
            client.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, latency, "HTTP ${resp.code}")
                }
                val contentType = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, latency, "Returned HTML page instead of stream")
                }

                val body = resp.body ?: return StreamValidationResult(STATUS_UNAVAILABLE, latency, "Empty response body")
                val headBytes = body.source().let { src ->
                    src.request(65536L)
                    val len = minOf(src.buffer.size, 65536L).toInt()
                    src.buffer.snapshot(len).toByteArray()
                }

                if (headBytes.isEmpty()) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, latency, "Zero-byte response")
                }

                val textHead = headBytes.toString(Charsets.UTF_8).trimStart()
                val lowerHead = textHead.lowercase(Locale.US)
                if (lowerHead.startsWith("<!doctype") || lowerHead.startsWith("<html") || lowerHead.contains("<head>")) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, latency, "HTML body returned")
                }

                if (textHead.startsWith("#EXTM3U", ignoreCase = true) || streamUrl.contains(".m3u8", ignoreCase = true)) {
                    val resolvedUrl = resp.request.url.toString()
                    return validateHlsPlaylist(resolvedUrl, textHead, latency, userAgent, referer, depth = 0)
                }

                if (lowerHead.contains("<mpd") || streamUrl.contains(".mpd", ignoreCase = true) || contentType.contains("dash+xml")) {
                    return if (lowerHead.contains("<mpd") && (lowerHead.contains("period") || lowerHead.contains("adaptation"))) {
                        StreamValidationResult(STATUS_WORKING, latency, null)
                    } else {
                        StreamValidationResult(STATUS_UNAVAILABLE, latency, "Invalid MPEG-DASH MPD manifest")
                    }
                }

                if (looksLikeBinaryMediaSegment(headBytes)) {
                    StreamValidationResult(STATUS_WORKING, latency, null)
                } else {
                    StreamValidationResult(STATUS_UNSTABLE, latency, "Unrecognized media container bytes")
                }
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            StreamValidationResult(STATUS_UNAVAILABLE, latency, e.message ?: "Connection timeout")
        }
    }

    private fun validateHlsPlaylist(
        playlistUrl: String,
        playlistBody: String,
        initialLatencyMs: Long,
        userAgent: String?,
        referer: String?,
        depth: Int
    ): StreamValidationResult {
        if (depth > 2) {
            return StreamValidationResult(STATUS_UNAVAILABLE, initialLatencyMs, "HLS redirect depth exceeded")
        }
        val lines = playlistBody.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.none { it.startsWith("#EXTM3U", ignoreCase = true) }) {
            return StreamValidationResult(STATUS_UNAVAILABLE, initialLatencyMs, "Missing #EXTM3U header")
        }

        // Master playlist -> follow first variant stream
        val streamInfIdx = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) }
        if (streamInfIdx >= 0) {
            val variantLine = lines.drop(streamInfIdx + 1).firstOrNull { !it.startsWith("#") }
                ?: return StreamValidationResult(STATUS_UNAVAILABLE, initialLatencyMs, "Master playlist has no variants")
            val variantUrl = resolveRelativeUrl(playlistUrl, variantLine)
            return fetchAndValidateHlsPlaylistUrl(variantUrl, initialLatencyMs, userAgent, referer, depth + 1)
        }

        // Media playlist -> inspect segments
        val firstSegment = lines.firstOrNull { !it.startsWith("#") }
            ?: return StreamValidationResult(STATUS_UNAVAILABLE, initialLatencyMs, "HLS playlist has no playable segments")
        val hasEncryptedKey = lines.any { it.startsWith("#EXT-X-KEY", ignoreCase = true) && !it.contains("METHOD=NONE", ignoreCase = true) }
        val segmentUrl = resolveRelativeUrl(playlistUrl, firstSegment)
        return probeMediaSegment(segmentUrl, initialLatencyMs, hasEncryptedKey, userAgent, referer)
    }

    private fun fetchAndValidateHlsPlaylistUrl(
        url: String,
        baseLatency: Long,
        userAgent: String?,
        referer: String?,
        depth: Int
    ): StreamValidationResult {
        return try {
            val req = buildRequest(url, userAgent, referer, rangeBytes = null)
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Variant HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                if (!body.trimStart().startsWith("#EXTM3U", ignoreCase = true)) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Variant is not HLS #EXTM3U")
                }
                validateHlsPlaylist(resp.request.url.toString(), body, baseLatency, userAgent, referer, depth)
            }
        } catch (e: Exception) {
            StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Variant fetch failed: ${e.message}")
        }
    }

    private fun probeMediaSegment(
        segmentUrl: String,
        baseLatency: Long,
        isEncrypted: Boolean,
        userAgent: String?,
        referer: String?
    ): StreamValidationResult {
        return try {
            val req = buildRequest(segmentUrl, userAgent, referer, rangeBytes = "bytes=0-2047")
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Segment HTTP ${resp.code}")
                }
                val ct = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                if (ct.contains("text/html")) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Segment returned HTML")
                }
                val bytes = resp.body?.source()?.let { src ->
                    src.request(2048L)
                    val len = minOf(src.buffer.size, 2048L).toInt()
                    src.buffer.snapshot(len).toByteArray()
                } ?: ByteArray(0)

                if (bytes.size < 4) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Empty media segment")
                }
                if (isEncrypted || looksLikeBinaryMediaSegment(bytes)) {
                    StreamValidationResult(STATUS_WORKING, baseLatency, null)
                } else {
                    StreamValidationResult(STATUS_UNSTABLE, baseLatency, "Segment signature unrecognized")
                }
            }
        } catch (e: Exception) {
            StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Segment unreachable: ${e.message}")
        }
    }

    internal fun looksLikeBinaryMediaSegment(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val textStart = bytes.take(32).toByteArray().toString(Charsets.UTF_8).trimStart().lowercase(Locale.US)
        if (textStart.startsWith("<!doctype") || textStart.startsWith("<html") || textStart.startsWith("{")) {
            return false
        }
        if (bytes[0] == 0x47.toByte()) {
            return bytes.size < 189 || bytes[188] == 0x47.toByte() || bytes.size < 376
        }
        if (bytes.size >= 8) {
            val box = String(bytes, 4, 4, Charsets.US_ASCII)
            if (box == "ftyp" || box == "moof" || box == "styp" || box == "mdat" || box == "sidx") {
                return true
            }
        }
        if (bytes[0] == 0x46.toByte() && bytes[1] == 0x4C.toByte() && bytes[2] == 0x56.toByte()) return true
        if (bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xF0) == 0xF0) return true
        return false
    }

    internal fun resolveRelativeUrl(baseUrl: String, relativeOrAbsolute: String): String {
        return try {
            URI(baseUrl).resolve(relativeOrAbsolute).toString()
        } catch (_: Exception) {
            relativeOrAbsolute
        }
    }

    private fun buildRequest(
        url: String,
        userAgent: String?,
        referer: String?,
        rangeBytes: String?
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent ?: LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT)
            .header("Accept", "*/*")
        if (!referer.isNullOrBlank()) {
            builder.header("Referer", referer)
        }
        if (!rangeBytes.isNullOrBlank()) {
            builder.header("Range", rangeBytes)
        }
        return builder.build()
    }
}
