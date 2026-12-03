package com.example.live.data.api

import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Integrates FootballAPI.net (https://footballapi.net/docs/api-reference)
 * for season fixtures, lineups, bench players, substitutions, match rounds, and fixture statuses
 * when a valid FootballAPI.net key/subscription is configured.
 */
class FootballApiNetProvider(
    private val baseUrl: String = "https://api.footballapi.net/v1",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .build()
) : FootballDataProvider {

    override suspend fun fetchFixturesByDate(
        dateIso: String,
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey
        val url = "$baseUrl/fixtures?date=$dateIso"
        val raw = getJsonString(url, apiKey)
            ?: return@withContext FootballApiResult.Error("FootballAPI.net endpoint unavailable or requires active subscription.")
        FootballApiResult.Success(parseFixtures(raw, dateIso))
    }

    override suspend fun fetchLiveFixtures(
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey
        val url = "$baseUrl/fixtures?status=live"
        val raw = getJsonString(url, apiKey)
            ?: return@withContext FootballApiResult.Error("FootballAPI.net live endpoint unavailable.")
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        FootballApiResult.Success(parseFixtures(raw, today))
    }

    override suspend fun fetchMatchDetails(
        match: FootballMatch,
        apiKey: String
    ): FootballApiResult<MatchDetailBundle> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey
        val fixId = match.id.removePrefix("fbanet_").takeIf { match.id.startsWith("fbanet_") }
            ?: return@withContext FootballApiResult.Error("No FootballAPI.net fixture ID mapped.")
        val raw = getJsonString("$baseUrl/fixtures/$fixId/lineups", apiKey)
            ?: return@withContext FootballApiResult.Error("FootballAPI.net lineups unavailable.")
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return@withContext FootballApiResult.Error("Invalid FootballAPI.net payload.")
        val dataObj = root.optJSONObject("data") ?: root
        val homeLineup = parseTeamLineup(dataObj.optJSONObject("home"), match.homeTeam)
        val awayLineup = parseTeamLineup(dataObj.optJSONObject("away"), match.awayTeam)
        val roundLabel = dataObj.optString("round").takeIf { it.isNotBlank() }

        FootballApiResult.Success(
            MatchDetailBundle(
                matchId = match.id,
                roundLabel = roundLabel,
                homeLineup = homeLineup,
                awayLineup = awayLineup,
                dataProviders = listOf("FootballAPI.net")
            )
        )
    }

    internal fun parseFixtures(rawJson: String, fallbackDateIso: String): List<FootballMatch> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: root.optJSONArray("fixtures") ?: return emptyList()
        val out = mutableListOf<FootballMatch>()
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            val id = f.optString("id").ifBlank { f.optLong("fixture_id", 0L).takeIf { it > 0L }?.toString().orEmpty() }
            if (id.isBlank()) continue
            val compName = f.optString("league_name").ifBlank { f.optString("competition", "Football") }
            val homeObj = f.optJSONObject("home_team")
            val awayObj = f.optJSONObject("away_team")
            val homeName = homeObj?.optString("name").orEmpty().ifBlank { f.optString("home_name") }
            val awayName = awayObj?.optString("name").orEmpty().ifBlank { f.optString("away_name") }
            if (homeName.isBlank() || awayName.isBlank()) continue

            val statusRaw = f.optString("status").uppercase(Locale.US)
            val status = when {
                statusRaw.contains("LIVE") || statusRaw.contains("1H") || statusRaw.contains("2H") || statusRaw == "HT" -> MatchStatus.LIVE
                statusRaw == "FT" || statusRaw.contains("FIN") -> MatchStatus.FINISHED
                statusRaw.contains("PST") || statusRaw.contains("CANC") -> MatchStatus.POSTPONED
                else -> MatchStatus.UPCOMING
            }

            out.add(
                FootballMatch(
                    id = "fbanet_$id",
                    competitionId = f.optInt("league_id", 0),
                    competitionName = compName,
                    competitionCategory = CompetitionCategory.fromLeague(f.optInt("league_id", 0), compName, ""),
                    homeTeam = TeamInfo(homeObj?.optInt("id", 0) ?: 0, homeName, homeObj?.optString("logo")),
                    awayTeam = TeamInfo(awayObj?.optInt("id", 0) ?: 0, awayName, awayObj?.optString("logo")),
                    kickoffEpochSeconds = f.optLong("timestamp", 0L),
                    dateKey = f.optString("date").take(10).ifBlank { fallbackDateIso },
                    status = status,
                    statusShort = statusRaw.ifBlank { "NS" },
                    homeScore = if (f.has("home_score") && !f.isNull("home_score")) f.optInt("home_score") else null,
                    awayScore = if (f.has("away_score") && !f.isNull("away_score")) f.optInt("away_score") else null
                )
            )
        }
        return out
    }

    private fun parseTeamLineup(obj: JSONObject?, team: TeamInfo): TeamLineup? {
        if (obj == null) return null
        val starters = parsePlayersArray(obj.optJSONArray("starting_xi") ?: obj.optJSONArray("starters"), true, team.name)
        val bench = parsePlayersArray(obj.optJSONArray("bench") ?: obj.optJSONArray("substitutes"), false, team.name)
        if (starters.isEmpty() && bench.isEmpty()) return null
        return TeamLineup(
            teamName = team.name,
            teamLogoUrl = team.logoUrl,
            formation = obj.optString("formation").takeIf { it.isNotBlank() },
            isProjected = false,
            confirmationStatus = LineupConfirmationStatus.CONFIRMED,
            sourceProvider = "FootballAPI.net",
            starters = starters,
            benchPlayers = bench,
            teamId = team.id
        )
    }

    private fun parsePlayersArray(arr: JSONArray?, isStarter: Boolean, teamName: String): List<MatchPlayer> {
        if (arr == null) return emptyList()
        val list = mutableListOf<MatchPlayer>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val pId = p.optString("player_id").ifBlank { p.optInt("id", i).toString() }
            list.add(
                MatchPlayer(
                    id = pId,
                    name = p.optString("name", "Player"),
                    jerseyNumber = p.optInt("number", 0).takeIf { it > 0 }?.toString().orEmpty(),
                    position = EspnSummaryParser.normalizePositionCode(p.optString("position", "SUB")),
                    formationPlace = if (isStarter) i + 1 else null,
                    isStarter = isStarter,
                    subbedIn = p.optBoolean("subbed_in", false),
                    subMinute = p.optString("sub_minute")?.takeIf { it.isNotBlank() },
                    teamName = teamName
                )
            )
        }
        return list
    }

    private fun getJsonString(url: String, apiKey: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("x-api-key", apiKey.trim())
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
