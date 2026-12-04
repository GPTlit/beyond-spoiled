package com.example.live.data.api

import android.util.JsonReader
import android.util.JsonToken
import com.example.BeyondApplication
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.io.InputStreamReader
import java.security.MessageDigest
import java.util.Locale

/**
 * Fetches publicly indexed free-to-air live TV & sports channels from the
 * public live TV directory.
 */
class PublicIptvOrgProvider(
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 15L,
        readTimeoutSec = 30L
    )
) {
    companion object {
        const val PUBLIC_PROVIDER_ID = "prov_public_iptv_org"
        const val PUBLIC_PROVIDER_NAME = "Public Live TV (iptv-org)"
        private const val CHANNELS_URL = "https://iptv-org.github.io/api/channels.json"
        private const val STREAMS_URL = "https://iptv-org.github.io/api/streams.json"
        private const val LOGOS_URL = "https://iptv-org.github.io/api/logos.json"
        private const val FULL_INDEX_M3U_URL = "https://iptv-org.github.io/iptv/index.m3u"
        private const val MAX_PUBLIC_CHANNELS = 25_000
    }

    internal data class ChannelMeta(
        val id: String,
        val name: String,
        val categories: List<String>,
        val country: String,
        val isNsfw: Boolean
    )

    internal data class StreamEntry(
        val channelId: String,
        val url: String,
        val userAgent: String?,
        val referrer: String?,
        val quality: String?
    )

    suspend fun fetchPublicChannels(): Result<List<LiveChannel>> = withContext(Dispatchers.IO) {
        try {
            coroutineScope {
                val semaphore = Semaphore(2)
                val channelsDeferred = async(Dispatchers.IO) { semaphore.withPermit { fetchChannelsMap() } }
                val logosDeferred = async(Dispatchers.IO) { semaphore.withPermit { fetchLogosMap() } }
                val streamsDeferred = async(Dispatchers.IO) { semaphore.withPermit { fetchStreamsList() } }
                val indexM3uDeferred = async(Dispatchers.IO) { semaphore.withPermit { fetchFullIndexM3u() } }

                val channelsMap = channelsDeferred.await()
                val logosMap = logosDeferred.await()
                val streamsList = streamsDeferred.await()
                val indexChannels = indexM3uDeferred.await()

                if (streamsList.isEmpty() && indexChannels.isEmpty()) {
                    return@coroutineScope Result.failure(IllegalStateException("No public streams returned by iptv-org API"))
                }

                val mergedApi = if (streamsList.isNotEmpty()) {
                    joinPublicDirectory(
                        channelsMap = channelsMap,
                        logosMap = logosMap,
                        streams = streamsList,
                        providerId = PUBLIC_PROVIDER_ID
                    )
                } else {
                    emptyList()
                }

                val seenUrls = mergedApi.mapTo(HashSet(mergedApi.size + indexChannels.size)) { it.streamUrl.trim() }
                val combined = ArrayList<LiveChannel>(mergedApi.size + indexChannels.size)
                combined.addAll(mergedApi)
                indexChannels.forEach { ch ->
                    val cleanUrl = ch.streamUrl.trim()
                    if (cleanUrl.startsWith("http", ignoreCase = true) && seenUrls.add(cleanUrl)) {
                        val enrichedLogo = ch.logoUrl?.takeIf { it.isNotBlank() } ?: ch.tvgId?.let { logosMap[it] }
                        val enrichedCategory = ArabicSportsCatalog.inferChannelCategory(
                            name = ch.name,
                            rawCategory = ch.category,
                            isSports = ch.isSports,
                            isFootball = ch.isFootball
                        )
                        combined.add(
                            ch.copy(
                                providerId = PUBLIC_PROVIDER_ID,
                                logoUrl = enrichedLogo,
                                category = enrichedCategory
                            )
                        )
                    }
                }

                Result.success(ArabicSportsCatalog.sortHighlightedChannels(combined).take(MAX_PUBLIC_CHANNELS))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun joinPublicDirectory(
        channelsMap: Map<String, ChannelMeta>,
        logosMap: Map<String, String>,
        streams: List<StreamEntry>,
        providerId: String = PUBLIC_PROVIDER_ID
    ): List<LiveChannel> {
        val seenUrls = HashSet<String>(streams.size)
        val result = ArrayList<LiveChannel>(minOf(streams.size, MAX_PUBLIC_CHANNELS))

        streams.forEach { stream ->
            if (!stream.url.startsWith("http", ignoreCase = true)) return@forEach
            if (!seenUrls.add(stream.url)) return@forEach

            val meta = channelsMap[stream.channelId]
            if (meta?.isNsfw == true) return@forEach

            val rawCategory = meta?.categories?.firstOrNull()?.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
            } ?: "General"

            val displayName = meta?.name?.takeIf { it.isNotBlank() }
                ?: stream.channelId.substringBefore(".").ifBlank { "Live TV" }

            val isSports = rawCategory.equals("Sports", ignoreCase = true) ||
                M3uParser.looksLikeSports(rawCategory, displayName)
            val isFootball = M3uParser.looksLikeFootball(rawCategory, displayName)
            val normalizedCategory = ArabicSportsCatalog.inferChannelCategory(
                name = displayName,
                rawCategory = rawCategory,
                isSports = isSports,
                isFootball = isFootball
            )

            val countryCode = ArabicSportsCatalog.normalizeCountryCode(
                raw = meta?.country,
                tvgId = stream.channelId,
                category = rawCategory,
                name = displayName
            )
            val isArabic = ArabicSportsCatalog.detectIsArabic(
                name = displayName,
                countryCode = countryCode,
                category = rawCategory,
                tvgId = stream.channelId
            )
            val langCode = if (isArabic) "ara" else null
            val (streamFormat, playbackStatus) = ArabicSportsCatalog.classifyStreamUrl(stream.url)

            result.add(
                LiveChannel(
                    id = stableId(providerId, stream.channelId, stream.url),
                    providerId = providerId,
                    name = displayName,
                    originalName = displayName.takeIf { ArabicSportsCatalog.containsArabicScript(it) },
                    logoUrl = logosMap[stream.channelId],
                    streamUrl = stream.url,
                    category = normalizedCategory,
                    countryCode = countryCode,
                    countryName = ArabicSportsCatalog.countryDisplayName(countryCode),
                    languageCode = langCode,
                    languageName = ArabicSportsCatalog.languageDisplayName(langCode),
                    streamFormat = streamFormat,
                    sourceRepo = GitHubIptvDiscoveryService.REPO_IPTV_ORG,
                    playbackStatus = playbackStatus,
                    isArabic = isArabic,
                    tvgId = stream.channelId.takeIf { it.isNotBlank() },
                    isSports = isSports,
                    isFootball = isFootball,
                    userAgent = stream.userAgent,
                    referer = stream.referrer
                )
            )
        }

        // Sort sports + highlighted first while keeping the complete global directory
        val sportsPool = result.filter { it.isFootball || it.isSports }
            .sortedWith(
                compareByDescending<LiveChannel> { ArabicSportsCatalog.isHighlightedArabicSports(it) }
                    .thenByDescending { it.isFootball }
                    .thenByDescending { !it.logoUrl.isNullOrBlank() }
                    .thenBy { it.name }
            )

        val sportsIds = sportsPool.mapTo(HashSet(sportsPool.size)) { it.id }

        val nonSportsPool = result.asSequence()
            .filter { !sportsIds.contains(it.id) }
            .sortedWith(
                compareByDescending<LiveChannel> {
                    ArabicSportsCatalog.isFamousNonSportsChannel(it.name, it.tvgId, it.category)
                }.thenByDescending { !it.logoUrl.isNullOrBlank() }
                    .thenByDescending {
                        it.category in listOf("Movies", "Entertainment", "Kids", "News", "Documentary")
                    }
                    .thenBy { it.name }
            )
            .toList()

        return ArabicSportsCatalog.sortHighlightedChannels((sportsPool + nonSportsPool).take(MAX_PUBLIC_CHANNELS))
    }

    private fun fetchFullIndexM3u(): List<LiveChannel> {
        return try {
            val req = Request.Builder()
                .url(FULL_INDEX_M3U_URL)
                .header("Accept", "audio/x-mpegurl, text/plain, */*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val stream = resp.body?.byteStream() ?: return emptyList()
                M3uParser.parse(stream, PUBLIC_PROVIDER_ID, sourceRepo = GitHubIptvDiscoveryService.REPO_IPTV_ORG)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchChannelsMap(): Map<String, ChannelMeta> {
        val req = Request.Builder().url(CHANNELS_URL).header("Accept", "application/json").build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyMap()
            val body = resp.body?.byteStream() ?: return emptyMap()
            parseChannelsStream(body)
        }
    }

    private fun fetchLogosMap(): Map<String, String> {
        val req = Request.Builder().url(LOGOS_URL).header("Accept", "application/json").build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyMap()
            val body = resp.body?.byteStream() ?: return emptyMap()
            parseLogosStream(body)
        }
    }

    private fun fetchStreamsList(): List<StreamEntry> {
        val req = Request.Builder().url(STREAMS_URL).header("Accept", "application/json").build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.byteStream() ?: return emptyList()
            parseStreamsJsonStream(body)
        }
    }

    internal fun parseChannelsStream(input: InputStream): Map<String, ChannelMeta> {
        val map = HashMap<String, ChannelMeta>(4096)
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            if (reader.peek() != JsonToken.BEGIN_ARRAY) return map
            reader.beginArray()
            while (reader.hasNext()) {
                var id = ""
                var name = ""
                var country = ""
                var isNsfw = false
                val cats = mutableListOf<String>()

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "id" -> id = reader.nextStringOrEmpty()
                        "name" -> name = reader.nextStringOrEmpty()
                        "country" -> country = reader.nextStringOrEmpty()
                        "is_nsfw" -> isNsfw = reader.nextBooleanOrFalse()
                        "categories" -> {
                            if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val c = reader.nextStringOrEmpty()
                                    if (c.isNotBlank()) cats.add(c)
                                }
                                reader.endArray()
                            } else {
                                reader.skipValue()
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (id.isNotBlank()) {
                    map[id] = ChannelMeta(id, name, cats, country, isNsfw)
                }
            }
            reader.endArray()
        }
        return map
    }

    internal fun parseLogosStream(input: InputStream): Map<String, String> {
        val map = HashMap<String, String>(4096)
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            if (reader.peek() != JsonToken.BEGIN_ARRAY) return map
            reader.beginArray()
            while (reader.hasNext()) {
                var channel = ""
                var url = ""
                var inUse = false
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "channel" -> channel = reader.nextStringOrEmpty()
                        "url" -> url = reader.nextStringOrEmpty()
                        "in_use" -> inUse = reader.nextBooleanOrFalse()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (channel.isNotBlank() && url.isNotBlank() && (inUse || !map.containsKey(channel))) {
                    map[channel] = url
                }
            }
            reader.endArray()
        }
        return map
    }

    internal fun parseStreamsJsonStream(input: InputStream): List<StreamEntry> {
        val list = ArrayList<StreamEntry>(4096)
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            if (reader.peek() != JsonToken.BEGIN_ARRAY) return list
            reader.beginArray()
            while (reader.hasNext()) {
                var channel = ""
                var url = ""
                var ua: String? = null
                var ref: String? = null
                var quality: String? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "channel" -> channel = reader.nextStringOrEmpty()
                        "url" -> url = reader.nextStringOrEmpty()
                        "user_agent" -> ua = reader.nextStringOrNull()
                        "referrer" -> ref = reader.nextStringOrNull()
                        "quality" -> quality = reader.nextStringOrNull()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (channel.isNotBlank() && url.isNotBlank()) {
                    list.add(StreamEntry(channel, url, ua, ref, quality))
                }
            }
            reader.endArray()
        }
        return list
    }

    private fun JsonReader.nextStringOrEmpty(): String {
        return if (peek() == JsonToken.NULL) {
            nextNull()
            ""
        } else if (peek() == JsonToken.STRING) {
            nextString()
        } else {
            skipValue()
            ""
        }
    }

    private fun JsonReader.nextStringOrNull(): String? {
        return if (peek() == JsonToken.NULL) {
            nextNull()
            null
        } else if (peek() == JsonToken.STRING) {
            nextString().takeIf { it.isNotBlank() }
        } else {
            skipValue()
            null
        }
    }

    private fun JsonReader.nextBooleanOrFalse(): Boolean {
        return if (peek() == JsonToken.BOOLEAN) {
            nextBoolean()
        } else {
            skipValue()
            false
        }
    }

    private fun stableId(providerId: String, channelId: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$providerId|$channelId|$url".toByteArray())
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "ch_pub_$hex"
    }
}
