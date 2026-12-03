package com.example.live.data.api

import com.example.live.data.models.ClubOverviewBundle
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.CompetitionOverviewBundle
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.PlayerStatLeader
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Keyless public football scoreboard and match-center provider backed by ESPN's public soccer endpoints.
 * Supports single-day & multi-week/month date ranges, live/upcoming fixtures, player faces & flags,
 * projected/official lineups, coaches, substitutions, bench, standings with zones, leaders, and club squads.
 */
class PublicEspnFootballProvider(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) : FootballDataProvider {

    private data class LeagueEndpoint(
        val slug: String,
        val category: CompetitionCategory,
        val apiLeagueId: Int,
        val defaultName: String,
        val country: String
    )

    private val leagues = listOf(
        LeagueEndpoint("esp.1", CompetitionCategory.LA_LIGA, 140, "La Liga", "Spain"),
        LeagueEndpoint("eng.1", CompetitionCategory.PREMIER_LEAGUE, 39, "Premier League", "England"),
        LeagueEndpoint("uefa.champions", CompetitionCategory.CHAMPIONS_LEAGUE, 2, "UEFA Champions League", "Europe"),
        LeagueEndpoint("ksa.1", CompetitionCategory.SAUDI_PRO_LEAGUE, 307, "Saudi Pro League", "Saudi Arabia"),
        LeagueEndpoint("ita.1", CompetitionCategory.SERIE_A, 135, "Serie A", "Italy"),
        LeagueEndpoint("ger.1", CompetitionCategory.BUNDESLIGA, 78, "Bundesliga", "Germany"),
        LeagueEndpoint("fra.1", CompetitionCategory.LIGUE_1, 61, "Ligue 1", "France"),
        LeagueEndpoint("uefa.europa", CompetitionCategory.EUROPA_LEAGUE, 3, "UEFA Europa League", "Europe"),
        LeagueEndpoint("uefa.europa.conf", CompetitionCategory.OTHER, 848, "UEFA Conference League", "Europe"),
        LeagueEndpoint("eng.2", CompetitionCategory.OTHER, 40, "EFL Championship", "England"),
        LeagueEndpoint("eng.fa", CompetitionCategory.OTHER, 45, "FA Cup", "England"),
        LeagueEndpoint("eng.league_cup", CompetitionCategory.OTHER, 48, "EFL Cup", "England"),
        LeagueEndpoint("esp.copa_del_rey", CompetitionCategory.OTHER, 143, "Copa del Rey", "Spain"),
        LeagueEndpoint("ita.coppa_italia", CompetitionCategory.OTHER, 137, "Coppa Italia", "Italy"),
        LeagueEndpoint("ger.dfb_pokal", CompetitionCategory.OTHER, 81, "DFB Pokal", "Germany"),
        LeagueEndpoint("fra.coupe_de_france", CompetitionCategory.OTHER, 66, "Coupe de France", "France"),
        LeagueEndpoint("por.1", CompetitionCategory.OTHER, 94, "Primeira Liga", "Portugal"),
        LeagueEndpoint("ned.1", CompetitionCategory.OTHER, 88, "Eredivisie", "Netherlands"),
        LeagueEndpoint("tur.1", CompetitionCategory.OTHER, 203, "Super Lig", "Turkey"),
        LeagueEndpoint("bra.1", CompetitionCategory.OTHER, 71, "Brasileirao", "Brazil"),
        LeagueEndpoint("arg.1", CompetitionCategory.OTHER, 128, "Liga Profesional", "Argentina"),
        LeagueEndpoint("afc.champions", CompetitionCategory.OTHER, 17, "AFC Champions League", "Asia"),
        LeagueEndpoint("caf.champions", CompetitionCategory.OTHER, 12, "CAF Champions League", "Africa"),
        LeagueEndpoint("conmebol.libertadores", CompetitionCategory.OTHER, 13, "Copa Libertadores", "South America"),
        LeagueEndpoint("usa.1", CompetitionCategory.OTHER, 253, "MLS", "USA"),
        LeagueEndpoint("fifa.friendly", CompetitionCategory.OTHER, 10, "International Friendly", "World")
    )

    override suspend fun fetchFixturesByDate(
        dateIso: String,
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        val windowParam = buildSurroundingCompactRange(dateIso)
        when (val res = fetchAcrossLeagues(windowParam, dateIso, liveOnly = false)) {
            is FootballApiResult.Success -> {
                val filtered = res.data.filter { it.dateKey == dateIso }
                FootballApiResult.Success(filtered)
            }
            else -> res
        }
    }

    suspend fun fetchFixturesByDateRange(
        startDateIso: String,
        endDateIso: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        val windows = buildRangeWindows(startDateIso, endDateIso, windowDays = 10)
        if (windows.isEmpty()) return@withContext FootballApiResult.Success(emptyList())

        coroutineScope {
            val allResults = windows.flatMap { (wStart, wEnd) ->
                val compactParam = "$wStart-$wEnd"
                leagues.take(12).map { league ->
                    async(Dispatchers.IO) {
                        fetchLeagueScoreboard(league, compactParam, startDateIso)
                    }
                }
            }.awaitAll()

            val allMatches = allResults.flatMap { it.matches }.distinctBy { it.id }
            val allFailed = allResults.isNotEmpty() && allResults.all { it.failed }
            if (allMatches.isEmpty() && allFailed) {
                FootballApiResult.Error("Unable to reach upcoming schedule feed. Check internet connection.")
            } else {
                FootballApiResult.Success(
                    allMatches.filter { it.dateKey in startDateIso..endDateIso }
                )
            }
        }
    }

    override suspend fun fetchLiveFixtures(
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone(timezoneId)
        }.format(java.util.Date())
        // Query active current scoreboard (dates = null) across all global leagues for instant live matches
        fetchAcrossLeagues(compactDate = null, dateIso = todayIso, liveOnly = true)
    }

    override suspend fun fetchMatchDetails(
        match: FootballMatch,
        apiKey: String
    ): FootballApiResult<MatchDetailBundle> = withContext(Dispatchers.IO) {
        val parts = parseEspnId(match.id) ?: guessLeagueAndEventId(match)
            ?: return@withContext FootballApiResult.Error("Match summary unavailable for this fixture ID.")

        val (slug, eventId) = parts
        val summaryUrl = "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/summary?event=$eventId"
        val standingsUrl = "https://site.api.espn.com/apis/v2/sports/soccer/$slug/standings"
        val leadersUrl = "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/leaders"

        try {
            coroutineScope {
                val summaryDef = async(Dispatchers.IO) { getStringBody(summaryUrl) }
                val standingsDef = async(Dispatchers.IO) { getStringBody(standingsUrl) }
                val leadersDef = async(Dispatchers.IO) { getStringBody(leadersUrl) }

                val rawSummary = summaryDef.await()
                    ?: return@coroutineScope FootballApiResult.Error("Unable to load match summary.")
                val rawStandings = standingsDef.await()
                val rawLeaders = leadersDef.await()

                var bundle = EspnSummaryParser.parseSummaryJson(rawSummary, match, rawStandings, rawLeaders)

                val needHome = bundle.homeLineup?.starters.isNullOrEmpty() && match.homeTeam.id > 0
                val needAway = bundle.awayLineup?.starters.isNullOrEmpty() && match.awayTeam.id > 0
                if (needHome || needAway) {
                    val homeProjDef = async(Dispatchers.IO) {
                        if (needHome) fetchPreviousMatchOrProjectedLineup(slug, match.homeTeam, match) else null
                    }
                    val awayProjDef = async(Dispatchers.IO) {
                        if (needAway) fetchPreviousMatchOrProjectedLineup(slug, match.awayTeam, match) else null
                    }
                    val projHome = homeProjDef.await() ?: bundle.homeLineup
                    val projAway = awayProjDef.await() ?: bundle.awayLineup
                    bundle = bundle.copy(
                        homeLineup = projHome,
                        awayLineup = projAway,
                        keyPlayers = EspnSummaryParser.buildKeyPlayersComparison(projHome, projAway)
                    )
                }

                FootballApiResult.Success(bundle)
            }
        } catch (e: Exception) {
            FootballApiResult.Error(e.message ?: "Failed to load match details")
        }
    }

    suspend fun fetchCompetitionOverview(
        category: CompetitionCategory,
        upcomingMatches: List<FootballMatch>
    ): CompetitionOverviewBundle = withContext(Dispatchers.IO) {
        val league = leagues.firstOrNull { it.category == category }
        if (league == null) {
            return@withContext CompetitionOverviewBundle(
                category = category,
                competitionName = category.displayName,
                upcomingMatches = upcomingMatches
            )
        }
        val standingsUrl = "https://site.api.espn.com/apis/v2/sports/soccer/${league.slug}/standings"
        val leadersUrl = "https://site.api.espn.com/apis/site/v2/sports/soccer/${league.slug}/leaders"

        coroutineScope {
            val standingsDef = async(Dispatchers.IO) { getStringBody(standingsUrl) }
            val leadersDef = async(Dispatchers.IO) { getStringBody(leadersUrl) }

            val standings = standingsDef.await()?.let {
                EspnSummaryParser.parseStandingsJson(it, category)
            }.orEmpty()
            val (scorers, assists) = leadersDef.await()?.let {
                EspnSummaryParser.parseCompetitionLeaders(it)
            } ?: (emptyList<PlayerStatLeader>() to emptyList())

            CompetitionOverviewBundle(
                category = category,
                competitionName = league.defaultName,
                logoUrl = upcomingMatches.firstOrNull()?.competitionLogoUrl,
                standings = standings,
                topScorers = scorers,
                topAssists = assists,
                upcomingMatches = upcomingMatches
            )
        }
    }

    suspend fun fetchClubOverview(
        category: CompetitionCategory,
        teamId: Int,
        teamName: String,
        teamLogoUrl: String?,
        upcomingMatches: List<FootballMatch>
    ): ClubOverviewBundle = withContext(Dispatchers.IO) {
        val league = leagues.firstOrNull { it.category == category } ?: leagues.first()
        val rosterRaw = if (teamId > 0) {
            getStringBody("https://site.api.espn.com/apis/site/v2/sports/soccer/${league.slug}/teams/$teamId/roster")
        } else null

        val squad: List<MatchPlayer> = if (!rosterRaw.isNullOrBlank()) {
            EspnSummaryParser.parseFullSquadList(rosterRaw, teamName)
        } else emptyList()

        val coachObj = rosterRaw?.let { raw ->
            runCatching {
                val root = JSONObject(raw)
                root.optJSONObject("coach")?.optJSONObject("athlete") ?: root.optJSONObject("coach")
            }.getOrNull()
        }
        val coachName = coachObj?.optString("displayName")?.takeIf { it.isNotBlank() }
        val coachPhoto = coachObj?.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }

        ClubOverviewBundle(
            teamId = teamId,
            teamName = teamName,
            teamLogoUrl = teamLogoUrl,
            competitionCategory = category,
            competitionName = league.defaultName,
            coachName = coachName,
            coachPhotoUrl = coachPhoto,
            squad = squad,
            upcomingMatches = upcomingMatches
        )
    }

    private fun fetchPreviousMatchOrProjectedLineup(
        slug: String,
        team: TeamInfo,
        currentMatch: FootballMatch
    ): TeamLineup? {
        fetchPreviousCompletedMatchLineup(slug, team, currentMatch)?.let { prev ->
            return prev
        }
        return fetchProjectedLineup(slug, team)
    }

    private fun fetchPreviousCompletedMatchLineup(
        slug: String,
        team: TeamInfo,
        currentMatch: FootballMatch
    ): TeamLineup? {
        return try {
            val scheduleBody = getStringBody(
                "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/teams/${team.id}/schedule"
            ) ?: return null
            val events = JSONObject(scheduleBody).optJSONArray("events") ?: return null
            var latestEventId: String? = null
            var latestTimestamp = -1L
            var latestDateStr = ""
            var latestOpponent = ""

            for (i in 0 until events.length()) {
                val ev = events.optJSONObject(i) ?: continue
                val evId = ev.optString("id").takeIf { it.isNotBlank() } ?: continue
                val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                val statusType = comp.optJSONObject("status")?.optJSONObject("type")
                val state = statusType?.optString("state").orEmpty()
                val completed = statusType?.optBoolean("completed") == true || state.equals("post", ignoreCase = true)
                if (!completed) continue
                val dateIso = ev.optString("date")
                val epoch = parseIsoTimestampToEpochSeconds(dateIso)
                if (epoch >= latestTimestamp) {
                    latestTimestamp = epoch
                    latestEventId = evId
                    latestDateStr = dateIso
                    val competitors = comp.optJSONArray("competitors")
                    if (competitors != null) {
                        for (c in 0 until competitors.length()) {
                            val sideTeam = competitors.optJSONObject(c)?.optJSONObject("team") ?: continue
                            if (sideTeam.optString("id").toIntOrNull() != team.id) {
                                latestOpponent = sideTeam.optString("shortDisplayName")
                                    .ifBlank { sideTeam.optString("displayName") }
                            }
                        }
                    }
                }
            }

            val targetEventId = latestEventId ?: return null
            val prevSummary = getStringBody(
                "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/summary?event=$targetEventId"
            ) ?: return null
            val rosters = JSONObject(prevSummary).optJSONArray("rosters") ?: return null
            for (i in 0 until rosters.length()) {
                val rObj = rosters.optJSONObject(i) ?: continue
                val rosterTeamId = rObj.optJSONObject("team")?.optString("id")?.toIntOrNull()
                if (rosterTeamId == team.id) {
                    val parsed = EspnSummaryParser.parseRosterObject(rObj, currentMatch)
                    if (parsed.starters.isNotEmpty()) {
                        val dateFormatted = if (latestTimestamp > 0L) {
                            SimpleDateFormat("MMM d", Locale.US).apply {
                                timeZone = TimeZone.getDefault()
                            }.format(java.util.Date(latestTimestamp * 1000L))
                        } else {
                            latestDateStr.take(10)
                        }
                        val label = buildString {
                            append("Prev XI")
                            if (latestOpponent.isNotBlank()) append(" vs $latestOpponent")
                            if (dateFormatted.isNotBlank()) append(" ($dateFormatted)")
                        }
                        return parsed.copy(
                            isProjected = true,
                            confirmationStatus = LineupConfirmationStatus.HISTORICAL_REFERENCE,
                            referenceMatchDateLabel = label,
                            sourceProvider = "ESPN Previous Match"
                        )
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchProjectedLineup(slug: String, team: TeamInfo): TeamLineup? {
        val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/teams/${team.id}/roster"
        val body = getStringBody(url) ?: return null
        return EspnSummaryParser.parseProjectedTeamRoster(body, team.name, team.logoUrl, team.id)
    }

    private fun getStringBody(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Android) BeyondLive/1.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseEspnId(matchId: String): Pair<String, String>? {
        if (!matchId.startsWith("espn_")) return null
        val rest = matchId.removePrefix("espn_")
        val idx = rest.lastIndexOf('_')
        if (idx <= 0 || idx >= rest.length - 1) return null
        return rest.substring(0, idx) to rest.substring(idx + 1)
    }

    private fun guessLeagueAndEventId(match: FootballMatch): Pair<String, String>? {
        val slug = leagues.firstOrNull { it.category == match.competitionCategory }?.slug ?: return null
        val rawId = match.id.substringAfterLast('_')
        return if (rawId.isNotBlank()) slug to rawId else null
    }

    internal fun parseSummaryJson(
        rawJson: String,
        match: FootballMatch,
        standingsJson: String? = null
    ): MatchDetailBundle {
        return EspnSummaryParser.parseSummaryJson(rawJson, match, standingsJson)
    }

    internal fun splitDateRangeIntoChunks(
        startIso: String,
        endIso: String,
        maxDaysPerChunk: Int = 10
    ): List<Pair<String, String>> {
        val parseFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val startDate = runCatching { parseFmt.parse(startIso) }.getOrNull() ?: return emptyList()
        val endDate = runCatching { parseFmt.parse(endIso) }.getOrNull() ?: return emptyList()
        if (endDate.before(startDate) || maxDaysPerChunk <= 0) return emptyList()

        val chunks = mutableListOf<Pair<String, String>>()
        val cursor = Calendar.getInstance(TimeZone.getDefault()).apply { time = startDate }
        val limitCal = Calendar.getInstance(TimeZone.getDefault()).apply { time = endDate }

        while (!cursor.after(limitCal)) {
            val wStart = parseFmt.format(cursor.time)
            val wEndCal = (cursor.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, maxDaysPerChunk - 1)
                if (after(limitCal)) time = limitCal.time
            }
            val wEnd = parseFmt.format(wEndCal.time)
            chunks.add(wStart to wEnd)
            cursor.time = wEndCal.time
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }
        return chunks
    }

    private fun buildRangeWindows(
        startIso: String,
        endIso: String,
        windowDays: Int
    ): List<Pair<String, String>> {
        return splitDateRangeIntoChunks(startIso, endIso, windowDays).map { (start, end) ->
            start.replace("-", "") to end.replace("-", "")
        }
    }

    private fun buildSurroundingCompactRange(dateIso: String): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val compactFmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val date = runCatching { fmt.parse(dateIso) }.getOrNull() ?: return dateIso.replace("-", "")
        val prev = Calendar.getInstance(TimeZone.getDefault()).apply {
            time = date
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val next = Calendar.getInstance(TimeZone.getDefault()).apply {
            time = date
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return "${compactFmt.format(prev.time)}-${compactFmt.format(next.time)}"
    }

    private suspend fun fetchAcrossLeagues(
        compactDate: String?,
        dateIso: String,
        liveOnly: Boolean
    ): FootballApiResult<List<FootballMatch>> = coroutineScope {
        val results = leagues.map { league ->
            async(Dispatchers.IO) {
                fetchLeagueScoreboard(league, compactDate, dateIso)
            }
        }.awaitAll()

        val allMatches = results.flatMap { it.matches }
        val allFailed = results.all { it.failed }
        if (allMatches.isEmpty() && allFailed) {
            return@coroutineScope FootballApiResult.Error("Unable to reach live football schedule feed. Check internet connection.")
        }

        val filtered = if (liveOnly) {
            allMatches.filter { it.status == MatchStatus.LIVE }
        } else {
            allMatches
        }
        FootballApiResult.Success(filtered.distinctBy { it.id })
    }

    private data class LeagueFetchOutcome(
        val matches: List<FootballMatch>,
        val failed: Boolean
    )

    private fun fetchLeagueScoreboard(
        league: LeagueEndpoint,
        compactDateOrRange: String?,
        fallbackDateIso: String
    ): LeagueFetchOutcome {
        val baseUrl = "https://site.api.espn.com/apis/site/v2/sports/soccer/${league.slug}/scoreboard"
        val url = if (!compactDateOrRange.isNullOrBlank()) {
            "$baseUrl?dates=$compactDateOrRange"
        } else {
            baseUrl
        }
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Android) BeyondLive/1.0")
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return LeagueFetchOutcome(emptyList(), failed = true)
                }
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return LeagueFetchOutcome(emptyList(), failed = false)
                LeagueFetchOutcome(parseScoreboardJson(raw, league, fallbackDateIso), failed = false)
            }
        } catch (_: Exception) {
            LeagueFetchOutcome(emptyList(), failed = true)
        }
    }

    internal fun parseScoreboardJson(
        rawJson: String,
        leagueCategory: CompetitionCategory,
        leagueId: Int,
        defaultLeagueName: String,
        country: String,
        fallbackDateIso: String
    ): List<FootballMatch> {
        return parseScoreboardJson(
            rawJson,
            LeagueEndpoint("", leagueCategory, leagueId, defaultLeagueName, country),
            fallbackDateIso
        )
    }

    private fun parseScoreboardJson(
        rawJson: String,
        league: LeagueEndpoint,
        fallbackDateIso: String
    ): List<FootballMatch> {
        val root = JSONObject(rawJson)
        val leaguesArr = root.optJSONArray("leagues")
        val firstLeagueObj = leaguesArr?.optJSONObject(0)
        val compName = firstLeagueObj?.optString("name")?.takeIf { it.isNotBlank() } ?: league.defaultName
        val compLogo = firstLeagueObj?.optJSONArray("logos")?.optJSONObject(0)?.optString("href")
            ?.takeIf { it.isNotBlank() }

        val events = root.optJSONArray("events") ?: return emptyList()
        val parsed = ArrayList<FootballMatch>(events.length())

        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val eventId = event.optString("id").takeIf { it.isNotBlank() } ?: continue
            val dateStr = event.optString("date")
            val kickoffSec = parseIsoTimestampToEpochSeconds(dateStr)
            val competitions = event.optJSONArray("competitions") ?: continue
            val comp = competitions.optJSONObject(0) ?: continue
            val competitors = comp.optJSONArray("competitors") ?: continue

            var homeTeam: TeamInfo? = null
            var awayTeam: TeamInfo? = null
            var homeScore: Int? = null
            var awayScore: Int? = null

            for (c in 0 until competitors.length()) {
                val side = competitors.optJSONObject(c) ?: continue
                val homeAway = side.optString("homeAway")
                val teamObj = side.optJSONObject("team") ?: continue
                val teamId = teamObj.optString("id").toIntOrNull() ?: 0
                val teamName = teamObj.optString("displayName")
                    .ifBlank { teamObj.optString("shortDisplayName") }
                    .ifBlank { teamObj.optString("name") }
                    .ifBlank { "Team" }
                val teamLogo = teamObj.optString("logo").takeIf { it.isNotBlank() }
                val rawScore = side.optString("score").toIntOrNull()

                val info = TeamInfo(id = teamId, name = teamName, logoUrl = teamLogo)
                if (homeAway.equals("home", ignoreCase = true)) {
                    homeTeam = info
                    homeScore = rawScore
                } else if (homeAway.equals("away", ignoreCase = true)) {
                    awayTeam = info
                    awayScore = rawScore
                }
            }

            if (homeTeam == null || awayTeam == null) continue

            val statusObj = comp.optJSONObject("status") ?: event.optJSONObject("status")
            val statusType = statusObj?.optJSONObject("type")
            val state = statusType?.optString("state")?.lowercase(Locale.US).orEmpty()
            val statusName = statusType?.optString("name")?.uppercase(Locale.US).orEmpty()
            val shortDetail = statusType?.optString("shortDetail").orEmpty()
            val displayClock = statusObj?.optString("displayClock").orEmpty()

            val matchStatus = when {
                state == "in" ||
                    statusName.contains("IN_PROGRESS") ||
                    statusName == "STATUS_HALFTIME" ||
                    statusName.contains("EXTRA_TIME") ||
                    statusName.contains("PENALT") -> MatchStatus.LIVE
                state == "post" && (statusName.contains("POSTPONED") || statusName.contains("CANCELED")) -> MatchStatus.POSTPONED
                state == "post" || statusType?.optBoolean("completed") == true -> MatchStatus.FINISHED
                else -> MatchStatus.UPCOMING
            }

            val elapsed = when {
                matchStatus != MatchStatus.LIVE -> null
                displayClock.isNotBlank() -> displayClock.substringBefore("'").substringBefore(":").toIntOrNull()
                else -> shortDetail.substringBefore("'").toIntOrNull()
            }

            val statusShort = when {
                statusName == "STATUS_HALFTIME" -> "HT"
                matchStatus == MatchStatus.LIVE -> shortDetail.ifBlank { "LIVE" }
                matchStatus == MatchStatus.FINISHED -> "FT"
                matchStatus == MatchStatus.POSTPONED -> "PST"
                else -> "NS"
            }

            val venueName = comp.optJSONObject("venue")?.optString("fullName")?.takeIf { it.isNotBlank() }
            val localDateKey = if (kickoffSec > 0L) {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getDefault()
                }.format(java.util.Date(kickoffSec * 1000L))
            } else {
                fallbackDateIso
            }

            parsed.add(
                FootballMatch(
                    id = "espn_${league.slug}_$eventId",
                    competitionId = league.apiLeagueId,
                    competitionName = compName,
                    competitionLogoUrl = compLogo,
                    competitionCountry = league.country,
                    competitionCategory = league.category,
                    homeTeam = homeTeam,
                    awayTeam = awayTeam,
                    kickoffEpochSeconds = kickoffSec,
                    dateKey = localDateKey,
                    status = matchStatus,
                    statusShort = statusShort,
                    elapsedMinutes = elapsed,
                    homeScore = if (matchStatus == MatchStatus.UPCOMING) null else homeScore,
                    awayScore = if (matchStatus == MatchStatus.UPCOMING) null else awayScore,
                    venueName = venueName
                )
            )
        }
        return parsed
    }

    private fun parseIsoTimestampToEpochSeconds(iso: String): Long {
        if (iso.isBlank()) return 0L
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mm:ssX",
            "yyyy-MM-dd'T'HH:mmX"
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val date = sdf.parse(iso)
                if (date != null) return date.time / 1000L
            } catch (_: Exception) {
            }
        }
        return 0L
    }
}
