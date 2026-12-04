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

    const val STATUS_WORKING = "WORKING"
    const val STATUS_UNSTABLE = "UNSTABLE"
    const val STATUS_UNVERIFIED = "UNVERIFIED"
    const val STATUS_UNAVAILABLE = "UNAVAILABLE"
    const val STATUS_UNSUPPORTED = "UNSUPPORTED"

    val COUNTRY_REGION_FILTERS = listOf(
        "All Regions",
        "Tunisia",
        "Mauritania",
        "Morocco",
        "Algeria",
        "Egypt",
        "Saudi Arabia",
        "Iraq",
        "Kuwait",
        "Qatar",
        "UAE",
        "Other Arabic Countries",
        "International TV"
    )

    private val primaryArabicCountryNames = mapOf(
        "TN" to "Tunisia",
        "MR" to "Mauritania",
        "MA" to "Morocco",
        "DZ" to "Algeria",
        "EG" to "Egypt",
        "SA" to "Saudi Arabia",
        "IQ" to "Iraq",
        "KW" to "Kuwait",
        "QA" to "Qatar",
        "AE" to "UAE"
    )

    private val secondaryArabicCountryNames = mapOf(
        "JO" to "Jordan",
        "LB" to "Lebanon",
        "BH" to "Bahrain",
        "OM" to "Oman",
        "YE" to "Yemen",
        "SD" to "Sudan",
        "LY" to "Libya",
        "PS" to "Palestine",
        "SY" to "Syria",
        "SO" to "Somalia",
        "DJ" to "Djibouti",
        "KM" to "Comoros"
    )

    private val globalCountryNames = primaryArabicCountryNames + secondaryArabicCountryNames + mapOf(
        "US" to "United States",
        "GB" to "United Kingdom",
        "UK" to "United Kingdom",
        "FR" to "France",
        "ES" to "Spain",
        "DE" to "Germany",
        "IT" to "Italy",
        "PT" to "Portugal",
        "TR" to "Turkey",
        "BR" to "Brazil",
        "AR" to "Argentina",
        "CA" to "Canada",
        "AU" to "Australia",
        "NL" to "Netherlands",
        "JP" to "Japan",
        "KR" to "South Korea",
        "IN" to "India",
        "INT" to "International"
    )

    private val languageNames = mapOf(
        "ara" to "Arabic",
        "ar" to "Arabic",
        "arabic" to "Arabic",
        "eng" to "English",
        "en" to "English",
        "english" to "English",
        "fra" to "French",
        "fre" to "French",
        "fr" to "French",
        "french" to "French",
        "spa" to "Spanish",
        "es" to "Spanish",
        "spanish" to "Spanish",
        "por" to "Portuguese",
        "pt" to "Portuguese",
        "deu" to "German",
        "ger" to "German",
        "de" to "German",
        "ita" to "Italian",
        "it" to "Italian",
        "tur" to "Turkish",
        "tr" to "Turkish",
        "kur" to "Kurdish",
        "ku" to "Kurdish"
    )

    private val nonWordRegex = Regex("[^\\p{L}\\p{N} ]+")
    private val multiSpaceRegex = Regex("\\s+")
    private val arabicCharRegex = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]")
    private val digitBoundaryRegexes: Map<Int, Regex> = (1..9).associateWith { n -> Regex("\\b$n\\b") }
    private val beinExtraRegex = Regex("(?:extra|xtra|اكسترا)\\s*([1-9])(?:\\b|$)")
    private val beinMaxRegex = Regex("(?:max|ماكس)\\s*([1-9])(?:\\b|$)")
    private val mbcNumberRegex = Regex("(?:\\bmbc|\\bام بي سي|\\bإم بي سي)\\s*([1-9])(?:\\b|$)")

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
            Triple("thmanyah_1", "Thmanyah 1", "ثمانية 1") to "SA",
            Triple("thmanyah_2", "Thmanyah 2", "ثمانية 2") to "SA",
            Triple("ssc_1", "SSC 1", "SSC الرياضية 1") to "SA",
            Triple("ssc_2", "SSC 2", "SSC الرياضية 2") to "SA",
            Triple("supersport_premier_league", "SuperSport Premier League", "SuperSport Premier League") to "ZA",
            Triple("supersport_football", "SuperSport Football", "SuperSport Football") to "ZA",
            Triple("supersport_laliga", "SuperSport LaLiga", "SuperSport LaLiga") to "ZA",
            Triple("espn_africa", "ESPN Africa", "ESPN Africa") to "ZA",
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
            Triple("sharjah_sports", "Sharjah Sports", "الشارقة الرياضية") to "AE",
            Triple("al_iraqiya_sports", "Al Iraqiya Sports", "العراقية الرياضية") to "IQ",
            Triple("alwan_al_arabiya", "Alwan Al Arabiya", "ألوان العربية") to "AE"
        )
        freeArabicSports.forEachIndexed { idx, (triple, cc) ->
            add(
                UnifiedChannelEntity(
                    canonicalId = triple.first,
                    displayName = triple.second,
                    arabicName = triple.third,
                    category = "Football",
                    countryCode = cc,
                    languageCode = if (cc in setOf("ZA")) "eng" else "ara",
                    isArabicSports = cc !in setOf("ZA"),
                    isBeinNetwork = false,
                    isOfficialFreeToAir = true,
                    isSubscriptionGated = false,
                    priorityRank = 15 + idx
                )
            )
        }
    }

    private val sportsHintTokens = listOf(
        "bein", "بي ان", "بي إن",
        "thmanyah", "thamanya", "ثمانية", "ثمانيه",
        "aso sport", "falcone",
        "supersport", "super sport",
        "espn africa",
        "alkass", "al kass", "الكاس", "الكأس",
        "abu dhabi sport", "ad sport", "ابوظبي الرياض", "أبوظبي الرياض",
        "dubai sport", "دبي الرياض", "ksa sport", "ssc", "السعودية الرياض",
        "arryadia", "الرياضية", "on time sport", "ontime sport", "اون تايم",
        "kuwait sport", "sharjah sport", "bahrain sport", "oman sport", "jordan sport",
        "iraqiya sport", "alwan", "ألوان", "الوان"
    )

    fun containsArabicScript(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return arabicCharRegex.containsMatchIn(text)
    }

    fun normalizeCountryCode(raw: String?, tvgId: String? = null, category: String = "", name: String = ""): String? {
        val direct = raw?.trim()?.uppercase(Locale.US)
        if (!direct.isNullOrBlank()) {
            val mapped = when (direct) {
                "UK" -> "GB"
                "TUNISIA" -> "TN"
                "MAURITANIA" -> "MR"
                "MOROCCO" -> "MA"
                "ALGERIA" -> "DZ"
                "EGYPT" -> "EG"
                "SAUDI ARABIA", "KSA" -> "SA"
                "IRAQ" -> "IQ"
                "KUWAIT" -> "KW"
                "QATAR" -> "QA"
                "UAE", "UNITED ARAB EMIRATES" -> "AE"
                "JORDAN" -> "JO"
                "LEBANON" -> "LB"
                "BAHRAIN" -> "BH"
                "OMAN" -> "OM"
                "YEMEN" -> "YE"
                "SUDAN" -> "SD"
                "LIBYA" -> "LY"
                "PALESTINE" -> "PS"
                "SYRIA" -> "SY"
                else -> if (direct.length == 2 && direct.all { it.isLetter() }) direct else null
            }
            if (mapped != null) return mapped
        }

        val tvgSuffix = tvgId?.substringAfterLast('.', "")?.substringBefore('@')?.trim()?.uppercase(Locale.US)
        if (!tvgSuffix.isNullOrBlank() && tvgSuffix.length == 2 && tvgSuffix.all { it.isLetter() }) {
            return if (tvgSuffix == "UK") "GB" else tvgSuffix
        }

        val combined = "$name $category".lowercase(Locale.US)
        return when {
            combined.contains("tunisia") || combined.contains("watania") || combined.contains("hannibal") || combined.contains("nessma") || combined.contains("تونس") -> "TN"
            combined.contains("mauritania") || combined.contains("el mouritaniya") || combined.contains("sahel tv") || combined.contains("chinguitt") || combined.contains("موريتانيا") -> "MR"
            combined.contains("morocco") || combined.contains("al oula") || combined.contains("arryadia") || combined.contains("2m ") || combined.contains("المغرب") -> "MA"
            combined.contains("algeria") || combined.contains("echorouk") || combined.contains("ennahar") || combined.contains("entv") || combined.contains("الجزائر") -> "DZ"
            combined.contains("egypt") || combined.contains("on time") || combined.contains("ontime") || combined.contains("nile ") || combined.contains("dmc") || combined.contains("masr") || combined.contains("مصر") -> "EG"
            combined.contains("saudi") || combined.contains("ksa") || combined.contains("rotana") || combined.contains("al ekhbariya") || combined.contains("السعودية") -> "SA"
            combined.contains("iraq") || combined.contains("iraqiya") || combined.contains("alsharqiya") || combined.contains("sumaria") || combined.contains("العراق") -> "IQ"
            combined.contains("kuwait") || combined.contains("الكويت") -> "KW"
            combined.contains("qatar") || combined.contains("alkass") || combined.contains("bein") || combined.contains("jazeera") || combined.contains("قطر") -> "QA"
            combined.contains("abu dhabi") || combined.contains("dubai") || combined.contains("sharjah") || combined.contains("emarat") || combined.contains("الإمارات") -> "AE"
            combined.contains("jordan") || combined.contains("roya") || combined.contains("الأردن") -> "JO"
            combined.contains("lebanon") || combined.contains("lbci") || combined.contains("jadeed") || combined.contains("لبنان") -> "LB"
            combined.contains("bahrain") || combined.contains("البحرين") -> "BH"
            combined.contains("oman") || combined.contains("عمان") -> "OM"
            combined.contains("palestine") || combined.contains("فلسطين") -> "PS"
            combined.contains("syria") || combined.contains("سوريا") -> "SY"
            combined.contains("libya") || combined.contains("ليبيا") -> "LY"
            combined.contains("sudan") || combined.contains("السودان") -> "SD"
            combined.contains("yemen") || combined.contains("اليمن") -> "YE"
            else -> null
        }
    }

    fun countryDisplayName(code: String?): String? {
        if (code.isNullOrBlank()) return null
        val up = code.trim().uppercase(Locale.US)
        return globalCountryNames[up] ?: up
    }

    fun countryRegionBucket(countryCode: String?, isArabic: Boolean): String {
        val up = countryCode?.trim()?.uppercase(Locale.US)
        if (up != null) {
            primaryArabicCountryNames[up]?.let { return it }
            if (secondaryArabicCountryNames.containsKey(up)) return "Other Arabic Countries"
        }
        return if (isArabic) "Other Arabic Countries" else "International TV"
    }

    fun normalizeLanguageCode(raw: String?, name: String = "", originalName: String? = null): String? {
        val clean = raw?.trim()?.lowercase(Locale.US)
        if (!clean.isNullOrBlank()) {
            return when (clean) {
                "ar", "ara", "arabic" -> "ara"
                "en", "eng", "english" -> "eng"
                "fr", "fra", "fre", "french" -> "fra"
                "es", "spa", "spanish" -> "spa"
                "pt", "por", "portuguese" -> "por"
                "de", "deu", "ger", "german" -> "deu"
                "it", "ita", "italian" -> "ita"
                "tr", "tur", "turkish" -> "tur"
                "ku", "kur", "kurdish" -> "kur"
                else -> clean.take(3)
            }
        }
        if (containsArabicScript(name) || containsArabicScript(originalName)) return "ara"
        return null
    }

    fun languageDisplayName(code: String?): String? {
        if (code.isNullOrBlank()) return null
        val clean = code.trim().lowercase(Locale.US)
        return languageNames[clean] ?: clean.uppercase(Locale.US)
    }

    fun detectIsArabic(
        name: String,
        originalName: String? = null,
        languageCode: String? = null,
        countryCode: String? = null,
        category: String = "",
        tvgId: String? = null
    ): Boolean {
        if (containsArabicScript(name) || containsArabicScript(originalName)) return true
        val lang = languageCode?.trim()?.lowercase(Locale.US)
        if (lang == "ara" || lang == "ar" || lang == "arabic") return true
        val cc = countryCode?.trim()?.uppercase(Locale.US)
        if (cc != null && (primaryArabicCountryNames.containsKey(cc) || secondaryArabicCountryNames.containsKey(cc))) {
            return true
        }
        val lower = "$name $category ${tvgId.orEmpty()}".lowercase(Locale.US)
        return lower.contains("arabic") || lower.contains("arab ") || lower.contains("mbc") ||
            lower.contains("rotana") || lower.contains("alkass") || lower.contains("al jazeera") ||
            lower.contains("alarabiya") || lower.contains("spacetoon") || lower.contains("arryadia") ||
            lower.contains("alwan")
    }

    private val unsupportedBrowserHosts = listOf(
        "youtube.com/", "www.youtube.com/", "m.youtube.com/", "youtu.be/",
        "twitch.tv/", "www.twitch.tv/", "dailymotion.com/", "vimeo.com/",
        "facebook.com/", "instagram.com/", "tiktok.com/"
    )

    fun isBrowserOnlyHost(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return unsupportedBrowserHosts.any { lower.contains(it) }
    }

    fun classifyStreamUrl(url: String): Pair<String, String> {
        val clean = url.trim()
        val lower = clean.lowercase(Locale.US)
        val pathOnly = lower.substringBefore("?").substringBefore("#")

        if (lower.startsWith("official://")) {
            return "OFFICIAL_LINK" to STATUS_UNAVAILABLE
        }
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return "UNSUPPORTED" to STATUS_UNSUPPORTED
        }
        if (ImportedPriorityChannelsProvider.isKnownPriorityUrl(clean) ||
            ExtendedLiveSportsProvider.isKnownLiveUrl(clean)
        ) {
            val fmt = when {
                pathOnly.endsWith(".mpd") || lower.contains("/dash/") -> "DASH"
                else -> "HLS"
            }
            return fmt to STATUS_UNVERIFIED
        }
        if (isBrowserOnlyHost(clean) ||
            pathOnly.endsWith(".html") || pathOnly.endsWith(".htm") || pathOnly.endsWith(".php")
        ) {
            return "UNSUPPORTED" to STATUS_UNSUPPORTED
        }
        val fmt = when {
            pathOnly.endsWith(".m3u8") || lower.contains("/hls/") || lower.contains("format=m3u8") -> "HLS"
            pathOnly.endsWith(".mpd") || lower.contains("/dash/") -> "DASH"
            else -> "TS"
        }
        return fmt to STATUS_UNVERIFIED
    }

    /**
     * Extracts competition names ONLY when grounded by real broadcaster/EPG metadata text.
     * Generic names containing only "sports" / "sport" NEVER generate fake tournament labels.
     */
    fun extractVerifiedCompetitionsFromText(vararg metadataTexts: String?): String? {
        val combined = metadataTexts.filterNotNull().joinToString(" ").lowercase(Locale.US)
        if (combined.isBlank()) return null
        val matched = linkedSetOf<String>()
        if (combined.contains("uefa champions league") || combined.contains("champions league") || combined.contains("دوري أبطال أوروبا")) {
            matched.add("UEFA Champions League")
        }
        if (combined.contains("la liga") || combined.contains("laliga") || combined.contains("الدوري الإسباني")) {
            matched.add("La Liga")
        }
        if (combined.contains("premier league") || combined.contains("الدوري الإنجليزي")) {
            matched.add("Premier League")
        }
        if (combined.contains("saudi pro league") || combined.contains("roshn") || combined.contains("دوري روشن")) {
            matched.add("Saudi Pro League")
        }
        if (combined.contains("afc champions") || combined.contains("دوري أبطال آسيا")) {
            matched.add("AFC Champions League")
        }
        if (combined.contains("serie a") || combined.contains("الدوري الإيطالي")) {
            matched.add("Serie A")
        }
        if (combined.contains("bundesliga") || combined.contains("الدوري الألماني")) {
            matched.add("Bundesliga")
        }
        if (combined.contains("ligue 1") || combined.contains("الدوري الفرنسي")) {
            matched.add("Ligue 1")
        }
        if (combined.contains("europa league") || combined.contains("الدوري الأوروبي")) {
            matched.add("Europa League")
        }
        return matched.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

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

        if (combined.contains("alwan") || combined.contains("الوان")) {
            val num = extractChannelNumber(combined, 1..9)
            return if (num != null) "alwan_al_arabiya_$num" else "alwan_al_arabiya"
        }

        if (combined.contains("thmanyah") || combined.contains("thamanya") ||
            combined.contains("ثمانية") || combined.contains("ثمانيه")
        ) {
            val num = extractChannelNumber(combined, 1..4)
            return if (num != null) "thmanyah_$num" else "thmanyah_1"
        }

        if (combined.contains("aso sport") || combined.contains("asosport")) {
            return "aso_sport"
        }

        if (combined.contains("falcone")) {
            val num = extractChannelNumber(combined, 1..4)
            return if (num != null) "falcone_$num" else "falcone_1"
        }

        if (combined.contains("supersport") || combined.contains("super sport")) {
            return when {
                combined.contains("premier") -> "supersport_premier_league"
                combined.contains("laliga") || combined.contains("la liga") -> "supersport_laliga"
                combined.contains("football") -> "supersport_football"
                combined.contains("psl") -> "supersport_psl"
                combined.contains("variety") -> "supersport_variety"
                else -> "supersport_1"
            }
        }

        if (combined.contains("espn") && combined.contains("africa")) {
            val num = extractChannelNumber(combined, 1..4)
            return if (num != null) "espn_africa_$num" else "espn_africa"
        }

        if (combined.contains("bein") || combined.contains("بي ان")) {
            if (combined.contains("news") || combined.contains("الاخبار") || combined.contains("اخبار")) {
                return "bein_sports_news"
            }
            beinExtraRegex.find(combined)?.let { m ->
                return "bein_sports_extra_${m.groupValues[1]}"
            }
            beinMaxRegex.find(combined)?.let { m ->
                return "bein_max_${m.groupValues[1]}"
            }
            for (n in 1..9) {
                val wordRegex = digitBoundaryRegexes[n]
                if ((wordRegex != null && wordRegex.containsMatchIn(combined)) ||
                    combined.contains("sports$n") ||
                    combined.contains("sport$n") ||
                    combined.contains("bein$n")
                ) {
                    return "bein_sports_$n"
                }
            }
            if (combined.contains("xtra") || combined.contains("extra") || combined.contains("اكسترا")) {
                return "bein_sports_extra_1"
            }
            if (combined.contains("max") || combined.contains("ماكس")) {
                return "bein_max_1"
            }
            if (combined.contains("global") || combined.contains("english")) return "bein_sports_english"
            return "bein_sports_general"
        }

        if (combined.contains("mbc") || combined.contains("ام بي سي") || combined.contains("إم بي سي")) {
            mbcNumberRegex.find(combined)?.let { m ->
                return "mbc_${m.groupValues[1]}"
            }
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

        if (combined.contains("ssc")) {
            val num = extractChannelNumber(combined, 1..5)
            return if (num != null) "ssc_$num" else "ssc_1"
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
        "mbc1", "mbc 1", "mbc2", "mbc 2", "mbc3", "mbc 3", "mbc action", "mbc max", "mbc drama",
        "mbc", "إم بي سي", "ام بي سي",
        "nbc", "al jazeera", "aljazeera", "الجزيرة",
        "bbc", "cnn", "cnbc", "cbc",
        "national geographic", "nat geo", "ناشيونال جيوغرافيك",
        "alwan al arabiya", "alwan", "ألوان العربية", "ألوان",
        "spacetoon", "سبيستون", "cartoon network", "nickelodeon", "disney",
        "rotana", "روتانا", "al arabiya", "alarabiya", "العربية", "asharq", "الشرق",
        "sky news", "سكاي نيوز", "abc news", "cbs news", "france 24", "france24", "فرانس 24",
        "euronews", "discovery", "osn", "dmc", "on e", "on drama", "nile cinema",
        "zee alwan", "zee aflam", "fox movies", "bloomberg", "dw ", "dw arabic"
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
        "entertainment", "general", "osn", "dmc", "cbc", "on e", "lbc", "mtv", "zee alwan", "alwan"
    )

    private val newsCategoryTokens = listOf(
        "jazeera", "الجزيرة", "arabiya", "العربية", "bbc", "cnn", "cnbc", "nbc news", "abc news",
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
        val text = "${channel.name} ${channel.originalName.orEmpty()} ${channel.tvgId.orEmpty()} ${channel.category}".lowercase(Locale.US)
        return sportsHintTokens.any { text.contains(it) } ||
            ((channel.isSports || channel.isFootball) && channel.isArabic) ||
            channel.providerId.startsWith("prov_arabic_") ||
            channel.providerId == "prov_official_bein_guide"
    }

    fun isImportedPriorityChannel(channel: LiveChannel): Boolean {
        return ImportedPriorityChannelsProvider.isImportedPriorityChannel(channel)
    }

    fun importedPriorityOrderRank(channel: LiveChannel): Int {
        return ImportedPriorityChannelsProvider.rankFor(channel)
    }

    fun extendedLiveSportsOrderRank(channel: LiveChannel): Int {
        return ExtendedLiveSportsProvider.sportsRankFor(channel)
    }

    fun isPriorityBroadcaster(channel: LiveChannel): Boolean {
        return isImportedPriorityChannel(channel) ||
            ExtendedLiveSportsProvider.isExtendedSportsChannel(channel) ||
            priorityBroadcasterRank(channel) < 100
    }

    fun priorityBroadcasterRank(channel: LiveChannel): Int {
        val importedRank = importedPriorityOrderRank(channel)
        if (importedRank != Int.MAX_VALUE) return importedRank
        val extendedRank = extendedLiveSportsOrderRank(channel)
        if (extendedRank != Int.MAX_VALUE) return extendedRank
        val text = "${channel.name} ${channel.originalName.orEmpty()} ${channel.tvgId.orEmpty()} ${channel.category}".lowercase(Locale.US)
        return when {
            text.contains("bein") || text.contains("بي ان") || text.contains("بي إن") ->
                if (text.contains("news") || text.contains("اخبار")) 4 else 8
            text.contains("thmanyah") || text.contains("thamanya") || text.contains("ثمانية") || text.contains("ثمانيه") -> 12
            text.contains("aso sport") || text.contains("falcone") -> 14
            text.contains("ssc") || text.contains("ksa sport") || text.contains("riyadiya") || text.contains("السعودية الرياض") -> 16
            text.contains("supersport") || text.contains("super sport") -> 20
            text.contains("espn") && text.contains("africa") -> 22
            text.contains("alkass") || text.contains("al kass") || text.contains("الكاس") || text.contains("الكأس") -> 25
            text.contains("abu dhabi sport") || text.contains("ad sport") || text.contains("ابوظبي") -> 27
            text.contains("dubai sport") || text.contains("دبي الرياض") -> 29
            text.contains("alwan") || text.contains("ألوان") || text.contains("الوان") -> 32
            text.contains("on time sport") || text.contains("ontime sport") || text.contains("arryadia") ||
                text.contains("kuwait sport") || text.contains("sharjah sport") || text.contains("iraqiya sport") -> 35
            Regex("\\bmbc\\s*1\\b|\\bmbc1\\b").containsMatchIn(text) -> 38
            Regex("\\bmbc\\s*2\\b|\\bmbc2\\b").containsMatchIn(text) -> 39
            Regex("\\bmbc\\s*3\\b|\\bmbc3\\b").containsMatchIn(text) -> 40
            text.contains("mbc action") -> 41
            text.contains("mbc max") -> 42
            text.contains("mbc drama") -> 43
            Regex("\\bmbc\\b").containsMatchIn(text) || text.contains("إم بي سي") || text.contains("ام بي سي") -> 46
            Regex("\\bnbc\\b").containsMatchIn(text) -> 50
            text.contains("al jazeera") || text.contains("aljazeera") || text.contains("الجزيرة") -> 52
            Regex("\\bbbc\\b").containsMatchIn(text) -> 54
            Regex("\\bcnn\\b").containsMatchIn(text) -> 56
            Regex("\\bcnbc\\b").containsMatchIn(text) -> 58
            Regex("\\bcbc\\b").containsMatchIn(text) -> 60
            text.contains("national geographic") || text.contains("nat geo") || text.contains("ناشيونال جيوغرافيك") -> 62
            isHighlightedArabicSports(channel) -> 68
            else -> 200
        }
    }

    fun filterForLocalPriorityCatalog(
        channels: List<LiveChannel>,
        maxLocalChannels: Int = 350
    ): List<LiveChannel> {
        if (channels.isEmpty()) return emptyList()
        val sorted = sortHighlightedChannels(channels)
        val priorityOnly = sorted.filter { isPriorityBroadcaster(it) || it.isFavorite || it.lastWatchedAtMs > 0L }
        return if (priorityOnly.size >= 40) {
            priorityOnly.take(maxLocalChannels)
        } else {
            val remainingSlots = (maxLocalChannels - priorityOnly.size).coerceAtLeast(0)
            val seenIds = priorityOnly.mapTo(HashSet(priorityOnly.size)) { it.id }
            val extra = sorted.asSequence()
                .filter { seenIds.add(it.id) && (it.isFootball || it.isSports || it.isArabic) }
                .take(remainingSlots)
                .toList()
            (priorityOnly + extra).take(maxLocalChannels)
        }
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
                val importedRank = importedPriorityOrderRank(ch)
                if (importedRank != Int.MAX_VALUE) {
                    return@compareBy -1000 + importedRank
                }
                val extendedRank = extendedLiveSportsOrderRank(ch)
                if (extendedRank != Int.MAX_VALUE) {
                    return@compareBy -1000 + extendedRank
                }
                val pRank = priorityBroadcasterRank(ch)
                val baseRank = specRank[normalizeChannelKey(ch.name, ch.tvgId)] ?: when {
                    pRank < 100 && ch.playbackStatus == STATUS_WORKING -> pRank
                    pRank < 100 -> pRank + 10
                    ch.playbackStatus == STATUS_WORKING && isHighlightedArabicSports(ch) -> 72
                    isArabicBeinChannel(ch) -> 15
                    isHighlightedArabicSports(ch) -> 75
                    isFamousNonSportsChannel(ch.name, ch.tvgId, ch.category) -> 80
                    ch.isArabic && (ch.isFootball || ch.isSports) -> 85
                    ch.isFootball -> 95
                    ch.isSports -> 110
                    ch.isArabic -> 120
                    else -> 150
                }
                when (ch.playbackStatus) {
                    STATUS_UNAVAILABLE -> baseRank + 500
                    STATUS_UNSUPPORTED -> baseRank + 1000
                    else -> baseRank
                }
            }.thenByDescending { it.isPlayableInApp }
                .thenByDescending { it.playbackStatus == STATUS_WORKING }
                .thenByDescending { !it.logoUrl.isNullOrBlank() }
                .thenBy { it.name }
        )
    }

    fun buildChannelMonogram(name: String): String {
        val key = normalizeChannelKey(name)
        if (key.startsWith("bein_sports_")) {
            val suffix = key.removePrefix("bein_sports_")
            return if (suffix == "news") "bN" else "beIN ${suffix.take(2).uppercase(Locale.US)}"
        }
        if (key.startsWith("thmanyah_")) {
            val num = key.removePrefix("thmanyah_")
            return "TH $num"
        }
        if (key == "aso_sport") return "ASO"
        if (key.startsWith("falcone_")) {
            return "F${key.removePrefix("falcone_")}"
        }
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
            lower.contains("thamanya") || lower.contains("thmanyah") -> 0xFF10B981L
            lower.contains("aso") -> 0xFF0EA5E9L
            lower.contains("falcone") -> 0xFFF59E0BL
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
                originalName = spec.arabicName,
                logoUrl = null,
                streamUrl = "official://${spec.officialWatchUrl}",
                category = "Arabic Sports",
                countryCode = "QA",
                countryName = "Qatar",
                languageCode = "ara",
                languageName = "Arabic",
                streamFormat = "OFFICIAL_LINK",
                sourceRepo = "Official beIN Guide",
                playbackStatus = STATUS_UNAVAILABLE,
                isArabic = true,
                tvgId = spec.epgChannelId,
                isSports = true,
                isFootball = true
            )
        }
    }
}
