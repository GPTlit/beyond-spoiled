package com.example.live.data.api

import com.example.BeyondApplication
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
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 7L,
        readTimeoutSec = 9L
    )
) {
    private val resolver = LiveStreamResolver(client)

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
        channelDao: LiveChannelDao? = null,
        preserveUnverifiedOnFailure: Boolean = false
    ): Map<String, StreamValidationResult> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val semaphore = Semaphore(6)
        val results = coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    if (!force &&
                        src.nextRetryAtMs > now &&
                        (src.validationStatus == STATUS_UNAVAILABLE || preserveUnverifiedOnFailure)
                    ) {
                        return@async src.sourceId to StreamValidationResult(
                            status = src.validationStatus,
                            latencyMs = src.latencyMs,
                            failureReason = src.failureReason
                        )
                    }
                    semaphore.withPermit {
                        val res = validateSingleUrl(src.streamUrl, src.userAgent, src.referer, src.audioStreamUrl)
                        val checkedAt = System.currentTimeMillis()
                        val effectiveStatus = if (preserveUnverifiedOnFailure && res.status != STATUS_WORKING) {
                            STATUS_UNVERIFIED
                        } else {
                            res.status
                        }
                        val failures = if (res.status == STATUS_WORKING) 0 else src.consecutiveFailures + 1
                        val backoffMs = if (failures == 0) 0L else {
                            val shift = (failures - 1).coerceAtMost(7)
                            (BASE_BACKOFF_MS shl shift).coerceAtMost(MAX_BACKOFF_MS)
                        }
                        dao.upsertSource(
                            src.copy(
                                validationStatus = effectiveStatus,
                                latencyMs = res.latencyMs,
                                failureReason = res.failureReason,
                                lastValidatedMs = checkedAt,
                                consecutiveFailures = failures,
                                nextRetryAtMs = if (failures == 0) 0L else checkedAt + backoffMs
                            )
                        )
                        if (res.status == STATUS_WORKING || !preserveUnverifiedOnFailure) {
                            channelDao?.updateChannelHealthByUrl(
                                streamUrl = src.streamUrl,
                                status = effectiveStatus,
                                checkedAtMs = checkedAt,
                                latencyMs = res.latencyMs
                            )
                        }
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
        referer: String? = null,
        audioStreamUrl: String? = null
    ): StreamValidationResult {
        if (streamUrl.trim().startsWith("official://", ignoreCase = true)) {
            return StreamValidationResult(
                status = STATUS_UNAVAILABLE,
                latencyMs = 0L,
                failureReason = "Metadata-only channel listing (no direct stream URL)"
            )
        }
        if (ArabicSportsCatalog.isBrowserOnlyHost(streamUrl) ||
            (!streamUrl.trim().startsWith("http://", ignoreCase = true) &&
                !streamUrl.trim().startsWith("https://", ignoreCase = true))
        ) {
            return StreamValidationResult(
                status = STATUS_UNSUPPORTED,
                latencyMs = 0L,
                failureReason = "External web page or unsupported protocol (in-app ExoPlayer only)"
            )
        }

        val startMs = System.currentTimeMillis()
        return when (val resolved = resolver.resolve(streamUrl, userAgent, referer)) {
            is LiveStreamResolveResult.Unsupported -> StreamValidationResult(
                status = STATUS_UNSUPPORTED,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                failureReason = resolved.reason
            )
            is LiveStreamResolveResult.Unavailable -> StreamValidationResult(
                status = STATUS_UNAVAILABLE,
                latencyMs = resolved.latencyMs.coerceAtLeast(1L),
                failureReason = resolved.reason
            )
            is LiveStreamResolveResult.PlayableDash -> StreamValidationResult(
                status = STATUS_WORKING,
                latencyMs = resolved.latencyMs.coerceAtLeast(1L),
                failureReason = null
            )
            is LiveStreamResolveResult.PlayableDirect -> StreamValidationResult(
                status = STATUS_WORKING,
                latencyMs = resolved.latencyMs.coerceAtLeast(1L),
                failureReason = null
            )
            is LiveStreamResolveResult.PlayableHls -> {
                val effectiveReferer = resolved.referer ?: referer
                val videoRes = fetchAndValidateHlsPlaylistUrl(
                    url = resolved.manifestUrl,
                    baseLatency = resolved.latencyMs.coerceAtLeast(1L),
                    userAgent = resolved.userAgent,
                    referer = effectiveReferer,
                    depth = 0
                )
                if (videoRes.status != STATUS_WORKING || audioStreamUrl.isNullOrBlank()) {
                    return videoRes
                }
                when (val audioResolved = resolver.resolve(audioStreamUrl, resolved.userAgent, effectiveReferer, resolved.headers)) {
                    is LiveStreamResolveResult.PlayableHls -> {
                        val audioRes = fetchAndValidateHlsPlaylistUrl(
                            url = audioResolved.manifestUrl,
                            baseLatency = maxOf(videoRes.latencyMs, audioResolved.latencyMs),
                            userAgent = audioResolved.userAgent,
                            referer = audioResolved.referer ?: effectiveReferer,
                            depth = 0
                        )
                        if (audioRes.status == STATUS_WORKING) videoRes else audioRes
                    }
                    is LiveStreamResolveResult.Unavailable -> StreamValidationResult(
                        status = STATUS_UNAVAILABLE,
                        latencyMs = audioResolved.latencyMs,
                        failureReason = "Audio playlist unavailable: ${audioResolved.reason}"
                    )
                    else -> StreamValidationResult(
                        status = STATUS_UNAVAILABLE,
                        latencyMs = videoRes.latencyMs,
                        failureReason = "Audio playlist format unsupported"
                    )
                }
            }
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

        // Media playlist -> inspect segments and optional #EXT-X-MAP (fMP4 init segment)
        val firstSegment = lines.firstOrNull { !it.startsWith("#") }
        val extMapUri = lines.firstOrNull { it.startsWith("#EXT-X-MAP", ignoreCase = true) }
            ?.let { Regex("""URI\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1) }
        val targetSegment = firstSegment ?: extMapUri
            ?: return StreamValidationResult(STATUS_UNAVAILABLE, initialLatencyMs, "HLS playlist has no playable segments")
        val hasEncryptedKey = lines.any { it.startsWith("#EXT-X-KEY", ignoreCase = true) && !it.contains("METHOD=NONE", ignoreCase = true) }
        val segmentUrl = resolveRelativeUrl(playlistUrl, targetSegment)
        val primaryResult = probeMediaSegment(segmentUrl, initialLatencyMs, hasEncryptedKey, userAgent, referer)
        if (primaryResult.status != STATUS_WORKING && extMapUri != null && firstSegment != null) {
            val mapUrl = resolveRelativeUrl(playlistUrl, extMapUri)
            val mapResult = probeMediaSegment(mapUrl, initialLatencyMs, hasEncryptedKey, userAgent, referer)
            if (mapResult.status == STATUS_WORKING) return mapResult
        }
        return primaryResult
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
                val body = resp.body?.source()?.let { src ->
                    val maxBytes = 2L * 1024L * 1024L
                    src.request(maxBytes)
                    val len = minOf(src.buffer.size, maxBytes).toInt()
                    src.buffer.snapshot(len).utf8()
                }.orEmpty()
                if (!body.trimStart().startsWith("#EXTM3U", ignoreCase = true)) {
                    return StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Variant is not HLS #EXTM3U")
                }
                validateHlsPlaylist(resp.request.url.toString(), body, baseLatency, userAgent, referer, depth)
            }
        } catch (t: Throwable) {
            StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Variant fetch failed: ${t.message}")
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
        } catch (t: Throwable) {
            StreamValidationResult(STATUS_UNAVAILABLE, baseLatency, "Segment unreachable: ${t.message}")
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
            if (box == "ftyp" || box == "moof" || box == "moov" || box == "styp" ||
                box == "mdat" || box == "sidx" || box == "emsg"
            ) {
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
