package com.example.live.data.parsers

import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.LiveChannel
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale

object M3uParser {

    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    private val sportsKeywords = listOf(
        "sport", "sports", "رياض", "bein", "beinsport", "bein sport", "ssc", "espn",
        "sky sport", "tnt sport", "bt sport", "dazn", "arena", "alkass", "alkas",
        "ad sport", "ad-sport", "abu dhabi", "thmanyah", "thamanya", "aso sport", "falcone",
        "shahid", "premier", "fox sport", "cbs sport", "eurosport", "canal+", "eleven", "alwan", "ألوان"
    )

    private val footballKeywords = listOf(
        "football", "soccer", "كرة", "bein", "beinsport", "bein sport", "ssc",
        "thmanyah", "thamanya",
        "premier league", "la liga", "laliga", "champions", "bundesliga",
        "serie a", "ligue 1", "europa", "alkass", "alkas", "ad sport", "ad-sport",
        "koora", "kora", "gol", "match", "liga"
    )

    fun parse(
        inputStream: InputStream,
        providerId: String,
        sourceRepo: String = "M3U",
        defaultCountryCode: String? = null,
        defaultLanguageCode: String? = null
    ): List<LiveChannel> {
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
        return parseLines(
            lines = reader.lineSequence(),
            providerId = providerId,
            sourceRepo = sourceRepo,
            defaultCountryCode = defaultCountryCode,
            defaultLanguageCode = defaultLanguageCode
        )
    }

    fun parseText(
        content: String,
        providerId: String,
        sourceRepo: String = "M3U",
        defaultCountryCode: String? = null,
        defaultLanguageCode: String? = null
    ): List<LiveChannel> {
        return parseLines(
            lines = content.lineSequence(),
            providerId = providerId,
            sourceRepo = sourceRepo,
            defaultCountryCode = defaultCountryCode,
            defaultLanguageCode = defaultLanguageCode
        )
    }

    private fun parseLines(
        lines: Sequence<String>,
        providerId: String,
        sourceRepo: String,
        defaultCountryCode: String?,
        defaultLanguageCode: String?
    ): List<LiveChannel> {
        val result = ArrayList<LiveChannel>()
        var pendingName: String? = null
        var pendingTvgName: String? = null
        var pendingTvgId: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null
        var pendingCountry: String? = null
        var pendingLanguage: String? = null
        var pendingUserAgent: String? = null
        var pendingReferer: String? = null
        val pendingHeaders = mutableMapOf<String, String>()

        lines.forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> Unit
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    pendingName = null
                    pendingTvgName = null
                    pendingTvgId = null
                    pendingLogo = null
                    pendingGroup = null
                    pendingCountry = null
                    pendingLanguage = null
                    pendingUserAgent = null
                    pendingReferer = null
                    pendingHeaders.clear()

                    val commaIndex = findMetadataCommaIndex(line)
                    val metaPart = if (commaIndex >= 0) line.substring(0, commaIndex) else line
                    val titlePart = if (commaIndex >= 0) line.substring(commaIndex + 1).trim() else ""

                    val attrs = mutableMapOf<String, String>()
                    attrRegex.findAll(metaPart).forEach { match ->
                        attrs[match.groupValues[1].lowercase(Locale.US)] = match.groupValues[2].trim()
                    }

                    pendingTvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                    pendingLogo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                    pendingGroup = attrs["group-title"]?.takeIf { it.isNotBlank() }
                    pendingCountry = (attrs["tvg-country"] ?: attrs["country"])?.takeIf { it.isNotBlank() }
                    pendingLanguage = (attrs["tvg-language"] ?: attrs["language"])?.takeIf { it.isNotBlank() }
                    pendingUserAgent = attrs["user-agent"]?.takeIf { it.isNotBlank() }
                    pendingReferer = (attrs["http-referrer"] ?: attrs["referer"])?.takeIf { it.isNotBlank() }
                    pendingTvgName = attrs["tvg-name"]?.takeIf { it.isNotBlank() }
                    pendingName = titlePart.takeIf { it.isNotBlank() } ?: pendingTvgName
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val grp = line.substringAfter(':').trim()
                    if (grp.isNotBlank()) pendingGroup = grp
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':').trim()
                    when {
                        opt.startsWith("http-user-agent=", ignoreCase = true) ->
                            pendingUserAgent = opt.substringAfter('=').trim()
                        opt.startsWith("http-referrer=", ignoreCase = true) ->
                            pendingReferer = opt.substringAfter('=').trim()
                        opt.startsWith("http-origin=", ignoreCase = true) ->
                            pendingHeaders["Origin"] = opt.substringAfter('=').trim()
                    }
                }
                line.startsWith("#KODIPROP:", ignoreCase = true) -> {
                    val prop = line.substringAfter(':').trim()
                    if (prop.startsWith("inputstream.adaptive.stream_headers=", ignoreCase = true)) {
                        parseInlineHeaderQuery(prop.substringAfter('='), pendingHeaders)
                    }
                }
                !line.startsWith("#") -> {
                    val pipeIdx = line.indexOf('|')
                    val cleanUrl = (if (pipeIdx >= 0) line.substring(0, pipeIdx) else line).trim()
                    if (cleanUrl.startsWith("http://", ignoreCase = true) ||
                        cleanUrl.startsWith("https://", ignoreCase = true) ||
                        cleanUrl.startsWith("rtmp://", ignoreCase = true) ||
                        cleanUrl.startsWith("rtsp://", ignoreCase = true)
                    ) {
                        val mergedHeaders = pendingHeaders.toMutableMap()
                        if (pipeIdx >= 0) {
                            parseInlineHeaderQuery(line.substring(pipeIdx + 1), mergedHeaders)
                        }
                        val ua = pendingUserAgent ?: mergedHeaders.entries
                            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                        val ref = pendingReferer ?: mergedHeaders.entries
                            .firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value

                        val channelName = pendingName ?: "Channel ${result.size + 1}"
                        val originalName = when {
                            !pendingTvgName.isNullOrBlank() && !pendingTvgName.equals(channelName, ignoreCase = true) ->
                                pendingTvgName
                            ArabicSportsCatalog.containsArabicScript(channelName) -> channelName
                            else -> null
                        }
                        val explicitGroup = pendingGroup?.trim()?.takeIf {
                            it.isNotBlank() && !it.equals("Undefined", ignoreCase = true)
                        }
                        val rawCategory = explicitGroup ?: inferCategory(channelName)
                        val isSports = looksLikeSports(rawCategory, channelName)
                        val isFootball = looksLikeFootball(rawCategory, channelName)
                        val category = explicitGroup ?: ArabicSportsCatalog.inferChannelCategory(
                            name = channelName,
                            rawCategory = rawCategory,
                            isSports = isSports,
                            isFootball = isFootball
                        )
                        val countryCode = ArabicSportsCatalog.normalizeCountryCode(
                            raw = pendingCountry ?: defaultCountryCode,
                            tvgId = pendingTvgId,
                            category = rawCategory,
                            name = channelName
                        )
                        val languageCode = ArabicSportsCatalog.normalizeLanguageCode(
                            raw = pendingLanguage ?: defaultLanguageCode,
                            name = channelName,
                            originalName = originalName
                        )
                        val isArabic = ArabicSportsCatalog.detectIsArabic(
                            name = channelName,
                            originalName = originalName,
                            languageCode = languageCode,
                            countryCode = countryCode,
                            category = rawCategory,
                            tvgId = pendingTvgId
                        )
                        val finalLangCode = languageCode ?: if (isArabic) "ara" else null
                        val (streamFormat, playbackStatus) = ArabicSportsCatalog.classifyStreamUrl(cleanUrl)

                        result.add(
                            LiveChannel(
                                id = stableChannelId(providerId, cleanUrl, channelName),
                                providerId = providerId,
                                name = channelName,
                                originalName = originalName,
                                logoUrl = pendingLogo,
                                streamUrl = cleanUrl,
                                category = category,
                                countryCode = countryCode,
                                countryName = ArabicSportsCatalog.countryDisplayName(countryCode),
                                languageCode = finalLangCode,
                                languageName = ArabicSportsCatalog.languageDisplayName(finalLangCode),
                                streamFormat = streamFormat,
                                sourceRepo = sourceRepo,
                                playbackStatus = playbackStatus,
                                isArabic = isArabic,
                                tvgId = pendingTvgId,
                                isSports = isSports,
                                isFootball = isFootball,
                                userAgent = ua,
                                referer = ref,
                                headers = mergedHeaders.filterKeys {
                                    !it.equals("User-Agent", ignoreCase = true) &&
                                        !it.equals("Referer", ignoreCase = true)
                                }
                            )
                        )
                    }
                    pendingName = null
                    pendingTvgName = null
                    pendingTvgId = null
                    pendingLogo = null
                    pendingGroup = null
                    pendingCountry = null
                    pendingLanguage = null
                    pendingUserAgent = null
                    pendingReferer = null
                    pendingHeaders.clear()
                }
            }
        }
        return result
    }

    private fun findMetadataCommaIndex(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            val ch = line[i]
            if (ch == '"') inQuotes = !inQuotes
            else if (ch == ',' && !inQuotes) return i
        }
        return -1
    }

    private fun parseInlineHeaderQuery(query: String, target: MutableMap<String, String>) {
        query.split('&').forEach { pair ->
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val key = runCatching { URLDecoder.decode(pair.substring(0, eqIdx).trim(), "UTF-8") }
                    .getOrElse { pair.substring(0, eqIdx).trim() }
                val value = runCatching { URLDecoder.decode(pair.substring(eqIdx + 1).trim(), "UTF-8") }
                    .getOrElse { pair.substring(eqIdx + 1).trim() }
                if (key.isNotBlank() && value.isNotBlank()) {
                    target[key] = value
                }
            }
        }
    }

    fun looksLikeSports(category: String, channelName: String): Boolean {
        val text = "$category $channelName".lowercase(Locale.US)
        return sportsKeywords.any { text.contains(it) }
    }

    fun looksLikeFootball(category: String, channelName: String): Boolean {
        val text = "$category $channelName".lowercase(Locale.US)
        return footballKeywords.any { text.contains(it) }
    }

    private fun inferCategory(channelName: String): String {
        val lower = channelName.lowercase(Locale.US)
        return when {
            looksLikeFootball("", lower) -> "Football"
            looksLikeSports("", lower) -> "Sports"
            lower.contains("news") || lower.contains("cnn") || lower.contains("bbc") ||
                lower.contains("jazeera") || lower.contains("alarabiya") -> "News"
            lower.contains("movie") || lower.contains("cinema") || lower.contains("mbc") ||
                lower.contains("drama") -> "Entertainment"
            else -> "General"
        }
    }

    private fun stableChannelId(providerId: String, url: String, name: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$providerId|$url|$name".toByteArray())
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "ch_${providerId.take(10)}_$hex"
    }
}
