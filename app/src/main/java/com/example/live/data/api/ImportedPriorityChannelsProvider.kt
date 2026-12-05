package com.example.live.data.api

import android.content.Context
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.M3uParser

data class ImportedPriorityChannelSpec(
    val rank: Int,
    val id: String,
    val canonicalId: String,
    val displayName: String,
    val originalName: String?,
    val groupTitle: String,
    val category: String,
    val countryCode: String,
    val languageCode: String,
    val isArabic: Boolean,
    val epgTvgId: String,
    val streamUrl: String
)

object ImportedPriorityChannelsProvider {
    const val PROVIDER_ID = "prov_beyond_priority_imported"
    const val PROVIDER_NAME = "Beyond Priority Sports"
    const val SOURCE_REPO = "Beyond Priority Channels"
    const val ASSET_FILENAME = "beyond-discovered-channels.m3u"

    val prioritySpecs: List<ImportedPriorityChannelSpec> = listOf(
        ImportedPriorityChannelSpec(
            rank = 1,
            id = "ch_priority_bein_sports_1",
            canonicalId = "bein_sports_1",
            displayName = "beIN SPORTS 1 HD",
            originalName = "بي إن سبورتس 1",
            groupTitle = "beIN SPORTS",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "beINSPORTS1.qa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/qa/bein/bein_sport_1_hd/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 2,
            id = "ch_priority_bein_sports_2",
            canonicalId = "bein_sports_2",
            displayName = "beIN SPORTS 2 HD",
            originalName = "بي إن سبورتس 2",
            groupTitle = "beIN SPORTS",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "beINSPORTS2.qa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/qa/bein/bein_sport_2_hd/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 3,
            id = "ch_priority_bein_sports_3",
            canonicalId = "bein_sports_3",
            displayName = "beIN SPORTS 3 HD",
            originalName = "بي إن سبورتس 3",
            groupTitle = "beIN SPORTS",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "beINSPORTS3.qa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/qa/bein/bein_sport_3_hd/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 4,
            id = "ch_priority_bein_sports_4",
            canonicalId = "bein_sports_4",
            displayName = "beIN SPORTS 4 HD",
            originalName = "بي إن سبورتس 4",
            groupTitle = "beIN SPORTS",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "beINSPORTS4.qa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/qa/bein/bein_sport_4_hd/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 5,
            id = "ch_priority_bein_sports_5",
            canonicalId = "bein_sports_5",
            displayName = "beIN SPORTS 5 HD",
            originalName = "بي إن سبورتس 5",
            groupTitle = "beIN SPORTS",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "beINSPORTS5.qa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/qa/bein/bein_sport_5_hd/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 6,
            id = "ch_priority_bein_sports_6",
            canonicalId = "bein_sports_6",
            displayName = "beIN SPORTS 6 HD",
            originalName = "بي إن سبورتس 6",
            groupTitle = "beIN SPORTS",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "beINSPORTS6.qa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/qa/bein/bein_sport_6_hd/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 7,
            id = "ch_priority_bein_sports_7",
            canonicalId = "bein_sports_7",
            displayName = "beIN SPORTS 7 HD",
            originalName = "بي إن سبورتس 7",
            groupTitle = "beIN SPORTS",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "beINSPORTS7.qa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/qa/bein/bein_sport_7_hd/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 8,
            id = "ch_priority_thamanya_1",
            canonicalId = "thmanyah_1",
            displayName = "Thamanya 1",
            originalName = "ثمانية 1",
            groupTitle = "Thamanya",
            category = "Football",
            countryCode = "SA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "Thmanyah1.sa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/sa/thamanya/thamanya_1hevc/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 9,
            id = "ch_priority_thamanya_2",
            canonicalId = "thmanyah_2",
            displayName = "Thamanya 2",
            originalName = "ثمانية 2",
            groupTitle = "Thamanya",
            category = "Football",
            countryCode = "SA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "Thmanyah2.sa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/sa/thamanya/thamanya_2hevc/index.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 10,
            id = "ch_priority_thamanya_3",
            canonicalId = "thmanyah_3",
            displayName = "Thamanya 3",
            originalName = "ثمانية 3",
            groupTitle = "Thamanya",
            category = "Football",
            countryCode = "SA",
            languageCode = "ara",
            isArabic = true,
            epgTvgId = "Thmanyah3.sa",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ar/sa/thamanya/thamanya_3hevc/tracks-v1/index.fmp4.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 11,
            id = "ch_priority_aso_sport",
            canonicalId = "aso_sport",
            displayName = "ASO Sport",
            originalName = null,
            groupTitle = "Sports",
            category = "Sports",
            countryCode = "IQ",
            languageCode = "kur",
            isArabic = false,
            epgTvgId = "ASOSport.iq",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ku/ku/unit/aso_sport/tracks-v1a1/mono.ts.m3u8"
        ),
        ImportedPriorityChannelSpec(
            rank = 12,
            id = "ch_priority_falcone_1",
            canonicalId = "falcone_1",
            displayName = "Falcone 1",
            originalName = "Falcone 1 (unidentified)",
            groupTitle = "Sports",
            category = "Sports",
            countryCode = "IQ",
            languageCode = "kur",
            isArabic = false,
            epgTvgId = "Falcone1.iq",
            streamUrl = "http://dzfwdsyttejhrryw4t.freedynamicdns.net/live/ku/ku/unit/falcone_1/tracks-v1a1/mono.ts.m3u8"
        )
    )

    private val specByStreamUrl: Map<String, ImportedPriorityChannelSpec> =
        prioritySpecs.associateBy { it.streamUrl }

    private val specByCanonicalId: Map<String, ImportedPriorityChannelSpec> =
        prioritySpecs.associateBy { it.canonicalId }

    private val prioritySpecIds: Set<String> =
        prioritySpecs.map { it.id }.toSet()

    fun loadChannels(context: Context? = null): List<LiveChannel> {
        val parsedFromAsset = if (context != null) {
            runCatching {
                context.assets.open(ASSET_FILENAME).use { stream ->
                    M3uParser.parse(stream, PROVIDER_ID, sourceRepo = SOURCE_REPO)
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return buildChannelsFromParsed(parsedFromAsset)
    }

    internal fun loadChannelsFromStream(stream: java.io.InputStream?): List<LiveChannel> {
        val parsed = if (stream != null) {
            runCatching {
                stream.use { M3uParser.parse(it, PROVIDER_ID, sourceRepo = SOURCE_REPO) }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return buildChannelsFromParsed(parsed)
    }

    private fun buildChannelsFromParsed(parsedFromAsset: List<LiveChannel>): List<LiveChannel> {

        val parsedByUrl = parsedFromAsset.associateBy { it.streamUrl.trim() }
        val coreChannels = prioritySpecs.map { spec ->
            val parsed = parsedByUrl[spec.streamUrl]
            val (_, initialStatus) = ArabicSportsCatalog.classifyStreamUrl(spec.streamUrl)
            LiveChannel(
                id = spec.id,
                providerId = PROVIDER_ID,
                name = spec.displayName,
                originalName = spec.originalName ?: parsed?.originalName,
                logoUrl = parsed?.logoUrl,
                streamUrl = parsed?.streamUrl ?: spec.streamUrl,
                category = spec.category,
                countryCode = spec.countryCode,
                countryName = ArabicSportsCatalog.countryDisplayName(spec.countryCode),
                languageCode = spec.languageCode,
                languageName = ArabicSportsCatalog.languageDisplayName(spec.languageCode),
                streamFormat = parsed?.streamFormat ?: "HLS",
                sourceRepo = SOURCE_REPO,
                playbackStatus = initialStatus,
                isArabic = spec.isArabic,
                tvgId = spec.epgTvgId,
                isSports = true,
                isFootball = true
            )
        }

        // Preserve any extra/custom channels the user adds to assets/beyond-discovered-channels.m3u
        val seenUrls = prioritySpecs.mapTo(HashSet(parsedFromAsset.size + prioritySpecs.size)) { it.streamUrl.trim() }
        val extraChannels = parsedFromAsset.mapNotNull { parsed ->
            val cleanUrl = parsed.streamUrl.trim()
            if (cleanUrl.isBlank() || !seenUrls.add(cleanUrl)) return@mapNotNull null
            val (streamFormat, initialStatus) = ArabicSportsCatalog.classifyStreamUrl(cleanUrl)
            val inferredCategory = ArabicSportsCatalog.inferChannelCategory(
                name = parsed.name,
                rawCategory = parsed.category,
                isSports = parsed.isSports,
                isFootball = parsed.isFootball
            )
            parsed.copy(
                id = stableAssetChannelId(cleanUrl),
                providerId = PROVIDER_ID,
                streamUrl = cleanUrl,
                category = inferredCategory,
                countryName = parsed.countryName ?: ArabicSportsCatalog.countryDisplayName(parsed.countryCode),
                languageName = parsed.languageName ?: ArabicSportsCatalog.languageDisplayName(parsed.languageCode),
                streamFormat = streamFormat,
                sourceRepo = SOURCE_REPO,
                playbackStatus = initialStatus
            )
        }

        return coreChannels + extraChannels
    }

    private fun stableAssetChannelId(streamUrl: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(streamUrl.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "ch_asset_$hex"
    }

    fun isExtraAssetChannel(channel: LiveChannel): Boolean {
        return channel.providerId == PROVIDER_ID && channel.id.startsWith("ch_asset_")
    }

    fun rankFor(channel: LiveChannel): Int {
        specByStreamUrl[channel.streamUrl]?.let { return it.rank }
        if (channel.providerId == PROVIDER_ID && channel.id in prioritySpecIds) {
            val key = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
            specByCanonicalId[key]?.let { return it.rank }
        }
        return Int.MAX_VALUE
    }

    fun isImportedPriorityChannel(channel: LiveChannel): Boolean {
        return channel.id in prioritySpecIds || specByStreamUrl.containsKey(channel.streamUrl)
    }

    fun isKnownPriorityUrl(url: String): Boolean {
        return specByStreamUrl.containsKey(url.trim())
    }

    fun canonicalRankIfMatchesImportedNameOrUrl(channel: LiveChannel): Int {
        specByStreamUrl[channel.streamUrl]?.let { return it.rank }
        if (channel.providerId == PROVIDER_ID && channel.id in prioritySpecIds) {
            val key = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
            specByCanonicalId[key]?.let { return it.rank }
        }
        return Int.MAX_VALUE
    }
}
