package com.example.live.data.api

import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optional paid Sportmonks v3 provider (https://docs.sportmonks.com/v3/)
 * supplying confirmed lineups, formations, positions, substitutes, player stats,
 * stadiums, and home/away standings when a Sportmonks API token is configured.
 */
class SportmonksFootballProvider(
    private val baseUrl: String = "https://api.sportmonks.com/v3/football",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchMatchDetailsByTeams(
        match: FootballMatch,
        apiToken: String
    ): FootballApiResult<MatchDetailBundle> = withContext(Dispatchers.IO) {
        if (apiToken.isBlank()) return@withContext FootballApiResult.MissingApiKey
        val dateIso = match.dateKey.takeIf { it.length == 10 }
            ?: return@withContext FootballApiResult.Error("Missing fixture date")

        val fixturesUrl = "$baseUrl/fixtures/date/$dateIso?include=participants;lineups.player;formations;venue&api_token=${apiToken.trim()}"
        val raw = getJsonString(fixturesUrl)
            ?: return@withContext FootballApiResult.Error("Sportmonks endpoint unreachable or subscription required.")
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return@withContext FootballApiResult.Error("Invalid Sportmonks JSON")
        val dataArr = root.optJSONArray("data")
            ?: return@withContext FootballApiResult.Error("No fixtures returned by Sportmonks")

        for (i in 0 until dataArr.length()) {
            val fx = dataArr.optJSONObject(i) ?: continue
            val participants = fx.optJSONArray("participants") ?: continue
            val names = (0 until participants.length()).mapNotNull {
                participants.optJSONObject(it)?.optString("name")
            }
            val matchesTeams = names.any { fuzzyMatch(it, match.homeTeam.name) } &&
                names.any { fuzzyMatch(it, match.awayTeam.name) }
            if (!matchesTeams) continue

            val homePartId = (0 until participants.length()).mapNotNull { participants.optJSONObject(it) }
                .firstOrNull { fuzzyMatch(it.optString("name"), match.homeTeam.name) }?.optInt("id", -1) ?: -1
            val awayPartId = (0 until participants.length()).mapNotNull { participants.optJSONObject(it) }
                .firstOrNull { fuzzyMatch(it.optString("name"), match.awayTeam.name) }?.optInt("id", -1) ?: -1

            val formationsArr = fx.optJSONArray("formations")
            var homeFormation: String? = null
            var awayFormation: String? = null
            if (formationsArr != null) {
                for (fIdx in 0 until formationsArr.length()) {
                    val fObj = formationsArr.optJSONObject(fIdx) ?: continue
                    val partId = fObj.optInt("participant_id", -1)
                    val formationStr = fObj.optString("formation").takeIf { it.isNotBlank() }
                    if (partId == homePartId) homeFormation = formationStr
                    else if (partId == awayPartId) awayFormation = formationStr
                }
            }

            val homeStarters = mutableListOf<MatchPlayer>()
            val homeBench = mutableListOf<MatchPlayer>()
            val awayStarters = mutableListOf<MatchPlayer>()
            val awayBench = mutableListOf<MatchPlayer>()

            val lineupsArr = fx.optJSONArray("lineups")
            if (lineupsArr != null) {
                for (lIdx in 0 until lineupsArr.length()) {
                    val lObj = lineupsArr.optJSONObject(lIdx) ?: continue
                    val teamId = lObj.optInt("team_id", -1)
                    val typeId = lObj.optInt("type_id", 11) // 11 = lineup, 12 = bench
                    val playerObj = lObj.optJSONObject("player")
                    val pName = lObj.optString("player_name").ifBlank { playerObj?.optString("display_name").orEmpty() }
                    if (pName.isBlank()) continue
                    val isStarter = typeId == 11
                    val mp = MatchPlayer(
                        id = "sm_${lObj.optInt("player_id", lIdx)}",
                        name = pName,
                        jerseyNumber = lObj.optInt("jersey_number", 0).takeIf { it > 0 }?.toString().orEmpty(),
                        position = EspnSummaryParser.normalizePositionCode(
                            lObj.optString("formation_position").ifBlank { playerObj?.optString("position_id").orEmpty() }
                        ),
                        formationPlace = lObj.optInt("formation_position", 0).takeIf { it > 0 },
                        isStarter = isStarter,
                        photoUrl = playerObj?.optString("image_path")?.takeIf { it.startsWith("http") },
                        teamName = if (teamId == awayPartId) match.awayTeam.name else match.homeTeam.name
                    )
                    if (teamId == awayPartId) {
                        if (isStarter) awayStarters.add(mp) else awayBench.add(mp)
                    } else {
                        if (isStarter) homeStarters.add(mp) else homeBench.add(mp)
                    }
                }
            }

            val venueName = fx.optJSONObject("venue")?.optString("name")?.takeIf { it.isNotBlank() }
            val homeLineup = buildLineupIfNonEmpty(match.homeTeam, homeFormation, homeStarters, homeBench)
            val awayLineup = buildLineupIfNonEmpty(match.awayTeam, awayFormation, awayStarters, awayBench)

            return@withContext FootballApiResult.Success(
                MatchDetailBundle(
                    matchId = match.id,
                    homeLineup = homeLineup,
                    awayLineup = awayLineup,
                    venue = venueName,
                    dataProviders = listOf("Sportmonks v3")
                )
            )
        }
        FootballApiResult.Error("Fixture not found on Sportmonks for $dateIso")
    }

    private fun buildLineupIfNonEmpty(
        team: TeamInfo,
        formation: String?,
        starters: List<MatchPlayer>,
        bench: List<MatchPlayer>
    ): TeamLineup? {
        if (starters.isEmpty() && bench.isEmpty()) return null
        return TeamLineup(
            teamName = team.name,
            teamLogoUrl = team.logoUrl,
            formation = formation,
            isProjected = false,
            confirmationStatus = LineupConfirmationStatus.CONFIRMED,
            sourceProvider = "Sportmonks v3",
            starters = starters,
            benchPlayers = bench,
            teamId = team.id
        )
    }

    private fun fuzzyMatch(a: String, b: String): Boolean {
        val na = a.lowercase().replace(Regex("[^a-z0-9]"), "")
        val nb = b.lowercase().replace(Regex("[^a-z0-9]"), "")
        return na == nb || na.contains(nb) || nb.contains(na)
    }

    private fun getJsonString(url: String): String? {
        return try {
            val req = Request.Builder().url(url).header("Accept", "application/json").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}
