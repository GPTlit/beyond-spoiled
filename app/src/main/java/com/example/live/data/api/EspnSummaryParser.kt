package com.example.live.data.api

import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.HeadToHeadSummary
import com.example.live.data.models.KeyPlayerComparison
import com.example.live.data.models.KeyPlayerSpotlight
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.PlayerStatLeader
import com.example.live.data.models.RecentFormMatch
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.TeamFormSummary
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import com.example.live.portraits.PlayerIdentityMatcher
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

internal object EspnSummaryParser {

    fun parseSummaryJson(
        rawJson: String,
        match: FootballMatch,
        standingsJson: String? = null,
        leadersJson: String? = null
    ): MatchDetailBundle {
        val root = JSONObject(rawJson)

        val rostersArr = root.optJSONArray("rosters")
        var homeLineup: TeamLineup? = null
        var awayLineup: TeamLineup? = null

        if (rostersArr != null) {
            for (i in 0 until rostersArr.length()) {
                val rObj = rostersArr.optJSONObject(i) ?: continue
                val parsedTeam = parseRosterObject(rObj, match)
                val homeAway = rObj.optString("homeAway")
                val teamId = rObj.optJSONObject("team")?.optString("id")?.toIntOrNull()
                if (homeAway.equals("home", ignoreCase = true) || (homeLineup == null && teamId == match.homeTeam.id) || (i == 0 && homeAway.isBlank())) {
                    homeLineup = parsedTeam
                } else {
                    awayLineup = parsedTeam
                }
            }
        }

        val eventsList = parseKeyEvents(root.optJSONArray("keyEvents"), match, homeLineup, awayLineup)
        val commentaryList = parseCommentary(root.optJSONArray("commentary"))
        val boxscore = root.optJSONObject("boxscore")
        val statsList = parseTeamStats(boxscore, match)
        val (homeForm, awayForm) = parseBoxscoreForm(boxscore, match)
        val headToHead = parseHeadToHead(root.optJSONArray("headToHeadGames"), match)

        val gameInfo = root.optJSONObject("gameInfo")
        val venueName = gameInfo?.optJSONObject("venue")?.optString("fullName")?.takeIf { it.isNotBlank() }
            ?: match.venueName
        val referee = gameInfo?.optJSONArray("officials")?.optJSONObject(0)?.optString("displayName")
            ?.takeIf { it.isNotBlank() }
        val attendanceInt = gameInfo?.optInt("attendance", 0) ?: 0
        val attendance = if (attendanceInt > 0) "%,d".format(attendanceInt) else null

        val headerComp = root.optJSONObject("header")
            ?.optJSONArray("competitions")
            ?.optJSONObject(0)
        val roundNum = root.optJSONObject("header")?.optJSONObject("season")?.optInt("type", 0) ?: 0
        val weekLabel = headerComp?.optJSONArray("notes")?.optJSONObject(0)?.optString("headline")
            ?.takeIf { it.isNotBlank() }
            ?: if (roundNum > 0) "Round $roundNum" else null

        val standings = if (!standingsJson.isNullOrBlank()) {
            parseStandingsJson(standingsJson, match.competitionCategory)
        } else {
            emptyList()
        }

        val (parsedScorers, parsedAssists) = if (!leadersJson.isNullOrBlank()) {
            parseCompetitionLeaders(leadersJson)
        } else {
            emptyList<PlayerStatLeader>() to emptyList()
        }

        val (scorers, assists) = if (parsedScorers.isNotEmpty() || parsedAssists.isNotEmpty()) {
            parsedScorers to parsedAssists
        } else {
            deriveLeadersFromLineups(homeLineup, awayLineup, match)
        }

        val keyPlayers = buildKeyPlayersComparison(homeLineup, awayLineup)

        return MatchDetailBundle(
            matchId = match.id,
            roundLabel = weekLabel,
            homeLineup = homeLineup,
            awayLineup = awayLineup,
            stats = statsList,
            events = eventsList,
            liveCommentary = commentaryList,
            overallStandings = standings,
            homeStandings = standings.sortedWith(compareByDescending<TeamStandingRow> { it.points }.thenByDescending { it.goalDiff }),
            awayStandings = standings.sortedWith(compareByDescending<TeamStandingRow> { it.points }.thenByDescending { it.goalDiff }),
            keyPlayers = keyPlayers,
            homeForm = homeForm,
            awayForm = awayForm,
            headToHead = headToHead,
            venue = venueName,
            referee = referee,
            attendance = attendance,
            topScorers = scorers,
            topAssists = assists,
            dataProviders = listOf("ESPN")
        )
    }

    fun parseProjectedTeamRoster(
        rawJson: String,
        teamName: String,
        teamLogoUrl: String?,
        teamId: Int = 0
    ): TeamLineup? {
        val squad = parseFullSquadList(rawJson, teamName)
        if (squad.isEmpty()) return null

        val root = JSONObject(rawJson)
        val gks = squad.filter { it.position == "GK" }.take(1)
        val defs = squad.filter { it.position == "DEF" }.take(4)
        val mids = squad.filter { it.position == "MID" }.take(4)
        val fwds = squad.filter { it.position == "FWD" }.take(2)
        val chosen = (gks + defs + mids + fwds).distinctBy { it.id }.toMutableList()
        for (candidate in squad) {
            if (chosen.size >= 11) break
            if (chosen.none { it.id == candidate.id }) {
                chosen.add(candidate)
            }
        }
        val starters = chosen.mapIndexed { index, p ->
            p.copy(isStarter = true, formationPlace = index + 1)
        }
        val starterIds = starters.map { it.id }.toSet()
        val bench = squad.filter { it.id !in starterIds }.take(9)
        val formation = "${defs.size.coerceAtLeast(1)}-${mids.size.coerceAtLeast(1)}-${fwds.size.coerceAtLeast(1)}"
            .takeIf { starters.size == 11 && defs.isNotEmpty() && mids.isNotEmpty() && fwds.isNotEmpty() }
            ?: "4-4-2"

        val coachObj = root.optJSONObject("coach")?.optJSONObject("athlete") ?: root.optJSONObject("coach")
        val coachName = coachObj?.optString("displayName")?.takeIf { it.isNotBlank() }
        val coachPhoto = coachObj?.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
        val coachFlag = coachObj?.optJSONObject("flag")?.optString("href")?.takeIf { it.isNotBlank() }
        val coachEmoji = countryToFlagEmoji(coachObj?.optString("citizenship").orEmpty())

        return TeamLineup(
            teamName = teamName,
            teamLogoUrl = teamLogoUrl,
            formation = formation,
            coachName = coachName,
            coachPhotoUrl = coachPhoto,
            coachCountryFlagUrl = coachFlag,
            coachCountryEmoji = coachEmoji,
            isProjected = true,
            confirmationStatus = LineupConfirmationStatus.PROBABLE,
            referenceMatchDateLabel = "Squad Preview (Unconfirmed)",
            sourceProvider = "ESPN Squad",
            starters = starters,
            subbedInPlayers = emptyList(),
            benchPlayers = bench,
            teamId = teamId
        )
    }

    fun parseFullSquadList(rawJson: String, teamName: String): List<MatchPlayer> {
        return try {
            val root = JSONObject(rawJson)
            val athletesArr = root.optJSONArray("athletes") ?: return emptyList()
            val squad = mutableListOf<MatchPlayer>()

            for (i in 0 until athletesArr.length()) {
                val a = athletesArr.optJSONObject(i) ?: continue
                val id = a.optString("id").ifBlank { "sq_$i" }
                val name = a.optString("displayName").ifBlank { a.optString("shortName") }.ifBlank { continue }
                val jersey = a.optString("jersey")
                val posRaw = a.optJSONObject("position")?.optString("abbreviation")
                    ?: a.optJSONObject("position")?.optString("name")
                    ?: "MID"
                val pos = normalizePositionCode(posRaw)
                val photoUrl = a.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
                    ?: if (id.all { it.isDigit() }) "https://a.espncdn.com/i/headshots/soccer/players/full/$id.png" else null
                val flagUrl = a.optJSONObject("flag")?.optString("href")?.takeIf { it.isNotBlank() }
                val citizenship = a.optString("citizenship").ifBlank { a.optString("birthPlace") }
                val flagEmoji = countryToFlagEmoji(citizenship)
                val dob = a.optString("dateOfBirth").takeIf { it.isNotBlank() }

                var goals = 0
                var assists = 0
                var appearances = 0
                var yellowCards = 0
                var redCards = 0
                a.optJSONObject("statistics")?.optJSONArray("splits")?.optJSONObject(0)
                    ?.optJSONArray("categories")?.let { cats ->
                        for (c in 0 until cats.length()) {
                            val stats = cats.optJSONObject(c)?.optJSONArray("stats") ?: continue
                            for (s in 0 until stats.length()) {
                                val st = stats.optJSONObject(s) ?: continue
                                val stName = st.optString("name").lowercase(Locale.US)
                                val stVal = st.optDouble("value", 0.0).toInt()
                                when (stName) {
                                    "totalgoals", "goals" -> goals = stVal
                                    "goalassists", "assists" -> assists = stVal
                                    "appearances", "gamesplayed" -> appearances = stVal
                                    "yellowcards" -> yellowCards = stVal
                                    "redcards" -> redCards = stVal
                                }
                            }
                        }
                    }

                squad.add(
                    MatchPlayer(
                        id = id,
                        name = name,
                        jerseyNumber = jersey,
                        position = pos,
                        isStarter = false,
                        goals = goals,
                        assists = assists,
                        appearances = appearances,
                        yellowCards = yellowCards,
                        redCards = redCards,
                        photoUrl = photoUrl,
                        countryFlagUrl = flagUrl,
                        countryFlagEmoji = flagEmoji,
                        nationality = citizenship.takeIf { it.isNotBlank() },
                        dateOfBirth = dob,
                        teamName = teamName
                    )
                )
            }
            squad
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun buildKeyPlayersComparison(
        homeLineup: TeamLineup?,
        awayLineup: TeamLineup?
    ): List<KeyPlayerComparison> {
        val homeAll = (homeLineup?.starters.orEmpty() + homeLineup?.subbedInPlayers.orEmpty() + homeLineup?.benchPlayers.orEmpty())
        val awayAll = (awayLineup?.starters.orEmpty() + awayLineup?.subbedInPlayers.orEmpty() + awayLineup?.benchPlayers.orEmpty())
        if (homeAll.isEmpty() && awayAll.isEmpty()) return emptyList()

        fun pickFor(players: List<MatchPlayer>, posTargets: List<String>): KeyPlayerSpotlight? {
            val pool = players.filter { it.position in posTargets }.ifEmpty { players }
            val chosen = pool.maxByOrNull { it.goals * 10 + it.assists * 6 + it.appearances } ?: return null
            return KeyPlayerSpotlight(
                id = chosen.id,
                name = chosen.name,
                photoUrl = chosen.photoUrl,
                goals = chosen.goals,
                assists = chosen.assists,
                appearances = chosen.appearances.takeIf { it > 0 } ?: 1,
                position = chosen.position,
                nationality = chosen.nationality
            )
        }

        return listOf(
            KeyPlayerComparison("Attack", pickFor(homeAll, listOf("FWD")), pickFor(awayAll, listOf("FWD"))),
            KeyPlayerComparison("Midfield", pickFor(homeAll, listOf("MID")), pickFor(awayAll, listOf("MID"))),
            KeyPlayerComparison("Defense", pickFor(homeAll, listOf("DEF", "GK")), pickFor(awayAll, listOf("DEF", "GK")))
        )
    }

    fun parseStandingsJson(
        rawJson: String,
        competitionCategory: CompetitionCategory = CompetitionCategory.OTHER
    ): List<TeamStandingRow> {
        return try {
            val root = JSONObject(rawJson)
            val entries = root.optJSONArray("children")
                ?.optJSONObject(0)
                ?.optJSONObject("standings")
                ?.optJSONArray("entries")
                ?: root.optJSONObject("standings")?.optJSONArray("entries")
                ?: return emptyList()

            val totalTeams = entries.length()
            val rows = mutableListOf<TeamStandingRow>()
            for (i in 0 until totalTeams) {
                val entry = entries.optJSONObject(i) ?: continue
                val teamObj = entry.optJSONObject("team") ?: continue
                val teamId = teamObj.optString("id").toIntOrNull() ?: 0
                val teamName = teamObj.optString("displayName").ifBlank { teamObj.optString("shortDisplayName") }.ifBlank { "Team" }
                val logo = teamObj.optJSONArray("logos")?.optJSONObject(0)?.optString("href")?.takeIf { it.isNotBlank() }

                val statsMap = HashMap<String, Int>()
                val statsArr = entry.optJSONArray("stats")
                if (statsArr != null) {
                    for (s in 0 until statsArr.length()) {
                        val st = statsArr.optJSONObject(s) ?: continue
                        val key = st.optString("name")
                        val valInt = st.optDouble("value", 0.0).roundToInt()
                        if (key.isNotBlank()) statsMap[key] = valInt
                    }
                }
                val rank = statsMap["rank"] ?: (i + 1)
                val played = statsMap["gamesPlayed"] ?: 0
                val wins = statsMap["wins"] ?: 0
                val draws = statsMap["ties"] ?: 0
                val losses = statsMap["losses"] ?: 0
                val gf = statsMap["pointsFor"] ?: 0
                val ga = statsMap["pointsAgainst"] ?: 0
                val gd = statsMap["pointDifferential"] ?: (gf - ga)
                val pts = statsMap["points"] ?: 0

                val noteObj = entry.optJSONObject("note")
                val noteDesc = noteObj?.optString("description")?.takeIf { it.isNotBlank() }
                val zoneType = classifyZone(rank, totalTeams, noteDesc, competitionCategory)

                rows.add(
                    TeamStandingRow(
                        rank = rank,
                        teamId = teamId,
                        teamName = teamName,
                        teamLogoUrl = logo,
                        played = played,
                        wins = wins,
                        draws = draws,
                        losses = losses,
                        goalsFor = gf,
                        goalsAgainst = ga,
                        goalDiff = gd,
                        points = pts,
                        zoneLabel = noteDesc,
                        zoneType = zoneType
                    )
                )
            }
            rows.sortedBy { it.rank }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseCompetitionLeaders(rawJson: String): Pair<List<PlayerStatLeader>, List<PlayerStatLeader>> {
        return try {
            val root = JSONObject(rawJson)
            val categories = root.optJSONArray("leaders")
                ?: root.optJSONArray("categories")
                ?: return emptyList<PlayerStatLeader>() to emptyList()

            val scorers = mutableListOf<PlayerStatLeader>()
            val assists = mutableListOf<PlayerStatLeader>()

            for (c in 0 until categories.length()) {
                val cat = categories.optJSONObject(c) ?: continue
                val catName = cat.optString("name").ifBlank { cat.optString("displayName") }.lowercase(Locale.US)
                val isGoals = catName.contains("goal") && !catName.contains("assist")
                val isAssists = catName.contains("assist")
                if (!isGoals && !isAssists) continue

                val entries = cat.optJSONArray("leaders") ?: continue
                for (l in 0 until entries.length()) {
                    val item = entries.optJSONObject(l) ?: continue
                    val athlete = item.optJSONObject("athlete") ?: continue
                    val id = athlete.optString("id").ifBlank { "ldr_$l" }
                    val name = athlete.optString("displayName").ifBlank { athlete.optString("shortName") }.ifBlank { continue }
                    val photo = athlete.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
                        ?: if (id.all { it.isDigit() }) "https://a.espncdn.com/i/headshots/soccer/players/full/$id.png" else null
                    val teamObj = item.optJSONObject("team") ?: athlete.optJSONObject("team")
                    val teamName = teamObj?.optString("displayName").orEmpty().ifBlank { "Club" }
                    val teamLogo = teamObj?.optJSONArray("logos")?.optJSONObject(0)?.optString("href")?.takeIf { it.isNotBlank() }
                        ?: teamObj?.optString("logo")?.takeIf { it.isNotBlank() }
                    val citizenship = athlete.optString("citizenship").takeIf { it.isNotBlank() }
                    val pos = athlete.optJSONObject("position")?.optString("abbreviation").orEmpty()
                    val statVal = item.optDouble("value", 0.0).roundToInt()

                    val leader = PlayerStatLeader(
                        playerId = id,
                        name = name,
                        teamName = teamName,
                        teamLogoUrl = teamLogo,
                        photoUrl = photo,
                        nationality = citizenship,
                        countryFlagEmoji = countryToFlagEmoji(citizenship.orEmpty()),
                        goals = if (isGoals) statVal else 0,
                        assists = if (isAssists) statVal else 0,
                        position = normalizePositionCode(pos)
                    )
                    if (isGoals) scorers.add(leader) else assists.add(leader)
                }
            }
            scorers.take(15) to assists.take(15)
        } catch (_: Exception) {
            emptyList<PlayerStatLeader>() to emptyList()
        }
    }

    private fun deriveLeadersFromLineups(
        home: TeamLineup?,
        away: TeamLineup?,
        match: FootballMatch
    ): Pair<List<PlayerStatLeader>, List<PlayerStatLeader>> {
        val all = (home?.starters.orEmpty() + home?.subbedInPlayers.orEmpty() + home?.benchPlayers.orEmpty())
            .map { it to (match.homeTeam.name to match.homeTeam.logoUrl) } +
            (away?.starters.orEmpty() + away?.subbedInPlayers.orEmpty() + away?.benchPlayers.orEmpty())
                .map { it to (match.awayTeam.name to match.awayTeam.logoUrl) }

        val scorers = all.filter { it.first.goals > 0 }
            .sortedByDescending { it.first.goals }
            .take(8)
            .map { (p, club) ->
                PlayerStatLeader(
                    playerId = p.id,
                    name = p.name,
                    teamName = club.first,
                    teamLogoUrl = club.second,
                    photoUrl = p.photoUrl,
                    nationality = p.nationality,
                    countryFlagEmoji = p.countryFlagEmoji,
                    goals = p.goals,
                    assists = p.assists,
                    appearances = p.appearances,
                    position = p.position
                )
            }
        val assists = all.filter { it.first.assists > 0 }
            .sortedByDescending { it.first.assists }
            .take(8)
            .map { (p, club) ->
                PlayerStatLeader(
                    playerId = p.id,
                    name = p.name,
                    teamName = club.first,
                    teamLogoUrl = club.second,
                    photoUrl = p.photoUrl,
                    nationality = p.nationality,
                    countryFlagEmoji = p.countryFlagEmoji,
                    goals = p.goals,
                    assists = p.assists,
                    appearances = p.appearances,
                    position = p.position
                )
            }
        return scorers to assists
    }

    private fun classifyZone(
        rank: Int,
        totalTeams: Int,
        noteDesc: String?,
        category: CompetitionCategory
    ): StandingZoneType {
        val desc = noteDesc.orEmpty().lowercase(Locale.US)
        if (desc.contains("champions")) return StandingZoneType.CHAMPIONS_LEAGUE
        if (desc.contains("europa league") || desc.contains("afc cup")) return StandingZoneType.EUROPA_LEAGUE
        if (desc.contains("conference")) return StandingZoneType.CONFERENCE_LEAGUE
        if (desc.contains("relegat") || desc.contains("play-off")) return StandingZoneType.RELEGATION

        if (totalTeams < 12) return StandingZoneType.NONE
        return when (category) {
            CompetitionCategory.PREMIER_LEAGUE,
            CompetitionCategory.LA_LIGA,
            CompetitionCategory.SERIE_A,
            CompetitionCategory.BUNDESLIGA -> when {
                rank <= 4 -> StandingZoneType.CHAMPIONS_LEAGUE
                rank == 5 -> StandingZoneType.EUROPA_LEAGUE
                rank == 6 -> StandingZoneType.CONFERENCE_LEAGUE
                rank >= totalTeams - 2 -> StandingZoneType.RELEGATION
                else -> StandingZoneType.NONE
            }
            CompetitionCategory.LIGUE_1 -> when {
                rank <= 3 -> StandingZoneType.CHAMPIONS_LEAGUE
                rank == 4 || rank == 5 -> StandingZoneType.EUROPA_LEAGUE
                rank >= totalTeams - 2 -> StandingZoneType.RELEGATION
                else -> StandingZoneType.NONE
            }
            CompetitionCategory.CHAMPIONS_LEAGUE,
            CompetitionCategory.EUROPA_LEAGUE -> when {
                rank <= 8 -> StandingZoneType.CHAMPIONS_LEAGUE
                rank <= 24 -> StandingZoneType.EUROPA_LEAGUE
                else -> StandingZoneType.RELEGATION
            }
            CompetitionCategory.SAUDI_PRO_LEAGUE -> when {
                rank <= 3 -> StandingZoneType.CHAMPIONS_LEAGUE
                rank >= totalTeams - 2 -> StandingZoneType.RELEGATION
                else -> StandingZoneType.NONE
            }
            else -> StandingZoneType.NONE
        }
    }

    internal fun parseRosterObject(rObj: JSONObject, match: FootballMatch): TeamLineup {
        val teamObj = rObj.optJSONObject("team")
        val isHome = rObj.optString("homeAway").equals("home", ignoreCase = true)
        val teamId = teamObj?.optString("id")?.toIntOrNull()
            ?: if (isHome) match.homeTeam.id else match.awayTeam.id
        val teamName = teamObj?.optString("displayName")?.takeIf { it.isNotBlank() }
            ?: if (isHome) match.homeTeam.name else match.awayTeam.name
        val teamLogo = teamObj?.optString("logo")?.takeIf { it.isNotBlank() }
            ?: if (isHome) match.homeTeam.logoUrl else match.awayTeam.logoUrl

        val formation = rObj.optString("formation").takeIf { it.isNotBlank() }
        val coachObj = rObj.optJSONObject("coach")
            ?: rObj.optJSONArray("coaches")?.optJSONObject(0)
            ?: teamObj?.optJSONObject("coach")
        val coachName = coachObj?.optString("displayName")?.takeIf { it.isNotBlank() }
        val coachPhoto = coachObj?.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
        val coachFlag = coachObj?.optJSONObject("flag")?.optString("href")?.takeIf { it.isNotBlank() }
        val coachEmoji = countryToFlagEmoji(coachObj?.optString("citizenship").orEmpty())

        val rosterPlayers = rObj.optJSONArray("roster")
        val allPlayers = mutableListOf<MatchPlayer>()

        if (rosterPlayers != null) {
            for (p in 0 until rosterPlayers.length()) {
                val pObj = rosterPlayers.optJSONObject(p) ?: continue
                val athlete = pObj.optJSONObject("athlete") ?: continue
                val id = athlete.optString("id").ifBlank { "p_$p" }
                val name = athlete.optString("displayName")
                    .ifBlank { athlete.optString("shortName") }
                    .ifBlank { "Player" }
                val jersey = pObj.optString("jersey").ifBlank { athlete.optString("jersey") }
                val posObj = pObj.optJSONObject("position") ?: athlete.optJSONObject("position")
                val posAbbr = posObj?.optString("abbreviation")
                    ?.ifBlank { posObj.optString("displayName") }
                    ?.uppercase(Locale.US)
                    ?: "SUB"
                val formationPlace = pObj.optString("formationPlace").toIntOrNull()
                val starter = pObj.optBoolean("starter", false) || (formationPlace != null && formationPlace in 1..11)
                val subbedIn = pObj.optBoolean("subbedIn", false)
                val subbedOut = pObj.optBoolean("subbedOut", false)
                val photoUrl = athlete.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
                    ?: if (id.all { it.isDigit() }) "https://a.espncdn.com/i/headshots/soccer/players/full/$id.png" else null
                val flagUrl = athlete.optJSONObject("flag")?.optString("href")?.takeIf { it.isNotBlank() }
                val citizenship = athlete.optString("citizenship").ifBlank { athlete.optString("birthPlace") }
                val flagEmoji = countryToFlagEmoji(citizenship)
                val dob = athlete.optString("dateOfBirth").takeIf { it.isNotBlank() }

                var subMinute: String? = null
                var replacedName: String? = null
                var goals = 0
                var assists = 0
                var appearances = 0
                var yellowCards = 0
                var redCards = 0

                val playsArr = pObj.optJSONArray("plays")
                if (playsArr != null) {
                    for (j in 0 until playsArr.length()) {
                        val play = playsArr.optJSONObject(j) ?: continue
                        val clock = play.optJSONObject("clock")?.optString("displayValue")
                        if (play.optBoolean("substitution", false) && subMinute == null) {
                            subMinute = clock
                            replacedName = play.optString("text").takeIf { it.isNotBlank() }
                        }
                    }
                }

                val statsArr = pObj.optJSONArray("stats")
                if (statsArr != null) {
                    for (s in 0 until statsArr.length()) {
                        val st = statsArr.optJSONObject(s) ?: continue
                        val stName = st.optString("name").lowercase(Locale.US)
                        val stVal = st.optDouble("value", 0.0).toInt()
                        when (stName) {
                            "totalgoals", "goals" -> goals = stVal
                            "goalassists", "assists" -> assists = stVal
                            "appearances" -> appearances = stVal
                            "yellowcards" -> yellowCards = stVal
                            "redcards" -> redCards = stVal
                        }
                    }
                }

                allPlayers.add(
                    MatchPlayer(
                        id = id,
                        name = name,
                        jerseyNumber = jersey,
                        position = normalizePositionCode(posAbbr),
                        formationPlace = formationPlace,
                        isStarter = starter,
                        subbedIn = subbedIn,
                        subbedOut = subbedOut,
                        subMinute = subMinute,
                        replacedPlayerName = replacedName,
                        goals = goals,
                        assists = assists,
                        appearances = appearances,
                        yellowCards = yellowCards,
                        redCards = redCards,
                        photoUrl = photoUrl,
                        countryFlagUrl = flagUrl,
                        countryFlagEmoji = flagEmoji,
                        nationality = citizenship.takeIf { it.isNotBlank() },
                        dateOfBirth = dob,
                        teamName = teamName
                    )
                )
            }
        }

        val starters = allPlayers.filter { it.isStarter }.sortedBy { it.formationPlace ?: 99 }
        val subbedIn = allPlayers.filter { !it.isStarter && it.subbedIn }
        val bench = allPlayers.filter { !it.isStarter && !it.subbedIn }

        return TeamLineup(
            teamName = teamName,
            teamLogoUrl = teamLogo,
            formation = formation,
            coachName = coachName,
            coachPhotoUrl = coachPhoto,
            coachCountryFlagUrl = coachFlag,
            coachCountryEmoji = coachEmoji,
            isProjected = false,
            confirmationStatus = if (starters.isNotEmpty()) {
                LineupConfirmationStatus.CONFIRMED
            } else {
                LineupConfirmationStatus.UNAVAILABLE
            },
            sourceProvider = "ESPN",
            starters = starters,
            subbedInPlayers = subbedIn,
            benchPlayers = bench,
            teamId = teamId
        )
    }

    private fun parseBoxscoreForm(
        boxscore: JSONObject?,
        match: FootballMatch
    ): Pair<TeamFormSummary?, TeamFormSummary?> {
        val formArr = boxscore?.optJSONArray("form") ?: return null to null
        var homeForm: TeamFormSummary? = null
        var awayForm: TeamFormSummary? = null

        for (i in 0 until formArr.length()) {
            val teamEntry = formArr.optJSONObject(i) ?: continue
            val teamId = teamEntry.optJSONObject("team")?.optString("id")?.toIntOrNull()
            val events = teamEntry.optJSONArray("events") ?: continue
            val recent = mutableListOf<RecentFormMatch>()

            var wins = 0
            var btts = 0
            var over25 = 0
            var cleanSheets = 0
            var winOrDraw = 0
            var totalFor = 0
            var totalAgainst = 0

            val limit = minOf(events.length(), 5)
            for (e in 0 until limit) {
                val ev = events.optJSONObject(e) ?: continue
                val opp = ev.optJSONObject("opponent")
                val oppName = opp?.optString("displayName")?.ifBlank { opp.optString("shortDisplayName") }.orEmpty().ifBlank { "Club" }
                val oppLogo = opp?.optString("logo")?.takeIf { it.isNotBlank() }
                val homeScore = ev.optString("homeTeamScore").toIntOrNull() ?: 0
                val awayScore = ev.optString("awayTeamScore").toIntOrNull() ?: 0
                val atHome = ev.optString("homeAway").equals("home", ignoreCase = true)
                val teamGoals = if (atHome) homeScore else awayScore
                val oppGoals = if (atHome) awayScore else homeScore
                val res = ev.optString("gameResult").uppercase(Locale.US).ifBlank {
                    when {
                        teamGoals > oppGoals -> "W"
                        teamGoals < oppGoals -> "L"
                        else -> "D"
                    }
                }
                if (res == "W") wins++
                if (res == "W" || res == "D") winOrDraw++
                if (teamGoals > 0 && oppGoals > 0) btts++
                if (teamGoals + oppGoals > 2) over25++
                if (oppGoals == 0) cleanSheets++
                totalFor += teamGoals
                totalAgainst += oppGoals

                recent.add(
                    RecentFormMatch(
                        opponentName = oppName,
                        opponentLogoUrl = oppLogo,
                        scoreLabel = "$homeScore-$awayScore",
                        result = res,
                        isHome = atHome
                    )
                )
            }

            if (recent.isNotEmpty()) {
                val n = recent.size
                val summary = TeamFormSummary(
                    sampleSize = n,
                    recentMatches = recent,
                    wins = wins,
                    winPct = (wins * 100f / n).roundToInt(),
                    bothTeamsScored = btts,
                    bothTeamsScoredPct = (btts * 100f / n).roundToInt(),
                    over25Goals = over25,
                    over25GoalsPct = (over25 * 100f / n).roundToInt(),
                    winOrDraw = winOrDraw,
                    winOrDrawPct = (winOrDraw * 100f / n).roundToInt(),
                    cleanSheets = cleanSheets,
                    cleanSheetsPct = (cleanSheets * 100f / n).roundToInt(),
                    goalsConcededAvg = (totalAgainst.toDouble() / n),
                    expectedGoalsAvg = (totalFor.toDouble() / n)
                )
                if (teamId == match.awayTeam.id || (homeForm != null && i > 0)) {
                    awayForm = summary
                } else {
                    homeForm = summary
                }
            }
        }
        return homeForm to awayForm
    }

    private fun parseHeadToHead(arr: JSONArray?, match: FootballMatch): HeadToHeadSummary? {
        if (arr == null || arr.length() == 0) return null
        val games = arr.optJSONObject(0)?.optJSONArray("events") ?: arr
        if (games.length() == 0) return null

        var homeWins = 0
        var draws = 0
        var awayWins = 0
        val recent = mutableListOf<RecentFormMatch>()

        for (i in 0 until games.length()) {
            val g = games.optJSONObject(i) ?: continue
            val homeScore = g.optString("homeTeamScore").toIntOrNull() ?: continue
            val awayScore = g.optString("awayTeamScore").toIntOrNull() ?: continue
            val homeId = g.optJSONObject("homeTeam")?.optString("id")?.toIntOrNull()
            when {
                homeScore == awayScore -> draws++
                (homeId == match.homeTeam.id && homeScore > awayScore) ||
                    (homeId != match.homeTeam.id && awayScore > homeScore) -> homeWins++
                else -> awayWins++
            }
            recent.add(
                RecentFormMatch(
                    opponentName = "${match.homeTeam.name} vs ${match.awayTeam.name}",
                    scoreLabel = "$homeScore-$awayScore",
                    result = if (homeScore == awayScore) "D" else "W"
                )
            )
        }
        if (homeWins + draws + awayWins == 0) return null
        return HeadToHeadSummary(homeWins, draws, awayWins, recent.take(5))
    }

    private fun parseTeamStats(boxscore: JSONObject?, match: FootballMatch): List<MatchStatRow> {
        val teamsArr = boxscore?.optJSONArray("teams") ?: return emptyList()
        if (teamsArr.length() < 2) return emptyList()

        val first = teamsArr.optJSONObject(0) ?: return emptyList()
        val second = teamsArr.optJSONObject(1) ?: return emptyList()
        val firstTeamId = first.optJSONObject("team")?.optString("id")?.toIntOrNull()

        val (homeObj, awayObj) = if (firstTeamId == match.awayTeam.id) {
            second to first
        } else {
            first to second
        }

        val homeMap = extractStatMap(homeObj.optJSONArray("statistics"))
        val awayMap = extractStatMap(awayObj.optJSONArray("statistics"))

        val desiredStats = listOf(
            StatSpec("Possession", listOf("possessionPct", "possession")),
            StatSpec("Shots", listOf("totalShots", "shots")),
            StatSpec("Shots on Target", listOf("shotsOnTarget", "shotsOnGoal")),
            StatSpec("Expected Goals (xG)", listOf("expectedGoals", "xG")),
            StatSpec("Corners", listOf("wonCorners", "corners")),
            StatSpec("Passes", listOf("totalPasses", "passes")),
            StatSpec("Pass Accuracy", listOf("passPct", "accuratePassesPct")),
            StatSpec("Fouls", listOf("foulsCommitted", "fouls")),
            StatSpec("Offsides", listOf("offsides")),
            StatSpec("Yellow Cards", listOf("yellowCards")),
            StatSpec("Red Cards", listOf("redCards")),
            StatSpec("Saves", listOf("saves"))
        )

        val rows = mutableListOf<MatchStatRow>()
        desiredStats.forEach { spec ->
            val hVal = spec.keys.firstNotNullOfOrNull { homeMap[it] }
            val aVal = spec.keys.firstNotNullOfOrNull { awayMap[it] }
            if (hVal != null || aVal != null) {
                val hStr = formatStatDisplay(spec.label, hVal ?: "0")
                val aStr = formatStatDisplay(spec.label, aVal ?: "0")
                val (hRatio, aRatio) = computeRatios(hVal, aVal)
                rows.add(MatchStatRow(spec.label, hStr, aStr, hRatio, aRatio))
            }
        }
        return rows
    }

    private data class StatSpec(val label: String, val keys: List<String>)

    private fun extractStatMap(arr: JSONArray?): Map<String, String> {
        if (arr == null) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val display = item.optString("displayValue").ifBlank { item.optString("value") }
            if (name.isNotBlank() && display.isNotBlank()) {
                map[name] = display
            }
        }
        return map
    }

    private fun formatStatDisplay(label: String, raw: String): String {
        return if ((label == "Possession" || label == "Pass Accuracy") && !raw.endsWith("%")) {
            "$raw%"
        } else {
            raw
        }
    }

    private fun computeRatios(homeRaw: String?, awayRaw: String?): Pair<Float, Float> {
        val hNum = homeRaw?.replace("%", "")?.toFloatOrNull() ?: 0f
        val aNum = awayRaw?.replace("%", "")?.toFloatOrNull() ?: 0f
        val sum = hNum + aNum
        return if (sum <= 0f) 0.5f to 0.5f else (hNum / sum) to (aNum / sum)
    }

    private fun parseKeyEvents(
        eventsArr: JSONArray?,
        match: FootballMatch,
        homeLineup: TeamLineup?,
        awayLineup: TeamLineup?
    ): List<MatchTimelineEvent> {
        if (eventsArr == null) return emptyList()
        val allRosterPlayers = (homeLineup?.starters.orEmpty() +
            homeLineup?.subbedInPlayers.orEmpty() +
            homeLineup?.benchPlayers.orEmpty() +
            awayLineup?.starters.orEmpty() +
            awayLineup?.subbedInPlayers.orEmpty() +
            awayLineup?.benchPlayers.orEmpty())

        val list = mutableListOf<MatchTimelineEvent>()
        for (i in 0 until eventsArr.length()) {
            val ev = eventsArr.optJSONObject(i) ?: continue
            val typeText = ev.optJSONObject("type")?.optString("text").orEmpty()
            val lowerType = typeText.lowercase(Locale.US)
            val minute = ev.optJSONObject("clock")?.optString("displayValue").orEmpty().ifBlank { "--'" }
            val text = ev.optString("text").ifBlank { ev.optString("shortText") }.ifBlank { typeText }
            val teamId = ev.optJSONObject("team")?.optString("id")?.toIntOrNull()
            val side = when (teamId) {
                match.homeTeam.id -> TeamSide.HOME
                match.awayTeam.id -> TeamSide.AWAY
                else -> TeamSide.NEUTRAL
            }
            val eventType = when {
                lowerType.contains("goal") || ev.optBoolean("scoringPlay", false) -> MatchEventType.GOAL
                lowerType.contains("sub") -> MatchEventType.SUBSTITUTION
                lowerType.contains("yellow") -> MatchEventType.YELLOW_CARD
                lowerType.contains("red") -> MatchEventType.RED_CARD
                lowerType.contains("var") -> MatchEventType.VAR
                else -> MatchEventType.OTHER
            }

            val participants = ev.optJSONArray("participants")
            val primaryAth = participants?.optJSONObject(0)?.optJSONObject("athlete")
            val secondaryAth = participants?.optJSONObject(1)?.optJSONObject("athlete")

            var primaryId = primaryAth?.optString("id")?.takeIf { it.isNotBlank() }
            var primaryName = primaryAth?.optString("displayName")?.takeIf { it.isNotBlank() }
            var primaryPhoto = primaryAth?.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
                ?: primaryId?.takeIf { it.all(Char::isDigit) }?.let { "https://a.espncdn.com/i/headshots/soccer/players/full/$it.png" }
            var primaryNat = primaryAth?.optString("citizenship")?.takeIf { it.isNotBlank() }

            var assistId = secondaryAth?.optString("id")?.takeIf { it.isNotBlank() }
            var assistName = secondaryAth?.optString("displayName")?.takeIf { it.isNotBlank() }
            var assistPhoto = secondaryAth?.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
                ?: assistId?.takeIf { it.all(Char::isDigit) }?.let { "https://a.espncdn.com/i/headshots/soccer/players/full/$it.png" }

            // Fallback match by text against parsed match roster so goal scorers/cards always link to real player photos
            if (primaryName == null) {
                val lowerText = PlayerIdentityMatcher.normalizeName(text)
                val matched = allRosterPlayers.firstOrNull { p ->
                    val pNorm = PlayerIdentityMatcher.normalizeName(p.name)
                    pNorm.length >= 4 && lowerText.contains(pNorm)
                }
                if (matched != null) {
                    primaryId = matched.id
                    primaryName = matched.name
                    primaryPhoto = matched.photoUrl
                    primaryNat = matched.nationality
                }
            } else if (primaryPhoto == null) {
                val matched = allRosterPlayers.firstOrNull {
                    it.id == primaryId || PlayerIdentityMatcher.normalizeName(it.name) == PlayerIdentityMatcher.normalizeName(primaryName)
                }
                primaryPhoto = matched?.photoUrl
                primaryNat = primaryNat ?: matched?.nationality
            }

            if (assistName != null && assistPhoto == null) {
                val matchedAssist = allRosterPlayers.firstOrNull {
                    it.id == assistId || PlayerIdentityMatcher.normalizeName(it.name) == PlayerIdentityMatcher.normalizeName(assistName)
                }
                assistPhoto = matchedAssist?.photoUrl
            }

            list.add(
                MatchTimelineEvent(
                    minute = minute,
                    type = eventType,
                    teamSide = side,
                    title = text.ifBlank { typeText },
                    subtitle = when {
                        eventType == MatchEventType.GOAL && !assistName.isNullOrBlank() -> "Assist: $assistName"
                        typeText.isNotBlank() && typeText != text -> typeText
                        else -> null
                    },
                    playerId = primaryId,
                    playerName = primaryName,
                    playerPhotoUrl = primaryPhoto,
                    assistPlayerId = assistId,
                    assistPlayerName = assistName,
                    assistPlayerPhotoUrl = assistPhoto,
                    playerNationality = primaryNat
                )
            )
        }
        return list
    }

    private fun parseCommentary(commArr: JSONArray?): List<String> {
        if (commArr == null) return emptyList()
        val items = mutableListOf<String>()
        for (i in 0 until commArr.length()) {
            val c = commArr.optJSONObject(i) ?: continue
            val time = c.optJSONObject("time")?.optString("displayValue").orEmpty()
            val text = c.optString("text").trim()
            if (text.isNotBlank()) {
                items.add(if (time.isNotBlank()) "[$time] $text" else text)
            }
        }
        return items
    }

    internal fun normalizePositionCode(raw: String): String {
        val up = raw.uppercase(Locale.US)
        return when {
            up.contains("GK") || up == "G" || up.contains("GOAL") -> "GK"
            up == "D" || up.contains("DEF") || up.contains("BACK") || up == "CB" || up == "LB" || up == "RB" -> "DEF"
            up == "M" || up.contains("MID") || up == "CM" || up == "CDM" || up == "CAM" || up == "LM" || up == "RM" -> "MID"
            up == "F" || up.contains("FWD") || up.contains("STR") || up == "ST" || up == "CF" || up == "LW" || up == "RW" -> "FWD"
            else -> up.take(4)
        }
    }

    internal fun countryToFlagEmoji(countryRaw: String): String? {
        val c = countryRaw.trim().lowercase(Locale.US)
        if (c.isBlank()) return null
        return COUNTRY_FLAGS.entries.firstOrNull { (k, _) -> c.contains(k) }?.value
    }

    private val COUNTRY_FLAGS = mapOf(
        "spain" to "🇪🇸",
        "france" to "🇫🇷",
        "england" to "🏴󠁧󠁢󠁥󠁮󠁧󠁿",
        "uk" to "🇬🇧",
        "brazil" to "🇧🇷",
        "argentina" to "🇦🇷",
        "portugal" to "🇵🇹",
        "germany" to "🇩🇪",
        "italy" to "🇮🇹",
        "netherlands" to "🇳🇱",
        "belgium" to "🇧🇪",
        "croatia" to "🇭🇷",
        "uruguay" to "🇺🇾",
        "colombia" to "🇨🇴",
        "saudi" to "🇸🇦",
        "morocco" to "🇲🇦",
        "egypt" to "🇪🇬",
        "senegal" to "🇸🇳",
        "nigeria" to "🇳🇬",
        "algeria" to "🇩🇿",
        "tunisia" to "🇹🇳",
        "japan" to "🇯🇵",
        "korea" to "🇰🇷",
        "united states" to "🇺🇸",
        "usa" to "🇺🇸",
        "canada" to "🇨🇦",
        "mexico" to "🇲🇽",
        "norway" to "🇳🇴",
        "sweden" to "🇸🇪",
        "denmark" to "🇩🇰",
        "iceland" to "🇮🇸",
        "poland" to "🇵🇱",
        "switzerland" to "🇨🇭",
        "austria" to "🇦🇹",
        "turkey" to "🇹🇷",
        "serbia" to "🇷🇸",
        "ukraine" to "🇺🇦",
        "scotland" to "🏴󠁧󠁢󠁳󠁣󠁴󠁿",
        "wales" to "🏴󠁧󠁢󠁷󠁬󠁳󠁿",
        "ireland" to "🇮🇪",
        "ivory coast" to "🇨🇮",
        "cameroon" to "🇨🇲",
        "ghana" to "🇬🇭",
        "mauritania" to "🇲🇷"
    )
}
