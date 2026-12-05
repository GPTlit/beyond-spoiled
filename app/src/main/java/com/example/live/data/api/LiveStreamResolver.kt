package com.example.live.data.api

import android.util.Base64
import com.example.live.data.models.LivePlaybackPreferences
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed class LiveStreamResolveResult {
    data class PlayableHls(
        val manifestUrl: String,
        val userAgent: String,
        val referer: String? = null,
        val origin: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val hasDisguisedJsSegments: Boolean = false,
        val latencyMs: Long = 0L
    ) : LiveStreamResolveResult()

    data class PlayableDash(
        val manifestUrl: String,
        val userAgent: String,
        val referer: String? = null,
        val origin: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val latencyMs: Long = 0L,
        val drmScheme: String? = null,
        val drmLicenseUrl: String? = null
    ) : LiveStreamResolveResult()

    data class PlayableDirect(
        val mediaUrl: String,
        val format: String,
        val userAgent: String,
        val referer: String? = null,
        val origin: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val latencyMs: Long = 0L
    ) : LiveStreamResolveResult()

    data class Unavailable(
        val reason: String,
        val latencyMs: Long = 0L
    ) : LiveStreamResolveResult()

    data class Unsupported(
        val reason: String
    ) : LiveStreamResolveResult()
}

sealed class ResolvedLivePlayback {
    data class Single(val primary: LiveStreamResolveResult) : ResolvedLivePlayback()
    data class SplitHlsAudioVideo(
        val video: LiveStreamResolveResult.PlayableHls,
        val audio: LiveStreamResolveResult.PlayableHls
    ) : ResolvedLivePlayback()
    data class Failed(val reason: String, val isUnsupported: Boolean = false) : ResolvedLivePlayback()
}

/**
 * Inspects live endpoint HTTP responses (status, headers, and actual payload signatures)
 * to distinguish direct HLS (#EXTM3U even on .html endpoints with .js media segments),
 * MPEG-DASH (<MPD), binary media streams, HTML wrapper pages containing embedded manifests,
 * and unavailable/unsupported pages without ever launching an external browser.
 */
class LiveStreamResolver(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    companion object {
        private const val MAX_HTML_EXTRACT_DEPTH = 2
        private const val MAX_SNIFF_BYTES = 256 * 1024L

        private val m3u8UrlRegex = Regex(
            """((?:https?:)?(?:\\/|/){2}[^\s"'<>\\]+?\.m3u8(?:[^\s"'<>\\]*)?)""",
            RegexOption.IGNORE_CASE
        )
        private val mpdUrlRegex = Regex(
            """((?:https?:)?(?:\\/|/){2}[^\s"'<>\\]+?\.mpd(?:[^\s"'<>\\]*)?)""",
            RegexOption.IGNORE_CASE
        )
        private val relativeManifestRegex = Regex(
            """["']([^"'<>\s]+?\.(?:m3u8|mpd)(?:\?[^"'<>\s]*)?)["']""",
            RegexOption.IGNORE_CASE
        )
        private val videoSourceTagRegex = Regex(
            """<(?:video|source)[^>]+src\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val jsStreamAssignRegex = Regex(
            """(?:hlsUrl|streamUrl|stream_url|playUrl|manifest|source|src|file)\s*[:=]\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val atobBase64Regex = Regex(
            """atob\s*\(\s*["']([A-Za-z0-9+/=]{12,})["']\s*\)""",
            RegexOption.IGNORE_CASE
        )
        private val metaRefreshRegex = Regex(
            """<meta[^>]+http-equiv\s*=\s*["']refresh["'][^>]+content\s*=\s*["'][^"']*url\s*=\s*([^"'\s>]+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val iframeSrcRegex = Regex(
            """<iframe[^>]+src\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
    }

    fun resolveForPlayback(
        streamUrl: String,
        audioStreamUrl: String? = null,
        userAgent: String? = null,
        referer: String? = null,
        headers: Map<String, String> = emptyMap()
    ): ResolvedLivePlayback {
        val primary = resolve(streamUrl, userAgent, referer, headers)
        return when {
            primary is LiveStreamResolveResult.Unsupported ->
                ResolvedLivePlayback.Failed(primary.reason, isUnsupported = true)
            primary is LiveStreamResolveResult.Unavailable ->
                ResolvedLivePlayback.Failed(primary.reason, isUnsupported = false)
            !audioStreamUrl.isNullOrBlank() && primary is LiveStreamResolveResult.PlayableHls -> {
                when (val audio = resolve(audioStreamUrl, primary.userAgent, primary.referer, primary.headers)) {
                    is LiveStreamResolveResult.PlayableHls ->
                        ResolvedLivePlayback.SplitHlsAudioVideo(primary, audio)
                    is LiveStreamResolveResult.Unavailable ->
                        ResolvedLivePlayback.Failed("Audio stream unavailable: ${audio.reason}")
                    is LiveStreamResolveResult.Unsupported ->
                        ResolvedLivePlayback.Failed("Audio stream unsupported: ${audio.reason}", isUnsupported = true)
                    else ->
                        ResolvedLivePlayback.Failed("MBC audio playlist is not a compatible HLS stream")
                }
            }
            else -> ResolvedLivePlayback.Single(primary)
        }
    }

    fun resolve(
        url: String,
        userAgent: String? = null,
        referer: String? = null,
        headers: Map<String, String> = emptyMap(),
        depth: Int = 0
    ): LiveStreamResolveResult {
        val rawTrimmed = url.trim()
        val pipeIdx = rawTrimmed.indexOf('|')
        val cleanUrl = if (pipeIdx > 0) rawTrimmed.substring(0, pipeIdx).trim() else rawTrimmed
        var drmScheme: String? = headers.entries.firstOrNull { it.key.equals("X-Beyond-Drm-Scheme", ignoreCase = true) }?.value
        var drmLicense: String? = headers.entries.firstOrNull { it.key.equals("X-Beyond-Drm-License", ignoreCase = true) }?.value
        if (pipeIdx > 0) {
            rawTrimmed.substring(pipeIdx + 1).split('&').forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val pk = pair.substring(0, eq).trim().lowercase(Locale.US)
                    val pv = pair.substring(eq + 1).trim()
                    when (pk) {
                        "drmscheme" -> if (pv.isNotBlank()) drmScheme = pv.lowercase(Locale.US)
                        "drmlicense" -> if (pv.isNotBlank()) drmLicense = pv
                    }
                }
            }
        }
        val lower = cleanUrl.lowercase(Locale.US)
        if (lower.startsWith("official://")) {
            return LiveStreamResolveResult.Unsupported("Metadata-only listing without direct stream URL")
        }
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return LiveStreamResolveResult.Unsupported("Unsupported stream scheme")
        }
        if (ArabicSportsCatalog.isBrowserOnlyHost(cleanUrl)) {
            return LiveStreamResolveResult.Unsupported("External web platform URL cannot play inside native ExoPlayer")
        }
        if (depth > MAX_HTML_EXTRACT_DEPTH) {
            return LiveStreamResolveResult.Unavailable("HTML wrapper redirect depth exceeded")
        }

        val effectiveUa = userAgent?.takeIf { it.isNotBlank() }
            ?: LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT
        val startMs = System.currentTimeMillis()
        val mergedHeaders = LinkedHashMap<String, String>().apply {
            headers.forEach { (k, v) ->
                if (!k.equals("User-Agent", ignoreCase = true) &&
                    !k.equals("X-Beyond-Drm-Scheme", ignoreCase = true) &&
                    !k.equals("X-Beyond-Drm-License", ignoreCase = true) &&
                    v.isNotBlank()
                ) {
                    put(k, v)
                }
            }
            if (!referer.isNullOrBlank() && keys.none { it.equals("Referer", ignoreCase = true) }) {
                put("Referer", referer)
            }
        }

        return try {
            val req = buildRequest(cleanUrl, effectiveUa, mergedHeaders)
            client.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    return LiveStreamResolveResult.Unavailable("HTTP ${resp.code}", latency)
                }

                val finalUrl = resp.request.url.toString()
                val contentType = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                val setCookies = resp.headers("Set-Cookie")
                    .mapNotNull { it.substringBefore(';').trim().takeIf(String::isNotBlank) }
                    .distinct()
                val nextHeaders = LinkedHashMap(mergedHeaders).apply {
                    if (setCookies.isNotEmpty()) {
                        val existingCookie = entries.firstOrNull { it.key.equals("Cookie", ignoreCase = true) }?.value
                        val combinedCookie = listOfNotNull(existingCookie, setCookies.joinToString("; "))
                            .filter { it.isNotBlank() }
                            .joinToString("; ")
                        if (combinedCookie.isNotBlank()) {
                            put("Cookie", combinedCookie)
                        }
                    }
                }

                val body = resp.body ?: return LiveStreamResolveResult.Unavailable("Empty response body", latency)
                val headBytes = body.source().let { src ->
                    src.request(MAX_SNIFF_BYTES)
                    val len = minOf(src.buffer.size, MAX_SNIFF_BYTES).toInt()
                    src.buffer.snapshot(len).toByteArray()
                }
                if (headBytes.isEmpty()) {
                    return LiveStreamResolveResult.Unavailable("Zero-byte response", latency)
                }

                val textHead = headBytes.toString(Charsets.UTF_8)
                val trimmedHead = textHead.trimStart()
                val lowerHead = trimmedHead.lowercase(Locale.US)

                // Direct #EXTM3U inspection FIRST regardless of .html extension or text/html header
                if (trimmedHead.startsWith("#EXTM3U", ignoreCase = true)) {
                    val hasJsSegments = trimmedHead.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .any { seg ->
                            val cleanSeg = seg.substringBefore('?').substringBefore('#').lowercase(Locale.US)
                            cleanSeg.endsWith(".js")
                        }
                    return LiveStreamResolveResult.PlayableHls(
                        manifestUrl = finalUrl,
                        userAgent = effectiveUa,
                        referer = referer,
                        origin = mergedHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value,
                        headers = nextHeaders,
                        hasDisguisedJsSegments = hasJsSegments,
                        latencyMs = latency
                    )
                }

                // Direct MPEG-DASH MPD check
                if (lowerHead.contains("<mpd") &&
                    (lowerHead.contains("period") || lowerHead.contains("adaptation") || contentType.contains("dash+xml"))
                ) {
                    return LiveStreamResolveResult.PlayableDash(
                        manifestUrl = finalUrl,
                        userAgent = effectiveUa,
                        referer = referer,
                        origin = mergedHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value,
                        headers = nextHeaders,
                        latencyMs = latency,
                        drmScheme = drmScheme,
                        drmLicenseUrl = drmLicense
                    )
                }

                // Direct binary MPEG-TS / fMP4 / FLV / ADTS check
                if (looksLikeBinaryMediaSegment(headBytes)) {
                    return LiveStreamResolveResult.PlayableDirect(
                        mediaUrl = finalUrl,
                        format = "TS",
                        userAgent = effectiveUa,
                        referer = referer,
                        origin = mergedHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value,
                        headers = nextHeaders,
                        latencyMs = latency
                    )
                }

                // HTML wrapper / redirect inspection
                val looksHtml = contentType.contains("text/html") ||
                    contentType.contains("application/xhtml") ||
                    lowerHead.startsWith("<!doctype") ||
                    lowerHead.startsWith("<html") ||
                    lowerHead.contains("<head>") ||
                    lowerHead.contains("<video") ||
                    lowerHead.contains("<iframe") ||
                    lowerHead.contains("<script")

                if (looksHtml) {
                    val candidates = extractStreamCandidatesFromHtml(finalUrl, textHead)
                    val pageOrigin = extractOrigin(finalUrl)
                    val wrapperHeaders = LinkedHashMap(nextHeaders).apply {
                        put("Referer", finalUrl)
                        if (!pageOrigin.isNullOrBlank()) {
                            put("Origin", pageOrigin)
                        }
                    }

                    for (cand in candidates) {
                        if (cand == finalUrl || cand == cleanUrl) continue
                        val resolved = resolve(
                            url = cand,
                            userAgent = effectiveUa,
                            referer = finalUrl,
                            headers = wrapperHeaders,
                            depth = depth + 1
                        )
                        if (resolved is LiveStreamResolveResult.PlayableHls ||
                            resolved is LiveStreamResolveResult.PlayableDash ||
                            resolved is LiveStreamResolveResult.PlayableDirect
                        ) {
                            return resolved
                        }
                    }
                    return LiveStreamResolveResult.Unavailable(
                        reason = "HTML page did not expose an accessible live stream",
                        latencyMs = latency
                    )
                }

                LiveStreamResolveResult.Unavailable(
                    reason = "Unrecognized stream format (${contentType.ifBlank { "unknown" }})",
                    latencyMs = latency
                )
            }
        } catch (t: Throwable) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            LiveStreamResolveResult.Unavailable(t.message ?: "Connection failed", latency)
        }
    }

    internal fun extractStreamCandidatesFromHtml(baseUrl: String, html: String): List<String> {
        val candidates = LinkedHashSet<String>()
        val unescapedHtml = html.replace("\\/", "/")

        fun addCandidate(raw: String?) {
            val cleaned = raw?.trim()
                ?.replace("&amp;", "&")
                ?.replace("\\/", "/")
                ?.takeIf { it.isNotBlank() && !it.startsWith("javascript:", ignoreCase = true) && !it.startsWith("data:", ignoreCase = true) }
                ?: return
            val normalized = when {
                cleaned.startsWith("//") -> "https:$cleaned"
                else -> resolveRelativeUrl(baseUrl, cleaned)
            }
            if (normalized.startsWith("http://", ignoreCase = true) || normalized.startsWith("https://", ignoreCase = true)) {
                candidates.add(normalized)
            }
        }

        // 1. Direct .m3u8 and .mpd matches (raw and JS-escaped)
        m3u8UrlRegex.findAll(unescapedHtml).forEach { addCandidate(it.groupValues.getOrNull(1)) }
        mpdUrlRegex.findAll(unescapedHtml).forEach { addCandidate(it.groupValues.getOrNull(1)) }
        relativeManifestRegex.findAll(unescapedHtml).forEach { addCandidate(it.groupValues.getOrNull(1)) }

        // 2. <video> / <source> tags
        videoSourceTagRegex.findAll(unescapedHtml).forEach { addCandidate(it.groupValues.getOrNull(1)) }

        // 3. Base64 atob("...") encoded URLs
        atobBase64Regex.findAll(html).forEach { match ->
            val b64 = match.groupValues.getOrNull(1).orEmpty()
            val decoded = runCatching {
                String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            }.getOrNull()
            if (!decoded.isNullOrBlank()) {
                m3u8UrlRegex.findAll(decoded.replace("\\/", "/")).forEach { addCandidate(it.groupValues.getOrNull(1)) }
                if (decoded.trim().startsWith("http", ignoreCase = true)) {
                    addCandidate(decoded.trim())
                }
            }
        }

        // 4. Common player config JS variable assignments
        jsStreamAssignRegex.findAll(unescapedHtml).forEach { match ->
            val candidate = match.groupValues.getOrNull(1).orEmpty()
            if (candidate.contains(".m3u8", ignoreCase = true) ||
                candidate.contains(".mpd", ignoreCase = true) ||
                candidate.contains("/hls", ignoreCase = true) ||
                candidate.contains("/live", ignoreCase = true)
            ) {
                addCandidate(candidate)
            }
        }

        // 5. Meta refresh / iframe wrapper hops
        metaRefreshRegex.findAll(html).forEach { addCandidate(it.groupValues.getOrNull(1)) }
        iframeSrcRegex.findAll(html).forEach { match ->
            val src = match.groupValues.getOrNull(1).orEmpty()
            val lowerSrc = src.lowercase(Locale.US)
            if (!lowerSrc.contains("doubleclick") &&
                !lowerSrc.contains("googlesyndication") &&
                !lowerSrc.contains("analytics")
            ) {
                addCandidate(src)
            }
        }

        return candidates.toList().take(8)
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

    internal fun extractOrigin(url: String): String? {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme ?: return null
            val host = uri.host ?: return null
            if (uri.port > 0) "$scheme://$host:${uri.port}" else "$scheme://$host"
        } catch (_: Exception) {
            null
        }
    }

    private fun buildRequest(
        url: String,
        userAgent: String,
        headers: Map<String, String>
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
        headers.forEach { (k, v) ->
            if (!k.equals("User-Agent", ignoreCase = true) && !k.equals("Accept", ignoreCase = true)) {
                builder.header(k, v)
            }
        }
        return builder.build()
    }
}
