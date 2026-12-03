package com.example.live.data.api

import com.example.live.data.database.UnifiedChannelEntity
import com.example.live.data.models.LiveChannel
import java.util.Locale

data class OfficialBeinChannelSpec(
    val canonicalId: String,
    val displayName: String,
    val arabicName: String,
    val epgChannelId: String,
    val isFreeToAir: Boolean,
    val officialWatchUrl: String,
    val priorityRank: Int
)

object ArabicSportsCatalog {

    const val BEIN_CONNECT_MENA_URL = "https://connect.bein.com/"
    const val BEIN_SPORTS_NEWS_WATCH_URL = "https://www.bein.com/en/bein-sports-news/"
    const val MAURITANIA_ELIGIBILITY_NOTE =
        "Official beIN CONNECT MENA & Mauritania portal (beIN SPORTS NEWS FTA + encrypted beIN SPORTS 1–9 require active beIN subscription)"

    private val nonWordRegex = Regex("[^\\p{L}\\p{N} ]+")
    private val multiSpaceRegex = Regex("\\s+")
    private val digitBoundaryRegexes: Map<Int, Regex> = (1..9).associateWith { n -> Regex("\\b$n\\b") }

    val officialBeinChannels: List<OfficialBeinChannelSpec> = buildList {
        add(
            OfficialBeinChannelSpec(
                canonicalId = "bein_sports_news",
                displayName = "beIN SPORTS NEWS",
                arabicName = "بي إن سبورتس الإخبارية",
                epgChannelId = "beINSPORTSNEWS.qa",
                isFreeToAir = true,
                officialWatchUrl = BEIN_SPORTS_NEWS_WATCH_URL,
                priorityRank = 1
            )
        )
        for (num in 1..9) {
            add(
                OfficialBeinChannelSpec(
                    canonicalId = "bein_sports_$num",
                    displayName = "beIN SPORTS $num",
                    arabicName = "بي إن سبورتس $num",
                    epgChannelId = "beINSPORTS$num.qa",
                    isFreeToAir = false,
                    officialWatchUrl = BEIN_CONNECT_MENA_URL,
                    priorityRank = 1 + num
                )
            )
        }
    }

    val curatedArabicSportsSpecs: List<UnifiedChannelEntity> = buildList {
        officialBeinChannels.forEach { spec ->
            add(
                UnifiedChannelEntity(
                    canonicalId = spec.canonicalId,
                    displayName = spec.displayName,
                    arabicName = spec.arabicName,
                    category = "Football",
                    countryCode = "QA",
                    languageCode = "ara",
                    epgChannelId = spec.epgChannelId,
                    officialWatchUrl = spec.officialWatchUrl,
                    isArabicSports = true,
                    isBeinNetwork = true,
                    isOfficialFreeToAir = spec.isFreeToAir,
                    isSubscriptionGated = !spec.isFreeToAir,
                    priorityRank = spec.priorityRank
                )
            )
        }
        val freeArabicSports = listOf(
            Triple("alkass_1", "Al Kass 1", "الكأس 1") to "QA",
            Triple("alkass_2", "Al Kass 2", "الكأس 2") to "QA",
            Triple("alkass_3", "Al Kass 3", "الكأس 3") to "QA",
            Triple("alkass_4", "Al Kass 4", "الكأس 4") to "QA",
            Triple("ad_sports_1", "Abu Dhabi Sports 1", "أبوظبي الرياضية 1") to "AE",
            Triple("ad_sports_2", "Abu Dhabi Sports 2", "أبوظبي الرياضية 2") to "AE",
            Triple("dubai_sports_1", "Dubai Sports 1", "دبي الرياضية 1") to "AE",
            Triple("dubai_sports_2", "Dubai Sports 2", "دبي الرياضية 2") to "AE",
            Triple("dubai_sports_3", "Dubai Sports 3", "دبي الرياضية 3") to "AE",
            Triple("ksa_sports_1", "KSA Sports 1", "السعودية الرياضية 1") to "SA",
            Triple("ksa_sports_2", "KSA Sports 2", "السعودية الرياضية 2") to "SA",
            Triple("ksa_sports_3", "KSA Sports 3", "السعودية الرياضية 3") to "SA",
            Triple("ksa_sports_4", "KSA Sports 4", "السعودية الرياضية 4") to "SA",
            Triple("arryadia", "Arryadia", "الرياضية المغربية") to "MA",
            Triple("on_time_sports_1", "ON Time Sports 1", "أون تايم سبورتس 1") to "EG",
            Triple("on_time_sports_2", "ON Time Sports 2", "أون تايم سبورتس 2") to "EG",
            Triple("kuwait_sport", "Kuwait Sport", "الكويت الرياضية") to "KW",
            Triple("sharjah_sports", "Sharjah Sports", "الشارقة الرياضية") to "AE"
        )
        freeArabicSports.forEachIndexed { idx, (triple, cc) ->
            add(
                UnifiedChannelEntity(
                    canonicalId = triple.first,
                    displayName = triple.second,
                    arabicName = triple.third,
                    category = "Football",
                    countryCode = cc,
                    languageCode = "ara",
                    isArabicSports = true,
                    isBeinNetwork = false,
                    isOfficialFreeToAir = true,
                    isSubscriptionGated = false,
                    priorityRank = 20 + idx
                )
            )
        }
    }

    private val sportsHintTokens = listOf(
        "bein", "بي ان", "بي إن", "alkass", "al kass", "الكاس", "الكأس",
        "abu dhabi sport", "ad sport", "ابوظبي الرياض", "أبوظبي الرياض",
        "dubai sport", "دبي الرياض", "ksa sport", "ssc", "السعودية الرياض",
        "arryadia", "الرياضية", "on time sport", "ontime sport", "اون تايم",
        "kuwait sport", "sharjah sport", "bahrain sport", "oman sport", "jordan sport"
    )

    fun normalizeChannelKey(rawName: String, tvgId: String? = null): String {
        val combined = "${tvgId.orEmpty()} $rawName".lowercase(Locale.US)
            .replace("hd", " ")
            .replace("fhd", " ")
            .replace("sd", " ")
            .replace("4k", " ")
            .replace("uhd", " ")
            .replace("arabic", " ")
            .replace("ar", " ")
            .replace("أ", "ا")
            .replace("إ", "ا")
            .replace("آ", "ا")
            .replace(nonWordRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()

        if (combined.contains("bein") || combined.contains("بي ان")) {
            if (combined.contains("news") || combined.contains("الاخبار") || combined.contains("اخبار")) {
                return "bein_sports_news"
            }
            for (n in 1..9) {
                val wordRegex = digitBoundaryRegexes[n]
                if ((wordRegex != null && wordRegex.containsMatchIn(combined)) ||
                    combined.contains("sports$n") ||
                    combined.contains("sport$n")
                ) {
                    return "bein_sports_$n"
                }
            }
            if (combined.contains("xtra 1") || combined.contains("extra 1")) return "bein_sports_xtra_1"
            if (combined.contains("xtra 2") || combined.contains("extra 2")) return "bein_sports_xtra_2"
            if (combined.contains("global") || combined.contains("english")) return "bein_sports_english"
            return "bein_sports_general"
        }

        if (combined.contains("alkass") || combined.contains("al kass") || combined.contains("الكاس")) {
            val num = extractChannelNumber(combined, 1..8)
            return if (num != null) "alkass_$num" else "alkass_1"
        }

        if (combined.contains("abu dhabi sport") || combined.contains("ad sport") || combined.contains("ابوظبي الرياض")) {
            val num = extractChannelNumber(combined, 1..4)
            return if (num != null) "ad_sports_$num" else "ad_sports_1"
        }

        if (combined.contains("dubai sport") || combined.contains("دبي الرياض")) {
            val num = extractChannelNumber(combined, 1..3)
            return if (num != null) "dubai_sports_$num" else "dubai_sports_1"
        }

        if (combined.contains("ksa sport") || combined.contains("riyadiya") || combined.contains("السعودية الرياض")) {
            val num = extractChannelNumber(combined, 1..4)
            return if (num != null) "ksa_sports_$num" else "ksa_sports_1"
        }

        if (combined.contains("arryadia") || combined.contains("الرياضية المغربية")) return "arryadia"

        if (combined.contains("on time sport") || combined.contains("ontime sport") || combined.contains("اون تايم")) {
            val num = extractChannelNumber(combined, 1..2)
            return if (num != null) "on_time_sports_$num" else "on_time_sports_1"
        }

        if (combined.contains("kuwait sport") || combined.contains("الكويت الرياض")) return "kuwait_sport"
        if (combined.contains("sharjah sport") || combined.contains("الشارقة الرياض")) return "sharjah_sports"

        return combined.replace(" ", "_").take(48).ifBlank { "channel_unknown" }
    }

    private fun extractChannelNumber(text: String, range: IntRange): Int? {
        for (n in range) {
            val wordRegex = digitBoundaryRegexes[n]
            if (wordRegex != null && wordRegex.containsMatchIn(text)) return n
        }
        return when {
            text.contains("one") -> 1
            text.contains("two") -> 2
            text.contains("three") -> 3
            text.contains("four") -> 4
            else -> null
        }
    }

    private val famousNonSportsTokens = listOf(
        "mbc", "إم بي سي", "ام بي سي", "spacetoon", "سبيستون", "cartoon network",
        "nickelodeon", "disney", "rotana", "روتانا", "al jazeera", "aljazeera", "الجزيرة",
        "al arabiya", "alarabiya", "العربية", "asharq", "الشرق", "sky news", "سكاي نيوز",
        "nbc", "abc news", "cbs news", "bbc", "cnn", "france 24", "france24", "فرانس 24",
        "euronews", "national geographic", "nat geo", "ناشيونال جيوغرافيك", "discovery",
        "osn", "dmc", "cbc", "on e", "on drama", "nile cinema", "zee alwan", "zee aflam",
        "fox movies", "bloomberg", "dw ", "dw arabic"
    )

    private val kidsCategoryTokens = listOf(
        "spacetoon", "سبيستون", "cartoon", "nickelodeon", "disney", "kids", "children",
        "animation", "majid", "mbc 3", "mbc3", "براعم", "طيور الجنة"
    )

    private val moviesCategoryTokens = listOf(
        "mbc 2", "mbc2", "mbc max", "mbc action", "mbc drama", "mbc bollywood",
        "rotana", "cinema", "movie", "movies", "film", "series", "drama", "aflam", "zee aflam"
    )

    private val entertainmentCategoryTokens = listOf(
        "mbc 1", "mbc1", "mbc 4", "mbc4", "mbc masr", "mbc iraq", "mbc", "nbc",
        "entertainment", "general", "osn", "dmc", "cbc", "on e", "lbc", "mtv", "zee alwan"
    )

    private val newsCategoryTokens = listOf(
        "jazeera", "الجزيرة", "arabiya", "العربية", "bbc", "cnn", "nbc news", "abc news",
        "cbs news", "france 24", "france24", "euronews", "sky news", "asharq", "bloomberg",
        "news", "اخبار", "الإخبارية", "dw "
    )

    private val documentaryCategoryTokens = listOf(
        "national geographic", "nat geo", "ناشيونال جيوغرافيك", "discovery", "history",
        "documentary", "science", "nature"
    )

    fun isArabicBeinChannel(channel: LiveChannel): Boolean {
        val text = "${channel.name} ${channel.tvgId.orEmpty()} ${channel.category}".lowercase(Locale.US)
        return text.contains("bein") || text.contains("بي إن") || text.contains("بي ان")
    }

    fun isHighlightedArabicSports(channel: LiveChannel): Boolean {
        val text = "${channel.name} ${channel.tvgId.orEmpty()} ${channel.category}".lowercase(Locale.US)
        return sportsHintTokens.any { text.contains(it) } ||
            channel.providerId.startsWith("prov_arabic_") ||
            channel.providerId == "prov_official_bein_guide"
    }

    fun isFamousNonSportsChannel(name: String, tvgId: String? = null, category: String = ""): Boolean {
        val text = "${tvgId.orEmpty()} $name $category".lowercase(Locale.US)
        return famousNonSportsTokens.any { text.contains(it) }
    }

    fun inferChannelCategory(
        name: String,
        rawCategory: String,
        isSports: Boolean,
        isFootball: Boolean
    ): String {
        if (isFootball) return "Football"
        if (isSports) return "Sports"
        val combined = "$name $rawCategory".lowercase(Locale.US)
        return when {
            kidsCategoryTokens.any { combined.contains(it) } -> "Kids"
            moviesCategoryTokens.any { combined.contains(it) } -> "Movies"
            newsCategoryTokens.any { combined.contains(it) } -> "News"
            documentaryCategoryTokens.any { combined.contains(it) } -> "Documentary"
            entertainmentCategoryTokens.any { combined.contains(it) } -> "Entertainment"
            rawCategory.isNotBlank() && !rawCategory.equals("Undefined", ignoreCase = true) -> {
                rawCategory.trim().replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                }
            }
            else -> "Entertainment"
        }
    }

    fun sortHighlightedChannels(channels: List<LiveChannel>): List<LiveChannel> {
        val specRank = curatedArabicSportsSpecs.associate { it.canonicalId to it.priorityRank }
        return channels.sortedWith(
            compareBy<LiveChannel> { ch ->
                val key = normalizeChannelKey(ch.name, ch.tvgId)
                specRank[key] ?: when {
                    isArabicBeinChannel(ch) -> 15
                    isHighlightedArabicSports(ch) -> 30
                    isFamousNonSportsChannel(ch.name, ch.tvgId, ch.category) -> 40
                    ch.isFootball -> 50
                    ch.isSports -> 60
                    else -> 90
                }
            }.thenByDescending { !it.streamUrl.startsWith("official://") }
                .thenByDescending { !it.logoUrl.isNullOrBlank() }
                .thenBy { it.name }
        )
    }

    fun buildChannelMonogram(name: String): String {
        val cleaned = name.replace(nonWordRegex, " ")
            .trim()
            .split(multiSpaceRegex)
            .filter { it.isNotBlank() }
        return when {
            cleaned.isEmpty() -> "TV"
            cleaned.size == 1 -> cleaned[0].take(3).uppercase(Locale.US)
            else -> cleaned.take(2).joinToString("") { it.first().uppercaseChar().toString() }
        }
    }

    fun channelBrandAccentArgb(channel: LiveChannel): Long {
        val lower = channel.name.lowercase(Locale.US)
        return when {
            lower.contains("bein") -> 0xFF7C3AEDL
            lower.contains("mbc") -> 0xFF0EA5E9L
            lower.contains("spacetoon") -> 0xFFF59E0BL
            lower.contains("nbc") -> 0xFF6366F1L
            lower.contains("bbc") || lower.contains("cnn") || lower.contains("jazeera") -> 0xFFE11D48L
            channel.isFootball || channel.isSports -> 0xFF22C55EL
            channel.category.equals("Movies", ignoreCase = true) -> 0xFFEC4899L
            channel.category.equals("Kids", ignoreCase = true) -> 0xFFF97316L
            else -> 0xFF38BDF8L
        }
    }

    fun buildOfficialGuideChannels(): List<LiveChannel> {
        return officialBeinChannels.map { spec ->
            LiveChannel(
                id = "ch_official_${spec.canonicalId}",
                providerId = "prov_official_bein_guide",
                name = spec.displayName,
                logoUrl = null,
                streamUrl = "official://${spec.officialWatchUrl}",
                category = "Arabic Sports · Official beIN",
                tvgId = spec.epgChannelId,
                isSports = true,
                isFootball = true
            )
        }
    }
}
