package com.example.live.data.repositories

import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import java.util.Locale

data class MatchedChannel(
    val channel: LiveChannel,
    val matchReason: String,
    val isManualMapping: Boolean,
    val priorityScore: Int
)

object MatchChannelMatcher {

    private val broadcasterHintTokens = listOf(
        "ssc", "saudi sport", "roshn", "spl", "thmanyah", "ثمانية", "shahid", "riyadiya",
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

    class PreparedChannel(
        val channel: LiveChannel,
        val searchTargetLower: String
    )

    class PreparedIndex(
        val allChannels: List<PreparedChannel>,
        val channelById: Map<String, LiveChannel>,
        val matchMappingsByMatchId: Map<String, List<ChannelMapping>>,
        val competitionMappings: List<ChannelMapping>,
        val broadcasterCandidates: List<PreparedChannel>,
        val wordIndex: Map<String, List<PreparedChannel>>,
        val useDirectScan: Boolean
    )

    fun prepareIndex(
        channels: List<LiveChannel>,
        mappings: List<ChannelMapping>
    ): PreparedIndex {
        if (channels.isEmpty()) {
            return PreparedIndex(
                allChannels = emptyList(),
                channelById = emptyMap(),
                matchMappingsByMatchId = emptyMap(),
                competitionMappings = emptyList(),
                broadcasterCandidates = emptyList(),
                wordIndex = emptyMap(),
                useDirectScan = true
            )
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
            val entry = PreparedChannel(ch, target)
            preparedAll.add(entry)
            if (!useDirectScan) {
                if (ch.isFootball || ch.isSports || broadcasterHintTokens.any { target.contains(it) }) {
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
            useDirectScan = useDirectScan
        )
    }

    fun matchChannelsForFixture(
        match: FootballMatch,
        channels: List<LiveChannel>,
        mappings: List<ChannelMapping>
    ): List<MatchedChannel> {
        if (channels.isEmpty()) return emptyList()
        return matchChannelsForFixture(match, prepareIndex(channels, mappings))
    }

    fun matchChannelsForFixture(
        match: FootballMatch,
        index: PreparedIndex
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
                priorityScore = 1000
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
                    priorityScore = 500
                )
            }
        }

        // 3. Automatic metadata matching using team names, competition name, and broadcast aliases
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

            // Priority regional football broadcaster bonuses:
            // - beIN SPORTS for MENA Premier League, La Liga & UEFA competitions
            // - Thmanyah & SSC for Saudi competitions
            // - SuperSport & ESPN Africa for African football coverage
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
                    priorityScore = autoScore
                )
            }
        }

        return scored.values.sortedWith(
            compareByDescending<MatchedChannel> { it.priorityScore }
                .thenByDescending { it.channel.isFavorite }
                .thenBy { it.channel.name }
        )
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
        val ignored = setOf("fc", "sc", "cf", "ac", "al", "united", "city", "club", "sport", "real", "inter")
        val normalized = teamName.lowercase(Locale.US)
        val tokens = normalized.split(" ", "-", ".").filter { it.length >= 4 && it !in ignored }
        val compound = if (normalized.startsWith("al-") || normalized.startsWith("al ")) {
            listOf(normalized)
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
        val isThmanyah = searchTarget.contains("thmanyah") || searchTarget.contains("ثمانية") || searchTarget.contains("ثمانيه")
        val isSsc = searchTarget.contains("ssc") || searchTarget.contains("ksa sport") || searchTarget.contains("riyadiya")
        val isSuperSport = searchTarget.contains("supersport") || searchTarget.contains("super sport")
        val isEspnAfrica = searchTarget.contains("espn") && searchTarget.contains("africa")

        return when {
            category == CompetitionCategory.SAUDI_PRO_LEAGUE && isThmanyah -> 85
            category == CompetitionCategory.SAUDI_PRO_LEAGUE && isSsc -> 75
            (category == CompetitionCategory.PREMIER_LEAGUE ||
                category == CompetitionCategory.LA_LIGA ||
                category == CompetitionCategory.CHAMPIONS_LEAGUE ||
                category == CompetitionCategory.EUROPA_LEAGUE) && isBein -> 85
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
                "thmanyah", "ثمانية", "ssc", "saudi sport", "roshn", "spl", "shahid", "riyadiya"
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
                        "thmanyah", "ssc", "alkass", "bein", "ad sport", "abu dhabi", "dubai sport"
                    )
                    else -> emptyList()
                }
            }
        }
    }
}
