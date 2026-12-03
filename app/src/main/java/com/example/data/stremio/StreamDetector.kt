package com.example.data.stremio

import com.example.data.model.MediaItem
import com.example.data.stremio.model.StremioStream
import java.util.Locale

enum class StreamFilterMode(val label: String) {
    RECOMMENDED("Detected"),
    FHD_1080P("1080p"),
    BLURAY("Blu-ray"),
    ARABIC("Arabic"),
    ALL("All")
}

data class DetectedStream(
    val stream: StremioStream,
    val displayTitle: String,
    val subtitle: String,
    val isInAppPlayable: Boolean,
    val isDirectHttp: Boolean,
    val isTorrent: Boolean,
    val isExactTitleMatch: Boolean,
    val is1080p: Boolean,
    val isBluRay: Boolean,
    val hasArabic: Boolean,
    val isCamOrJunk: Boolean,
    val isDeadZeroSeeds: Boolean,
    val seeders: Int,
    val badges: List<String>,
    val score: Int
)

object StreamDetector {

    private val camRegex = Regex("""\b(cam|hdcam|ts|telesync|hdts|telecine|tc|screener|scr|workprint)\b""", RegexOption.IGNORE_CASE)
    private val fhd1080Regex = Regex("""(1080p|1080i|\bfhd\b|\bfull.?hd\b)""", RegexOption.IGNORE_CASE)
    private val otherResRegex = Regex("""(2160p|\b4k\b|\buhd\b|720p|480p|360p)""", RegexOption.IGNORE_CASE)
    private val bluRayRegex = Regex("""(blu-?ray|bdrip|brrip|bd-?rip|remux|\bbd\b)""", RegexOption.IGNORE_CASE)
    private val arabicRegex = Regex("""(\barabic\b|\bara\b|[\[\(\.\s/_-]ar[\]\)\.\s/_-]|عربي|🇸🇦|\bmulti\b)""", RegexOption.IGNORE_CASE)
    private val seedersRegex = Regex("""👤\s*(\d+)""")
    private val fileSizeRegex = Regex("""💾\s*(\d+(?:\.\d+)?)\s*(GB|MB)""", RegexOption.IGNORE_CASE)
    private val yearRegex = Regex("""\b(19\d{2}|20\d{2})\b""")

    private val stopWords = setOf(
        "the", "a", "an", "and", "or", "of", "in", "on", "at", "to", "for", "with", "by", "from", "is"
    )

    fun analyze(stream: StremioStream, item: MediaItem): DetectedStream {
        val rawCombined = listOfNotNull(stream.name, stream.title, stream.description)
            .joinToString(" ")
            .trim()
        val normalizedText = rawCombined.lowercase(Locale.US)

        val isDirectHttp = !stream.url.isNullOrBlank()
        val isTorrent = stream.url.isNullOrBlank() && !stream.infoHash.isNullOrBlank()
        val isInAppPlayable = isDirectHttp || isTorrent

        val isCamOrJunk = camRegex.containsMatchIn(normalizedText)
        val is1080p = fhd1080Regex.containsMatchIn(normalizedText)
        val isBluRay = bluRayRegex.containsMatchIn(normalizedText)
        val hasArabic = arabicRegex.containsMatchIn(rawCombined)
        val seederMatch = seedersRegex.find(rawCombined)
        val hasExplicitSeederCount = seederMatch != null
        val seeders = seederMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val isDeadZeroSeeds = isTorrent && hasExplicitSeederCount && seeders == 0

        val isExactTitleMatch = matchesExactMedia(rawCombined, item, isDirectHttp)

        val isHeavy4kOrRemux = Regex("""(2160p|\b4k\b|\buhd\b|\bremux\b)""", RegexOption.IGNORE_CASE)
            .containsMatchIn(normalizedText)
        val sizeMatch = fileSizeRegex.find(rawCombined)
        val sizeGb = sizeMatch?.let { m ->
            val value = m.groupValues[1].toDoubleOrNull() ?: 0.0
            if (m.groupValues[2].equals("MB", ignoreCase = true)) value / 1024.0 else value
        }

        var score = 0
        if (isExactTitleMatch) score += 220
        if (isInAppPlayable) score += 100
        if (isDirectHttp) score += 350 // Instant startup & reliable HTTP streaming over P2P
        if (is1080p) score += 80
        if (isBluRay) score += 70
        if (hasArabic) score += 65
        if (isCamOrJunk) score -= 600
        if (isDeadZeroSeeds) score -= 1000
        if (isHeavy4kOrRemux && !isDirectHttp) score -= 80
        if (!isDirectHttp && sizeGb != null) {
            when {
                sizeGb in 0.2..4.5 -> score += 90
                sizeGb > 12.0 -> score -= 120
                sizeGb > 7.5 -> score -= 40
            }
        }
        if (!is1080p && otherResRegex.containsMatchIn(normalizedText)) score -= 15
        if (seeders >= 10) score += 45
        score += (seeders.coerceAtMost(250) / 4)

        val badges = buildList {
            if (is1080p) add("1080p")
            if (isBluRay) add("Blu-ray")
            if (hasArabic) add("Arabic")
            if (isExactTitleMatch && (is1080p || isBluRay || hasArabic)) add("Exact Match")
            if (isDirectHttp) add("Direct Play") else if (isTorrent) add("In-App Stream")
        }.distinct()

        val displayTitle = stream.title?.takeIf { it.isNotBlank() }
            ?: stream.description?.takeIf { it.isNotBlank() }
            ?: stream.name?.takeIf { it.isNotBlank() }
            ?: item.title

        val subtitle = buildString {
            val sourceName = stream.name?.replace("\n", " ")?.trim().orEmpty()
            if (sourceName.isNotBlank()) {
                append(sourceName)
            } else {
                append(if (isDirectHttp) "Beyond Direct" else "Beyond P2P")
            }
            if (seeders > 0) {
                append(" · $seeders peers")
            } else if (isDeadZeroSeeds) {
                append(" · 0 peers")
            }
        }

        return DetectedStream(
            stream = stream,
            displayTitle = displayTitle,
            subtitle = subtitle,
            isInAppPlayable = isInAppPlayable,
            isDirectHttp = isDirectHttp,
            isTorrent = isTorrent,
            isExactTitleMatch = isExactTitleMatch,
            is1080p = is1080p,
            isBluRay = isBluRay,
            hasArabic = hasArabic,
            isCamOrJunk = isCamOrJunk,
            isDeadZeroSeeds = isDeadZeroSeeds,
            seeders = seeders,
            badges = badges,
            score = score
        )
    }

    fun filterAndRank(
        streams: List<StremioStream>,
        item: MediaItem,
        mode: StreamFilterMode = StreamFilterMode.RECOMMENDED
    ): List<DetectedStream> {
        val analyzed = streams
            .map { analyze(it, item) }
            .filter { it.isInAppPlayable }
            .sortedByDescending { it.score }

        if (analyzed.isEmpty()) return emptyList()

        // Prefer active, non-zero-seeder sources whenever available
        val healthyPool = analyzed.filter { !it.isDeadZeroSeeds }.ifEmpty { analyzed }

        return when (mode) {
            StreamFilterMode.RECOMMENDED -> {
                val exactClean = healthyPool.filter { it.isExactTitleMatch && !it.isCamOrJunk }
                val pool = exactClean.ifEmpty { healthyPool.filter { !it.isCamOrJunk } }.ifEmpty { healthyPool }

                val preferred = pool.filter { d ->
                    (d.is1080p && d.isBluRay && d.hasArabic) ||
                        (d.is1080p && d.isBluRay) ||
                        (d.is1080p && d.hasArabic) ||
                        d.is1080p ||
                        d.hasArabic ||
                        d.isDirectHttp
                }
                if (preferred.isNotEmpty()) preferred else pool
            }
            StreamFilterMode.FHD_1080P -> {
                healthyPool.filter { it.is1080p && it.isExactTitleMatch && !it.isCamOrJunk }
                    .ifEmpty { healthyPool.filter { it.is1080p && !it.isCamOrJunk } }
            }
            StreamFilterMode.BLURAY -> {
                healthyPool.filter { it.isBluRay && it.isExactTitleMatch && !it.isCamOrJunk }
                    .ifEmpty { healthyPool.filter { it.isBluRay && !it.isCamOrJunk } }
            }
            StreamFilterMode.ARABIC -> {
                healthyPool.filter { it.hasArabic && it.isExactTitleMatch && !it.isCamOrJunk }
                    .ifEmpty { healthyPool.filter { it.hasArabic && !it.isCamOrJunk } }
            }
            StreamFilterMode.ALL -> healthyPool
        }
    }

    private fun matchesExactMedia(rawText: String, item: MediaItem, isDirectHttp: Boolean): Boolean {
        val cleanStream = rawText
            .replace('.', ' ')
            .replace('_', ' ')
            .replace('-', ' ')
            .lowercase(Locale.US)

        // Check TV episode mismatch first even on direct HTTP links
        val s = item.seasonNumber
        val e = item.episodeNumber
        if (s != null && e != null) {
            val epToken = "s${"%02d".format(s)}e${"%02d".format(e)}"
            val altToken = "${s}x${"%02d".format(e)}"
            val altTokenShort = "${s}x${e}"
            val anyEpTag = Regex("""\bs\d{1,2}e\d{1,3}\b""", RegexOption.IGNORE_CASE).find(cleanStream)
            if (anyEpTag != null &&
                !cleanStream.contains(epToken) &&
                !cleanStream.contains(altToken) &&
                !cleanStream.contains(altTokenShort)
            ) {
                return false
            }
        }

        // Direct HTTP add-ons (like WebStreamr) return server/quality labels (e.g. "WebStreamr | 1080p")
        // rather than scene release filenames; trust the IMDb/ID query unless it's clearly a scene release name.
        val looksLikeSceneFilename = Regex(
            """[._](1080p|720p|2160p|480p|bluray|bdrip|web[._-]?dl|webrip|hdtv|x264|x265|hevc)[._]""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(rawText)

        if (isDirectHttp && !looksLikeSceneFilename) {
            return true
        }

        val tokens = item.title
            .replace(':', ' ')
            .replace('-', ' ')
            .replace('\'', ' ')
            .lowercase(Locale.US)
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }

        val meaningful = tokens.filter { it.length > 1 && it !in stopWords }.ifEmpty { tokens }
        if (meaningful.isEmpty()) return true

        val wordCount = cleanStream.split(Regex("""\s+""")).count { it.length > 1 }
        if (wordCount <= 2 && isDirectHttp) return true

        val matchedCount = meaningful.count { word ->
            Regex("""\b${Regex.escape(word)}\b""").containsMatchIn(cleanStream)
        }
        val titleMatches = if (meaningful.size <= 2) {
            matchedCount == meaningful.size
        } else {
            matchedCount >= ((meaningful.size * 3 + 3) / 4)
        }

        if (!titleMatches) return false

        if (s != null && e != null) {
            val epToken = "s${"%02d".format(s)}e${"%02d".format(e)}"
            val altToken = "${s}x${"%02d".format(e)}"
            val altTokenShort = "${s}x${e}"
            val seasonPack = Regex("""\b(s${"%02d".format(s)}|season\s*$s)\b""", RegexOption.IGNORE_CASE)
            val anyEpTag = Regex("""\bs\d{1,2}e\d{1,3}\b""", RegexOption.IGNORE_CASE).find(cleanStream)
            if (anyEpTag != null) {
                return cleanStream.contains(epToken) || cleanStream.contains(altToken) || cleanStream.contains(altTokenShort)
            }
            if (seasonPack.containsMatchIn(cleanStream)) {
                return true
            }
        }

        val targetYear = yearRegex.find(item.year)?.value?.toIntOrNull()
        val streamYears = yearRegex.findAll(cleanStream).mapNotNull { it.value.toIntOrNull() }.toList()
        if (targetYear != null && streamYears.isNotEmpty()) {
            val closeYearMatch = streamYears.any { kotlin.math.abs(it - targetYear) <= 1 }
            if (!closeYearMatch) return false
        }

        return true
    }
}
