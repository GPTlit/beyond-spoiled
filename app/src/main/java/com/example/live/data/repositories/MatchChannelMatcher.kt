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
        "ssc", "saudi sport", "roshn", "spl", "thmanyah", "shahid", "riyadiya",
        "premier league", "epl", "sky sport", "tnt sport", "usa network", "peacock",
        "bein", "la liga", "laliga", "movistar", "espn", "champions league", "ucl",
        "paramount", "cbs sport", "dazn", "bundesliga", "serie a", "abu dhabi",
        "ad sport", "ligue 1", "canal+", "europa league", "alkass", "sport"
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
        val competitionKeywords = competitionBroadcasterKeywords(match.competitionCategory, match.competitionName)
        val cleanComp = match.competitionName.lowercase(Locale.US)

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

    private fun competitionBroadcasterKeywords(
        category: CompetitionCategory,
        rawName: String
    ): List<String> {
        return when (category) {
            CompetitionCategory.SAUDI_PRO_LEAGUE -> listOf(
                "ssc", "saudi sport", "roshn", "spl", "thmanyah", "shahid", "riyadiya"
            )
            CompetitionCategory.PREMIER_LEAGUE -> listOf(
                "premier league", "epl", "sky sport", "tnt sport", "usa network", "peacock", "bein sport"
            )
            CompetitionCategory.LA_LIGA -> listOf(
                "la liga", "laliga", "bein sport", "movistar", "espn+", "espn deportes"
            )
            CompetitionCategory.CHAMPIONS_LEAGUE -> listOf(
                "champions league", "ucl", "bein sport", "tnt sport", "paramount", "cbs sport", "dazn"
            )
            CompetitionCategory.BUNDESLIGA -> listOf(
                "bundesliga", "sky sport", "dazn", "espn"
            )
            CompetitionCategory.SERIE_A -> listOf(
                "serie a", "abu dhabi", "ad sport", "tnt sport", "paramount", "dazn"
            )
            CompetitionCategory.LIGUE_1 -> listOf(
                "ligue 1", "bein sport", "dazn", "canal+"
            )
            CompetitionCategory.EUROPA_LEAGUE -> listOf(
                "europa league", "bein sport", "tnt sport", "paramount", "cbs sport"
            )
            CompetitionCategory.ALL, CompetitionCategory.OTHER -> {
                val lower = rawName.lowercase(Locale.US)
                if (lower.contains("arab") || lower.contains("gulf") || lower.contains("asia")) {
                    listOf("alkass", "ssc", "bein", "ad sport", "abu dhabi")
                } else {
                    emptyList()
                }
            }
        }
    }
}
