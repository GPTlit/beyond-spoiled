package com.example.live.data.api

import com.example.live.data.models.MatchMomentumPoint
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchShotEvent
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.ShotOutcome
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.StatCategory
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class RyzellxStandingsSplit(
    val overall: List<TeamStandingRow> = emptyList(),
    val home: List<TeamStandingRow> = emptyList(),
    val away: List<TeamStandingRow> = emptyList()
)

data class PlayerExtraStatsSnapshot(
    val rating: String? = null,
    val minutesPlayed: Int? = null,
    val goals: Int = 0,
    val assists: Int = 0,
    val shots: Int = 0,
    val chancesCreated: Int = 0,
    val passesCompleted: Int = 0,
    val tackles: Int = 0,
    val interceptions: Int = 0,
    val recoveries: Int = 0,
    val dribbles: Int = 0,
    val saves: Int = 0
)

internal object RyzellxApiParsers {

    fun canonicalizeStat(rawTitle: String): Pair<String, StatCategory>? {
        val trimmed = rawTitle.trim()
        if (trimmed.isBlank()) return null
        val lower = trimmed.lowercase(Locale.US)
        if (lower in setOf("top stats", "shots", "passes", "defence", "defense", "duels", "discipline", "expected goals (xg) breakdown")) {
            // Only skip if clearly a section header when no values exist; handled by caller
        }
        return when {
            lower == "ball possession" || lower == "possession" || lower == "possession %" ->
                "Possession" to StatCategory.OVERVIEW

            lower == "expected goals (xg)" || lower == "xg" || lower == "expected goals" || lower == "expected_goals" ->
                "Expected Goals (xG)" to StatCategory.SHOOTING
            lower == "xg open play" || lower == "expected goals open play" ->
                "xG Open Play" to StatCategory.SHOOTING
            lower == "xg set play" || lower == "expected goals set play" ->
                "xG Set Play" to StatCategory.SHOOTING
            lower == "xg on target (xgot)" || lower == "xgot" || lower == "expected goals on target" ->
                "xG on Target (xGOT)" to StatCategory.SHOOTING
            lower == "non-penalty xg" || lower == "xg non-penalty" ->
                "Non-Penalty xG" to StatCategory.SHOOTING

            lower == "total shots" || lower == "shots" || lower == "shots total" ->
                "Total Shots" to StatCategory.SHOOTING
            lower == "shots on target" || lower == "shots on goal" ->
                "Shots on Target" to StatCategory.SHOOTING
            lower == "shots off target" ->
                "Shots Off Target" to StatCategory.SHOOTING
            lower == "blocked shots" ->
                "Blocked Shots" to StatCategory.SHOOTING
            lower == "shots inside box" ->
                "Shots Inside Box" to StatCategory.SHOOTING
            lower == "shots outside box" ->
                "Shots Outside Box" to StatCategory.SHOOTING
            lower == "hit woodwork" || lower == "woodwork" ->
                "Hit Woodwork" to StatCategory.SHOOTING
            lower == "big chances" ->
                "Big Chances" to StatCategory.SHOOTING
            lower == "big chances missed" ->
                "Big Chances Missed" to StatCategory.SHOOTING
            lower == "chances created" || lower == "big chances created" ->
                "Chances Created" to StatCategory.SHOOTING

            lower == "passes" || lower == "total passes" ->
                "Passes" to StatCategory.PASSING
            lower == "accurate passes" ->
                "Accurate Passes" to StatCategory.PASSING
            lower == "pass accuracy" || lower == "passing accuracy" || lower == "accurate passes %" || lower == "pass completion" ->
                "Pass Accuracy" to StatCategory.PASSING
            lower == "own half" || lower == "passes own half" ->
                "Passes Own Half" to StatCategory.PASSING
            lower == "opposition half" || lower == "passes opposition half" ->
                "Passes Opposition Half" to StatCategory.PASSING
            lower == "accurate long balls" || lower == "long balls" ->
                "Long Balls" to StatCategory.PASSING
            lower == "accurate crosses" || lower == "crosses" ->
                "Crosses" to StatCategory.PASSING
            lower == "touches in opposition box" ->
                "Touches in Opposition Box" to StatCategory.PASSING
            lower == "throws" || lower == "throw-ins" ->
                "Throw-Ins" to StatCategory.PASSING

            lower == "tackles" || lower == "tackles won" || lower == "total tackles" ->
                "Tackles" to StatCategory.DEFENDING
            lower == "interceptions" ->
                "Interceptions" to StatCategory.DEFENDING
            lower == "recoveries" || lower == "ball recoveries" ->
                "Recoveries" to StatCategory.DEFENDING
            lower == "clearances" ->
                "Clearances" to StatCategory.DEFENDING
            lower == "blocks" || lower == "shots blocked" ->
                "Blocks" to StatCategory.DEFENDING
            lower == "duels won" ->
                "Duels Won" to StatCategory.DEFENDING
            lower == "aerial duels won" ->
                "Aerial Duels Won" to StatCategory.DEFENDING
            lower == "ground duels won" ->
                "Ground Duels Won" to StatCategory.DEFENDING
            lower == "successful dribbles" || lower == "dribbles succeeded" || lower == "dribbles" ->
                "Dribbles" to StatCategory.DEFENDING

            lower == "keeper saves" || lower == "goalkeeper saves" || lower == "saves" ->
                "Goalkeeper Saves" to StatCategory.DISCIPLINE
            lower == "corner kicks" || lower == "corners" ->
                "Corners" to StatCategory.OVERVIEW
            lower == "fouls" || lower == "fouls committed" ->
                "Fouls" to StatCategory.DISCIPLINE
            lower == "offsides" ->
                "Offsides" to StatCategory.DISCIPLINE
            lower == "yellow cards" ->
                "Yellow Cards" to StatCategory.DISCIPLINE
            lower == "red cards" ->
                "Red Cards" to StatCategory.DISCIPLINE

            else -> {
                val category = when {
                    lower.contains("xg") || lower.contains("shot") || lower.contains("chance") || lower.contains("goal") ->
                        StatCategory.SHOOTING
                    lower.contains("pass") || lower.contains("cross") || lower.contains("touch") || lower.contains("long ball") ->
                        StatCategory.PASSING
                    lower.contains("tackle") || lower.contains("intercept") || lower.contains("recover") ||
                        lower.contains("duel") || lower.contains("dribble") || lower.contains("clear") ->
                        StatCategory.DEFENDING
                    lower.contains("save") || lower.contains("foul") || lower.contains("card") || lower.contains("offside") ->
                        StatCategory.DISCIPLINE
                    else -> StatCategory.OVERVIEW
                }
                trimmed.replace('_', ' ').replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                } to category
            }
        }
    }

    fun parsePlayerStatsDictionary(content: JSONObject?): Map<String, PlayerExtraStatsSnapshot> {
        if (content == null) return emptyMap()
        val dict = content.optJSONObject("playerStats")
            ?: content.optJSONObject("playersStats")
            ?: return emptyMap()

        val out = HashMap<String, PlayerExtraStatsSnapshot>()
        val keys = dict.keys()
        while (keys.hasNext()) {
            val rawId = keys.next()
            val pObj = dict.optJSONObject(rawId) ?: continue
            val ratingNum = extractRatingDouble(pObj)
            val ratingStr = ratingNum?.let { String.format(Locale.US, "%.1f", it) }

            var mins: Int? = pObj.optInt("minutesPlayed", -1).takeIf { it in 1..150 }
            var goals = 0
            var assists = 0
            var shots = 0
            var chancesCreated = 0
            var passes = 0
            var tackles = 0
            var interceptions = 0
            var recoveries = 0
            var dribbles = 0
            var saves = 0

            val sections = pObj.optJSONArray("stats")
            if (sections != null) {
                for (i in 0 until sections.length()) {
                    val sec = sections.optJSONObject(i) ?: continue
                    val statMap = sec.optJSONObject("stats")
                    if (statMap != null) {
                        val sKeys = statMap.keys()
                        while (sKeys.hasNext()) {
                            val label = sKeys.next()
                            val valObj = statMap.optJSONObject(label)
                            val rawVal = valObj?.optJSONObject("stat")?.opt("value")
                                ?: valObj?.opt("value")
                                ?: statMap.opt(label)
                            val numVal = rawVal?.toString()?.toDoubleOrNull()?.toInt() ?: continue
                            val l = label.lowercase(Locale.US)
                            when {
                                l.contains("minutes played") -> if (numVal in 1..150) mins = numVal
                                l == "goals" -> goals = maxOf(goals, numVal)
                                l == "assists" -> assists = maxOf(assists, numVal)
                                l == "total shots" -> shots = maxOf(shots, numVal)
                                l.contains("chances created") -> chancesCreated = maxOf(chancesCreated, numVal)
                                l == "accurate passes" -> passes = maxOf(passes, numVal)
                                l.contains("tackles won") || l == "tackles" -> tackles = maxOf(tackles, numVal)
                                l.contains("interception") -> interceptions = maxOf(interceptions, numVal)
                                l.contains("recover") -> recoveries = maxOf(recoveries, numVal)
                                l.contains("successful dribbles") || l == "dribbles" -> dribbles = maxOf(dribbles, numVal)
                                l == "saves" || l.contains("keeper saves") -> saves = maxOf(saves, numVal)
                            }
                        }
                    } else {
                        val title = sec.optString("title").lowercase(Locale.US)
                        val v = sec.opt("value")?.toString()?.toDoubleOrNull()?.toInt() ?: continue
                        when {
                            title.contains("minutes played") && v in 1..150 -> mins = v
                            title == "goals" -> goals = maxOf(goals, v)
                            title == "assists" -> assists = maxOf(assists, v)
                            title == "total shots" -> shots = maxOf(shots, v)
                            title.contains("chances created") -> chancesCreated = maxOf(chancesCreated, v)
                            title == "accurate passes" -> passes = maxOf(passes, v)
                            title.contains("tackle") -> tackles = maxOf(tackles, v)
                            title.contains("interception") -> interceptions = maxOf(interceptions, v)
                            title.contains("recover") -> recoveries = maxOf(recoveries, v)
                            title.contains("dribble") -> dribbles = maxOf(dribbles, v)
                            title.contains("save") -> saves = maxOf(saves, v)
                        }
                    }
                }
            }

            val normId = rawId.removePrefix("ext_").trim()
            if (normId.isNotBlank()) {
                out[normId] = PlayerExtraStatsSnapshot(
                    rating = ratingStr,
                    minutesPlayed = mins,
                    goals = goals,
                    assists = assists,
                    shots = shots,
                    chancesCreated = chancesCreated,
                    passesCompleted = passes,
                    tackles = tackles,
                    interceptions = interceptions,
                    recoveries = recoveries,
                    dribbles = dribbles,
                    saves = saves
                )
            }
        }
        return out
    }

    fun enrichLineupFromDictionary(
        lineup: TeamLineup?,
        playerDict: Map<String, PlayerExtraStatsSnapshot>
    ): TeamLineup? {
        if (lineup == null || playerDict.isEmpty()) return lineup
        fun enrichList(players: List<MatchPlayer>): List<MatchPlayer> {
            return players.map { p ->
                val rawKey = p.id.removePrefix("ext_").trim()
                val snap = playerDict[rawKey] ?: return@map p
                p.copy(
                    rating = p.rating ?: snap.rating,
                    minutesPlayed = p.minutesPlayed ?: snap.minutesPlayed,
                    goals = maxOf(p.goals, snap.goals),
                    assists = maxOf(p.assists, snap.assists),
                    shots = maxOf(p.shots, snap.shots),
                    chancesCreated = maxOf(p.chancesCreated, snap.chancesCreated),
                    passesCompleted = maxOf(p.passesCompleted, snap.passesCompleted),
                    tackles = maxOf(p.tackles, snap.tackles),
                    interceptions = maxOf(p.interceptions, snap.interceptions),
                    recoveries = maxOf(p.recoveries, snap.recoveries),
                    dribbles = maxOf(p.dribbles, snap.dribbles),
                    saves = maxOf(p.saves, snap.saves)
                )
            }
        }
        return lineup.copy(
            starters = enrichList(lineup.starters),
            subbedInPlayers = enrichList(lineup.subbedInPlayers),
            benchPlayers = enrichList(lineup.benchPlayers)
        )
    }

    fun parseRatingsEndpoint(rawJson: String): Map<String, PlayerExtraStatsSnapshot> {
        return runCatching {
            val root = JSONObject(rawJson)
            val data = root.opt("data") ?: root
            when (data) {
                is JSONObject -> {
                    val direct = parsePlayerStatsDictionary(JSONObject().put("playerStats", data))
                    if (direct.isNotEmpty()) return@runCatching direct
                    val out = HashMap<String, PlayerExtraStatsSnapshot>()
                    val playersArr = data.optJSONArray("players")
                        ?: data.optJSONArray("ratings")
                        ?: data.optJSONArray("items")
                    if (playersArr != null) {
                        collectRatingsFromArray(playersArr, out)
                    }
                    out
                }
                is JSONArray -> {
                    val out = HashMap<String, PlayerExtraStatsSnapshot>()
                    collectRatingsFromArray(data, out)
                    out
                }
                else -> emptyMap()
            }
        }.getOrDefault(emptyMap())
    }

    private fun collectRatingsFromArray(arr: JSONArray, out: MutableMap<String, PlayerExtraStatsSnapshot>) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pid = obj.opt("id")?.toString()?.removePrefix("ext_")?.trim().orEmpty()
            val rating = extractRatingDouble(obj)?.let { String.format(Locale.US, "%.1f", it) }
            if (pid.isNotBlank() && rating != null) {
                out[pid] = PlayerExtraStatsSnapshot(
                    rating = rating,
                    minutesPlayed = obj.optInt("minutesPlayed", -1).takeIf { it in 1..150 }
                )
            }
        }
    }

    fun parseShotMap(
        data: JSONObject,
        content: JSONObject,
        externalHomeTeamId: Int,
        externalAwayTeamId: Int
    ): List<MatchShotEvent> {
        val shotArray = content.optJSONObject("shotmap")?.optJSONArray("shots")
            ?: data.optJSONObject("shotmap")?.optJSONArray("shots")
            ?: content.optJSONArray("shotmap")
            ?: data.optJSONArray("shotmap")
            ?: content.optJSONObject("matchFacts")?.optJSONObject("shotmap")?.optJSONArray("shots")
            ?: return emptyList()

        val out = ArrayList<MatchShotEvent>(shotArray.length())
        for (i in 0 until shotArray.length()) {
            val obj = shotArray.optJSONObject(i) ?: continue
            val rawX = obj.optDouble("x", Double.NaN)
            val rawY = obj.optDouble("y", Double.NaN)
            if (rawX.isNaN() || rawY.isNaN()) continue

            // FotMob standard pitch dimensions are 105m x 68m; support 0..1 and 0..100 too
            val normX = when {
                rawX in 0.0..1.0 && rawY in 0.0..1.0 -> rawX.toFloat()
                rawX > 100.0 -> (rawX / 105.0).toFloat()
                else -> (rawX / 105.0).toFloat()
            }.coerceIn(0f, 1f)
            val normY = when {
                rawX in 0.0..1.0 && rawY in 0.0..1.0 -> rawY.toFloat()
                rawY > 68.0 -> (rawY / 100.0).toFloat()
                else -> (rawY / 68.0).toFloat()
            }.coerceIn(0f, 1f)

            val teamId = obj.optInt("teamId", 0)
            val side = when {
                obj.has("isHome") -> if (obj.optBoolean("isHome")) TeamSide.HOME else TeamSide.AWAY
                externalHomeTeamId > 0 && teamId == externalHomeTeamId -> TeamSide.HOME
                externalAwayTeamId > 0 && teamId == externalAwayTeamId -> TeamSide.AWAY
                else -> TeamSide.NEUTRAL
            }
            if (side == TeamSide.NEUTRAL) continue

            val eventStr = obj.optString("eventType").ifBlank { obj.optString("outcome") }.lowercase(Locale.US)
            val outcome = when {
                eventStr.contains("goal") -> ShotOutcome.GOAL
                eventStr.contains("post") -> ShotOutcome.POST
                eventStr.contains("block") || obj.optBoolean("isBlocked", false) -> ShotOutcome.BLOCKED
                eventStr.contains("saved") || eventStr.contains("target") || obj.optBoolean("isOnTarget", false) ->
                    ShotOutcome.ON_TARGET
                else -> ShotOutcome.OFF_TARGET
            }

            val min = obj.optInt("min", obj.optInt("minute", 0))
            val minAdded = obj.optInt("minAdded", 0)
            val minuteLabel = when {
                min <= 0 -> "0'"
                minAdded > 0 -> "$min+$minAdded'"
                else -> "$min'"
            }
            val playerName = obj.optString("playerName")
                .ifBlank { obj.optString("fullName") }
                .ifBlank { "Player" }
            val playerId = obj.opt("playerId")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            val xg = obj.optDouble("expectedGoals", Double.NaN).takeIf { !it.isNaN() && it >= 0.0 }
                ?: obj.optDouble("xg", Double.NaN).takeIf { !it.isNaN() && it >= 0.0 }
            val xgot = obj.optDouble("expectedGoalsOnTarget", Double.NaN).takeIf { !it.isNaN() && it >= 0.0 }
                ?: obj.optDouble("xgot", Double.NaN).takeIf { !it.isNaN() && it >= 0.0 }

            val shotId = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: "shot_$i"
            out.add(
                MatchShotEvent(
                    id = shotId,
                    teamSide = side,
                    playerId = playerId?.let { "ext_$it" },
                    playerName = playerName,
                    minute = minuteLabel,
                    x = normX,
                    y = normY,
                    expectedGoals = xg,
                    expectedGoalsOnTarget = xgot,
                    outcome = outcome,
                    situation = obj.optString("situation").takeIf { it.isNotBlank() && it != "null" }
                        ?.let { formatCamelCase(it) },
                    bodyPart = obj.optString("shotType").takeIf { it.isNotBlank() && it != "null" }
                        ?.let { formatCamelCase(it) }
                )
            )
        }
        return out
    }

    fun parseMomentum(data: JSONObject, content: JSONObject): List<MatchMomentumPoint> {
        val momentumObj = content.optJSONObject("matchFacts")?.optJSONObject("momentum")
            ?: content.optJSONObject("momentum")
            ?: data.optJSONObject("momentum")
        val pointsArr = momentumObj?.optJSONObject("main")?.optJSONArray("data")
            ?: momentumObj?.optJSONArray("data")
            ?: content.optJSONArray("momentum")
            ?: data.optJSONArray("momentum")
            ?: return emptyList()

        val points = ArrayList<MatchMomentumPoint>(pointsArr.length())
        for (i in 0 until pointsArr.length()) {
            val pt = pointsArr.optJSONObject(i) ?: continue
            val minute = pt.optInt("minute", pt.optInt("min", -1))
            val value = pt.optDouble("value", Double.NaN)
            if (minute in 0..135 && !value.isNaN()) {
                points.add(MatchMomentumPoint(minute = minute, value = value.toFloat()))
            }
        }
        return points.sortedBy { it.minute }
    }

    fun parseStandingsSplitFromMatch(data: JSONObject, content: JSONObject): RyzellxStandingsSplit {
        val tableContainer = content.optJSONObject("table")
            ?: data.optJSONObject("table")
        if (tableContainer != null) {
            val split = parseStandingsContainerObject(tableContainer)
            if (split.overall.isNotEmpty() || split.home.isNotEmpty() || split.away.isNotEmpty()) {
                return split
            }
        }
        val tableArr = content.optJSONArray("table") ?: data.optJSONArray("table")
        if (tableArr != null) {
            for (i in 0 until tableArr.length()) {
                val entry = tableArr.optJSONObject(i) ?: continue
                val inner = entry.optJSONObject("data") ?: entry
                val innerTable = inner.optJSONObject("table") ?: inner
                val split = parseStandingsContainerObject(innerTable)
                if (split.overall.isNotEmpty() || split.home.isNotEmpty() || split.away.isNotEmpty()) {
                    return split
                }
            }
        }
        return RyzellxStandingsSplit()
    }

    fun parseStandingsSplitFromJson(rawJson: String): RyzellxStandingsSplit {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return@runCatching RyzellxStandingsSplit()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                // May be array of table containers or direct rows
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val nestedTable = obj.optJSONObject("data")?.optJSONObject("table") ?: obj.optJSONObject("table")
                    if (nestedTable != null) {
                        val split = parseStandingsContainerObject(nestedTable)
                        if (split.overall.isNotEmpty() || split.home.isNotEmpty() || split.away.isNotEmpty()) {
                            return@runCatching split
                        }
                    }
                }
                return@runCatching RyzellxStandingsSplit(overall = parseStandingRowsArray(arr))
            }

            val root = JSONObject(trimmed)
            val dataAny = root.opt("data") ?: root
            when (dataAny) {
                is JSONArray -> {
                    for (i in 0 until dataAny.length()) {
                        val obj = dataAny.optJSONObject(i) ?: continue
                        val nestedTable = obj.optJSONObject("data")?.optJSONObject("table") ?: obj.optJSONObject("table")
                        if (nestedTable != null) {
                            val split = parseStandingsContainerObject(nestedTable)
                            if (split.overall.isNotEmpty() || split.home.isNotEmpty() || split.away.isNotEmpty()) {
                                return@runCatching split
                            }
                        }
                    }
                    RyzellxStandingsSplit(overall = parseStandingRowsArray(dataAny))
                }
                is JSONObject -> {
                    val directSplit = parseStandingsContainerObject(
                        dataAny.optJSONObject("table")
                            ?: dataAny.optJSONArray("table")?.optJSONObject(0)?.optJSONObject("data")?.optJSONObject("table")
                            ?: dataAny
                    )
                    if (directSplit.overall.isNotEmpty() || directSplit.home.isNotEmpty() || directSplit.away.isNotEmpty()) {
                        return@runCatching directSplit
                    }
                    val rowsArr = dataAny.optJSONArray("rows")
                        ?: dataAny.optJSONArray("standings")
                        ?: dataAny.optJSONArray("teams")
                        ?: JSONArray()
                    RyzellxStandingsSplit(overall = parseStandingRowsArray(rowsArr))
                }
                else -> RyzellxStandingsSplit()
            }
        }.getOrDefault(RyzellxStandingsSplit())
    }

    fun parseSingleScopeRows(rawJson: String): List<TeamStandingRow> {
        val split = parseStandingsSplitFromJson(rawJson)
        return when {
            split.overall.isNotEmpty() -> split.overall
            split.home.isNotEmpty() -> split.home
            else -> split.away
        }
    }

    private fun parseStandingsContainerObject(obj: JSONObject): RyzellxStandingsSplit {
        val tableObj = obj.optJSONObject("tables") ?: obj
        val teamsObj = tableObj.optJSONObject("teams") ?: tableObj

        val overall = parseStandingRowsArray(
            teamsObj.optJSONArray("all")
                ?: teamsObj.optJSONArray("overall")
                ?: teamsObj.optJSONArray("rows")
                ?: obj.optJSONArray("all")
        )
        val home = parseStandingRowsArray(
            teamsObj.optJSONArray("home") ?: obj.optJSONArray("home")
        )
        val away = parseStandingRowsArray(
            teamsObj.optJSONArray("away") ?: obj.optJSONArray("away")
        )
        return RyzellxStandingsSplit(overall = overall, home = home, away = away)
    }

    private fun parseStandingRowsArray(arr: JSONArray?): List<TeamStandingRow> {
        if (arr == null || arr.length() == 0) return emptyList()
        val rows = ArrayList<TeamStandingRow>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val teamObj = row.optJSONObject("team")
            val teamId = row.optInt("id", 0).takeIf { it > 0 }
                ?: teamObj?.optInt("id", 0)?.takeIf { it > 0 }
                ?: row.optString("id").toIntOrNull()
                ?: 0
            val teamName = row.optString("name")
                .ifBlank { row.optString("shortName") }
                .ifBlank { teamObj?.optString("name").orEmpty() }
                .ifBlank { teamObj?.optString("shortName").orEmpty() }
                .trim()
            if (teamName.isBlank()) continue

            val rank = row.optInt("idx", 0).takeIf { it > 0 }
                ?: row.optInt("rank", 0).takeIf { it > 0 }
                ?: row.optInt("position", 0).takeIf { it > 0 }
                ?: (i + 1)

            val played = row.optInt("played", -1).takeIf { it >= 0 }
                ?: row.optInt("gamesPlayed", -1).takeIf { it >= 0 }
                ?: 0
            val wins = row.optInt("wins", -1).takeIf { it >= 0 } ?: 0
            val draws = row.optInt("draws", -1).takeIf { it >= 0 }
                ?: row.optInt("ties", -1).takeIf { it >= 0 }
                ?: 0
            val losses = row.optInt("losses", -1).takeIf { it >= 0 } ?: 0

            val scoresPair = parseScoresStr(row.optString("scoresStr"))
            val gf = row.optInt("goalsFor", -1).takeIf { it >= 0 }
                ?: row.optInt("scored", -1).takeIf { it >= 0 }
                ?: scoresPair?.first
                ?: 0
            val ga = row.optInt("goalsAgainst", -1).takeIf { it >= 0 }
                ?: row.optInt("conceded", -1).takeIf { it >= 0 }
                ?: scoresPair?.second
                ?: 0
            val gd = if (row.has("goalConDiff")) {
                row.optInt("goalConDiff")
            } else if (row.has("goalDifference")) {
                row.optInt("goalDifference")
            } else if (row.has("goalDiff")) {
                row.optInt("goalDiff")
            } else {
                gf - ga
            }
            val pts = row.optInt("pts", -1).takeIf { it >= 0 }
                ?: row.optInt("points", -1).takeIf { it >= 0 }
                ?: (wins * 3 + draws)

            val qualColor = row.optString("qualColor").trim()
            val qualText = row.optJSONObject("qualification")?.optString("text")?.takeIf { it.isNotBlank() }
                ?: row.optString("zoneLabel").takeIf { it.isNotBlank() }
            val zoneType = classifyZone(qualText, qualColor)

            val logoUrl = row.optString("logo").takeIf { it.startsWith("http") }
                ?: row.optString("imageUrl").takeIf { it.startsWith("http") }
                ?: if (teamId > 0) "https://images.fotmob.com/image_resources/logo/teamlogo/${teamId}_small.png" else null

            val formArr = row.optJSONArray("recentForm") ?: row.optJSONArray("form")
            val formStr = when {
                formArr != null -> buildString {
                    for (j in 0 until minOf(formArr.length(), 5)) {
                        val c = formArr.optString(j).uppercase(Locale.US).take(1)
                        if (c in listOf("W", "D", "L")) append(c)
                    }
                }.takeIf { it.isNotBlank() }
                else -> row.optString("form").takeIf { it.isNotBlank() && it != "null" }
            }

            rows.add(
                TeamStandingRow(
                    rank = rank,
                    teamId = teamId,
                    teamName = teamName,
                    teamLogoUrl = logoUrl,
                    played = played,
                    wins = wins,
                    draws = draws,
                    losses = losses,
                    goalsFor = gf,
                    goalsAgainst = ga,
                    goalDiff = gd,
                    points = pts,
                    zoneLabel = qualText,
                    zoneType = zoneType,
                    form = formStr
                )
            )
        }
        return rows.sortedBy { it.rank }
    }

    private fun parseScoresStr(raw: String): Pair<Int, Int>? {
        val parts = raw.split("-", ":").mapNotNull { it.trim().toIntOrNull() }
        return if (parts.size == 2) parts[0] to parts[1] else null
    }

    private fun classifyZone(label: String?, colorHex: String?): StandingZoneType {
        val text = label.orEmpty().lowercase(Locale.US)
        return when {
            text.contains("champions league") || text.contains("ucl") -> StandingZoneType.CHAMPIONS_LEAGUE
            text.contains("europa league") && !text.contains("conference") -> StandingZoneType.EUROPA_LEAGUE
            text.contains("conference") -> StandingZoneType.CONFERENCE_LEAGUE
            text.contains("relegat") -> StandingZoneType.RELEGATION
            colorHex.equals("#2AD572", ignoreCase = true) || colorHex.equals("#0046A8", ignoreCase = true) ->
                StandingZoneType.CHAMPIONS_LEAGUE
            colorHex.equals("#F47721", ignoreCase = true) || colorHex.equals("#0098DF", ignoreCase = true) ->
                StandingZoneType.EUROPA_LEAGUE
            colorHex.equals("#FF433D", ignoreCase = true) || colorHex.equals("#C0392B", ignoreCase = true) ->
                StandingZoneType.RELEGATION
            else -> StandingZoneType.NONE
        }
    }

    private fun extractRatingDouble(obj: JSONObject): Double? {
        val raw = obj.optJSONObject("performance")?.opt("rating")
            ?: obj.optJSONObject("ratingProps")?.opt("num")
            ?: obj.opt("rating")
        val value = when (raw) {
            is JSONObject -> raw.opt("num")?.toString()?.toDoubleOrNull()
                ?: raw.opt("value")?.toString()?.toDoubleOrNull()
            else -> raw?.toString()?.toDoubleOrNull()
        }
        return value?.takeIf { it in 1.0..10.0 }
    }

    private fun formatCamelCase(raw: String): String {
        return raw.replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .replace('_', ' ')
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    }
}
