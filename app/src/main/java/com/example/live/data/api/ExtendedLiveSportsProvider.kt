package com.example.live.data.api

import com.example.live.data.models.LiveChannel

data class ExtendedLiveChannelSpec(
    val rank: Int,
    val id: String,
    val canonicalId: String,
    val displayName: String,
    val originalName: String?,
    val category: String,
    val countryCode: String,
    val languageCode: String,
    val isArabic: Boolean,
    val isSports: Boolean,
    val isFootball: Boolean,
    val epgTvgId: String,
    val streamUrl: String,
    val audioStreamUrl: String? = null
)

object ExtendedLiveSportsProvider {
    const val PROVIDER_ID = "prov_beyond_live_sports_pack"
    const val PROVIDER_NAME = "Beyond Live Sports & Kids Pack"
    const val SOURCE_REPO = "Beyond Live Pack"

    val channelSpecs: List<ExtendedLiveChannelSpec> = listOf(
        ExtendedLiveChannelSpec(
            rank = 13,
            id = "ch_live_bein_extra_1",
            canonicalId = "bein_sports_extra_1",
            displayName = "beIN SPORTS EXTRA 1",
            originalName = "بي إن سبورتس إكسترا 1",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA1.qa",
            streamUrl = "https://max11.maxdatawordsonline.shop/adashnorm/ktivghupkmsh/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 14,
            id = "ch_live_bein_extra_2",
            canonicalId = "bein_sports_extra_2",
            displayName = "beIN SPORTS EXTRA 2",
            originalName = "بي إن سبورتس إكسترا 2",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA2.qa",
            streamUrl = "https://max11.maxdatawordsonline.shop/adashnorm/uzcuniiknmfc/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 15,
            id = "ch_live_bein_extra_3",
            canonicalId = "bein_sports_extra_3",
            displayName = "beIN SPORTS EXTRA 3",
            originalName = "بي إن سبورتس إكسترا 3",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA3.qa",
            streamUrl = "https://max11.maxdatawordsonline.shop/adashnorm/thpegnlkxtka/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 16,
            id = "ch_live_bein_extra_4",
            canonicalId = "bein_sports_extra_4",
            displayName = "beIN SPORTS EXTRA 4",
            originalName = "بي إن سبورتس إكسترا 4",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA4.qa",
            streamUrl = "https://max11.maxdatawords.shop/adashnorm/bfuqnkxeolva/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 17,
            id = "ch_live_bein_extra_5",
            canonicalId = "bein_sports_extra_5",
            displayName = "beIN SPORTS EXTRA 5",
            originalName = "بي إن سبورتس إكسترا 5",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA5.qa",
            streamUrl = "https://max11.maxdatawords.shop/adashnorm/omxpcerlfwzo/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 18,
            id = "ch_live_bein_extra_6",
            canonicalId = "bein_sports_extra_6",
            displayName = "beIN SPORTS EXTRA 6",
            originalName = "بي إن سبورتس إكسترا 6",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA6.qa",
            streamUrl = "https://max11.maxdatawordsonline.shop/adashnorm/czdkpfmhltdy/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 19,
            id = "ch_live_bein_extra_7",
            canonicalId = "bein_sports_extra_7",
            displayName = "beIN SPORTS EXTRA 7",
            originalName = "بي إن سبورتس إكسترا 7",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA7.qa",
            streamUrl = "https://max11.maxdatawordsonline.shop/adashnorm/hrvngvsjjhff/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 20,
            id = "ch_live_bein_extra_8",
            canonicalId = "bein_sports_extra_8",
            displayName = "beIN SPORTS EXTRA 8",
            originalName = "بي إن سبورتس إكسترا 8",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA8.qa",
            streamUrl = "https://max11.maxdatawords.shop/adashnorm/vxykkknymwab/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 21,
            id = "ch_live_bein_extra_9",
            canonicalId = "bein_sports_extra_9",
            displayName = "beIN SPORTS EXTRA 9",
            originalName = "بي إن سبورتس إكسترا 9",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTSEXTRA9.qa",
            streamUrl = "https://max11.maxdatawords.shop/adashnorm/haawgyonlgpx/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 22,
            id = "ch_live_bein_sports_8",
            canonicalId = "bein_sports_8",
            displayName = "beIN SPORTS 8",
            originalName = "بي إن سبورتس 8",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTS8.qa",
            streamUrl = "https://aid8.aidatacenter.cyou/sd/qkznbxmwbwjz/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 23,
            id = "ch_live_bein_sports_9",
            canonicalId = "bein_sports_9",
            displayName = "beIN SPORTS 9",
            originalName = "بي إن سبورتس 9",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINSPORTS9.qa",
            streamUrl = "https://max9.maxdataandroid.shop/malasp2/aflmsvizmrlb/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 24,
            id = "ch_live_bein_max_1",
            canonicalId = "bein_max_1",
            displayName = "beIN MAX 1",
            originalName = "بي إن ماكس 1",
            category = "Football",
            countryCode = "QA",
            languageCode = "ara",
            isArabic = true,
            isSports = true,
            isFootball = true,
            epgTvgId = "beINMAX1.qa",
            streamUrl = "https://max11.maxpcioscontent.shop/pages/tozqlxmphvos/index.html"
        ),
        ExtendedLiveChannelSpec(
            rank = 25,
            id = "ch_live_mbc_3_usa",
            canonicalId = "mbc_3",
            displayName = "MBC 3 USA",
            originalName = "إم بي سي 3",
            category = "Kids",
            countryCode = "US",
            languageCode = "ara",
            isArabic = true,
            isSports = false,
            isFootball = false,
            epgTvgId = "MBC3.us",
            streamUrl = "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-3-usa/5d58265a862a476dc7f97694addb5ded/manifest/video/1080p2400kbps/video.m3u8",
            audioStreamUrl = "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-3-usa/5d58265a862a476dc7f97694addb5ded/manifest/audio1/192kbps/audio.m3u8"
        )
    )

    private val specByStreamUrl: Map<String, ExtendedLiveChannelSpec> =
        channelSpecs.associateBy { it.streamUrl }

    private val sportsCanonicalRank: Map<String, Int> =
        channelSpecs.filter { it.isSports && it.rank != Int.MAX_VALUE }.associate { it.canonicalId to it.rank }

    private val priorityCanonicalRank: Map<String, Int> =
        channelSpecs.associate { it.canonicalId to it.rank }

    fun loadChannels(): List<LiveChannel> {
        return channelSpecs.map { spec ->
            LiveChannel(
                id = spec.id,
                providerId = PROVIDER_ID,
                name = spec.displayName,
                originalName = spec.originalName,
                logoUrl = null,
                streamUrl = spec.streamUrl,
                audioStreamUrl = spec.audioStreamUrl,
                category = spec.category,
                countryCode = spec.countryCode,
                countryName = ArabicSportsCatalog.countryDisplayName(spec.countryCode),
                languageCode = spec.languageCode,
                languageName = ArabicSportsCatalog.languageDisplayName(spec.languageCode),
                streamFormat = "HLS",
                sourceRepo = SOURCE_REPO,
                playbackStatus = ArabicSportsCatalog.STATUS_UNVERIFIED,
                isArabic = spec.isArabic,
                tvgId = spec.epgTvgId,
                isSports = spec.isSports,
                isFootball = spec.isFootball
            )
        }
    }

    fun isKnownLiveUrl(url: String): Boolean = specByStreamUrl.containsKey(url.trim())

    fun isExtendedSportsChannel(channel: LiveChannel): Boolean {
        if (channel.providerId == PROVIDER_ID && (channel.isSports || channel.isFootball)) return true
        val spec = specByStreamUrl[channel.streamUrl]
        return spec != null && spec.isSports
    }

    fun isExtendedPriorityChannel(channel: LiveChannel): Boolean {
        if (channel.providerId == PROVIDER_ID) return true
        return specByStreamUrl.containsKey(channel.streamUrl)
    }

    fun sportsRankFor(channel: LiveChannel): Int {
        specByStreamUrl[channel.streamUrl]?.let { if (it.isSports) return it.rank }
        if (channel.providerId == PROVIDER_ID && (channel.isSports || channel.isFootball)) {
            val key = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
            sportsCanonicalRank[key]?.let { return it }
        }
        return Int.MAX_VALUE
    }

    fun priorityRankFor(channel: LiveChannel): Int {
        specByStreamUrl[channel.streamUrl]?.let { return it.rank }
        if (channel.providerId == PROVIDER_ID) {
            val key = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
            priorityCanonicalRank[key]?.let { return it }
        }
        return Int.MAX_VALUE
    }
}
