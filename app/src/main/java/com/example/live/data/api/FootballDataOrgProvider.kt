package com.example.live.data.api

import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.HeadToHeadSummary
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.PlayerStatLeader
import com.example.live.data.models.RecentFormMatch
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamStandingRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Integrates football-data.org v4 API (https://www.football-data.org/documentation/api)
 * for fixtures, matchdays, standings, head-to-head, and top scorers.
 */
class FootballDataOrgProvider(
    private val baseUrl: String = "https://api.football-data.org/v4",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) : FootballDataProvider {

    companion object {
        private val COMPETITION_CODES = mapOf(
            CompetitionCategory.PREMIER_LEAGUE to "PL",
            CompetitionCategory.LA_LIGA to "PD",
            CompetitionCategory.CHAMPIONS_LEAGUE to "CL",
            CompetitionCategory.SERIE_A to "SA",
            CompetitionCategory.BUNDESLIGA to "BL1",
            CompetitionCategory.LIGUE_1 to "FL1"
        )
    }

    override suspend fun fetchFixturesByDate(
        dateIso: String,
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = fetchFixturesInRange(dateIso, dateIso, timezoneId, apiKey)

    override suspend fun fetchFixturesInRange(
        startDateIso: String,
        endDateIso: String,
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey
        val url = "$baseUrl/matches?dateFrom=$startDateIso&dateTo=$endDateIso"
        val raw = getJsonString(url, apiKey)
            ?: return@withContext FootballApiResult.Error("Unable to reach football-data.org matches endpoint.")
        FootballApiResult.Success(parseMatchesResponse(raw, startDateIso))
    }

    override suspend fun fetchLiveFixtures(
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey
        val raw = getJsonString("$baseUrl/matches?status=IN_PLAY,PAUSED", apiKey)
            ?: return@withContext FootballApiResult.Error("Unable to reach football-data.org live feed.")
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        FootballApiResult.Success(parseMatchesResponse(raw, today))
    }

    override suspend fun fetchMatchDetails(
        match: FootballMatch,
        apiKey: String
    ): FootballApiResult<MatchDetailBundle> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey
        val compCode = COMPETITION_CODES[match.competitionCategory]
        val fdMatchId = match.id.removePrefix("fdorg_").takeIf { match.id.startsWith("fdorg_") && it.all(Char::isDigit) }

        val matchJson = fdMatchId?.let { getJsonString("$baseUrl/matches/$it", apiKey) }
        val h2hJson = fdMatchId?.let { getJsonString("$baseUrl/matches/$it/head2h?limit=6", apiKey) }
        val standingsJson = compCode?.let { getJsonString("$baseUrl/competitions/$it/standings", apiKey) }
        val scorersJson = compCode?.let { getJsonString("$baseUrl/competitions/$it/scorers?limit=15", apiKey) }

        val venue = matchJson?.let {
            runCatching { JSONObject(it).optString("venue").takeIf(String::isNotBlank) }.getOrNull()
        } ?: match.venueName
        val matchday = matchJson?.let {
            runCatching {
                val md = JSONObject(it).optInt("matchday", 0)
                if (md > 0) "Matchday $md" else null
            }.getOrNull()
        }

        val standings = standingsJson?.let { parseStandingsJson(it, match.competitionCategory) }.orEmpty()
        val headToHead = h2hJson?.let { parseHeadToHeadJson(it, match) }
        val scorers = scorersJson?.let { parseScorersJson(it) }.orEmpty()

        FootballApiResult.Success(
            MatchDetailBundle(
                matchId = match.id,
                roundLabel = matchday,
                overallStandings = standings,
                headToHead = headToHead,
                venue = venue,
                topScorers = scorers,
                dataProviders = listOf("football-data.org")
            )
        )
    }

    internal fun parseMatchesResponse(rawJson: String, fallbackDateIso: String): List<FootballMatch> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("matches") ?: return emptyList()
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val dateOutFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val out = mutableListOf<FootballMatch>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val id = m.optLong("id", 0L)
            if (id <= 0L) continue
            val compObj = m.optJSONObject("competition")
            val compName = compObj?.optString("name").orEmpty().ifBlank { "Football" }
            val compCode = compObj?.optString("code").orEmpty()
            val compId = compObj?.optInt("id", 0) ?: 0
            val compCategory = mapCompCodeToCategory(compCode, compId, compName)
            val compLogo = compObj?.optString("emblem")?.takeIf { it.isNotBlank() }

            val homeObj = m.optJSONObject("homeTeam") ?: continue
            val awayObj = m.optJSONObject("awayTeam") ?: continue
            val homeName = homeObj.optString("shortName").ifBlank { homeObj.optString("name") }
            val awayName = awayObj.optString("shortName").ifBlank { awayObj.optString("name") }
            if (homeName.isBlank() || awayName.isBlank()) continue

            val utcDate = m.optString("utcDate")
            val parsedDate = runCatching { isoFmt.parse(utcDate) }.getOrNull()
            val epochSec = (parsedDate?.time ?: 0L) / 1000L
            val dateKey = parsedDate?.let { dateOutFmt.format(it) } ?: fallbackDateIso

            val rawStatus = m.optString("status").uppercase(Locale.US)
            val status = when (rawStatus) {
                "IN_PLAY", "PAUSED", "LIVE" -> MatchStatus.LIVE
                "FINISHED", "AWARDED" -> MatchStatus.FINISHED
                "POSTPONED", "SUSPENDED", "CANCELLED" -> MatchStatus.POSTPONED
                else -> MatchStatus.UPCOMING
            }
            val scoreObj = m.optJSONObject("score")?.optJSONObject("fullTime")
            val homeScore = if (scoreObj != null && !scoreObj.isNull("home")) scoreObj.optInt("home") else null
            val awayScore = if (scoreObj != null && !scoreObj.isNull("away")) scoreObj.optInt("away") else null

            out.add(
                FootballMatch(
                    id = "fdorg_$id",
                    competitionId = compId,
                    competitionName = compName,
                    competitionLogoUrl = compLogo,
                    competitionCategory = compCategory,
                    homeTeam = TeamInfo(
                        id = homeObj.optInt("id", 0),
                        name = homeName,
                        logoUrl = homeObj.optString("crest")?.takeIf { it.isNotBlank() }
                    ),
                    awayTeam = TeamInfo(
                        id = awayObj.optInt("id", 0),
                        name = awayName,
                        logoUrl = awayObj.optString("crest")?.takeIf { it.isNotBlank() }
                    ),
                    kickoffEpochSeconds = epochSec,
                    dateKey = dateKey,
                    status = status,
                    statusShort = when (status) {
                        MatchStatus.LIVE -> if (rawStatus == "PAUSED") "HT" else "LIVE"
                        MatchStatus.FINISHED -> "FT"
                        MatchStatus.POSTPONED -> "PST"
                        MatchStatus.UPCOMING -> "NS"
                    },
                    homeScore = homeScore,
                    awayScore = awayScore,
                    venueName = m.optString("venue")?.takeIf { it.isNotBlank() }
                )
            )
        }
        return out
    }

    internal fun parseStandingsJson(
        rawJson: String,
        category: CompetitionCategory
    ): List<TeamStandingRow> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("standings") ?: return emptyList()
        val totalObj = (0 until arr.length())
            .mapNotNull { arr.optJSONObject(it) }
            .firstOrNull { it.optString("type").equals("TOTAL", ignoreCase = true) }
            ?: arr.optJSONObject(0)
            ?: return emptyList()
        val table = totalObj.optJSONArray("table") ?: return emptyList()
        val rows = mutableListOf<TeamStandingRow>()
        for (i in 0 until table.length()) {
            val row = table.optJSONObject(i) ?: continue
            val pos = row.optInt("position", i + 1)
            val teamObj = row.optJSONObject("team") ?: continue
            val zone = when {
                pos <= 4 && category != CompetitionCategory.CHAMPIONS_LEAGUE -> StandingZoneType.CHAMPIONS_LEAGUE
                pos == 5 && category in listOf(
                    CompetitionCategory.PREMIER_LEAGUE,
                    CompetitionCategory.LA_LIGA,
                    CompetitionCategory.SERIE_A,
                    CompetitionCategory.BUNDESLIGA
                ) -> StandingZoneType.EUROPA_LEAGUE
                pos >= table.length() - 2 && table.length() >= 16 -> StandingZoneType.RELEGATION
                else -> StandingZoneType.NONE
            }
            rows.add(
                TeamStandingRow(
                    rank = pos,
                    teamId = teamObj.optInt("id", pos),
                    teamName = teamObj.optString("shortName").ifBlank { teamObj.optString("name", "Club") },
                    teamLogoUrl = teamObj.optString("crest")?.takeIf { it.isNotBlank() },
                    played = row.optInt("playedGames", 0),
                    wins = row.optInt("won", 0),
                    draws = row.optInt("draw", 0),
                    losses = row.optInt("lost", 0),
                    goalsFor = row.optInt("goalsFor", 0),
                    goalsAgainst = row.optInt("goalsAgainst", 0),
                    goalDiff = row.optInt("goalDifference", 0),
                    points = row.optInt("points", 0),
                    zoneType = zone,
                    form = row.optString("form")?.takeIf { it.isNotBlank() }
                )
            )
        }
        return rows
    }

    private fun parseHeadToHeadJson(rawJson: String, match: FootballMatch): HeadToHeadSummary? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val matchesArr = root.optJSONArray("matches") ?: return null
        var homeWins = 0
        var draws = 0
        var awayWins = 0
        val meetings = mutableListOf<RecentFormMatch>()
        for (i in 0 until matchesArr.length()) {
            val m = matchesArr.optJSONObject(i) ?: continue
            val hObj = m.optJSONObject("homeTeam") ?: continue
            val aObj = m.optJSONObject("awayTeam") ?: continue
            val hName = hObj.optString("shortName").ifBlank { hObj.optString("name") }
            val aName = aObj.optString("shortName").ifBlank { aObj.optString("name") }
            val ft = m.optJSONObject("score")?.optJSONObject("fullTime") ?: continue
            val hg = if (!ft.isNull("home")) ft.optInt("home") else continue
            val ag = if (!ft.isNull("away")) ft.optInt("away") else continue
            val homeIsFocus = hName.contains(match.homeTeam.name, ignoreCase = true) ||
                match.homeTeam.name.contains(hName, ignoreCase = true)
            when {
                hg == ag -> draws++
                (homeIsFocus && hg > ag) || (!homeIsFocus && ag > hg) -> homeWins++
                else -> awayWins++
            }
            meetings.add(
                RecentFormMatch(
                    opponentName = "$hName vs $aName",
                    opponentLogoUrl = aObj.optString("crest")?.takeIf { it.isNotBlank() },
                    scoreLabel = "$hg-$ag",
                    result = if (hg == ag) "D" else if ((homeIsFocus && hg > ag) || (!homeIsFocus && ag > hg)) "W" else "L",
                    isHome = homeIsFocus
                )
            )
        }
        if (meetings.isEmpty()) return null
        return HeadToHeadSummary(homeWins, draws, awayWins, meetings)
    }

    private fun parseScorersJson(rawJson: String): List<PlayerStatLeader> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("scorers") ?: return emptyList()
        val list = mutableListOf<PlayerStatLeader>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val pl = s.optJSONObject("player") ?: continue
            val tm = s.optJSONObject("team")
            list.add(
                PlayerStatLeader(
                    playerId = "fdorg_pl_${pl.optInt("id", i)}",
                    name = pl.optString("name", "Player"),
                    teamName = tm?.optString("shortName").orEmpty().ifBlank { tm?.optString("name").orEmpty() },
                    teamLogoUrl = tm?.optString("crest")?.takeIf { it.isNotBlank() },
                    nationality = pl.optString("nationality")?.takeIf { it.isNotBlank() },
                    goals = s.optInt("goals", 0),
                    assists = s.optInt("assists", 0),
                    appearances = s.optInt("playedMatches", 0),
                    position = pl.optString("section").ifBlank { pl.optString("position") }
                )
            )
        }
        return list
    }

    private fun mapCompCodeToCategory(code: String, id: Int, name: String): CompetitionCategory {
        return when (code.uppercase(Locale.US)) {
            "PL" -> CompetitionCategory.PREMIER_LEAGUE
            "PD" -> CompetitionCategory.LA_LIGA
            "CL" -> CompetitionCategory.CHAMPIONS_LEAGUE
            "SA" -> CompetitionCategory.SERIE_A
            "BL1" -> CompetitionCategory.BUNDESLIGA
            "FL1" -> CompetitionCategory.LIGUE_1
            "EL" -> CompetitionCategory.EUROPA_LEAGUE
            else -> when (id) {
                2021 -> CompetitionCategory.PREMIER_LEAGUE
                2014 -> CompetitionCategory.LA_LIGA
                2001 -> CompetitionCategory.CHAMPIONS_LEAGUE
                2019 -> CompetitionCategory.SERIE_A
                2002 -> CompetitionCategory.BUNDESLIGA
                2015 -> CompetitionCategory.LIGUE_1
                2146 -> CompetitionCategory.EUROPA_LEAGUE
                else -> CompetitionCategory.fromLeague(id, name, "")
            }
        }
    }

    private fun getJsonString(url: String, apiKey: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("X-Auth-Token", apiKey.trim())
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}
