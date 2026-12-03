package com.example.live.data.api

import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.TeamLineup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Integrates StatsBomb Open Data (https://github.com/statsbomb/open-data)
 * strictly for historical match analysis and historical lineups where available.
 * IMPORTANT: Never use StatsBomb Open Data as a live fixture API.
 */
class StatsBombOpenDataProvider(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        const val IS_LIVE_FIXTURE_API = false
        private const val RAW_DATA_BASE = "https://raw.githubusercontent.com/statsbomb/open-data/master/data"
    }

    suspend fun fetchHistoricalLineupByMatchId(
        statsBombMatchId: Long,
        matchDateLabel: String
    ): List<TeamLineup> = withContext(Dispatchers.IO) {
        val raw = getJsonString("$RAW_DATA_BASE/lineups/$statsBombMatchId.json") ?: return@withContext emptyList()
        parseLineupsJson(raw, matchDateLabel)
    }

    internal fun parseLineupsJson(rawJson: String, matchDateLabel: String): List<TeamLineup> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<TeamLineup>()
        for (i in 0 until arr.length()) {
            val teamObj = arr.optJSONObject(i) ?: continue
            val teamId = teamObj.optInt("team_id", 0)
            val teamName = teamObj.optString("team_name").ifBlank { continue }
            val lineupArr = teamObj.optJSONArray("lineup") ?: continue

            val starters = mutableListOf<MatchPlayer>()
            val bench = mutableListOf<MatchPlayer>()

            for (pIdx in 0 until lineupArr.length()) {
                val pl = lineupArr.optJSONObject(pIdx) ?: continue
                val positions = pl.optJSONArray("positions")
                var startReason = ""
                var positionName = "SUB"
                if (positions != null && positions.length() > 0) {
                    val firstPos = positions.optJSONObject(0)
                    startReason = firstPos?.optString("start_reason").orEmpty()
                    positionName = firstPos?.optString("position").orEmpty().ifBlank { "SUB" }
                }
                val isStarter = startReason.equals("Starting XI", ignoreCase = true) ||
                    (positions != null && positions.length() > 0 && starters.size < 11 && !startReason.contains("Substitution", ignoreCase = true))

                val mp = MatchPlayer(
                    id = "sb_${pl.optLong("player_id", pIdx.toLong())}",
                    name = pl.optString("player_nickname").takeIf { it.isNotBlank() && it != "null" }
                        ?: pl.optString("player_name", "Player"),
                    jerseyNumber = pl.optInt("jersey_number", 0).takeIf { it > 0 }?.toString().orEmpty(),
                    position = normalizeStatsBombPosition(positionName),
                    formationPlace = if (isStarter) starters.size + 1 else null,
                    isStarter = isStarter,
                    nationality = pl.optJSONObject("country")?.optString("name")?.takeIf { it.isNotBlank() },
                    teamName = teamName
                )
                if (isStarter && starters.size < 11) starters.add(mp) else bench.add(mp)
            }

            result.add(
                TeamLineup(
                    teamName = teamName,
                    teamId = teamId,
                    isProjected = true,
                    confirmationStatus = LineupConfirmationStatus.HISTORICAL_REFERENCE,
                    referenceMatchDateLabel = "StatsBomb · $matchDateLabel",
                    sourceProvider = "StatsBomb Open Data",
                    starters = starters,
                    benchPlayers = bench
                )
            )
        }
        return result
    }

    private fun normalizeStatsBombPosition(pos: String): String {
        val lower = pos.lowercase(Locale.US)
        return when {
            lower.contains("goalkeeper") -> "GK"
            lower.contains("back") || lower.contains("defender") -> "DEF"
            lower.contains("wing") || lower.contains("forward") || lower.contains("striker") -> "FWD"
            else -> "MID"
        }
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
