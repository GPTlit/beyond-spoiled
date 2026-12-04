package com.example.live.data.api

import com.example.BeyondApplication
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class TimonFootballApiProvider(
    private val baseUrlProvider: () -> String = { "" },
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 3L,
        readTimeoutSec = 5L
    )
) {
    private fun normalizedBaseUrl(): String {
        val raw = baseUrlProvider().trim().trimEnd('/')
        if (raw.isBlank()) return ""
        return if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            raw
        } else {
            ""
        }
    }

    fun isConfigured(): Boolean = normalizedBaseUrl().isNotBlank()

    suspend fun fetchCandidateFixtures(
        queryHint: String,
        isLive: Boolean
    ): List<ExternalFixtureCandidate> = withContext(Dispatchers.IO) {
        val base = normalizedBaseUrl()
        if (base.isBlank()) return@withContext emptyList()

        val encodedQ = URLEncoder.encode(queryHint.trim(), "UTF-8")
        val urls = buildList {
            if (isLive) add("$base/api/live")
            if (queryHint.isNotBlank()) add("$base/api/matches?q=$encodedQ")
            add("$base/api/matches")
        }.distinct()

        val list = mutableListOf<ExternalFixtureCandidate>()
        for (url in urls) {
            val raw = executeGet(url) ?: continue
            val parsed = parseFixturesJson(raw)
            if (parsed.isNotEmpty()) {
                list.addAll(parsed)
                if (!isLive) break
            }
        }
        list.distinctBy { it.id }
    }

    suspend fun fetchMatchDetail(
        externalMatchId: String,
        targetMatch: FootballMatch
    ): MatchDetailBundle? = withContext(Dispatchers.IO) {
        val base = normalizedBaseUrl()
        if (base.isBlank() || externalMatchId.isBlank()) return@withContext null

        val detailsRaw = executeGet("$base/api/matches/$externalMatchId/details")
            ?: executeGet("$base/api/matches/$externalMatchId")
            ?: return@withContext null
        parseMatchDetailJson(detailsRaw, targetMatch)
    }

    internal fun parseFixturesJson(rawJson: String): List<ExternalFixtureCandidate> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()

            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("matches")
                    ?: root.optJSONArray("data")
                    ?: root.optJSONArray("results")
                    ?: JSONArray()
            }

            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { obj.optLong("id", 0L).takeIf { it > 0 }?.toString().orEmpty() }
                    val homeObj = obj.optJSONObject("home_team") ?: obj.optJSONObject("homeTeam") ?: obj.optJSONObject("home")
                    val awayObj = obj.optJSONObject("away_team") ?: obj.optJSONObject("awayTeam") ?: obj.optJSONObject("away")
                    val homeName = homeObj?.optString("name")
                        ?: obj.optString("home_team").ifBlank { obj.optString("home") }
                    val awayName = awayObj?.optString("name")
                        ?: obj.optString("away_team").ifBlank { obj.optString("away") }
                    if (id.isBlank() || homeName.isBlank() || awayName.isBlank()) continue

                    val kickoffStr = obj.optString("kickoff").ifBlank {
                        obj.optString("start_time").ifBlank { obj.optString("utc_date") }
                    }
                    val kickoffSec = obj.optLong("kickoff_epoch", 0L).takeIf { it > 0L }
                        ?: parseIsoToEpochSeconds(kickoffStr)
                    add(
                        ExternalFixtureCandidate(
                            id = id,
                            homeName = homeName,
                            awayName = awayName,
                            kickoffEpochSeconds = kickoffSec,
                            leagueName = obj.optString("league").ifBlank { obj.optString("competition") }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseMatchDetailJson(rawJson: String, targetMatch: FootballMatch): MatchDetailBundle? {
        return runCatching {
            val rootRaw = JSONObject(rawJson)
            val data = rootRaw.optJSONObject("data") ?: rootRaw

            val venue = data.optString("venue").ifBlank { data.optString("stadium") }.takeIf { it.isNotBlank() }
            val referee = data.optString("referee").takeIf { it.isNotBlank() }
            val attendance = data.opt("attendance")?.toString()?.takeIf { it.isNotBlank() && it != "null" && it != "0" }
            val roundLabel = data.optString("round").ifBlank { data.optString("round_label") }.takeIf { it.isNotBlank() }

            val lineupsObj = data.optJSONObject("lineups") ?: data
            val homeLineupObj = lineupsObj.optJSONObject("home")
                ?: lineupsObj.optJSONObject("home_lineup")
                ?: lineupsObj.optJSONObject("homeLineup")
            val awayLineupObj = lineupsObj.optJSONObject("away")
                ?: lineupsObj.optJSONObject("away_lineup")
                ?: lineupsObj.optJSONObject("awayLineup")

            val homeLineup = homeLineupObj?.let { parseLineup(it, targetMatch.homeTeam.name, targetMatch.homeTeam.logoUrl) }
            val awayLineup = awayLineupObj?.let { parseLineup(it, targetMatch.awayTeam.name, targetMatch.awayTeam.logoUrl) }

            val statsArr = data.optJSONArray("stats") ?: data.optJSONArray("statistics")
            val stats = parseStats(statsArr)

            val eventsArr = data.optJSONArray("events") ?: data.optJSONArray("timeline")
            val events = parseEvents(eventsArr)

            MatchDetailBundle(
                matchId = targetMatch.id,
                roundLabel = roundLabel,
                homeLineup = homeLineup,
                awayLineup = awayLineup,
                stats = stats,
                events = events,
                venue = venue,
                referee = referee,
                attendance = attendance
            )
        }.getOrNull()
    }

    private fun parseLineup(
        obj: JSONObject,
        fallbackName: String,
        fallbackLogo: String?
    ): TeamLineup {
        val teamName = obj.optString("team_name").ifBlank { obj.optString("name").ifBlank { fallbackName } }
        val formation = obj.optString("formation").takeIf { it.isNotBlank() && it != "null" }
        val coach = obj.optString("coach").ifBlank { obj.optString("manager") }.takeIf { it.isNotBlank() }

        val startersArr = obj.optJSONArray("starters") ?: obj.optJSONArray("starting_xi") ?: obj.optJSONArray("players")
        val starters = parsePlayersList(startersArr, isStarter = true, teamName = teamName)

        val benchArr = obj.optJSONArray("bench") ?: obj.optJSONArray("substitutes")
        val allBench = parsePlayersList(benchArr, isStarter = false, teamName = teamName)
        val subbedIn = allBench.filter { it.subbedIn }
        val unusedBench = allBench.filter { !it.subbedIn }

        return TeamLineup(
            teamName = teamName,
            teamLogoUrl = fallbackLogo,
            formation = formation,
            coachName = coach,
            isProjected = false,
            confirmationStatus = if (starters.isNotEmpty()) LineupConfirmationStatus.CONFIRMED else LineupConfirmationStatus.UNAVAILABLE,
            sourceProvider = null,
            starters = starters,
            subbedInPlayers = subbedIn,
            benchPlayers = unusedBench
        )
    }

    private fun parsePlayersList(arr: JSONArray?, isStarter: Boolean, teamName: String): List<MatchPlayer> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val name = p.optString("name").ifBlank { p.optString("player_name") }
                if (name.isBlank()) continue
                val id = p.optString("id").ifBlank { "tm_${teamName.take(3)}_$name" }
                val jersey = p.opt("shirt_number")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                    ?: p.opt("number")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                    ?: p.optString("jerseyNumber")
                val pos = p.optString("position").ifBlank { if (isStarter && i == 0) "GK" else "MID" }.uppercase(Locale.US)
                val ratingNum = p.opt("rating")?.toString()?.toDoubleOrNull()?.takeIf { it in 1.0..10.0 }
                val mins = p.optInt("minutes_played", p.optInt("minutes", -1)).takeIf { it in 1..150 }
                val subIn = !isStarter && p.optBoolean("subbed_in", p.has("sub_in_minute"))
                val subOut = isStarter && p.optBoolean("subbed_out", p.has("sub_out_minute"))
                val subMin = p.optString("sub_minute")
                    .ifBlank { p.optString("sub_in_minute") }
                    .ifBlank { p.optString("sub_out_minute") }
                    .takeIf { it.isNotBlank() }

                add(
                    MatchPlayer(
                        id = id,
                        name = name,
                        jerseyNumber = jersey,
                        position = pos,
                        formationPlace = if (isStarter) (p.optInt("formation_place", i + 1).takeIf { it in 1..11 } ?: (i + 1)) else null,
                        isStarter = isStarter,
                        subbedIn = subIn,
                        subbedOut = subOut,
                        subMinute = subMin,
                        goals = p.optInt("goals", 0),
                        assists = p.optInt("assists", 0),
                        yellowCards = p.optInt("yellow_cards", 0),
                        redCards = p.optInt("red_cards", 0),
                        teamName = teamName,
                        rating = ratingNum?.let { String.format(Locale.US, "%.1f", it) },
                        minutesPlayed = mins
                    )
                )
            }
        }
    }

    private fun parseStats(arr: JSONArray?): List<MatchStatRow> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val label = obj.optString("label").ifBlank { obj.optString("name") }.trim()
                val homeVal = obj.opt("home")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                    ?: obj.opt("home_value")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                val awayVal = obj.opt("away")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                    ?: obj.opt("away_value")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                if (label.isBlank()) continue
                val hNum = Regex("([0-9]+(?:\\.[0-9]+)?)").find(homeVal)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
                val aNum = Regex("([0-9]+(?:\\.[0-9]+)?)").find(awayVal)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
                val sum = hNum + aNum
                val hr = if (sum > 0f) (hNum / sum).coerceIn(0.05f, 0.95f) else 0.5f
                val ar = if (sum > 0f) (aNum / sum).coerceIn(0.05f, 0.95f) else 0.5f
                add(MatchStatRow(label, homeVal, awayVal, hr, ar))
            }
        }
    }

    private fun parseEvents(arr: JSONArray?): List<MatchTimelineEvent> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawType = obj.optString("type").lowercase(Locale.US)
                val type = when {
                    rawType.contains("goal") -> MatchEventType.GOAL
                    rawType.contains("sub") -> MatchEventType.SUBSTITUTION
                    rawType.contains("red") -> MatchEventType.RED_CARD
                    rawType.contains("yellow") -> MatchEventType.YELLOW_CARD
                    rawType.contains("var") -> MatchEventType.VAR
                    else -> continue
                }
                val minute = obj.opt("minute")?.toString()?.takeIf { it.isNotBlank() }?.let { "${it.removeSuffix("'")}'" } ?: "0'"
                val sideStr = obj.optString("side").ifBlank { obj.optString("team_side") }.lowercase(Locale.US)
                val side = when {
                    sideStr == "home" || obj.optBoolean("is_home", false) -> TeamSide.HOME
                    sideStr == "away" -> TeamSide.AWAY
                    else -> TeamSide.NEUTRAL
                }
                val player = obj.optString("player").ifBlank { obj.optString("player_name") }
                val assist = obj.optString("assist").ifBlank { obj.optString("assist_player") }.takeIf { it.isNotBlank() }
                add(
                    MatchTimelineEvent(
                        minute = minute,
                        type = type,
                        teamSide = side,
                        title = player.ifBlank { type.name },
                        subtitle = assist?.let { if (type == MatchEventType.SUBSTITUTION) "Replaced $it" else "Assist: $it" },
                        playerName = player.takeIf { it.isNotBlank() },
                        assistPlayerName = assist
                    )
                )
            }
        }
    }

    private fun parseIsoToEpochSeconds(iso: String): Long {
        if (iso.isBlank()) return 0L
        val formats = listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd HH:mm:ss")
        for (p in formats) {
            runCatching {
                val d: Date? = SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso)
                if (d != null) return d.time / 1000L
            }
        }
        return 0L
    }

    private fun executeGet(url: String): String? {
        if (url.toHttpUrlOrNull() == null) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
