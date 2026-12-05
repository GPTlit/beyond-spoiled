package com.example.live.data.repositories

import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import java.util.Locale

enum class BroadcastMatchConfidence(val sortOrder: Int) {
    MANUAL(0),
    CONFIRMED_EPG(1),
    UNCERTAIN_EPG(2),
    CATALOG_FALLBACK(3)
}

data class MatchedChannel(
    val channel: LiveChannel,
    val matchReason: String,
    val isManualMapping: Boolean,
    val priorityScore: Int,
    val confidence: BroadcastMatchConfidence = BroadcastMatchConfidence.CATALOG_FALLBACK,
    val isRecommended: Boolean = false,
    val epgProgramTitle: String? = null
)

object MatchChannelMatcher {

    private val broadcasterHintTokens = listOf(
        "ssc", "saudi sport", "roshn", "spl", "thmanyah", "thamanya", "ثمانية", "shahid", "riyadiya",
        "premier league", "epl", "sky sport", "tnt sport", "usa network", "peacock",
        "bein", "بي ان", "la liga", "laliga", "movistar", "espn", "champions league", "ucl",
        "paramount", "cbs sport", "dazn", "bundesliga", "serie a", "abu dhabi",
        "ad sport", "ligue 1", "canal+", "europa league", "alkass", "supersport",
        "super sport", "espn africa", "arryadia", "on time", "alwan", "sport"
    )

    private val africanLeagueTokens = listOf(
        "africa", "caf", "afcon", "cosafa", "psl", "betway premiership", "south africa",
        "egyptian", "botola", "morocco", "tunisian", "nigeria", "algeria", "senegal",
        "kenya", "ghana", "cameroon", "ivory coast"
    )

    private val tokenSplitRegex = Regex("[^\\p{L}\\p{N}]+")
    private val diacriticRegex = Regex("[\\u064B-\\u065F\\u0670]")
    private val multiSpaceRegex = Regex("\\s+")

    // Bidirectional normalized alias clusters for English, Arabic, and short abbreviations
    private val clubAliasGroups: List<List<String>> = listOf(
        listOf("real madrid", "ريال مدريد", "الريال", "rma"),
        listOf("barcelona", "fc barcelona", "barca", "برشلونة", "برشلونه", "البارسا", "fcb"),
        listOf("atletico madrid", "atletico", "اتلتيكو مدريد", "أتلتيكو مدريد", "atm"),
        listOf("sevilla", "اشبيلية", "إشبيلية"),
        listOf("real sociedad", "ريال سوسيداد", "سوسيداد"),
        listOf("villarreal", "فياريال"),
        listOf("athletic bilbao", "athletic club", "اتلتيك بلباو"),
        listOf("manchester city", "man city", "مانشستر سيتي", "السيتي", "mci"),
        listOf("manchester united", "man united", "man utd", "مانشستر يونايتد", "اليونايتد", "mun"),
        listOf("arsenal", "ارسنال", "أرسنال", "المدفعجية", "ars"),
        listOf("liverpool", "ليفربول", "الريدز", "liv"),
        listOf("chelsea", "تشيلسي", "che"),
        listOf("tottenham", "tottenham hotspur", "spurs", "توتنهام", "tot"),
        listOf("newcastle", "newcastle united", "نيوكاسل", "new"),
        listOf("aston villa", "استون فيلا", "أستون فيلا", "avl"),
        listOf("west ham", "وست هام"),
        listOf("brighton", "برايتون"),
        listOf("paris saint germain", "paris sg", "psg", "باريس سان جيرمان", "باريس"),
        listOf("marseille", "مارسيليا", "اولمبيك مارسيليا"),
        listOf("lyon", "ليون", "اولمبيك ليون"),
        listOf("monaco", "موناكو"),
        listOf("bayern munich", "bayern munchen", "bayern", "بايرن ميونخ", "بايرن", "fcb"),
        listOf("borussia dortmund", "dortmund", "بوروسيا دورتموند", "دورتموند", "bvb"),
        listOf("bayer leverkusen", "leverkusen", "باير ليفركوزن", "ليفركوزن"),
        listOf("rb leipzig", "leipzig", "لايبزيغ"),
        listOf("inter milan", "internazionale", "fc internazionale", "انتر ميلان", "إنتر ميلان", "الانتر"),
        listOf("ac milan", "milan", "ميلان", "اي سي ميلان"),
        listOf("juventus", "juve", "يوفنتوس", "اليوفي", "juv"),
        listOf("napoli", "نابولي"),
        listOf("roma", "as roma", "روما"),
        listOf("lazio", "لاتسيو"),
        listOf("atalanta", "اتالانتا", "أتالانتا"),
        listOf("al nassr", "al-nassr", "alnassr", "النصر", "نصر"),
        listOf("al hilal", "al-hilal", "alhilal", "الهلال", "هلال"),
        listOf("al ittihad", "al-ittihad", "alittihad", "ittihad", "الاتحاد", "اتحاد جدة"),
        listOf("al ahli", "al-ahli", "alahli", "الاهلي السعودي", "اهلي جدة"),
        listOf("al ahly", "al-ahly", "alahly", "الاهلي المصري", "الاهلي"),
        listOf("al shabab", "al-shabab", "alshabab", "الشباب"),
        listOf("al ettifaq", "al-ettifaq", "alettifaq", "الاتفاق"),
        listOf("al qadsiah", "al qadisiyah", "القادسية"),
        listOf("al taawoun", "al-taawoun", "التعاون"),
        listOf("al fateh", "al-fateh", "الفتح"),
        listOf("al riyadh", "الرياض"),
        listOf("damac", "ضمك"),
        listOf("zamalek", "الزمالك"),
        listOf("pyramids", "بيراميدز"),
        listOf("wydad", "الوداد"),
        listOf("raja", "الرجاء"),
        listOf("esperance", "الترجي"),
        listOf("mamelodi sundowns", "sundowns", "صن داونز"),
        listOf("real madrid vs barcelona", "el clasico", "الكلاسيكو")
    )

    private val aliasLookup: Map<String, Set<String>> = buildMap<String, MutableSet<String>> {
        for (group in clubAliasGroups) {
            val normalizedGroup = group.map { normalizeText(it) }.filter { it.isNotBlank() }.toSet()
            for (term in normalizedGroup) {
                getOrPut(term) { linkedSetOf() }.addAll(normalizedGroup)
            }
        }
    }

    private val competitionAliases: Map<CompetitionCategory, List<String>> = mapOf(
        CompetitionCategory.PREMIER_LEAGUE to listOf("premier league", "epl", "الدوري الانجليزي", "البريميرليج"),
        CompetitionCategory.LA_LIGA to listOf("la liga", "laliga", "الدوري الاسباني", "الليغا"),
        CompetitionCategory.CHAMPIONS_LEAGUE to listOf("uefa champions league", "champions league", "ucl", "دوري ابطال اوروبا", "ابطال اوروبا"),
        CompetitionCategory.EUROPA_LEAGUE to listOf("europa league", "uel", "الدوري الاوروبي"),
        CompetitionCategory.BUNDESLIGA to listOf("bundesliga", "الدوري الالماني"),
        CompetitionCategory.SERIE_A to listOf("serie a", "الدوري الايطالي"),
        CompetitionCategory.LIGUE_1 to listOf("ligue 1", "الدوري الفرنسي"),
        CompetitionCategory.SAUDI_PRO_LEAGUE to listOf("saudi pro league", "roshn", "spl", "دوري روشن", "الدوري السعودي")
    )

    class PreparedChannel(
        val channel: LiveChannel,
        val searchTargetLower: String,
        val normalizedKey: String,
        val epgLookupKeys: List<String>,
        val isImportedPriority: Boolean,
        val importedRank: Int,
        val isExtendedPrioritySports: Boolean = false,
        val extendedRank: Int = Int.MAX_VALUE
    )

    class PreparedIndex(
        val allChannels: List<PreparedChannel>,
        val channelById: Map<String, LiveChannel>,
        val matchMappingsByMatchId: Map<String, List<ChannelMapping>>,
        val competitionMappings: List<ChannelMapping>,
        val broadcasterCandidates: List<PreparedChannel>,
        val wordIndex: Map<String, List<PreparedChannel>>,
        val useDirectScan: Boolean,
        val epgByChannelKey: Map<String, List<EpgProgrammeEntity>> = emptyMap()
    )

    fun prepareIndex(
        channels: List<LiveChannel>,
        mappings: List<ChannelMapping>,
        epgProgrammes: List<EpgProgrammeEntity> = emptyList()
    ): PreparedIndex {
        if (channels.isEmpty()) {
            return PreparedIndex(
                allChannels = emptyList(),
                channelById = emptyMap(),
                matchMappingsByMatchId = emptyMap(),
                competitionMappings = emptyList(),
                broadcasterCandidates = emptyList(),
                wordIndex = emptyMap(),
                useDirectScan = true,
                epgByChannelKey = emptyMap()
            )
        }

        val epgByChannelKey = HashMap<String, MutableList<EpgProgrammeEntity>>()
        for (prog in epgProgrammes) {
            val keys = buildSet {
                add(prog.channelEpgId.trim().lowercase(Locale.US))
                add(prog.channelEpgId.trim().substringBefore('@').lowercase(Locale.US))
                add(ArabicSportsCatalog.normalizeChannelKey(prog.channelDisplayName, prog.channelEpgId))
                add(ArabicSportsCatalog.normalizeChannelKey(prog.channelEpgId, null))
            }.filter { it.isNotBlank() }
            for (k in keys) {
                epgByChannelKey.getOrPut(k) { ArrayList(4) }.add(prog)
            }
        }

        val channelById = HashMap<String, LiveChannel>(channels.size * 2)
        val preparedAll = ArrayList<PreparedChannel>(channels.size)
        val useDirectScan = channels.size <= 250
        val broadcasterCandidates = ArrayList<PreparedChannel>(minOf(channels.size, 512))
        val wordIndex = HashMap<String, MutableList<PreparedChannel>>(
            if (useDirectScan) 0 else channels.size * 3
        )

        for (ch in channels) {
            channelById[ch.id] = ch
            val target = buildSearchTargetLower(ch)
            val normKey = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.tvgId)
            val lookupKeys = buildList {
                ch.tvgId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }?.let {
                    add(it)
                    add(it.substringBefore('@'))
                }
                add(normKey)
                ArabicSportsCatalog.normalizeChannelKey(ch.originalName ?: ch.name, null).takeIf { it != normKey }?.let {
                    add(it)
                }
            }.distinct()

            val entry = PreparedChannel(
                channel = ch,
                searchTargetLower = target,
                normalizedKey = normKey,
                epgLookupKeys = lookupKeys,
                isImportedPriority = ArabicSportsCatalog.isImportedPriorityChannel(ch),
                importedRank = ArabicSportsCatalog.importedPriorityOrderRank(ch),
                isExtendedPrioritySports = com.example.live.data.api.ExtendedLiveSportsProvider.isExtendedSportsChannel(ch),
                extendedRank = ArabicSportsCatalog.extendedLiveSportsOrderRank(ch)
            )
            preparedAll.add(entry)
            if (!useDirectScan) {
                if (entry.isImportedPriority || entry.isExtendedPrioritySports || ch.isFootball || ch.isSports || broadcasterHintTokens.any { target.contains(it) }) {
                    broadcasterCandidates.add(entry)
                }
                val words = target.split(tokenSplitRegex)
                val seenWords = HashSet<String>(words.size)
                for (w in words) {
                    if (w.length >= 4 && seenWords.add(w)) {
                        wordIndex.getOrPut(w) { ArrayList(2) }.add(entry)
                    }
                }
            }
        }

        val matchMappingsByMatchId = HashMap<String, MutableList<ChannelMapping>>()
        val competitionMappings = ArrayList<ChannelMapping>()
        for (m in mappings) {
            val mid = m.matchId
            if (mid != null) {
                matchMappingsByMatchId.getOrPut(mid) { ArrayList(2) }.add(m)
            } else {
                competitionMappings.add(m)
            }
        }

        return PreparedIndex(
            allChannels = preparedAll,
            channelById = channelById,
            matchMappingsByMatchId = matchMappingsByMatchId,
            competitionMappings = competitionMappings,
            broadcasterCandidates = broadcasterCandidates,
            wordIndex = wordIndex,
            useDirectScan = useDirectScan,
            epgByChannelKey = epgByChannelKey
        )
    }

    fun matchChannelsForFixture(
        match: FootballMatch,
        channels: List<LiveChannel>,
        mappings: List<ChannelMapping>,
        epgProgrammes: List<EpgProgrammeEntity> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): List<MatchedChannel> {
        if (channels.isEmpty()) return emptyList()
        return matchChannelsForFixture(
            match = match,
            index = prepareIndex(channels, mappings, epgProgrammes),
            nowMs = nowMs
        )
    }

    fun matchChannelsForFixture(
        match: FootballMatch,
        index: PreparedIndex,
        nowMs: Long = System.currentTimeMillis()
    ): List<MatchedChannel> {
        if (index.allChannels.isEmpty()) return emptyList()

        val scored = linkedMapOf<String, MatchedChannel>()

        // 1. Explicit match-level manual mappings (highest priority)
        index.matchMappingsByMatchId[match.id]?.forEach { mapping ->
            val ch = index.channelById[mapping.channelId] ?: return@forEach
            scored[ch.id] = MatchedChannel(
                channel = ch,
                matchReason = "Assigned to match",
                isManualMapping = true,
                priorityScore = 2000,
                confidence = BroadcastMatchConfidence.MANUAL
            )
        }

        // 2. Explicit competition-level manual mappings
        for (mapping in index.competitionMappings) {
            val matchesComp = (mapping.competitionCategory != null && mapping.competitionCategory == match.competitionCategory) ||
                (!mapping.competitionName.isNullOrBlank() &&
                    match.competitionName.contains(mapping.competitionName, ignoreCase = true))
            if (!matchesComp) continue
            val ch = index.channelById[mapping.channelId] ?: continue
            if (!scored.containsKey(ch.id)) {
                scored[ch.id] = MatchedChannel(
                    channel = ch,
                    matchReason = "Assigned to ${match.competitionCategory.shortName}",
                    isManualMapping = true,
                    priorityScore = 1500,
                    confidence = BroadcastMatchConfidence.MANUAL
                )
            }
        }

        val homeVariants = expandTeamAliases(match.homeTeam.name, null)
        val awayVariants = expandTeamAliases(match.awayTeam.name, null)
        val compVariants = expandCompetitionAliases(match.competitionCategory, match.competitionName)
        val kickoffMs = match.kickoffEpochSeconds * 1000L

        val teamTokens = extractTeamTokens(match.homeTeam.name) + extractTeamTokens(match.awayTeam.name)
        val competitionKeywords = competitionBroadcasterKeywords(
            category = match.competitionCategory,
            rawName = "${match.competitionName} ${match.competitionCountry}"
        )
        val cleanComp = match.competitionName.lowercase(Locale.US)
        val isAfricanComp = isAfricanCompetition(match.competitionCategory, "${match.competitionName} ${match.competitionCountry}")

        val candidates: Iterable<PreparedChannel> = if (index.useDirectScan) {
            index.allChannels
        } else {
            val pool = LinkedHashMap<String, PreparedChannel>(index.broadcasterCandidates.size + 16)
            for (cand in index.broadcasterCandidates) {
                pool[cand.channel.id] = cand
            }
            for (token in teamTokens) {
                for (word in token.split(tokenSplitRegex)) {
                    if (word.length >= 4) {
                        index.wordIndex[word]?.forEach { pool[it.channel.id] = it }
                    }
                }
            }
            if (cleanComp.length >= 4) {
                for (word in cleanComp.split(tokenSplitRegex)) {
                    if (word.length >= 4) {
                        index.wordIndex[word]?.forEach { pool[it.channel.id] = it }
                    }
                }
            }
            pool.values
        }

        for (entry in candidates) {
            val ch = entry.channel
            if (scored.containsKey(ch.id)) continue

            // 3. Background EPG schedule verification (checked for ALL channels with EPG entries)
            val epgHit = matchViaEpgSchedule(
                entry = entry,
                epgByChannelKey = index.epgByChannelKey,
                kickoffMs = kickoffMs,
                homeVariants = homeVariants,
                awayVariants = awayVariants,
                compVariants = compVariants
            )
            if (epgHit != null) {
                scored[ch.id] = epgHit
                continue
            }

            // Non-sports entertainment channels (e.g. MBC 3 USA) never auto-attach to football fixtures
            if (!ch.isSports && !ch.isFootball && ch.category.equals("Kids", ignoreCase = true)) {
                continue
            }

            // CRITICAL ACCURACY GUARD:
            // Imported 12 priority channels & extended beIN sports channels NEVER guess broadcasts
            // based on channel name or sports rights; they only attach via verified EPG or manual mapping.
            if (entry.isImportedPriority || entry.isExtendedPrioritySports) {
                continue
            }

            // 4. Existing broadcaster catalog fallback (used for non-imported sources when EPG didn't match)
            val searchTarget = entry.searchTargetLower
            var autoScore = 0
            var reason: String? = null

            if (teamTokens.any { token -> searchTarget.contains(token) }) {
                autoScore += 180
                reason = "Matches club broadcast"
            }

            if (cleanComp.length >= 4 && searchTarget.contains(cleanComp)) {
                autoScore += 150
                reason = reason ?: "Matches ${match.competitionCategory.shortName}"
            }

            if (competitionKeywords.any { kw -> searchTarget.contains(kw) }) {
                autoScore += 90
                reason = reason ?: "${match.competitionCategory.shortName} broadcaster"
            }

            val primaryBonus = primaryCompetitionBroadcasterBonus(
                category = match.competitionCategory,
                isAfricanCompetition = isAfricanComp,
                searchTarget = searchTarget
            )
            if (primaryBonus > 0) {
                autoScore += primaryBonus
                reason = reason ?: when {
                    match.competitionCategory == CompetitionCategory.SAUDI_PRO_LEAGUE -> "Saudi football broadcaster"
                    isAfricanComp -> "African football broadcaster"
                    else -> "MENA ${match.competitionCategory.shortName} broadcaster"
                }
            }

            if (autoScore > 0 && (ch.isFootball || ch.isSports)) {
                autoScore += 25
            }

            if (autoScore >= 90 && reason != null) {
                scored[ch.id] = MatchedChannel(
                    channel = ch,
                    matchReason = reason,
                    isManualMapping = false,
                    priorityScore = autoScore,
                    confidence = BroadcastMatchConfidence.CATALOG_FALLBACK
                )
            }
        }

        val sorted = scored.values.sortedWith(
            compareBy<MatchedChannel> { it.confidence.sortOrder }
                .thenBy { item ->
                    val importedRank = ArabicSportsCatalog.importedPriorityOrderRank(item.channel)
                    if (importedRank != Int.MAX_VALUE) 0 else {
                        val extRank = ArabicSportsCatalog.extendedLiveSportsOrderRank(item.channel)
                        if (extRank != Int.MAX_VALUE) 1 else 2
                    }
                }
                .thenBy { item ->
                    val importedRank = ArabicSportsCatalog.importedPriorityOrderRank(item.channel)
                    if (importedRank != Int.MAX_VALUE) importedRank
                    else ArabicSportsCatalog.extendedLiveSportsOrderRank(item.channel)
                }
                .thenByDescending { it.priorityScore }
                .thenByDescending { it.channel.isFavorite }
                .thenBy { it.channel.name }
        )

        val recommendedId = sorted.firstOrNull {
            it.confidence == BroadcastMatchConfidence.CONFIRMED_EPG ||
                it.confidence == BroadcastMatchConfidence.MANUAL
        }?.channel?.id

        return if (recommendedId == null) {
            sorted
        } else {
            sorted.map { item ->
                if (item.channel.id == recommendedId) item.copy(isRecommended = true) else item
            }
        }
    }

    private fun matchViaEpgSchedule(
        entry: PreparedChannel,
        epgByChannelKey: Map<String, List<EpgProgrammeEntity>>,
        kickoffMs: Long,
        homeVariants: Set<String>,
        awayVariants: Set<String>,
        compVariants: Set<String>
    ): MatchedChannel? {
        if (epgByChannelKey.isEmpty()) return null
        val channelProgrammes = entry.epgLookupKeys
            .flatMap { key -> epgByChannelKey[key].orEmpty() }
            .distinctBy { it.id }
        if (channelProgrammes.isEmpty()) return null

        var bestConfirmed: Pair<Int, EpgProgrammeEntity>? = null
        var bestUncertain: Pair<Int, EpgProgrammeEntity>? = null

        for (prog in channelProgrammes) {
            if (!overlapsFixtureWindow(prog, kickoffMs)) continue

            val progText = normalizeText("${prog.title} ${prog.description.orEmpty()} ${prog.category.orEmpty()}")
            if (progText.isBlank()) continue

            val homeHit = containsAnyVariant(progText, homeVariants)
            val awayHit = containsAnyVariant(progText, awayVariants)
            val compHit = compVariants.isNotEmpty() && containsAnyVariant(progText, compVariants)
            val looksLikeMatchListing = progText.contains(" vs ") || progText.contains(" v ") ||
                progText.contains("ضد") || progText.contains("مباراة") || prog.isFootballMatch

            val timeProximityBonus = if (kickoffMs > 0L) {
                val midProg = (prog.startEpochMs + prog.endEpochMs) / 2L
                val diffHours = kotlin.math.abs(midProg - kickoffMs) / 3_600_000L
                (30 - diffHours.toInt() * 10).coerceAtLeast(0)
            } else 15

            if (homeHit && awayHit) {
                val score = 1200 + timeProximityBonus + if (compHit) 40 else 0
                if (bestConfirmed == null || score > bestConfirmed.first) {
                    bestConfirmed = score to prog
                }
            } else if ((homeHit xor awayHit) && (compHit || looksLikeMatchListing)) {
                val score = 600 + timeProximityBonus + if (compHit) 25 else 0
                if (bestUncertain == null || score > bestUncertain.first) {
                    bestUncertain = score to prog
                }
            }
        }

        bestConfirmed?.let { (score, prog) ->
            val finalScore = when {
                entry.isImportedPriority -> score + (200 - entry.importedRank).coerceAtLeast(0)
                entry.isExtendedPrioritySports -> score + (180 - entry.extendedRank).coerceAtLeast(0)
                else -> score
            }
            return MatchedChannel(
                channel = entry.channel,
                matchReason = "Confirmed broadcast match",
                isManualMapping = false,
                priorityScore = finalScore,
                confidence = BroadcastMatchConfidence.CONFIRMED_EPG,
                epgProgramTitle = prog.title
            )
        }

        bestUncertain?.let { (score, prog) ->
            val finalScore = when {
                entry.isImportedPriority -> score + (100 - entry.importedRank).coerceAtLeast(0)
                entry.isExtendedPrioritySports -> score + (90 - entry.extendedRank).coerceAtLeast(0)
                else -> score
            }
            return MatchedChannel(
                channel = entry.channel,
                matchReason = "Possible broadcast (unconfirmed title)",
                isManualMapping = false,
                priorityScore = finalScore,
                confidence = BroadcastMatchConfidence.UNCERTAIN_EPG,
                epgProgramTitle = prog.title
            )
        }

        return null
    }

    private fun overlapsFixtureWindow(prog: EpgProgrammeEntity, kickoffMs: Long): Boolean {
        if (kickoffMs <= 0L) return true
        // Match duration (~105-120m) plus pre/post-kickoff tolerance & delayed kickoff margin
        val windowStart = kickoffMs - 20 * 60_000L
        val windowEnd = kickoffMs + 140 * 60_000L
        return prog.endEpochMs >= windowStart && prog.startEpochMs <= windowEnd
    }

    private fun containsAnyVariant(normalizedText: String, variants: Set<String>): Boolean {
        if (variants.isEmpty()) return false
        val paddedText = " $normalizedText "
        for (variant in variants) {
            if (variant.isBlank()) continue
            if (variant.length <= 4) {
                if (paddedText.contains(" $variant ")) return true
            } else {
                if (normalizedText.contains(variant)) return true
            }
        }
        return false
    }

    private fun expandTeamAliases(rawName: String, shortName: String?): Set<String> {
        val out = linkedSetOf<String>()
        val norm = normalizeText(rawName)
        if (norm.isBlank()) return out

        out.add(norm)
        aliasLookup[norm]?.let { out.addAll(it) }

        val normShort = shortName?.let(::normalizeText)?.takeIf { it.length >= 2 }
        if (normShort != null) {
            out.add(normShort)
            aliasLookup[normShort]?.let { out.addAll(it) }
        }

        val withoutPrefixes = norm
            .removePrefix("fc ")
            .removePrefix("cf ")
            .removePrefix("ac ")
            .removePrefix("sc ")
            .removeSuffix(" fc")
            .removeSuffix(" cf")
            .trim()
        if (withoutPrefixes.length >= 3) {
            out.add(withoutPrefixes)
            aliasLookup[withoutPrefixes]?.let { out.addAll(it) }
        }

        if (withoutPrefixes.startsWith("al ")) {
            val bare = withoutPrefixes.removePrefix("al ").trim()
            if (bare.length >= 4) {
                out.add("al $bare")
                aliasLookup["al $bare"]?.let { out.addAll(it) }
            }
        }

        for (token in extractTeamTokens(rawName)) {
            val nt = normalizeText(token)
            if (nt.length >= 4) {
                out.add(nt)
                aliasLookup[nt]?.let { out.addAll(it) }
            }
        }
        return out
    }

    private fun expandCompetitionAliases(category: CompetitionCategory, rawName: String): Set<String> {
        val out = linkedSetOf<String>()
        val normRaw = normalizeText(rawName)
        if (normRaw.length >= 4) out.add(normRaw)
        val normDisp = normalizeText(category.displayName)
        if (normDisp.length >= 4 && category != CompetitionCategory.ALL && category != CompetitionCategory.OTHER) {
            out.add(normDisp)
        }
        competitionAliases[category]?.forEach { alias ->
            val na = normalizeText(alias)
            if (na.isNotBlank()) out.add(na)
        }
        return out
    }

    private fun normalizeText(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(diacriticRegex, "")
            .replace("أ", "ا")
            .replace("إ", "ا")
            .replace("آ", "ا")
            .replace("ة", "ه")
            .replace("ى", "ي")
            .replace("ؤ", "و")
            .replace("ئ", "ي")
            .replace("-", " ")
            .replace("_", " ")
            .replace(tokenSplitRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun buildSearchTargetLower(ch: LiveChannel): String {
        val tvg = ch.tvgId
        return if (tvg.isNullOrBlank()) {
            "${ch.name} ${ch.category}".lowercase(Locale.US)
        } else {
            "${ch.name} ${ch.category} $tvg".lowercase(Locale.US)
        }
    }

    private fun extractTeamTokens(teamName: String): List<String> {
        val ignored = setOf(
            "fc", "sc", "cf", "ac", "al", "united", "city", "club", "sport", "sports",
            "real", "inter", "saint", "olympic", "national", "athletic", "atletico", "sporting"
        )
        val normalized = teamName.lowercase(Locale.US)
        val tokens = normalized.split(" ", "-", ".").filter { it.length >= 4 && it !in ignored }
        val compound = if (normalized.startsWith("al-") || normalized.startsWith("al ")) {
            listOf(normalized, normalized.replace("-", " "))
        } else {
            emptyList()
        }
        return (compound + tokens).distinct()
    }

    private fun isAfricanCompetition(category: CompetitionCategory, rawText: String): Boolean {
        if (category != CompetitionCategory.OTHER && category != CompetitionCategory.ALL) return false
        val lower = rawText.lowercase(Locale.US)
        return africanLeagueTokens.any { lower.contains(it) }
    }

    private fun primaryCompetitionBroadcasterBonus(
        category: CompetitionCategory,
        isAfricanCompetition: Boolean,
        searchTarget: String
    ): Int {
        val isBein = searchTarget.contains("bein") || searchTarget.contains("بي ان") || searchTarget.contains("بي إن")
        val isBeinNews = isBein && (searchTarget.contains("news") || searchTarget.contains("اخبار") || searchTarget.contains("إخبار"))
        val isBeinMax = isBein && searchTarget.contains("max")
        val isThmanyah = searchTarget.contains("thmanyah") || searchTarget.contains("thamanya") || searchTarget.contains("ثمانية") || searchTarget.contains("ثمانيه")
        val isSsc = searchTarget.contains("ssc") || searchTarget.contains("ksa sport") || searchTarget.contains("riyadiya")
        val isSuperSport = searchTarget.contains("supersport") || searchTarget.contains("super sport")
        val isEspnAfrica = searchTarget.contains("espn") && searchTarget.contains("africa")
        val isMajorBeinComp = category == CompetitionCategory.PREMIER_LEAGUE ||
            category == CompetitionCategory.LA_LIGA ||
            category == CompetitionCategory.CHAMPIONS_LEAGUE ||
            category == CompetitionCategory.EUROPA_LEAGUE

        return when {
            category == CompetitionCategory.SAUDI_PRO_LEAGUE && isThmanyah -> 85
            category == CompetitionCategory.SAUDI_PRO_LEAGUE && isSsc -> 75
            isMajorBeinComp && isBein && !isBeinNews && !isBeinMax -> 95
            isMajorBeinComp && isBeinMax -> 80
            isMajorBeinComp && isBeinNews -> 30
            isAfricanCompetition && isSuperSport -> 95
            isAfricanCompetition && isEspnAfrica -> 90
            else -> 0
        }
    }

    private fun competitionBroadcasterKeywords(
        category: CompetitionCategory,
        rawName: String
    ): List<String> {
        return when (category) {
            CompetitionCategory.SAUDI_PRO_LEAGUE -> listOf(
                "thmanyah", "thamanya", "ثمانية", "ssc", "saudi sport", "roshn", "spl", "shahid", "riyadiya"
            )
            CompetitionCategory.PREMIER_LEAGUE -> listOf(
                "bein sport", "bein", "premier league", "epl", "supersport", "sky sport", "tnt sport", "nbc", "usa network", "peacock"
            )
            CompetitionCategory.LA_LIGA -> listOf(
                "bein sport", "bein", "la liga", "laliga", "supersport", "movistar", "espn+", "espn deportes"
            )
            CompetitionCategory.CHAMPIONS_LEAGUE -> listOf(
                "bein sport", "bein", "champions league", "ucl", "supersport", "tnt sport", "paramount", "cbs sport", "dazn"
            )
            CompetitionCategory.BUNDESLIGA -> listOf(
                "bundesliga", "bein sport", "sky sport", "dazn", "espn"
            )
            CompetitionCategory.SERIE_A -> listOf(
                "serie a", "abu dhabi", "ad sport", "tnt sport", "paramount", "dazn"
            )
            CompetitionCategory.LIGUE_1 -> listOf(
                "ligue 1", "bein sport", "bein", "dazn", "canal+"
            )
            CompetitionCategory.EUROPA_LEAGUE -> listOf(
                "bein sport", "bein", "europa league", "supersport", "tnt sport", "paramount", "cbs sport"
            )
            CompetitionCategory.ALL, CompetitionCategory.OTHER -> {
                val lower = rawName.lowercase(Locale.US)
                when {
                    africanLeagueTokens.any { lower.contains(it) } -> listOf(
                        "supersport", "super sport", "espn africa", "bein", "on time", "ontime", "arryadia"
                    )
                    lower.contains("arab") || lower.contains("gulf") || lower.contains("asia") || lower.contains("saudi") -> listOf(
                        "thmanyah", "thamanya", "ssc", "alkass", "bein", "ad sport", "abu dhabi", "dubai sport"
                    )
                    else -> emptyList()
                }
            }
        }
    }
}
