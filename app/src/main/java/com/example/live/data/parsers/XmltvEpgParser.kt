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
    val iconUrl: String?
)

data class XmltvParseResult(
    val channels: Map<String, XmltvChannelInfo>,
    val programmes: List<EpgProgrammeEntity>
)

object XmltvEpgParser {

    fun parse(inputStream: InputStream): XmltvParseResult {
        val channels = LinkedHashMap<String, XmltvChannelInfo>()
        val programmes = ArrayList<EpgProgrammeEntity>()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(InputStreamReader(inputStream, Charsets.UTF_8))

        var currentChannelId: String? = null
        var currentChannelName: String? = null
        var currentChannelIcon: String? = null

        var progChannelId: String? = null
        var progStartMs = 0L
        var progEndMs = 0L
        var progTitle = ""
        var progDesc: String? = null
        var progCategory: String? = null
        var progIcon: String? = null
        var inProgramme = false
        var inChannel = false

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.lowercase(Locale.US)) {
                        "channel" -> {
                            inChannel = true
                            currentChannelId = parser.getAttributeValue(null, "id")?.trim()
                            currentChannelName = null
                            currentChannelIcon = null
                        }
                        "display-name" -> if (inChannel && currentChannelName.isNullOrBlank()) {
                            currentChannelName = runCatching { parser.nextText().trim() }.getOrNull()
                        }
                        "programme" -> {
                            inProgramme = true
                            progChannelId = parser.getAttributeValue(null, "channel")?.trim()
                            progStartMs = parseXmltvTimestamp(parser.getAttributeValue(null, "start"))
                            progEndMs = parseXmltvTimestamp(parser.getAttributeValue(null, "stop"))
                            progTitle = ""
                            progDesc = null
                            progCategory = null
                            progIcon = null
                        }
                        "title" -> if (inProgramme && progTitle.isBlank()) {
                            progTitle = runCatching { parser.nextText().trim() }.getOrDefault("")
                        }
                        "desc" -> if (inProgramme && progDesc.isNullOrBlank()) {
                            progDesc = runCatching { parser.nextText().trim() }.getOrNull()
                        }
                        "category" -> if (inProgramme && progCategory.isNullOrBlank()) {
                            progCategory = runCatching { parser.nextText().trim() }.getOrNull()
                        }
                        "icon" -> {
                            val src = parser.getAttributeValue(null, "src")?.trim()
                            if (!src.isNullOrBlank()) {
                                if (inChannel) currentChannelIcon = src
                                if (inProgramme) progIcon = src
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.lowercase(Locale.US)) {
                        "channel" -> {
                            val id = currentChannelId
                            if (!id.isNullOrBlank()) {
                                channels[id] = XmltvChannelInfo(
                                    id = id,
                                    displayName = currentChannelName ?: id,
                                    iconUrl = currentChannelIcon
                                )
                            }
                            inChannel = false
                        }
                        "programme" -> {
                            val chId = progChannelId
                            if (!chId.isNullOrBlank() && progTitle.isNotBlank() && progStartMs > 0L && progEndMs > progStartMs) {
                                val displayName = channels[chId]?.displayName ?: chId
                                val isMatch = looksLikeFootballProgramme(progTitle, progDesc, progCategory)
                                programmes.add(
                                    EpgProgrammeEntity(
                                        id = "${chId}_${progStartMs}",
                                        channelEpgId = chId,
                                        channelDisplayName = displayName,
                                        title = progTitle,
                                        description = progDesc,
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
        val cleaned = raw.trim()
        val formats = listOf(
            "yyyyMMddHHmmss Z",
            "yyyyMMddHHmmssZ",
            "yyyyMMddHHmm Z",
            "yyyyMMddHHmmss"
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
            text.contains("league") ||
            text.contains("champions") ||
            text.contains("football") ||
            text.contains("soccer") ||
            text.contains("دوري") ||
            text.contains("مباراة") ||
            text.contains("كأس")
    }
}
