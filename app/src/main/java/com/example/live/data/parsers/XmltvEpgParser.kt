package com.example.live.data.parsers

import android.util.Xml
import com.example.live.data.database.EpgProgrammeEntity
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class XmltvChannelInfo(
    val id: String,
    val displayName: String,
    val iconUrl: String?,
    val aliasNames: List<String> = emptyList()
)

data class XmltvParseResult(
    val channels: Map<String, XmltvChannelInfo>,
    val programmes: List<EpgProgrammeEntity>
)

object XmltvEpgParser {

    private val isoOffsetRegex = Regex("([+-]\\d{2}):(\\d{2})$")

    fun parse(
        inputStream: InputStream,
        minEndEpochMs: Long = 0L,
        maxProgrammes: Int = 25_000
    ): XmltvParseResult {
        val channels = LinkedHashMap<String, XmltvChannelInfo>()
        val programmes = ArrayList<EpgProgrammeEntity>()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(InputStreamReader(inputStream, Charsets.UTF_8))

        var currentChannelId: String? = null
        val currentChannelNames = ArrayList<String>(4)
        var currentChannelIcon: String? = null

        var progChannelId: String? = null
        var progStartMs = 0L
        var progEndMs = 0L
        var progTitle = ""
        var progSubTitle: String? = null
        var progDesc: String? = null
        var progCategory: String? = null
        var progIcon: String? = null
        var inProgramme = false
        var inChannel = false

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && programmes.size < maxProgrammes) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.lowercase(Locale.US)) {
                        "channel" -> {
                            inChannel = true
                            currentChannelId = parser.getAttributeValue(null, "id")?.trim()
                            currentChannelNames.clear()
                            currentChannelIcon = null
                        }
                        "display-name" -> if (inChannel) {
                            val text = runCatching { parser.nextText().trim() }.getOrNull()
                            if (!text.isNullOrBlank()) {
                                currentChannelNames.add(text)
                            }
                        }
                        "programme" -> {
                            inProgramme = true
                            progChannelId = parser.getAttributeValue(null, "channel")?.trim()
                            progStartMs = parseXmltvTimestamp(parser.getAttributeValue(null, "start"))
                            progEndMs = parseXmltvTimestamp(parser.getAttributeValue(null, "stop"))
                            progTitle = ""
                            progSubTitle = null
                            progDesc = null
                            progCategory = null
                            progIcon = null
                        }
                        "title" -> if (inProgramme && progTitle.isBlank()) {
                            progTitle = runCatching { parser.nextText().trim() }.getOrDefault("")
                        }
                        "sub-title" -> if (inProgramme && progSubTitle.isNullOrBlank()) {
                            progSubTitle = runCatching { parser.nextText().trim() }.getOrNull()
                        }
                        "desc" -> if (inProgramme && progDesc.isNullOrBlank()) {
                            progDesc = runCatching { parser.nextText().trim() }.getOrNull()
                        }
                        "category" -> if (inProgramme) {
                            val cat = runCatching { parser.nextText().trim() }.getOrNull()
                            if (!cat.isNullOrBlank()) {
                                progCategory = if (progCategory.isNullOrBlank()) cat else "$progCategory · $cat"
                            }
                        }
                        "icon" -> {
                            val src = parser.getAttributeValue(null, "src")?.trim()
                            if (!src.isNullOrBlank()) {
                                if (inChannel && currentChannelIcon.isNullOrBlank()) currentChannelIcon = src
                                if (inProgramme && progIcon.isNullOrBlank()) progIcon = src
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.lowercase(Locale.US)) {
                        "channel" -> {
                            val id = currentChannelId
                            if (!id.isNullOrBlank()) {
                                val primaryName = currentChannelNames.firstOrNull() ?: id
                                channels[id] = XmltvChannelInfo(
                                    id = id,
                                    displayName = primaryName,
                                    iconUrl = currentChannelIcon,
                                    aliasNames = currentChannelNames.distinct()
                                )
                            }
                            inChannel = false
                        }
                        "programme" -> {
                            val chId = progChannelId
                            if (!chId.isNullOrBlank() &&
                                progTitle.isNotBlank() &&
                                progStartMs > 0L &&
                                progEndMs > progStartMs &&
                                progEndMs >= minEndEpochMs
                            ) {
                                val info = channels[chId]
                                val displayName = info?.displayName ?: chId
                                val combinedDesc = listOfNotNull(
                                    progSubTitle?.takeIf { it.isNotBlank() },
                                    progDesc?.takeIf { it.isNotBlank() }
                                ).distinct().joinToString(" — ").ifBlank { null }
                                val isMatch = looksLikeFootballProgramme(progTitle, combinedDesc, progCategory)
                                programmes.add(
                                    EpgProgrammeEntity(
                                        id = "${chId}_${progStartMs}",
                                        channelEpgId = chId,
                                        channelDisplayName = displayName,
                                        title = progTitle,
                                        description = combinedDesc,
                                        category = progCategory,
                                        startEpochMs = progStartMs,
                                        endEpochMs = progEndMs,
                                        isFootballMatch = isMatch,
                                        iconUrl = progIcon
                                    )
                                )
                            }
                            inProgramme = false
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        return XmltvParseResult(channels, programmes)
    }

    fun parseXmltvTimestamp(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        var cleaned = raw.trim()
        if (cleaned.endsWith("Z", ignoreCase = true) && cleaned.contains("T")) {
            cleaned = cleaned.dropLast(1) + "+0000"
        } else if (cleaned.endsWith(" Z", ignoreCase = true) || cleaned.endsWith(" UTC", ignoreCase = true)) {
            cleaned = cleaned.substringBeforeLast(' ') + " +0000"
        }
        cleaned = isoOffsetRegex.replace(cleaned) { m -> "${m.groupValues[1]}${m.groupValues[2]}" }

        val formats = listOf(
            "yyyyMMddHHmmss Z",
            "yyyyMMddHHmmssZ",
            "yyyyMMddHHmm Z",
            "yyyyMMddHHmmZ",
            "yyyyMMddHHmmss",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss"
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    if (!pattern.contains("Z")) {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                }
                val parsed = sdf.parse(cleaned)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    private fun looksLikeFootballProgramme(title: String, desc: String?, cat: String?): Boolean {
        val text = "$title ${desc.orEmpty()} ${cat.orEmpty()}".lowercase(Locale.US)
        return text.contains(" vs ") ||
            text.contains(" v ") ||
            text.contains("ضد") ||
            text.contains("league") ||
            text.contains("champions") ||
            text.contains("europa") ||
            text.contains("football") ||
            text.contains("soccer") ||
            text.contains("دوري") ||
            text.contains("مباراة") ||
            text.contains("كأس") ||
            text.contains("كاس") ||
            text.contains("بطولة") ||
            text.contains("clasico") ||
            text.contains("derby")
    }
}
