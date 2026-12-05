package com.example.live.data.api

import com.example.BeyondApplication
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

class HighlightlyFootballProvider(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val apiKeyProvider: () -> String = { "" },
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 3L,
        readTimeoutSec = 4L
    )
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://sports.highlightly.net/football"
        private const val CANDIDATE_CACHE_TTL_MS = 90_000L
        private const val DETAIL_LIVE_CACHE_TTL_MS = 45_000L
        private const val DETAIL_STATIC_CACHE_TTL_MS = 10 * 60_000L
        private val BLOCKED_BRAND_REGEX = Regex(
            "(highlightly|world-cup-tracker|rapidapi|github|1xapi)",
            RegexOption.IGNORE_CASE
        )
    }

    private data class CachedCandidates(
        val items: List<ExternalFixtureCandidate>,
        val expiresAtMs: Long
    )

    private data class CachedDetail(
        val bundle: MatchDetailBundle,
        val expiresAtMs: Long
    )

    private val candidateCache = ConcurrentHashMap<String, CachedCandidates>()
    private val detailCache = ConcurrentHashMap<String, CachedDetail>()

    fun isConfigured(): Boolean {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) return false
        val isPublicHosted = cleanBase.contains("highlightly.net", ignoreCase = true) ||
            cleanBase.contains("rapidapi.com", ignoreCase = true)
        return if (isPublicHosted) apiKeyProvider().trim().isNotBlank() else true
    }

    suspend fun fetchCandidateFixtures(
        dateKey: String,
        isLive: Boolean
    ): List<ExternalFixtureCandidate> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val cleanDate = dateKey.trim()
        val cacheKey = "${cleanDate}_$isLive"
        val now = System.currentTimeMillis()
        candidateCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return@withContext cached.items
        }

        val url = if (cleanDate.length == 10) {
            "$baseUrl/matches?date=$cleanDate"
        } else {
            "$baseUrl/matches"
        }
        val raw = executeGet(url) ?: return@withContext emptyList()
        val parsed = parseFixturesJson(raw).distinctBy { it.id }
        if (parsed.isNotEmpty()) {
            candidateCache[cacheKey] = CachedCandidates(
                items = parsed,
                expiresAtMs = now + CANDIDATE_CACHE_TTL_MS
            )
        }
        parsed
    }

    suspend fun fetchMatchDetail(
        externalMatchId: String,
        targetMatch: FootballMatch
    ): MatchDetailBundle? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val cleanId = externalMatchId.trim()
        if (cleanId.isBlank()) return@withContext null

        val now = System.currentTimeMillis()
        val cacheKey = "${cleanId}_${targetMatch.id}"
        detailCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return@withContext cached.bundle
        }

        val (matchRaw, highlightsRaw) = coroutineScope {
            val mDef = async(Dispatchers.IO) { executeGet("$baseUrl/matches/$cleanId") }
            val hDef = async(Dispatchers.IO) { executeGet("$baseUrl/highlights?matchId=$cleanId") }
            mDef.await() to hDef.await()
        }

        if (matchRaw.isNullOrBlank() && highlightsRaw.isNullOrBlank()) {
            return@withContext null
        }

        val bundle = parseMatchAndHighlights(
            matchRawJson = matchRaw,
            highlightsRawJson = highlightsRaw,
            targetMatch = targetMatch
        )
        if (bundle != null && hasMeaningfulContent(bundle)) {
            val ttl = if (targetMatch.isLive) DETAIL_LIVE_CACHE_TTL_MS else DETAIL_STATIC_CACHE_TTL_MS
            detailCache[cacheKey] = CachedDetail(bundle, now + ttl)
            bundle
        } else {
            null
        }
    }

    internal fun parseFixturesJson(rawJson: String): List<ExternalFixtureCandidate> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()

            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("data")
                    ?: root.optJSONArray("matches")
                    ?: root.optJSONArray("results")
                    ?: JSONArray()
            }

            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                    val homeObj = obj.optJSONObject("homeTeam") ?: obj.optJSONObject("home")
                    val awayObj = obj.optJSONObject("awayTeam") ?: obj.optJSONObject("away")
                    val homeName = homeObj?.optString("name")
                        ?.ifBlank { obj.optString("homeTeamName") }
                        ?.ifBlank { obj.optString("home_team_name") }
                        .orEmpty()
                    val awayName = awayObj?.optString("name")
                        ?.ifBlank { obj.optString("awayTeamName") }
                        ?.ifBlank { obj.optString("away_team_name") }
                        .orEmpty()
                    if (homeName.isBlank() || awayName.isBlank()) continue

                    val leagueObj = obj.optJSONObject("league")
                    val leagueName = leagueObj?.optString("name")
                        ?.ifBlank { obj.optString("leagueName") }
                        .orEmpty()
                    val dateStr = obj.optString("date")
                        .ifBlank { obj.optString("utcDate") }
                        .ifBlank { obj.optString("kickoff") }
                    add(
                        ExternalFixtureCandidate(
                            id = id,
                            homeName = homeName,
                            awayName = awayName,
                            kickoffEpochSeconds = parseIsoToEpochSeconds(dateStr),
                            leagueName = leagueName
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseMatchAndHighlights(
        matchRawJson: String?,
        highlightsRawJson: String?,
        targetMatch: FootballMatch
    ): MatchDetailBundle? {
        return runCatching {
            val matchRoot = matchRawJson?.takeIf { it.isNotBlank() }?.let { raw ->
                val obj = JSONObject(raw)
                obj.optJSONObject("data") ?: obj
            }

            val roundLabel = matchRoot?.optString("round")?.takeIf { it.isNotBlank() && it != "null" }
            val venueObj = matchRoot?.optJSONObject("venue")
            val venue = venueObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: matchRoot?.optString("venue")?.takeIf { it.isNotBlank() && !it.startsWith("{") }
            val referee = matchRoot?.optString("referee")?.takeIf { it.isNotBlank() && it != "null" }

            val homeTeamId = matchRoot?.optJSONObject("homeTeam")?.optInt("id", -1) ?: -1
            val awayTeamId = matchRoot?.optJSONObject("awayTeam")?.optInt("id", -1) ?: -1

            // Events
            val events = parseEvents(
                arr = matchRoot?.optJSONArray("events"),
                homeTeamId = homeTeamId,
                awayTeamId = awayTeamId,
                homeName = targetMatch.homeTeam.name,
                awayName = targetMatch.awayTeam.name
            )

            // Lineups
            val lineupsObj = matchRoot?.optJSONObject("lineups") ?: matchRoot?.optJSONObject("lineup")
            val homeLineupObj = lineupsObj?.optJSONObject("home") ?: lineupsObj?.optJSONObject("homeTeam")
            val awayLineupObj = lineupsObj?.optJSONObject("away") ?: lineupsObj?.optJSONObject("awayTeam")
            val homeLineup = homeLineupObj?.let {
                parseTeamLineup(it, targetMatch.homeTeam.name, targetMatch.homeTeam.logoUrl)
            }
            val awayLineup = awayLineupObj?.let {
                parseTeamLineup(it, targetMatch.awayTeam.name, targetMatch.awayTeam.logoUrl)
            }

            // Statistics
            val stats = parseStatistics(
                statsNode = matchRoot?.opt("statistics") ?: matchRoot?.opt("stats"),
                homeTeamId = homeTeamId,
                awayTeamId = awayTeamId,
                homeName = targetMatch.homeTeam.name,
                awayName = targetMatch.awayTeam.name
            )

            // Highlights & Goal Replays (both embedded on match object and /highlights?matchId=... endpoint)
            val embeddedHighlights = parseHighlightsArray(matchRoot?.optJSONArray("highlights"))
            val endpointHighlights = parseHighlightsResponse(highlightsRawJson)
            val mergedHighlights = (embeddedHighlights + endpointHighlights)
                .distinctBy { it.videoUrl }

            MatchDetailBundle(
                matchId = targetMatch.id,
                roundLabel = roundLabel,
                homeLineup = homeLineup,
                awayLineup = awayLineup,
                stats = stats,
                events = events,
                venue = venue,
                referee = referee,
                highlights = mergedHighlights
            )
        }.getOrNull()
    }

    internal fun parseHighlightsResponse(rawJson: String?): List<MatchHighlightClip> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val trimmed = rawJson.trim()
            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("data")
                    ?: root.optJSONArray("highlights")
                    ?: root.optJSONArray("results")
                    ?: JSONArray()
            }
            parseHighlightsArray(arr)
        }.getOrDefault(emptyList())
    }

    private fun parseHighlightsArray(arr: JSONArray?): List<MatchHighlightClip> {
        if (arr == null) return emptyList()
        val clips = ArrayList<MatchHighlightClip>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val directUrl = obj.optString("url")
                .ifBlank { obj.optString("videoUrl") }
                .ifBlank { obj.optString("streamUrl") }
                .trim()
            val embedUrl = obj.optString("embedUrl")
                .ifBlank { obj.optString("embed_url") }
                .trim()

            val chosenUrl = when {
                isDirectVideoUrl(directUrl) -> directUrl
                embedUrl.startsWith("http", ignoreCase = true) -> embedUrl
                directUrl.startsWith("http", ignoreCase = true) -> directUrl
                else -> continue
            }

            val isEmbedOnly = !isDirectVideoUrl(chosenUrl)
            val rawTitle = obj.optString("title")
                .ifBlank { obj.optString("name") }
                .ifBlank { obj.optString("description") }
            val minuteRaw = obj.opt("minute")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            val minute = minuteRaw?.let { "${it.removeSuffix("'")}'" }
            val clipType = obj.optString("type").lowercase(Locale.US)
            val cleanTitle = sanitizeClipTitle(
                rawTitle = rawTitle,
                minute = minute,
                isGoalReplay = clipType.contains("goal") || rawTitle.contains("goal", ignoreCase = true),
                index = clips.size + 1
            )
            val thumb = obj.optString("imgUrl")
                .ifBlank { obj.optString("thumbnail") }
                .ifBlank { obj.optString("thumbnailUrl") }
                .takeIf { it.startsWith("http", ignoreCase = true) }
            val id = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                ?: "hl_${clips.size + 1}_${chosenUrl.hashCode()}"

            clips.add(
                MatchHighlightClip(
                    id = id,
                    title = cleanTitle,
                    videoUrl = chosenUrl,
                    thumbnailUrl = thumb,
                    minute = minute,
                    isEmbedOnly = isEmbedOnly
                )
            )
        }
        return clips
    }

    private fun isDirectVideoUrl(url: String): Boolean {
        if (!url.startsWith("http", ignoreCase = true)) return false
        val lower = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return lower.endsWith(".mp4") ||
            lower.endsWith(".m3u8") ||
            lower.endsWith(".mpd") ||
            lower.endsWith(".webm")
    }

    private fun sanitizeClipTitle(
        rawTitle: String,
        minute: String?,
        isGoalReplay: Boolean,
        index: Int
    ): String {
        val stripped = rawTitle.trim()
            .replace(BLOCKED_BRAND_REGEX, "")
            .replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return when {
            stripped.length >= 3 -> stripped
            isGoalReplay && minute != null -> "Goal Replay · $minute"
            isGoalReplay -> "Goal Replay #$index"
            minute != null -> "Match Highlight · $minute"
            else -> "Match Highlights"
        }
    }

    private fun parseTeamLineup(
        obj: JSONObject,
        fallbackName: String,
        fallbackLogo: String?
    ): TeamLineup {
        val teamName = obj.optString("teamName")
            .ifBlank { obj.optString("name") }
            .ifBlank { obj.optJSONObject("team")?.optString("name").orEmpty() }
            .ifBlank { fallbackName }
        val teamId = obj.optInt("teamId", obj.optInt("id", 0))
        val formation = obj.optString("formation").takeIf { it.isNotBlank() && it != "null" }
        val coachName = obj.optJSONObject("coach")?.optString("name")?.takeIf { it.isNotBlank() }
            ?: obj.optString("coach").takeIf { it.isNotBlank() && it != "null" && !it.startsWith("{") }

        val starters = parsePlayersList(
            arr = obj.optJSONArray("startXI") ?: obj.optJSONArray("starters") ?: obj.optJSONArray("initialLineup"),
            isStarter = true,
            teamName = teamName
        )
        val allBench = parsePlayersList(
            arr = obj.optJSONArray("substitutes") ?: obj.optJSONArray("bench") ?: obj.optJSONArray("subs"),
            isStarter = false,
            teamName = teamName
        )

        return TeamLineup(
            teamName = teamName,
            teamLogoUrl = fallbackLogo,
            formation = formation,
            coachName = coachName,
            isProjected = false,
            confirmationStatus = if (starters.isNotEmpty()) {
                LineupConfirmationStatus.CONFIRMED
            } else {
                LineupConfirmationStatus.UNAVAILABLE
            },
            sourceProvider = null,
            starters = starters,
            subbedInPlayers = allBench.filter { it.subbedIn },
            benchPlayers = allBench.filter { !it.subbedIn },
            teamId = teamId
        )
    }

    private fun parsePlayersList(
        arr: JSONArray?,
        isStarter: Boolean,
        teamName: String
    ): List<MatchPlayer> {
        if (arr == null) return emptyList()
        val result = ArrayList<MatchPlayer>(arr.length())
        for (i in 0 until arr.length()) {
            val raw = arr.opt(i)
            when (raw) {
                is JSONArray -> {
                    for (j in 0 until raw.length()) {
                        raw.optJSONObject(j)?.let { pObj ->
                            parseSinglePlayer(pObj, isStarter, result.size + 1, teamName)?.let { result.add(it) }
                        }
                    }
                }
                is JSONObject -> {
                    parseSinglePlayer(raw, isStarter, result.size + 1, teamName)?.let { result.add(it) }
                }
            }
        }
        return result
    }

    private fun parseSinglePlayer(
        rawObj: JSONObject,
        isStarter: Boolean,
        slot: Int,
        teamName: String
    ): MatchPlayer? {
        val pObj = rawObj.optJSONObject("player") ?: rawObj
        val name = pObj.optString("name")
            .ifBlank { rawObj.optString("name") }
            .trim()
        if (name.isBlank()) return null

        val id = pObj.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: "hl_${teamName.take(3)}_$name"
        val jersey = pObj.opt("number")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: pObj.opt("shirtNumber")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: rawObj.opt("number")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: ""
        val posRaw = pObj.optString("position")
            .ifBlank { rawObj.optString("position") }
            .ifBlank { pObj.optString("pos") }
        val position = mapPosition(posRaw, if (isStarter) slot else null)

        val ratingNum = (pObj.opt("rating")?.toString()?.toDoubleOrNull()
            ?: rawObj.opt("rating")?.toString()?.toDoubleOrNull())
            ?.takeIf { it in 1.0..10.0 }
        val statsObj = pObj.optJSONObject("statistics") ?: rawObj.optJSONObject("statistics")
        val goals = statsObj?.optInt("goals", pObj.optInt("goals", 0)) ?: pObj.optInt("goals", 0)
        val assists = statsObj?.optInt("assists", pObj.optInt("assists", 0)) ?: pObj.optInt("assists", 0)
        val yellow = statsObj?.optInt("yellowCards", pObj.optInt("yellowCards", 0)) ?: pObj.optInt("yellowCards", 0)
        val red = statsObj?.optInt("redCards", pObj.optInt("redCards", 0)) ?: pObj.optInt("redCards", 0)
        val mins = statsObj?.optInt("minutesPlayed", pObj.optInt("minutesPlayed", -1))?.takeIf { it in 1..150 }
        val photo = pObj.optString("logo")
            .ifBlank { pObj.optString("photo") }
            .ifBlank { pObj.optString("imageUrl") }
            .takeIf { it.startsWith("http", ignoreCase = true) }

        return MatchPlayer(
            id = id,
            name = name,
            jerseyNumber = jersey,
            position = position,
            formationPlace = if (isStarter) slot else null,
            isStarter = isStarter,
            goals = goals,
            assists = assists,
            yellowCards = yellow,
            redCards = red,
            photoUrl = photo,
            teamName = teamName,
            rating = ratingNum?.let { String.format(Locale.US, "%.1f", it) },
            minutesPlayed = mins
        )
    }

    private fun parseEvents(
        arr: JSONArray?,
        homeTeamId: Int,
        awayTeamId: Int,
        homeName: String,
        awayName: String
    ): List<MatchTimelineEvent> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val ev = arr.optJSONObject(i) ?: continue
                val rawType = ev.optString("type").lowercase(Locale.US)
                val type = when {
                    rawType.contains("goal") || rawType == "penalty" -> MatchEventType.GOAL
                    rawType.contains("sub") -> MatchEventType.SUBSTITUTION
                    rawType.contains("red") -> MatchEventType.RED_CARD
                    rawType.contains("yellow") || rawType.contains("card") -> MatchEventType.YELLOW_CARD
                    rawType.contains("var") -> MatchEventType.VAR
                    else -> continue
                }

                val timeStr = ev.opt("time")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                    ?: ev.opt("minute")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                    ?: "0"
                val minute = "${timeStr.removeSuffix("'")}'"

                val evTeamObj = ev.optJSONObject("team")
                val evTeamId = evTeamObj?.optInt("id", ev.optInt("teamId", -1)) ?: ev.optInt("teamId", -1)
                val evTeamName = evTeamObj?.optString("name")?.ifBlank { ev.optString("teamName") }.orEmpty()
                val side = when {
                    homeTeamId > 0 && evTeamId == homeTeamId -> TeamSide.HOME
                    awayTeamId > 0 && evTeamId == awayTeamId -> TeamSide.AWAY
                    evTeamName.isNotBlank() && evTeamName.equals(homeName, ignoreCase = true) -> TeamSide.HOME
                    evTeamName.isNotBlank() && evTeamName.equals(awayName, ignoreCase = true) -> TeamSide.AWAY
                    else -> TeamSide.NEUTRAL
                }

                val playerName = ev.optString("player")
                    .takeIf { it.isNotBlank() && !it.startsWith("{") }
                    ?: ev.optJSONObject("player")?.optString("name")?.takeIf { it.isNotBlank() }
                val assistName = ev.optString("assist")
                    .takeIf { it.isNotBlank() && !it.startsWith("{") }
                    ?: ev.optJSONObject("assist")?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: ev.optString("substituted").takeIf { it.isNotBlank() && !it.startsWith("{") }

                add(
                    MatchTimelineEvent(
                        minute = minute,
                        type = type,
                        teamSide = side,
                        title = playerName ?: type.name.replace('_', ' '),
                        subtitle = when (type) {
                            MatchEventType.SUBSTITUTION -> assistName?.let { "Replaced $it" } ?: "Substitution"
                            MatchEventType.GOAL -> assistName?.let { "Assist: $it" } ?: "Goal"
                            MatchEventType.YELLOW_CARD -> "Yellow Card"
                            MatchEventType.RED_CARD -> "Red Card"
                            MatchEventType.VAR -> "VAR Decision"
                            else -> null
                        },
                        playerName = playerName,
                        assistPlayerName = assistName
                    )
                )
            }
        }
    }

    private fun parseStatistics(
        statsNode: Any?,
        homeTeamId: Int,
        awayTeamId: Int,
        homeName: String,
        awayName: String
    ): List<MatchStatRow> {
        if (statsNode !is JSONArray || statsNode.length() == 0) return emptyList()

        // Highlightly commonly returns [{ team: { id, name }, statistics: [{ displayName, value }] }, ...]
        val firstObj = statsNode.optJSONObject(0) ?: return emptyList()
        if (firstObj.has("statistics") && statsNode.length() >= 2) {
            val teamAObj = firstObj
            val teamBObj = statsNode.optJSONObject(1) ?: return emptyList()
            val teamAId = teamAObj.optJSONObject("team")?.optInt("id", -1) ?: -1
            val teamAName = teamAObj.optJSONObject("team")?.optString("name").orEmpty()
            val aIsHome = when {
                homeTeamId > 0 && teamAId == homeTeamId -> true
                awayTeamId > 0 && teamAId == awayTeamId -> false
                teamAName.equals(awayName, ignoreCase = true) -> false
                teamAName.equals(homeName, ignoreCase = true) -> true
                else -> true
            }
            val homeStats = if (aIsHome) teamAObj.optJSONArray("statistics") else teamBObj.optJSONArray("statistics")
            val awayStats = if (aIsHome) teamBObj.optJSONArray("statistics") else teamAObj.optJSONArray("statistics")
            if (homeStats == null || awayStats == null) return emptyList()

            val awayMap = LinkedHashMap<String, String>()
            for (i in 0 until awayStats.length()) {
                val st = awayStats.optJSONObject(i) ?: continue
                val key = st.optString("displayName").ifBlank { st.optString("type") }.trim()
                val valStr = st.opt("value")?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                if (key.isNotBlank()) awayMap[key.lowercase(Locale.US)] = valStr
            }

            return buildList {
                for (i in 0 until homeStats.length()) {
                    val st = homeStats.optJSONObject(i) ?: continue
                    val rawLabel = st.optString("displayName").ifBlank { st.optString("type") }.trim()
                    val hVal = st.opt("value")?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                    val aVal = awayMap[rawLabel.lowercase(Locale.US)] ?: continue
                    val label = canonicalStatLabel(rawLabel)
                    val (hr, ar) = computeStatRatios(hVal, aVal)
                    add(MatchStatRow(label, hVal, aVal, hr, ar))
                }
            }
        }

        // Flat array [{ label/name, home, away }]
        return buildList {
            for (i in 0 until statsNode.length()) {
                val row = statsNode.optJSONObject(i) ?: continue
                val rawLabel = row.optString("label").ifBlank { row.optString("name") }.trim()
                val hVal = row.opt("home")?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                val aVal = row.opt("away")?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                if (rawLabel.isBlank()) continue
                val (hr, ar) = computeStatRatios(hVal, aVal)
                add(MatchStatRow(canonicalStatLabel(rawLabel), hVal, aVal, hr, ar))
            }
        }
    }

    private fun canonicalStatLabel(raw: String): String {
        val l = raw.trim().lowercase(Locale.US)
        return when {
            l.contains("possession") -> "Possession"
            l.contains("expected goal") || l == "xg" -> "Expected Goals (xG)"
            l.contains("shots on goal") || l.contains("shots on target") -> "Shots on Target"
            l.contains("total shots") || l == "shots" -> "Total Shots"
            l.contains("corner") -> "Corners"
            l.contains("foul") -> "Fouls"
            l.contains("offside") -> "Offsides"
            l.contains("pass accuracy") || l.contains("passes %") -> "Pass Accuracy"
            l.contains("total passes") || l == "passes" -> "Passes"
            l.contains("save") -> "Saves"
            l.contains("yellow card") -> "Yellow Cards"
            l.contains("red card") -> "Red Cards"
            else -> raw.trim()
        }
    }

    private fun computeStatRatios(homeVal: String, awayVal: String): Pair<Float, Float> {
        val hNum = Regex("([0-9]+(?:\\.[0-9]+)?)").find(homeVal)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
        val aNum = Regex("([0-9]+(?:\\.[0-9]+)?)").find(awayVal)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
        val sum = hNum + aNum
        return if (sum > 0f) {
            (hNum / sum).coerceIn(0.05f, 0.95f) to (aNum / sum).coerceIn(0.05f, 0.95f)
        } else {
            0.5f to 0.5f
        }
    }

    private fun mapPosition(raw: String, slot: Int?): String {
        val u = raw.trim().uppercase(Locale.US)
        return when {
            u in setOf("G", "GK", "GOALKEEPER") -> "GK"
            u in setOf("D", "DEF", "DEFENDER", "CB", "LB", "RB", "WB") -> "DEF"
            u in setOf("M", "MID", "MIDFIELDER", "CM", "CDM", "CAM", "LM", "RM") -> "MID"
            u in setOf("F", "FWD", "FORWARD", "ATTACKER", "ST", "CF", "LW", "RW") -> "FWD"
            slot == 1 -> "GK"
            slot != null && slot <= 5 -> "DEF"
            slot != null && slot <= 8 -> "MID"
            slot != null -> "FWD"
            else -> "MID"
        }
    }

    private fun hasMeaningfulContent(bundle: MatchDetailBundle): Boolean {
        return bundle.highlights.isNotEmpty() ||
            bundle.homeLineup?.starters?.isNotEmpty() == true ||
            bundle.awayLineup?.starters?.isNotEmpty() == true ||
            bundle.stats.isNotEmpty() ||
            bundle.events.isNotEmpty()
    }

    private fun parseIsoToEpochSeconds(iso: String): Long {
        if (iso.isBlank()) return 0L
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in formats) {
            runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed: Date? = fmt.parse(iso)
                if (parsed != null) return parsed.time / 1000L
            }
        }
        return 0L
    }

    private fun executeGet(url: String): String? {
        if (url.toHttpUrlOrNull() == null) return null
        val key = apiKeyProvider().trim()
        return runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BeyondFootball/1.0")
            if (key.isNotBlank()) {
                reqBuilder.header("x-api-key", key)
                reqBuilder.header("x-rapidapi-key", key)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
