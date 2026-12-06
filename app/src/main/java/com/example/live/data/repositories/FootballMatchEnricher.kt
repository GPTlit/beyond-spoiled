package com.example.live.data.repositories

import com.example.live.data.api.ExternalFixtureCandidate
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchLiveStreamSource
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.TeamLineup
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

object FootballMatchEnricher {

    private val TEAM_ALIASES = mapOf(
        "manutd" to "manchesterunited",
        "manchesterutd" to "manchesterunited",
        "mufc" to "manchesterunited",
        "mancity" to "manchestercity",
        "mcfc" to "manchestercity",
        "psg" to "parissaintgermain",
        "parissg" to "parissaintgermain",
        "spurs" to "tottenhamhotspur",
        "tottenham" to "tottenhamhotspur",
        "wolves" to "wolverhamptonwanderers",
        "wolverhampton" to "wolverhamptonwanderers",
        "brighton" to "brightonhovealbion",
        "newcastle" to "newcastleunited",
        "westham" to "westhamunited",
        "leicester" to "leicestercity",
        "leeds" to "leedsunited",
        "nottmforest" to "nottinghamforest",
        "nottingham" to "nottinghamforest",
        "atletico" to "atleticomadrid",
        "atleticodemadrid" to "atleticomadrid",
        "athleticbilbao" to "athleticclub",
        "barca" to "barcelona",
        "inter" to "intermilan",
        "internazionale" to "intermilan",
        "acmilan" to "milan",
        "bayern" to "bayernmunich",
        "bayernmunchen" to "bayernmunich",
        "bayerleverkusen" to "leverkusen",
        "dortmund" to "borussiadortmund",
        "bvb" to "borussiadortmund",
        "alhilal" to "alhilalsaudi",
        "alnassr" to "alnassrriyadh",
        "alittihad" to "alittihadjiddah",
        "alahli" to "alahlisaudi"
    )

    private val STRIP_TOKENS = setOf(
        "fc", "cf", "sc", "ac", "as", "afc", "ssc", "cd", "ud", "rcd", "ss", "sv",
        "club", "de", "la", "el", "real", "sporting", "saudi", "riyadh", "jeddah"
    )

    fun normalizeTeamName(raw: String): String {
        val ascii = Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.US)
            .replace("&", " and ")
            .replace("-", " ")
        val tokens = ascii.split(Regex("\\s+"))
            .map { it.replace(Regex("[^a-z0-9]"), "") }
            .filter { it.isNotBlank() && it !in STRIP_TOKENS }
        val collapsed = if (tokens.isNotEmpty()) {
            tokens.joinToString("")
        } else {
            ascii.replace(Regex("[^a-z0-9]"), "")
        }
        return TEAM_ALIASES[collapsed] ?: collapsed
    }

    fun teamMatchScore(expected: String, candidate: String): Double {
        val normA = normalizeTeamName(expected)
        val normB = normalizeTeamName(candidate)
        if (normA.isBlank() || normB.isBlank()) return 0.0
        if (normA == normB) return 1.0
        if (normA.length >= 5 && normB.length >= 5 && (normA.contains(normB) || normB.contains(normA))) {
            return 0.88
        }

        val tokA = tokenizeMeaningful(expected)
        val tokB = tokenizeMeaningful(candidate)
        if (tokA.isEmpty() || tokB.isEmpty()) return 0.0
        val overlap = tokA.intersect(tokB).size
        val union = tokA.union(tokB).size
        return if (union == 0) 0.0 else overlap.toDouble() / union.toDouble()
    }

    private fun tokenizeMeaningful(raw: String): Set<String> {
        val ascii = Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.US)
            .replace("-", " ")
        return ascii.split(Regex("\\s+"))
            .map { it.replace(Regex("[^a-z0-9]"), "") }
            .filter { it.length >= 3 && it !in STRIP_TOKENS }
            .toSet()
    }

    fun findBestFixtureMatch(
        targetMatch: FootballMatch,
        candidates: List<ExternalFixtureCandidate>
    ): ExternalFixtureCandidate? {
        if (candidates.isEmpty()) return null

        var bestCandidate: ExternalFixtureCandidate? = null
        var bestScore = 0.0

        for (cand in candidates) {
            val homeScore = teamMatchScore(targetMatch.homeTeam.name, cand.homeName)
            val awayScore = teamMatchScore(targetMatch.awayTeam.name, cand.awayName)
            if (homeScore < 0.65 || awayScore < 0.65) continue

            if (targetMatch.kickoffEpochSeconds > 0L && cand.kickoffEpochSeconds > 0L) {
                val deltaSec = abs(targetMatch.kickoffEpochSeconds - cand.kickoffEpochSeconds)
                if (deltaSec > 36 * 3600L) continue
            }

            var totalScore = (homeScore + awayScore) / 2.0
            if (targetMatch.kickoffEpochSeconds > 0L && cand.kickoffEpochSeconds > 0L) {
                val deltaHours = abs(targetMatch.kickoffEpochSeconds - cand.kickoffEpochSeconds) / 3600.0
                totalScore += when {
                    deltaHours <= 3.0 -> 0.20
                    deltaHours <= 14.0 -> 0.10
                    else -> 0.0
                }
            }
            if (cand.leagueName.isNotBlank() &&
                targetMatch.competitionName.contains(cand.leagueName.take(6), ignoreCase = true)
            ) {
                totalScore += 0.05
            }

            if (totalScore > bestScore) {
                bestScore = totalScore
                bestCandidate = cand
            }
        }

        return bestCandidate
    }

    fun mergeMatchDetailBundles(
        match: FootballMatch,
        primary: MatchDetailBundle?,
        enrichments: List<MatchDetailBundle>
    ): MatchDetailBundle? {
        val nonNull = listOfNotNull(primary) + enrichments
        if (nonNull.isEmpty()) return null

        var acc = nonNull.first().copy(
            matchId = match.id,
            availabilityNote = null
        )

        for (ext in nonNull.drop(1)) {
            acc = acc.copy(
                roundLabel = acc.roundLabel?.takeIf { it.isNotBlank() } ?: ext.roundLabel,
                venue = acc.venue?.takeIf { it.isNotBlank() } ?: ext.venue,
                referee = acc.referee?.takeIf { it.isNotBlank() } ?: ext.referee,
                attendance = acc.attendance?.takeIf { it.isNotBlank() } ?: ext.attendance,
                homeLineup = mergeTeamLineup(acc.homeLineup, ext.homeLineup),
                awayLineup = mergeTeamLineup(acc.awayLineup, ext.awayLineup),
                stats = mergeStats(acc.stats, ext.stats),
                events = mergeEvents(acc.events, ext.events),
                liveCommentary = if (acc.liveCommentary.isNotEmpty()) acc.liveCommentary else ext.liveCommentary,
                homeForm = acc.homeForm ?: ext.homeForm,
                awayForm = acc.awayForm ?: ext.awayForm,
                headToHead = acc.headToHead ?: ext.headToHead,
                overallStandings = if (acc.overallStandings.isNotEmpty()) acc.overallStandings else ext.overallStandings,
                homeStandings = if (acc.homeStandings.isNotEmpty()) acc.homeStandings else ext.homeStandings,
                awayStandings = if (acc.awayStandings.isNotEmpty()) acc.awayStandings else ext.awayStandings,
                keyPlayers = if (acc.keyPlayers.isNotEmpty()) acc.keyPlayers else ext.keyPlayers,
                topScorers = if (acc.topScorers.isNotEmpty()) acc.topScorers else ext.topScorers,
                topAssists = if (acc.topAssists.isNotEmpty()) acc.topAssists else ext.topAssists,
                highlights = mergeHighlights(acc.highlights, ext.highlights),
                liveStreams = mergeLiveStreams(acc.liveStreams, ext.liveStreams),
                shotMap = if (acc.shotMap.isNotEmpty()) acc.shotMap else ext.shotMap,
                momentum = if (acc.momentum.isNotEmpty()) acc.momentum else ext.momentum,
                playerOfTheMatchId = acc.playerOfTheMatchId ?: ext.playerOfTheMatchId,
                dataProviders = emptyList(),
                broadcasts = (acc.broadcasts + ext.broadcasts).distinct(),
                lastSyncedAt = acc.lastSyncedAt ?: ext.lastSyncedAt,
                availabilityNote = null
            )
        }

        return acc.copy(
            homeLineup = acc.homeLineup?.copy(sourceProvider = null),
            awayLineup = acc.awayLineup?.copy(sourceProvider = null),
            dataProviders = emptyList(),
            availabilityNote = null
        )
    }

    private fun mergeHighlights(
        base: List<MatchHighlightClip>,
        supplement: List<MatchHighlightClip>
    ): List<MatchHighlightClip> {
        if (base.isEmpty()) return supplement.distinctBy { it.videoUrl.trim() }
        if (supplement.isEmpty()) return base.distinctBy { it.videoUrl.trim() }
        val byUrl = LinkedHashMap<String, MatchHighlightClip>(base.size + supplement.size)
        for (clip in base + supplement) {
            val key = clip.videoUrl.trim()
            if (key.isBlank()) continue
            val existing = byUrl[key]
            if (existing == null) {
                byUrl[key] = clip
            } else {
                byUrl[key] = existing.copy(
                    thumbnailUrl = existing.thumbnailUrl ?: clip.thumbnailUrl,
                    minute = existing.minute ?: clip.minute,
                    durationLabel = existing.durationLabel ?: clip.durationLabel,
                    descriptionSummary = existing.descriptionSummary ?: clip.descriptionSummary,
                    publishedAtMs = existing.publishedAtMs ?: clip.publishedAtMs,
                    youtubeVideoId = existing.youtubeVideoId ?: clip.youtubeVideoId
                )
            }
        }
        return byUrl.values.toList()
    }

    private fun mergeLiveStreams(
        base: List<MatchLiveStreamSource>,
        supplement: List<MatchLiveStreamSource>
    ): List<MatchLiveStreamSource> {
        if (base.isEmpty()) return supplement.distinctBy { it.streamUrl.trim() }
        if (supplement.isEmpty()) return base.distinctBy { it.streamUrl.trim() }
        val seen = HashSet<String>()
        val result = ArrayList<MatchLiveStreamSource>(base.size + supplement.size)
        for (src in base + supplement) {
            val key = src.streamUrl.trim()
            if (key.isNotBlank() && seen.add(key)) {
                result.add(src)
            }
        }
        return result
    }

    private fun mergeTeamLineup(primary: TeamLineup?, secondary: TeamLineup?): TeamLineup? {
        if (primary == null && secondary == null) return null
        if (primary == null) return secondary?.copy(sourceProvider = null)
        if (secondary == null) return primary.copy(sourceProvider = null)

        val primaryHasStarters = primary.starters.isNotEmpty()
        val secondaryHasStarters = secondary.starters.isNotEmpty()
        val preferSecondaryConfirmed = secondaryHasStarters &&
            secondary.confirmationStatus == LineupConfirmationStatus.CONFIRMED &&
            primary.confirmationStatus != LineupConfirmationStatus.CONFIRMED
        val base = if ((!primaryHasStarters && secondaryHasStarters) || preferSecondaryConfirmed) secondary else primary
        val supplement = if (base === primary) secondary else primary

        val mergedStarters = mergePlayers(base.starters, supplement.starters, isStarterPool = true)
        val mergedSubIn = mergePlayers(base.subbedInPlayers, supplement.subbedInPlayers, isStarterPool = false)
        val starterKeys = mergedStarters.mapTo(HashSet()) { playerLookupKey(it) }
        val subInKeys = mergedSubIn.mapTo(HashSet()) { playerLookupKey(it) }
        val mergedBench = mergePlayers(base.benchPlayers, supplement.benchPlayers, isStarterPool = false)
            .filter { p ->
                val k = playerLookupKey(p)
                k !in starterKeys && k !in subInKeys
            }

        val resolvedStatus = when {
            base.confirmationStatus == LineupConfirmationStatus.CONFIRMED ||
                (supplement.confirmationStatus == LineupConfirmationStatus.CONFIRMED && mergedStarters.isNotEmpty()) ->
                LineupConfirmationStatus.CONFIRMED
            else -> base.confirmationStatus
        }

        return base.copy(
            teamName = base.teamName.ifBlank { supplement.teamName },
            teamLogoUrl = base.teamLogoUrl ?: supplement.teamLogoUrl,
            formation = base.formation?.takeIf { it.isNotBlank() } ?: supplement.formation,
            coachName = base.coachName?.takeIf { it.isNotBlank() } ?: supplement.coachName,
            confirmationStatus = resolvedStatus,
            isProjected = resolvedStatus != LineupConfirmationStatus.CONFIRMED && base.isProjected,
            sourceProvider = null,
            starters = mergedStarters,
            subbedInPlayers = mergedSubIn,
            benchPlayers = mergedBench
        )
    }

    private fun mergePlayers(
        base: List<MatchPlayer>,
        supplement: List<MatchPlayer>,
        isStarterPool: Boolean
    ): List<MatchPlayer> {
        if (base.isEmpty()) return supplement
        if (supplement.isEmpty()) return base

        val supplementByKey = supplement.associateBy { playerLookupKey(it) }
        val supplementByJersey = supplement
            .filter { it.jerseyNumber.isNotBlank() }
            .associateBy { it.jerseyNumber.trim() }

        val usedKeys = HashSet<String>()
        val merged = base.map { p ->
            val key = playerLookupKey(p)
            usedKeys.add(key)
            val sup = supplementByKey[key]
                ?: p.jerseyNumber.takeIf { it.isNotBlank() }?.let { supplementByJersey[it.trim()] }
            if (sup == null) {
                p
            } else {
                usedKeys.add(playerLookupKey(sup))
                p.copy(
                    jerseyNumber = p.jerseyNumber.ifBlank { sup.jerseyNumber },
                    position = if (p.position.isBlank() || p.position == "MID" || p.position == "SUB") {
                        sup.position.ifBlank { p.position }
                    } else {
                        p.position
                    },
                    formationPlace = if (isStarterPool) (p.formationPlace ?: sup.formationPlace) else p.formationPlace,
                    subbedIn = p.subbedIn || sup.subbedIn,
                    subbedOut = p.subbedOut || sup.subbedOut,
                    subMinute = p.subMinute?.takeIf { it.isNotBlank() } ?: sup.subMinute,
                    replacedPlayerName = p.replacedPlayerName?.takeIf { it.isNotBlank() } ?: sup.replacedPlayerName,
                    goals = maxOf(p.goals, sup.goals),
                    assists = maxOf(p.assists, sup.assists),
                    appearances = maxOf(p.appearances, sup.appearances),
                    yellowCards = maxOf(p.yellowCards, sup.yellowCards),
                    redCards = maxOf(p.redCards, sup.redCards),
                    photoUrl = p.photoUrl ?: sup.photoUrl,
                    nationality = p.nationality ?: sup.nationality,
                    rating = validRatingOrNull(p.rating) ?: validRatingOrNull(sup.rating),
                    minutesPlayed = p.minutesPlayed ?: sup.minutesPlayed,
                    shots = maxOf(p.shots, sup.shots),
                    chancesCreated = maxOf(p.chancesCreated, sup.chancesCreated),
                    passesCompleted = maxOf(p.passesCompleted, sup.passesCompleted),
                    tackles = maxOf(p.tackles, sup.tackles),
                    interceptions = maxOf(p.interceptions, sup.interceptions),
                    recoveries = maxOf(p.recoveries, sup.recoveries),
                    dribbles = maxOf(p.dribbles, sup.dribbles),
                    saves = maxOf(p.saves, sup.saves)
                )
            }
        }

        val extras = if (isStarterPool) {
            emptyList()
        } else {
            supplement.filter { playerLookupKey(it) !in usedKeys }
        }
        return merged + extras
    }

    private fun mergeStats(base: List<MatchStatRow>, supplement: List<MatchStatRow>): List<MatchStatRow> {
        if (base.isEmpty()) return supplement
        if (supplement.isEmpty()) return base

        val out = LinkedHashMap<String, MatchStatRow>()
        for (row in base) {
            out[canonicalStatKey(row.label)] = row
        }
        for (row in supplement) {
            val key = canonicalStatKey(row.label)
            if (!out.containsKey(key) && isValidStatValue(row.homeValue) && isValidStatValue(row.awayValue)) {
                out[key] = row
            }
        }
        return out.values.toList()
    }

    private fun mergeEvents(
        base: List<MatchTimelineEvent>,
        supplement: List<MatchTimelineEvent>
    ): List<MatchTimelineEvent> {
        if (base.isEmpty()) return sortTimelineEvents(supplement)
        if (supplement.isEmpty()) return sortTimelineEvents(base)

        val result = base.toMutableList()
        for (cand in supplement) {
            val candMin = parseMinuteSortKey(cand.minute)
            val candPlayer = normalizePersonName(cand.playerName ?: cand.title)
            val duplicate = result.firstOrNull { existing ->
                existing.type == cand.type &&
                    abs(parseMinuteSortKey(existing.minute) - candMin) <= 2 &&
                    (candPlayer.isBlank() ||
                        normalizePersonName(existing.playerName ?: existing.title) == candPlayer ||
                        normalizePersonName(existing.title).contains(candPlayer))
            }
            if (duplicate == null) {
                result.add(cand)
            } else {
                val idx = result.indexOf(duplicate)
                if (idx >= 0) {
                    result[idx] = duplicate.copy(
                        subtitle = duplicate.subtitle?.takeIf { it.isNotBlank() } ?: cand.subtitle,
                        assistPlayerName = duplicate.assistPlayerName?.takeIf { it.isNotBlank() } ?: cand.assistPlayerName,
                        playerPhotoUrl = duplicate.playerPhotoUrl ?: cand.playerPhotoUrl
                    )
                }
            }
        }
        return sortTimelineEvents(result)
    }

    private fun sortTimelineEvents(events: List<MatchTimelineEvent>): List<MatchTimelineEvent> {
        return events.sortedWith(
            compareBy<MatchTimelineEvent> { parseMinuteSortKey(it.minute) }
                .thenBy { it.minute }
        )
    }

    private fun parseMinuteSortKey(minute: String): Int {
        val parts = minute.replace("'", "").split("+")
        val base = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
        val extra = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        return base * 100 + extra
    }

    private fun playerLookupKey(player: MatchPlayer): String {
        val norm = normalizePersonName(player.name)
        return if (norm.isNotBlank()) norm else player.jerseyNumber.trim()
    }

    private fun normalizePersonName(raw: String): String {
        return Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
    }

    private fun canonicalStatKey(label: String): String {
        val l = label.trim().lowercase(Locale.US)
        return when {
            l.contains("possession") -> "possession"
            l == "xg open play" -> "xg_open_play"
            l == "xg set play" -> "xg_set_play"
            l.contains("xgot") || l.contains("on target (xgot)") -> "xgot"
            l.contains("non-penalty xg") -> "npxg"
            l.contains("expected goal") || l == "xg" -> "xg"
            l.contains("shots on target") || l.contains("shots on goal") -> "shots_on_target"
            l.contains("shots off target") -> "shots_off_target"
            l.contains("blocked shots") -> "blocked_shots"
            l.contains("shots inside box") -> "shots_inside_box"
            l.contains("shots outside box") -> "shots_outside_box"
            l.contains("woodwork") -> "hit_woodwork"
            l.contains("big chances missed") -> "big_chances_missed"
            l.contains("big chances") -> "big_chances"
            l.contains("chances created") -> "chances_created"
            l.contains("total shots") || l == "shots" -> "total_shots"
            l.contains("corner") -> "corners"
            l.contains("foul") -> "fouls"
            l.contains("offside") -> "offsides"
            l.contains("pass accuracy") || l.contains("passing accuracy") -> "pass_accuracy"
            l.contains("accurate pass") -> "accurate_passes"
            l.contains("own half") -> "passes_own_half"
            l.contains("opposition half") -> "passes_opp_half"
            l.contains("long ball") -> "long_balls"
            l.contains("crosses") -> "crosses"
            l.contains("touches in opposition box") -> "touches_opp_box"
            l.contains("throw") -> "throw_ins"
            l == "passes" || l == "total passes" -> "passes"
            l.contains("tackle") -> "tackles"
            l.contains("interception") -> "interceptions"
            l.contains("recover") -> "recoveries"
            l.contains("clearance") -> "clearances"
            l == "blocks" || l.contains("shots blocked") -> "blocks"
            l.contains("aerial duel") -> "aerial_duels_won"
            l.contains("ground duel") -> "ground_duels_won"
            l.contains("duels won") -> "duels_won"
            l.contains("dribble") -> "dribbles"
            l.contains("save") -> "saves"
            l.contains("yellow card") -> "yellow_cards"
            l.contains("red card") -> "red_cards"
            else -> l
        }
    }

    private fun validRatingOrNull(rating: String?): String? {
        val num = rating?.trim()?.toDoubleOrNull() ?: return null
        return if (num in 1.0..10.0) String.format(Locale.US, "%.1f", num) else null
    }

    private fun isValidStatValue(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.isNotBlank() && !trimmed.equals("null", ignoreCase = true)
    }
}
