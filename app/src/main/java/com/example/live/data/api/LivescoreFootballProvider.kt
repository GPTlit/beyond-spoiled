package com.example.live.data.api

import com.example.live.data.models.ClubOverviewBundle
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballFreshnessInfo
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.HeadToHeadSummary
import com.example.live.data.models.LeagueCatalogItem
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.RecentFormMatch
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.TeamFormSummary
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class LivescoreFixturesPage(
    val leagueSlug: String,
    val matches: List<FootballMatch>,
    val count: Int,
    val pageIndex: Int,
    val pageSize: Int,
    val pageCount: Int,
    val lastSyncedAt: String? = null
)

data class LivescoreStandingsResult(
    val rows: List<TeamStandingRow>,
    val leagueName: String? = null,
    val seasonDisplayName: String? = null,
    val lastSyncedAt: String? = null
)

data class LivescoreClubSummaryItem(
    val id: Int,
    val slug: String,
    val name: String,
    val shortName: String,
    val logoUrl: String?
)

data class LivescorePlaySignal(
    val id: String,
    val type: String,
    val typeText: String,
    val minute: String,
    val text: String,
    val teamSide: TeamSide,
    val isScoringPlay: Boolean,
    val isYellowCard: Boolean,
    val isRedCard: Boolean,
    val isSubstitution: Boolean,
    val isOwnGoal: Boolean,
    val isPenaltyKick: Boolean,
    val playerInName: String? = null,
    val playerOutName: String? = null,
    val cardPlayerName: String? = null,
    val goalScorerName: String? = null,
    val assistPlayerName: String? = null
)

/**
 * Direct client for the livescoreFootball REST API (https://github.com/rezarahiminia/livescoreFootball).
 * Serves MongoDB snapshots from https://worldcup26.ir/get/soccer/... without requiring API keys.
 */
class LivescoreFootballProvider(
    private val client: OkHttpClient = defaultClient,
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://worldcup26.ir"
        const val SOURCE_ATTRIBUTION = "livescoreFootball (worldcup26.ir)"
        const val REPO_URL = "https://github.com/rezarahiminia/livescoreFootball"

        val PRIORITIZED_LEAGUE_SLUGS = listOf(
            "eng.1",
            "esp.1",
            "ksa.1",
            "ger.1",
            "ita.1",
            "fra.1",
            "eng.fa",
            "eng.league_cup",
            "esp.copa_del_rey",
            "ned.1",
            "por.1"
        )

        private val defaultClient: OkHttpClient by lazy {
            com.example.BeyondApplication.httpClient(
                connectTimeoutSec = 12L,
                readTimeoutSec = 20L
            )
        }

        private val SUB_REGEX = Regex(
            pattern = "Substitution,\\s*[^.]+\\.\\s*(.+?)\\s+replaces\\s+(.+?)\\.?$",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val CARD_REGEX = Regex(
            pattern = "^(.+?)\\s*\\(([^)]+)\\)\\s+is shown the\\s+(?:yellow|red|second yellow)\\s+card",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val GOAL_SCORER_REGEX = Regex(
            pattern = "^Goal!\\s*[^.]+\\.\\s*(.+?)\\s*\\(([^)]+)\\)",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val ASSIST_REGEX = Regex(
            pattern = "Assisted by\\s+([^.]+)",
            options = setOf(RegexOption.IGNORE_CASE)
        )

        fun extractRawEventId(matchId: String): String {
            return matchId.substringAfterLast('_').trim()
        }

        fun buildMatchId(leagueSlug: String, rawEventId: String): String {
            val cleanSlug = leagueSlug.trim().ifBlank { "soccer" }
            val cleanId = extractRawEventId(rawEventId)
            return "lsf_${cleanSlug}_$cleanId"
        }

        fun extractLeagueSlugFromMatchId(matchId: String): String? {
            if (!matchId.startsWith("lsf_")) return null
            val body = matchId.removePrefix("lsf_")
            val lastUnderscore = body.lastIndexOf('_')
            if (lastUnderscore <= 0) return null
            return body.substring(0, lastUnderscore).takeIf { it.isNotBlank() }
        }
    }

    suspend fun fetchMeta(): FootballApiResult<LivescoreApiPayload<FootballFreshnessInfo>> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}/get/soccer/meta"
        executeGet(url) { raw, rateLimit ->
            val info = parseMetaJson(raw).copy(
                rateLimitRemaining = rateLimit.remaining,
                rateLimitLimit = rateLimit.limit ?: 120
            )
            LivescoreApiPayload(
                data = info,
                rawJson = raw,
                lastSyncedAt = info.lastSuccessfulSyncAt,
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchLeagues(
        kind: String = "club",
        availableOnly: Boolean = true
    ): FootballApiResult<LivescoreApiPayload<List<LeagueCatalogItem>>> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}/get/soccer/leagues".toHttpUrl().newBuilder()
            .addQueryParameter("kind", kind)
            .addQueryParameter("available", availableOnly.toString())
            .build()
            .toString()
        executeGet(url) { raw, rateLimit ->
            val items = parseLeaguesJson(raw)
            LivescoreApiPayload(
                data = items,
                rawJson = raw,
                lastSyncedAt = items.firstNotNullOfOrNull { it.lastSyncedAt },
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchScoreboard(
        leagueSlug: String,
        datesYyyymmdd: String
    ): FootballApiResult<LivescoreApiPayload<List<FootballMatch>>> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}/get/soccer/$leagueSlug/scoreboard".toHttpUrl().newBuilder()
            .addQueryParameter("dates", datesYyyymmdd)
            .build()
            .toString()
        executeGet(url) { raw, rateLimit ->
            val matches = parseScoreboardJson(raw, leagueSlug)
            LivescoreApiPayload(
                data = matches,
                rawJson = raw,
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchFixturesPage(
        leagueSlug: String,
        fromYyyymmdd: String? = null,
        toYyyymmdd: String? = null,
        status: String = "all",
        page: Int = 1,
        limit: Int = 100
    ): FootballApiResult<LivescoreApiPayload<LivescoreFixturesPage>> = withContext(Dispatchers.IO) {
        val safeStatus = when (status.lowercase(Locale.US)) {
            "all", "scheduled", "live", "finished" -> status.lowercase(Locale.US)
            else -> "all"
        }
        val safeLimit = limit.coerceIn(1, 200)
        val builder = "${baseUrl.trimEnd('/')}/get/soccer/$leagueSlug/fixtures".toHttpUrl().newBuilder()
            .addQueryParameter("status", safeStatus)
            .addQueryParameter("page", page.coerceAtLeast(1).toString())
            .addQueryParameter("limit", safeLimit.toString())
        if (!fromYyyymmdd.isNullOrBlank()) builder.addQueryParameter("from", fromYyyymmdd)
        if (!toYyyymmdd.isNullOrBlank()) builder.addQueryParameter("to", toYyyymmdd)

        executeGet(builder.build().toString()) { raw, rateLimit ->
            val parsed = parseFixturesJson(raw, leagueSlug)
            LivescoreApiPayload(
                data = parsed,
                rawJson = raw,
                lastSyncedAt = parsed.lastSyncedAt,
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchAllFixturePages(
        leagueSlug: String,
        fromYyyymmdd: String? = null,
        toYyyymmdd: String? = null,
        status: String = "all",
        pageLimit: Int = 150,
        maxPages: Int = 3
    ): FootballApiResult<List<FootballMatch>> {
        val first = fetchFixturesPage(
            leagueSlug = leagueSlug,
            fromYyyymmdd = fromYyyymmdd,
            toYyyymmdd = toYyyymmdd,
            status = status,
            page = 1,
            limit = pageLimit
        )
        return when (first) {
            is FootballApiResult.Error -> first
            is FootballApiResult.MissingApiKey -> first
            is FootballApiResult.Success -> {
                val page1 = first.data.data
                val collected = page1.matches.toMutableList()
                val totalPages = page1.pageCount.coerceAtMost(maxPages)
                for (p in 2..totalPages) {
                    val next = fetchFixturesPage(
                        leagueSlug = leagueSlug,
                        fromYyyymmdd = fromYyyymmdd,
                        toYyyymmdd = toYyyymmdd,
                        status = status,
                        page = p,
                        limit = pageLimit
                    )
                    if (next is FootballApiResult.Success) {
                        collected.addAll(next.data.data.matches)
                    } else {
                        break
                    }
                }
                FootballApiResult.Success(collected.distinctBy { it.id })
            }
        }
    }

    suspend fun fetchStandings(
        leagueSlug: String,
        season: Int? = null
    ): FootballApiResult<LivescoreApiPayload<LivescoreStandingsResult>> = withContext(Dispatchers.IO) {
        val builder = "${baseUrl.trimEnd('/')}/get/soccer/$leagueSlug/standings".toHttpUrl().newBuilder()
        if (season != null) builder.addQueryParameter("season", season.toString())
        executeGet(builder.build().toString()) { raw, rateLimit ->
            val parsed = parseStandingsJson(raw)
            LivescoreApiPayload(
                data = parsed,
                rawJson = raw,
                lastSyncedAt = parsed.lastSyncedAt,
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchMatchSummary(
        leagueSlug: String,
        rawEventId: String
    ): FootballApiResult<LivescoreApiPayload<JSONObject>> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}/get/soccer/$leagueSlug/summary".toHttpUrl().newBuilder()
            .addQueryParameter("event", extractRawEventId(rawEventId))
            .build()
            .toString()
        executeGet(url) { raw, rateLimit ->
            val obj = JSONObject(raw)
            val synced = obj.optJSONObject("meta")?.optString("lastSyncedAt")?.takeIf { it.isNotBlank() }
            LivescoreApiPayload(
                data = obj,
                rawJson = raw,
                lastSyncedAt = synced,
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchMatchPlays(
        leagueSlug: String,
        rawEventId: String,
        page: Int = 1,
        limit: Int = 300,
        importantOnly: Boolean = true
    ): FootballApiResult<LivescoreApiPayload<List<LivescorePlaySignal>>> = withContext(Dispatchers.IO) {
        val cleanId = extractRawEventId(rawEventId)
        val url = "${baseUrl.trimEnd('/')}/get/soccer/$leagueSlug/events/$cleanId/plays".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.coerceAtLeast(1).toString())
            .addQueryParameter("limit", limit.coerceIn(1, 500).toString())
            .addQueryParameter("important", importantOnly.toString())
            .build()
            .toString()
        executeGet(url) { raw, rateLimit ->
            LivescoreApiPayload(
                data = parsePlaysJson(raw),
                rawJson = raw,
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchClubs(
        leagueSlug: String
    ): FootballApiResult<LivescoreApiPayload<List<LivescoreClubSummaryItem>>> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}/get/soccer/$leagueSlug/clubs"
        executeGet(url) { raw, rateLimit ->
            LivescoreApiPayload(
                data = parseClubsJson(raw),
                rawJson = raw,
                rateLimit = rateLimit
            )
        }
    }

    suspend fun fetchClubDetail(
        leagueSlug: String,
        clubId: Int,
        fallbackCategory: CompetitionCategory,
        fallbackName: String,
        fallbackLogo: String?,
        upcomingMatches: List<FootballMatch> = emptyList()
    ): FootballApiResult<LivescoreApiPayload<ClubOverviewBundle>> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}/get/soccer/$leagueSlug/clubs/$clubId"
        executeGet(url) { raw, rateLimit ->
            val bundle = parseClubDetailJson(
                rawJson = raw,
                category = fallbackCategory,
                fallbackTeamId = clubId,
                fallbackTeamName = fallbackName,
                fallbackTeamLogoUrl = fallbackLogo,
                upcomingMatches = upcomingMatches
            )
            LivescoreApiPayload(
                data = bundle,
                rawJson = raw,
                lastSyncedAt = bundle.lastSyncedAt,
                rateLimit = rateLimit
            )
        }
    }

    internal fun parseMetaJson(rawJson: String): FootballFreshnessInfo {
        return try {
            val root = JSONObject(rawJson)
            val service = root.optJSONObject("service")
            val coverage = root.optJSONObject("coverage")
            FootballFreshnessInfo(
                sourceName = SOURCE_ATTRIBUTION,
                sourceRepoUrl = REPO_URL,
                lastSuccessfulSyncAt = root.optString("lastSuccessfulSyncAt").takeIf { it.isNotBlank() },
                generatedAt = root.optString("generatedAt").takeIf { it.isNotBlank() },
                competitionsCount = coverage?.optInt("competitions", 0) ?: 0,
                activeClubCompetitions = coverage?.optInt("activeClubCompetitions", 0) ?: 0,
                activeInternationalCompetitions = coverage?.optInt("activeInternationalCompetitions", 0) ?: 0,
                matchesCount = coverage?.optInt("matches", 0) ?: 0,
                upstreamCallsDuringRequest = service?.optBoolean("upstreamCallsDuringRequest", false) ?: false
            )
        } catch (_: Exception) {
            FootballFreshnessInfo()
        }
    }

    internal fun parseLeaguesJson(rawJson: String): List<LeagueCatalogItem> {
        return try {
            val trimmed = rawJson.trim()
            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("leagues") ?: root.optJSONArray("items") ?: JSONArray()
            }
            val out = mutableListOf<LeagueCatalogItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val slug = obj.optString("slug").takeIf { it.isNotBlank() } ?: continue
                val id = obj.optString("id").ifBlank { slug }
                val name = obj.optString("name").ifBlank { slug }
                val abbr = obj.optString("abbreviation").ifBlank { name }
                val country = obj.optString("country").trim()
                val kind = obj.optString("kind").ifBlank { "club" }
                val logo = obj.optString("logo").takeIf { it.isNotBlank() }
                    ?: obj.optJSONArray("logos")?.optJSONObject(0)?.optString("href")?.takeIf { it.isNotBlank() }
                val seasonYear = obj.optJSONObject("season")?.optInt("year", 0)?.takeIf { it > 0 }
                val active = obj.optBoolean("active", true)
                val synced = obj.optString("lastSyncedAt").takeIf { it.isNotBlank() }
                out.add(
                    LeagueCatalogItem(
                        slug = slug,
                        id = id,
                        name = name,
                        abbreviation = abbr,
                        country = country,
                        kind = kind,
                        logoUrl = logo,
                        seasonYear = seasonYear,
                        active = active,
                        lastSyncedAt = synced
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseScoreboardJson(rawJson: String, leagueSlug: String): List<FootballMatch> {
        return try {
            val root = JSONObject(rawJson)
            val leagueObj = root.optJSONArray("leagues")?.optJSONObject(0) ?: root.optJSONObject("league")
            parseEventsList(
                events = root.optJSONArray("events"),
                leagueObj = leagueObj,
                leagueSlug = leagueSlug
            )
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseFixturesJson(rawJson: String, leagueSlug: String): LivescoreFixturesPage {
        return try {
            val root = JSONObject(rawJson)
            val leagueObj = root.optJSONObject("league")
            val events = root.optJSONArray("events")
            val matches = parseEventsList(events, leagueObj, leagueSlug)
            val synced = leagueObj?.optString("lastSyncedAt")?.takeIf { it.isNotBlank() }
                ?: root.optJSONObject("meta")?.optString("lastSyncedAt")?.takeIf { it.isNotBlank() }
            LivescoreFixturesPage(
                leagueSlug = leagueSlug,
                matches = matches,
                count = root.optInt("count", matches.size),
                pageIndex = root.optInt("pageIndex", 1),
                pageSize = root.optInt("pageSize", matches.size),
                pageCount = root.optInt("pageCount", 1).coerceAtLeast(1),
                lastSyncedAt = synced
            )
        } catch (_: Exception) {
            LivescoreFixturesPage(leagueSlug, emptyList(), 0, 1, 0, 1)
        }
    }

    private fun parseEventsList(
        events: JSONArray?,
        leagueObj: JSONObject?,
        leagueSlug: String
    ): List<FootballMatch> {
        if (events == null) return emptyList()
        val leagueId = leagueObj?.optString("id")?.toIntOrNull()
            ?: leagueObj?.optInt("id", 0)
            ?: 0
        val leagueName = leagueObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: CompetitionCategory.fromSlug(leagueSlug).displayName
        val leagueCountry = leagueObj?.optString("country").orEmpty()
        val leagueLogo = leagueObj?.optString("logo")?.takeIf { it.isNotBlank() }
            ?: leagueObj?.optJSONArray("logos")?.optJSONObject(0)?.optString("href")?.takeIf { it.isNotBlank() }
        val category = CompetitionCategory.fromSlug(leagueSlug, leagueName, leagueCountry)

        val out = ArrayList<FootballMatch>(events.length())
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val rawEventId = ev.optString("id").takeIf { it.isNotBlank() } ?: continue
            val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: ev
            val competitors = comp.optJSONArray("competitors") ?: ev.optJSONArray("competitors") ?: continue
            if (competitors.length() < 2) continue

            var homeObj: JSONObject? = null
            var awayObj: JSONObject? = null
            for (j in 0 until competitors.length()) {
                val c = competitors.optJSONObject(j) ?: continue
                when (c.optString("homeAway").lowercase(Locale.US)) {
                    "home" -> homeObj = c
                    "away" -> awayObj = c
                }
            }
            if (homeObj == null) homeObj = competitors.optJSONObject(0)
            if (awayObj == null) awayObj = competitors.optJSONObject(1)
            if (homeObj == null || awayObj == null) continue

            val homeTeam = parseCompetitorTeam(homeObj)
            val awayTeam = parseCompetitorTeam(awayObj)
            val dateIso = comp.optString("date").ifBlank { ev.optString("date") }
            val epochSec = parseIsoToEpochSeconds(dateIso)
            val dateKey = formatEpochToLocalDateKey(epochSec)

            val statusObj = comp.optJSONObject("status") ?: ev.optJSONObject("status")
            val typeObj = statusObj?.optJSONObject("type")
            val state = (typeObj?.optString("state")?.ifBlank { null } ?: statusObj?.optString("state").orEmpty()).lowercase(Locale.US)
            val typeName = typeObj?.optString("name").orEmpty().uppercase(Locale.US)
            val completed = (typeObj?.optBoolean("completed", false) == true) ||
                (statusObj?.optBoolean("completed", false) == true)
            val shortDetail = typeObj?.optString("shortDetail")?.ifBlank { null }
                ?: statusObj?.optString("shortDetail").orEmpty()
            val displayClock = statusObj?.optString("displayClock").orEmpty()

            val matchStatus = when {
                typeName.contains("POSTPONED") || typeName.contains("CANCEL") || typeName.contains("SUSPEND") ->
                    MatchStatus.POSTPONED
                state == "in" || typeName.contains("IN_PROGRESS") || typeName.contains("HALFTIME") ->
                    MatchStatus.LIVE
                state == "post" || completed || typeName.contains("FULL_TIME") || typeName.contains("FINAL") ->
                    MatchStatus.FINISHED
                else -> MatchStatus.UPCOMING
            }

            val statusShort = when {
                typeName.contains("HALFTIME") || shortDetail.equals("HT", ignoreCase = true) -> "HT"
                matchStatus == MatchStatus.LIVE -> displayClock.ifBlank { shortDetail.ifBlank { "LIVE" } }
                matchStatus == MatchStatus.FINISHED -> shortDetail.ifBlank { "FT" }
                matchStatus == MatchStatus.POSTPONED -> shortDetail.ifBlank { "PST" }
                else -> shortDetail.ifBlank { "NS" }
            }

            val elapsedMinutes = if (matchStatus == MatchStatus.LIVE) {
                parseClockMinutes(displayClock).takeIf { it > 0 }
                    ?: (statusObj?.optInt("clock", 0)?.div(60))?.takeIf { it > 0 }
            } else null

            val homeScore = parseScoreInt(homeObj.opt("score"), matchStatus)
            val awayScore = parseScoreInt(awayObj.opt("score"), matchStatus)
            val venueName = comp.optJSONObject("venue")?.optString("fullName")?.takeIf { it.isNotBlank() }

            out.add(
                FootballMatch(
                    id = buildMatchId(leagueSlug, rawEventId),
                    competitionId = leagueId,
                    competitionName = leagueName,
                    competitionLogoUrl = leagueLogo,
                    competitionCountry = leagueCountry,
                    competitionCategory = category,
                    homeTeam = homeTeam,
                    awayTeam = awayTeam,
                    kickoffEpochSeconds = epochSec,
                    dateKey = dateKey,
                    status = matchStatus,
                    statusShort = statusShort,
                    elapsedMinutes = elapsedMinutes,
                    homeScore = homeScore,
                    awayScore = awayScore,
                    venueName = venueName,
                    leagueSlug = leagueSlug
                )
            )
        }
        return out
    }

    internal fun parseStandingsJson(rawJson: String): LivescoreStandingsResult {
        return try {
            val root = JSONObject(rawJson)
            val leagueName = root.optString("name").takeIf { it.isNotBlank() }
            val seasonName = root.optJSONObject("season")?.optString("displayName")?.takeIf { it.isNotBlank() }
            val synced = root.optJSONObject("meta")?.optString("lastSyncedAt")?.takeIf { it.isNotBlank() }
            val children = root.optJSONArray("children")
            val entries = children?.optJSONObject(0)
                ?.optJSONObject("standings")
                ?.optJSONArray("entries")
                ?: root.optJSONObject("standings")?.optJSONArray("entries")
                ?: root.optJSONArray("entries")
                ?: return LivescoreStandingsResult(emptyList(), leagueName, seasonName, synced)

            val rows = ArrayList<TeamStandingRow>(entries.length())
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val teamObj = entry.optJSONObject("team") ?: continue
                val teamId = teamObj.optString("id").toIntOrNull() ?: teamObj.optInt("id", 0)
                val teamName = teamObj.optString("displayName").ifBlank { teamObj.optString("name") }
                if (teamName.isBlank()) continue
                val logo = extractTeamLogoUrl(teamObj)

                val statsMap = HashMap<String, Int>()
                val statsArr = entry.optJSONArray("stats")
                if (statsArr != null) {
                    for (j in 0 until statsArr.length()) {
                        val s = statsArr.optJSONObject(j) ?: continue
                        val name = s.optString("name").ifBlank { s.optString("abbreviation") }
                        val num = s.optString("displayValue").trim().toIntOrNull()
                            ?: s.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.toInt()
                        if (name.isNotBlank() && num != null) {
                            statsMap[name] = num
                        }
                    }
                } else {
                    val statsObj = entry.optJSONObject("stats")
                    if (statsObj != null) {
                        val keys = statsObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = statsObj.opt(k)
                            val num = when (v) {
                                is Number -> v.toInt()
                                is String -> v.trim().toIntOrNull()
                                else -> null
                            }
                            if (num != null) statsMap[k] = num
                        }
                    }
                }

                val rank = statsMap["rank"] ?: entry.optInt("rank", i + 1).takeIf { it > 0 } ?: (i + 1)
                val played = statsMap["gamesPlayed"] ?: 0
                val wins = statsMap["wins"] ?: 0
                val draws = statsMap["ties"] ?: statsMap["draws"] ?: 0
                val losses = statsMap["losses"] ?: 0
                val gf = statsMap["pointsFor"] ?: statsMap["goalsFor"] ?: 0
                val ga = statsMap["pointsAgainst"] ?: statsMap["goalsAgainst"] ?: 0
                val gd = statsMap["pointDifferential"] ?: (gf - ga)
                val pts = statsMap["points"] ?: (wins * 3 + draws)

                val noteObj = entry.optJSONObject("note")
                val noteDesc = noteObj?.optString("description")?.takeIf { it.isNotBlank() }
                val zoneType = classifyStandingZone(noteDesc)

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
            LivescoreStandingsResult(
                rows = rows.sortedBy { it.rank },
                leagueName = leagueName,
                seasonDisplayName = seasonName,
                lastSyncedAt = synced
            )
        } catch (_: Exception) {
            LivescoreStandingsResult(emptyList())
        }
    }

    internal fun parsePlaysJson(rawJson: String): List<LivescorePlaySignal> {
        return try {
            val root = JSONObject(rawJson)
            val items = root.optJSONArray("items") ?: root.optJSONArray("plays") ?: return emptyList()
            val out = ArrayList<LivescorePlaySignal>(items.length())
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { "play_$i" }
                val typeObj = obj.optJSONObject("type")
                val typeSlug = (typeObj?.optString("type")?.ifBlank { null } ?: obj.optString("type"))
                    .lowercase(Locale.US)
                val typeText = typeObj?.optString("text")?.ifBlank { null } ?: obj.optString("typeText")
                val text = obj.optString("text").ifBlank { obj.optString("alternativeText") }.trim()
                val minute = obj.optJSONObject("clock")?.optString("displayValue").orEmpty()

                val isSub = obj.optBoolean("substitution", false) || typeSlug.contains("substitution")
                val isYellow = obj.optBoolean("yellowCard", false) || typeSlug.contains("yellow")
                val isRed = obj.optBoolean("redCard", false) || typeSlug.contains("red")
                val isGoal = obj.optBoolean("scoringPlay", false) || typeSlug == "goal"
                val isOwnGoal = obj.optBoolean("ownGoal", false)
                val isPen = obj.optBoolean("penaltyKick", false)

                val sideStr = obj.optJSONObject("team")?.optString("side").orEmpty().lowercase(Locale.US)
                val teamSide = when (sideStr) {
                    "home" -> TeamSide.HOME
                    "away" -> TeamSide.AWAY
                    else -> TeamSide.NEUTRAL
                }

                var playerIn: String? = null
                var playerOut: String? = null
                var cardPlayer: String? = null
                var goalScorer: String? = null
                var assistPlayer: String? = null

                if (isSub) {
                    val m = SUB_REGEX.find(text)
                    if (m != null) {
                        playerIn = m.groupValues[1].trim()
                        playerOut = m.groupValues[2].trim().removeSuffix(".")
                    }
                }
                if (isYellow || isRed) {
                    CARD_REGEX.find(text)?.let { cardPlayer = it.groupValues[1].trim() }
                }
                if (isGoal) {
                    GOAL_SCORER_REGEX.find(text)?.let { goalScorer = it.groupValues[1].trim() }
                    ASSIST_REGEX.find(text)?.let { assistPlayer = it.groupValues[1].trim().removeSuffix(".") }
                }

                out.add(
                    LivescorePlaySignal(
                        id = id,
                        type = typeSlug,
                        typeText = typeText,
                        minute = minute,
                        text = text,
                        teamSide = teamSide,
                        isScoringPlay = isGoal,
                        isYellowCard = isYellow,
                        isRedCard = isRed,
                        isSubstitution = isSub,
                        isOwnGoal = isOwnGoal,
                        isPenaltyKick = isPen,
                        playerInName = playerIn,
                        playerOutName = playerOut,
                        cardPlayerName = cardPlayer,
                        goalScorerName = goalScorer,
                        assistPlayerName = assistPlayer
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseMatchDetailJson(
        summaryJson: String,
        match: FootballMatch,
        plays: List<LivescorePlaySignal> = emptyList(),
        standingsRows: List<TeamStandingRow> = emptyList(),
        homeCoachName: String? = null,
        awayCoachName: String? = null
    ): MatchDetailBundle {
        val root = try {
            JSONObject(summaryJson)
        } catch (_: Exception) {
            return MatchDetailBundle(
                matchId = match.id,
                overallStandings = standingsRows,
                dataProviders = listOf(SOURCE_ATTRIBUTION)
            )
        }

        val header = root.optJSONObject("header")
        val headerComp = header?.optJSONArray("competitions")?.optJSONObject(0)
        val roundLabel = header?.optJSONObject("season")?.optString("name")?.takeIf { it.isNotBlank() }
            ?: header?.optJSONObject("league")?.optString("name")?.takeIf { it.isNotBlank() }

        val gameInfo = root.optJSONObject("gameInfo")
        val venueObj = gameInfo?.optJSONObject("venue") ?: headerComp?.optJSONObject("venue")
        val venueName = venueObj?.optString("fullName")?.takeIf { it.isNotBlank() }
        val venueCity = venueObj?.optJSONObject("address")?.optString("city")?.takeIf { it.isNotBlank() }
        val venueDisplay = listOfNotNull(venueName, venueCity).joinToString(", ").takeIf { it.isNotBlank() }

        val attendanceNum = gameInfo?.optInt("attendance", 0)?.takeIf { it > 0 }
            ?: headerComp?.optInt("attendance", 0)?.takeIf { it > 0 }
        val attendanceLabel = attendanceNum?.let { String.format(Locale.US, "%,d", it) }

        val refereeName = gameInfo?.optJSONArray("officials")?.let { officials ->
            var ref: String? = null
            for (i in 0 until officials.length()) {
                val off = officials.optJSONObject(i) ?: continue
                val pos = off.optJSONObject("position")?.optString("name").orEmpty()
                if (pos.equals("Referee", ignoreCase = true) || i == 0) {
                    ref = off.optString("displayName").ifBlank { off.optString("fullName") }.takeIf { it.isNotBlank() }
                    if (pos.equals("Referee", ignoreCase = true)) break
                }
            }
            ref
        }

        val broadcasts = mutableListOf<String>()
        root.optJSONArray("broadcasts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val b = arr.optJSONObject(i) ?: continue
                val names = b.optJSONArray("names")
                if (names != null) {
                    for (j in 0 until names.length()) {
                        names.optString(j).takeIf { it.isNotBlank() }?.let { broadcasts.add(it) }
                    }
                } else {
                    b.optString("name").takeIf { it.isNotBlank() }?.let { broadcasts.add(it) }
                }
            }
        }

        val metaObj = root.optJSONObject("meta")
        val lastSyncedAt = metaObj?.optString("lastSyncedAt")?.takeIf { it.isNotBlank() }
        val topScorersObj = metaObj?.optJSONObject("dataAvailability")
            ?.optJSONObject("leagueTopScorers")
        val topScorersNote = topScorersObj?.optString("reason")
            ?.takeIf { it.isNotBlank() }
            ?: if (topScorersObj != null && topScorersObj.has("available") && !topScorersObj.optBoolean("available", true)) {
                "League-wide top scorers are unavailable for this competition."
            } else {
                null
            }

        // Team stats
        val boxscore = root.optJSONObject("boxscore")
        val statsRows = parseBoxscoreStats(boxscore, match)

        // Form from header competitors ("WWLDW") or boxscore.form
        var homeForm: TeamFormSummary? = null
        var awayForm: TeamFormSummary? = null
        headerComp?.optJSONArray("competitors")?.let { comps ->
            for (i in 0 until comps.length()) {
                val c = comps.optJSONObject(i) ?: continue
                val formStr = c.optString("form").trim().uppercase(Locale.US)
                if (formStr.isNotBlank()) {
                    val summary = buildFormSummaryFromString(formStr)
                    if (c.optString("homeAway").equals("home", ignoreCase = true)) {
                        homeForm = summary
                    } else if (c.optString("homeAway").equals("away", ignoreCase = true)) {
                        awayForm = summary
                    }
                }
            }
        }
        if (homeForm == null || awayForm == null) {
            boxscore?.optJSONArray("form")?.let { formArr ->
                for (i in 0 until formArr.length()) {
                    val entry = formArr.optJSONObject(i) ?: continue
                    val tId = entry.optJSONObject("team")?.optString("id")?.toIntOrNull()
                        ?: entry.optJSONObject("team")?.optInt("id", 0)
                    val evs = entry.optJSONArray("events") ?: continue
                    val summary = buildFormSummaryFromEvents(evs)
                    if (summary != null) {
                        if (tId == match.homeTeam.id || (i == 0 && homeForm == null)) {
                            homeForm = summary
                        } else if (tId == match.awayTeam.id || awayForm == null) {
                            awayForm = summary
                        }
                    }
                }
            }
        }

        // Head-to-head if provided in summary payload
        var headToHead: HeadToHeadSummary? = null
        root.optJSONArray("headToHeadGames")?.let { h2hArr ->
            var hWins = 0
            var draws = 0
            var aWins = 0
            val meetings = mutableListOf<RecentFormMatch>()
            for (i in 0 until h2hArr.length()) {
                val block = h2hArr.optJSONObject(i) ?: continue
                val evs = block.optJSONArray("events") ?: continue
                for (j in 0 until evs.length()) {
                    val g = evs.optJSONObject(j) ?: continue
                    val gHomeId = g.optJSONObject("homeTeam")?.optString("id")?.toIntOrNull()
                        ?: g.optJSONObject("homeTeam")?.optInt("id", 0)
                    val hs = g.optString("homeTeamScore").toIntOrNull() ?: continue
                    val ascore = g.optString("awayTeamScore").toIntOrNull() ?: continue
                    val homeWasMatchHome = gHomeId == match.homeTeam.id
                    val mHomeScore = if (homeWasMatchHome) hs else ascore
                    val mAwayScore = if (homeWasMatchHome) ascore else hs
                    val resChar = when {
                        mHomeScore > mAwayScore -> { hWins++; "W" }
                        mHomeScore < mAwayScore -> { aWins++; "L" }
                        else -> { draws++; "D" }
                    }
                    meetings.add(
                        RecentFormMatch(
                            opponentName = match.awayTeam.name,
                            scoreLabel = "$mHomeScore - $mAwayScore",
                            result = resChar,
                            isHome = homeWasMatchHome
                        )
                    )
                }
            }
            if (meetings.isNotEmpty()) {
                headToHead = HeadToHeadSummary(hWins, draws, aWins, meetings)
            }
        }

        // Lineups (enriched with substitution plays and club coach)
        val subPlaysByPlayerIn = HashMap<String, LivescorePlaySignal>()
        plays.filter { it.isSubstitution && !it.playerInName.isNullOrBlank() }.forEach { play ->
            subPlaysByPlayerIn[normalizeSimpleName(play.playerInName!!)] = play
        }

        var homeLineup: TeamLineup? = null
        var awayLineup: TeamLineup? = null
        root.optJSONArray("rosters")?.let { rosters ->
            for (i in 0 until rosters.length()) {
                val rObj = rosters.optJSONObject(i) ?: continue
                val parsed = parseTeamRosterObject(
                    rObj = rObj,
                    match = match,
                    subPlaysByPlayerIn = subPlaysByPlayerIn,
                    coachOverride = if (rObj.optString("homeAway").equals("home", ignoreCase = true)) homeCoachName else awayCoachName
                )
                when {
                    rObj.optString("homeAway").equals("home", ignoreCase = true) || parsed.teamId == match.homeTeam.id ->
                        homeLineup = parsed
                    else -> awayLineup = parsed
                }
            }
        }

        val rosterPlayers = buildList {
            homeLineup?.let {
                addAll(it.starters)
                addAll(it.subbedInPlayers)
                addAll(it.benchPlayers)
            }
            awayLineup?.let {
                addAll(it.starters)
                addAll(it.subbedInPlayers)
                addAll(it.benchPlayers)
            }
        }
        val playerPhotoById = HashMap<String, String>()
        val playerPhotoByName = HashMap<String, String>()
        val playerNatById = HashMap<String, String>()
        val playerNatByName = HashMap<String, String>()
        rosterPlayers.forEach { p ->
            p.photoUrl?.takeIf { it.startsWith("http") }?.let { url ->
                if (p.id.isNotBlank()) playerPhotoById[p.id] = url
                val norm = normalizeSimpleName(p.name)
                if (norm.isNotBlank()) playerPhotoByName[norm] = url
            }
            p.nationality?.takeIf { it.isNotBlank() }?.let { nat ->
                if (p.id.isNotBlank()) playerNatById[p.id] = nat
                val norm = normalizeSimpleName(p.name)
                if (norm.isNotBlank()) playerNatByName[norm] = nat
            }
        }

        // Key Events + Plays Timeline (Goals + Cards + Substitutions)
        val events = mergeTimelineEvents(
            keyEventsArr = root.optJSONArray("keyEvents"),
            plays = plays,
            match = match,
            playerPhotoById = playerPhotoById,
            playerPhotoByName = playerPhotoByName,
            playerNatById = playerNatById,
            playerNatByName = playerNatByName
        )

        // Live Commentary
        val commentary = mutableListOf<String>()
        root.optJSONArray("commentary")?.let { commArr ->
            for (i in 0 until commArr.length()) {
                val c = commArr.optJSONObject(i) ?: continue
                val txt = c.optString("text").trim()
                if (txt.isBlank()) continue
                val clock = c.optJSONObject("time")?.optString("displayValue").orEmpty().trim()
                commentary.add(if (clock.isNotBlank()) "$clock  $txt" else txt)
            }
        }
        if (commentary.isEmpty() && plays.isNotEmpty()) {
            plays.forEach { p ->
                if (p.text.isNotBlank()) {
                    commentary.add(if (p.minute.isNotBlank()) "${p.minute}  ${p.text}" else p.text)
                }
            }
        }

        return MatchDetailBundle(
            matchId = match.id,
            roundLabel = roundLabel,
            homeLineup = homeLineup,
            awayLineup = awayLineup,
            stats = statsRows,
            events = events,
            liveCommentary = commentary,
            overallStandings = standingsRows,
            homeForm = homeForm,
            awayForm = awayForm,
            headToHead = headToHead,
            venue = venueDisplay,
            referee = refereeName,
            attendance = attendanceLabel,
            dataProviders = listOf(SOURCE_ATTRIBUTION),
            broadcasts = broadcasts.distinct(),
            lastSyncedAt = lastSyncedAt,
            availabilityNote = topScorersNote
        )
    }

    internal fun parseClubsJson(rawJson: String): List<LivescoreClubSummaryItem> {
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("clubs") ?: root.optJSONArray("items") ?: JSONArray()
            val out = mutableListOf<LivescoreClubSummaryItem>()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val id = c.optString("id").toIntOrNull() ?: c.optInt("id", 0)
                val name = c.optString("displayName").ifBlank { c.optString("name") }.ifBlank { continue }
                val shortName = c.optString("shortDisplayName").ifBlank { name }
                val slug = c.optString("slug")
                val logo = extractTeamLogoUrl(c)
                if (id > 0) {
                    out.add(LivescoreClubSummaryItem(id, slug, name, shortName, logo))
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseClubDetailJson(
        rawJson: String,
        category: CompetitionCategory,
        fallbackTeamId: Int,
        fallbackTeamName: String,
        fallbackTeamLogoUrl: String?,
        upcomingMatches: List<FootballMatch>
    ): ClubOverviewBundle {
        return try {
            val root = JSONObject(rawJson)
            val club = root.optJSONObject("club")
            val teamId = club?.optString("id")?.toIntOrNull() ?: club?.optInt("id", fallbackTeamId) ?: fallbackTeamId
            val teamName = club?.optString("displayName")?.ifBlank { club.optString("name") }?.ifBlank { fallbackTeamName }
                ?: fallbackTeamName
            val logoUrl = club?.let { extractTeamLogoUrl(it) } ?: fallbackTeamLogoUrl
            val stadiumName = club?.optJSONObject("venue")?.optString("fullName")?.takeIf { it.isNotBlank() }
            val lastSyncedAt = root.optString("lastSyncedAt").takeIf { it.isNotBlank() }
                ?: root.optJSONObject("meta")?.optString("lastSyncedAt")?.takeIf { it.isNotBlank() }

            val coachName = root.optJSONArray("coach")?.optJSONObject(0)?.let { c ->
                val full = c.optString("displayName").ifBlank { c.optString("fullName") }
                if (full.isNotBlank()) full
                else listOf(c.optString("firstName"), c.optString("lastName"))
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .takeIf { it.isNotBlank() }
            }

            val rosterArr = root.optJSONArray("roster") ?: JSONArray()
            val squad = ArrayList<MatchPlayer>(rosterArr.length())
            for (i in 0 until rosterArr.length()) {
                val p = rosterArr.optJSONObject(i) ?: continue
                val id = p.optString("id").ifBlank { "p_$i" }
                val name = p.optString("displayName").ifBlank { p.optString("fullName") }.ifBlank { continue }
                val jersey = p.optString("jersey")
                val rawPos = p.optJSONObject("position")?.let { posObj ->
                    posObj.optString("abbreviation").ifBlank { posObj.optString("displayName") }
                }.orEmpty()
                val normalizedPos = normalizePositionAbbrev(rawPos)
                val dob = p.optString("dateOfBirth").take(10).takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
                val citizenship = p.optString("citizenship").takeIf { it.isNotBlank() }
                    ?: p.optJSONObject("flag")?.optString("alt")?.takeIf { it.isNotBlank() }
                val flagUrl = p.optJSONObject("flag")?.optString("href")?.takeIf { it.startsWith("http") }

                squad.add(
                    MatchPlayer(
                        id = id,
                        name = name,
                        jerseyNumber = jersey,
                        position = normalizedPos,
                        nationality = citizenship,
                        countryFlagUrl = flagUrl,
                        countryFlagEmoji = citizenshipToEmoji(citizenship),
                        dateOfBirth = dob,
                        teamName = teamName
                    )
                )
            }

            ClubOverviewBundle(
                teamId = teamId,
                teamName = teamName,
                teamLogoUrl = logoUrl,
                competitionCategory = category,
                competitionName = category.displayName,
                coachName = coachName,
                squad = squad,
                upcomingMatches = upcomingMatches,
                stadiumName = stadiumName,
                lastSyncedAt = lastSyncedAt
            )
        } catch (_: Exception) {
            ClubOverviewBundle(
                teamId = fallbackTeamId,
                teamName = fallbackTeamName,
                teamLogoUrl = fallbackTeamLogoUrl,
                competitionCategory = category,
                competitionName = category.displayName,
                upcomingMatches = upcomingMatches
            )
        }
    }

    private fun parseBoxscoreStats(boxscore: JSONObject?, match: FootballMatch): List<MatchStatRow> {
        val teamsArr = boxscore?.optJSONArray("teams") ?: return emptyList()
        if (teamsArr.length() < 2) return emptyList()

        val homeStats = HashMap<String, String>()
        val awayStats = HashMap<String, String>()
        for (i in 0 until teamsArr.length()) {
            val tObj = teamsArr.optJSONObject(i) ?: continue
            val teamObj = tObj.optJSONObject("team")
            val tId = teamObj?.optString("id")?.toIntOrNull() ?: teamObj?.optInt("id", 0) ?: 0
            val tName = teamObj?.optString("displayName").orEmpty()
            val isHome = tId == match.homeTeam.id ||
                tName.equals(match.homeTeam.name, ignoreCase = true) ||
                (i == 0 && tId != match.awayTeam.id && !tName.equals(match.awayTeam.name, ignoreCase = true))
            val targetMap = if (isHome) homeStats else awayStats
            val arr = tObj.optJSONArray("statistics") ?: continue
            for (j in 0 until arr.length()) {
                val s = arr.optJSONObject(j) ?: continue
                val key = s.optString("name").trim()
                val valStr = s.optString("displayValue").trim()
                if (key.isNotBlank() && valStr.isNotBlank()) {
                    targetMap[key] = valStr
                }
            }
        }

        val orderedKeys: List<Triple<String, String, com.example.live.data.models.StatCategory>> = listOf(
            Triple("possessionPct", "Possession", com.example.live.data.models.StatCategory.OVERVIEW),
            Triple("expectedGoals", "Expected Goals (xG)", com.example.live.data.models.StatCategory.SHOOTING),
            Triple("totalShots", "Total Shots", com.example.live.data.models.StatCategory.SHOOTING),
            Triple("shotsOnTarget", "Shots on Target", com.example.live.data.models.StatCategory.SHOOTING),
            Triple("shotsOffTarget", "Shots Off Target", com.example.live.data.models.StatCategory.SHOOTING),
            Triple("blockedShots", "Blocked Shots", com.example.live.data.models.StatCategory.SHOOTING),
            Triple("bigChances", "Big Chances", com.example.live.data.models.StatCategory.SHOOTING),
            Triple("wonCorners", "Corners", com.example.live.data.models.StatCategory.OVERVIEW),
            Triple("totalPasses", "Passes", com.example.live.data.models.StatCategory.PASSING),
            Triple("accuratePasses", "Accurate Passes", com.example.live.data.models.StatCategory.PASSING),
            Triple("passPct", "Pass Accuracy", com.example.live.data.models.StatCategory.PASSING),
            Triple("shotAssists", "Chances Created", com.example.live.data.models.StatCategory.SHOOTING),
            Triple("goalAssists", "Assists", com.example.live.data.models.StatCategory.PASSING),
            Triple("tackles", "Tackles", com.example.live.data.models.StatCategory.DEFENDING),
            Triple("interceptions", "Interceptions", com.example.live.data.models.StatCategory.DEFENDING),
            Triple("clearances", "Clearances", com.example.live.data.models.StatCategory.DEFENDING),
            Triple("saves", "Goalkeeper Saves", com.example.live.data.models.StatCategory.DISCIPLINE),
            Triple("foulsCommitted", "Fouls", com.example.live.data.models.StatCategory.DISCIPLINE),
            Triple("offsides", "Offsides", com.example.live.data.models.StatCategory.DISCIPLINE),
            Triple("yellowCards", "Yellow Cards", com.example.live.data.models.StatCategory.DISCIPLINE),
            Triple("redCards", "Red Cards", com.example.live.data.models.StatCategory.DISCIPLINE)
        )

        return orderedKeys.mapNotNull { (key, label, category) ->
            val hVal = homeStats[key]
            val aVal = awayStats[key]
            if (hVal == null && aVal == null) return@mapNotNull null
            val hDisplay = if (key.endsWith("Pct") && !(hVal ?: "").endsWith("%")) "${hVal ?: "0"}%" else (hVal ?: "0")
            val aDisplay = if (key.endsWith("Pct") && !(aVal ?: "").endsWith("%")) "${aVal ?: "0"}%" else (aVal ?: "0")
            val hNum = hDisplay.removeSuffix("%").toFloatOrNull() ?: 0f
            val aNum = aDisplay.removeSuffix("%").toFloatOrNull() ?: 0f
            val sum = hNum + aNum
            val (hRatio, aRatio) = if (sum > 0f) (hNum / sum) to (aNum / sum) else 0.5f to 0.5f
            MatchStatRow(
                label = label,
                homeValue = hDisplay,
                awayValue = aDisplay,
                homeRatio = hRatio,
                awayRatio = aRatio,
                category = category
            )
        }
    }

    private fun parseTeamRosterObject(
        rObj: JSONObject,
        match: FootballMatch,
        subPlaysByPlayerIn: Map<String, LivescorePlaySignal>,
        coachOverride: String?
    ): TeamLineup {
        val teamObj = rObj.optJSONObject("team")
        val teamId = teamObj?.optString("id")?.toIntOrNull() ?: teamObj?.optInt("id", 0) ?: 0
        val teamName = teamObj?.optString("displayName")?.ifBlank { teamObj.optString("name") }
            ?: if (rObj.optString("homeAway").equals("home", ignoreCase = true)) match.homeTeam.name else match.awayTeam.name
        val teamLogo = teamObj?.let { extractTeamLogoUrl(it) }
            ?: if (rObj.optString("homeAway").equals("home", ignoreCase = true)) match.homeTeam.logoUrl else match.awayTeam.logoUrl
        val formation = rObj.optString("formation").takeIf { it.isNotBlank() }

        val coachObj = rObj.optJSONArray("coach")?.optJSONObject(0) ?: rObj.optJSONObject("coach")
        val coachFromRoster = coachObj?.let { c ->
            c.optString("displayName").ifBlank {
                listOf(c.optString("firstName"), c.optString("lastName")).filter { it.isNotBlank() }.joinToString(" ")
            }.takeIf { it.isNotBlank() }
        } ?: coachOverride
        val coachPhotoUrl = coachObj?.optJSONObject("headshot")?.optString("href")
            ?.takeIf { it.startsWith("http") }
            ?: coachObj?.optString("image")?.takeIf { it.startsWith("http") }
        val coachCountryEmoji = coachObj?.optString("citizenship")?.takeIf { it.isNotBlank() }?.let { citizenshipToEmoji(it) }

        val starters = mutableListOf<MatchPlayer>()
        val subbedInPlayers = mutableListOf<MatchPlayer>()
        val benchPlayers = mutableListOf<MatchPlayer>()

        val rosterArr = rObj.optJSONArray("roster") ?: JSONArray()
        for (i in 0 until rosterArr.length()) {
            val item = rosterArr.optJSONObject(i) ?: continue
            val athlete = item.optJSONObject("athlete") ?: continue
            val playerId = athlete.optString("id").ifBlank { "pl_${teamId}_$i" }
            val playerName = athlete.optString("displayName")
                .ifBlank { athlete.optString("fullName") }
                .ifBlank { athlete.optString("shortName") }
                .ifBlank { continue }
            val headshotUrl = athlete.optJSONObject("headshot")?.optString("href")?.takeIf { it.startsWith("http") }
            val citizenship = athlete.optString("citizenship").takeIf { it.isNotBlank() }
            val jersey = item.optString("jersey")
            val isStarter = item.optBoolean("starter", false)
            val subIn = item.optBoolean("subbedIn", false)
            val subOut = item.optBoolean("subbedOut", false)
            val formationPlace = item.optInt("formationPlace", 0).takeIf { it > 0 }
                ?: item.optString("formationPlace").toIntOrNull()?.takeIf { it > 0 }

            val posObj = item.optJSONObject("position")
            val posRaw = posObj?.let { pos ->
                pos.optString("abbreviation").ifBlank { pos.optString("displayName") }
            }.orEmpty()
            val pos = normalizePositionAbbrev(posRaw)
            val detailedPos = posObj?.optString("displayName")?.takeIf { it.isNotBlank() }
                ?: posRaw.takeIf { it.isNotBlank() }

            val statsMap = HashMap<String, Int>()
            item.optJSONArray("stats")?.let { sArr ->
                for (j in 0 until sArr.length()) {
                    val s = sArr.optJSONObject(j) ?: continue
                    val name = s.optString("name")
                    val valInt = s.optString("displayValue").trim().toIntOrNull()
                        ?: s.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.toInt()
                    if (name.isNotBlank() && valInt != null) {
                        statsMap[name] = valInt
                    }
                }
            }

            val subPlay = if (subIn) subPlaysByPlayerIn[normalizeSimpleName(playerName)] else null
            val player = MatchPlayer(
                id = playerId,
                name = playerName,
                jerseyNumber = jersey,
                position = pos,
                formationPlace = formationPlace,
                isStarter = isStarter,
                subbedIn = subIn,
                subbedOut = subOut,
                subMinute = subPlay?.minute?.takeIf { it.isNotBlank() },
                replacedPlayerName = subPlay?.playerOutName,
                goals = statsMap["totalGoals"] ?: 0,
                assists = statsMap["goalAssists"] ?: 0,
                appearances = statsMap["appearances"] ?: 0,
                yellowCards = statsMap["yellowCards"] ?: 0,
                redCards = statsMap["redCards"] ?: 0,
                photoUrl = headshotUrl,
                countryFlagEmoji = citizenshipToEmoji(citizenship),
                nationality = citizenship,
                teamName = teamName,
                detailedPosition = detailedPos
            )

            when {
                isStarter -> starters.add(player)
                subIn -> subbedInPlayers.add(player)
                else -> benchPlayers.add(player)
            }
        }

        val sortedStarters = starters.sortedBy { it.formationPlace ?: 99 }
        val status = if (sortedStarters.isNotEmpty()) {
            LineupConfirmationStatus.CONFIRMED
        } else {
            LineupConfirmationStatus.UNAVAILABLE
        }

        return TeamLineup(
            teamName = teamName,
            teamLogoUrl = teamLogo,
            formation = formation,
            coachName = coachFromRoster,
            coachPhotoUrl = coachPhotoUrl,
            coachCountryEmoji = coachCountryEmoji,
            isProjected = false,
            confirmationStatus = status,
            sourceProvider = SOURCE_ATTRIBUTION,
            starters = sortedStarters,
            subbedInPlayers = subbedInPlayers,
            benchPlayers = benchPlayers,
            teamId = teamId
        )
    }

    private fun mergeTimelineEvents(
        keyEventsArr: JSONArray?,
        plays: List<LivescorePlaySignal>,
        match: FootballMatch,
        playerPhotoById: Map<String, String> = emptyMap(),
        playerPhotoByName: Map<String, String> = emptyMap(),
        playerNatById: Map<String, String> = emptyMap(),
        playerNatByName: Map<String, String> = emptyMap()
    ): List<MatchTimelineEvent> {
        val merged = mutableListOf<MatchTimelineEvent>()
        val seenKeys = HashSet<String>()

        if (keyEventsArr != null) {
            for (i in 0 until keyEventsArr.length()) {
                val ev = keyEventsArr.optJSONObject(i) ?: continue
                val typeText = ev.optJSONObject("type")?.optString("text").orEmpty()
                val clock = ev.optJSONObject("clock")?.optString("displayValue").orEmpty()
                val teamId = ev.optJSONObject("team")?.optString("id")?.toIntOrNull()
                    ?: ev.optJSONObject("team")?.optInt("id", 0)
                val side = when (teamId) {
                    match.homeTeam.id -> TeamSide.HOME
                    match.awayTeam.id -> TeamSide.AWAY
                    else -> TeamSide.NEUTRAL
                }
                val isGoal = ev.optBoolean("scoringPlay", false) || typeText.contains("Goal", ignoreCase = true)
                val isYellow = ev.optBoolean("yellowCard", false) || typeText.contains("Yellow", ignoreCase = true)
                val isRed = ev.optBoolean("redCard", false) || typeText.contains("Red", ignoreCase = true)
                val isOwnGoal = ev.optBoolean("ownGoal", false)
                val isPen = ev.optBoolean("penaltyKick", false)

                val eventType = when {
                    isGoal -> MatchEventType.GOAL
                    isRed -> MatchEventType.RED_CARD
                    isYellow -> MatchEventType.YELLOW_CARD
                    typeText.contains("Substitution", ignoreCase = true) -> MatchEventType.SUBSTITUTION
                    else -> MatchEventType.OTHER
                }

                val involved = ev.optJSONArray("athletesInvolved")
                val participants = ev.optJSONArray("participants")
                val primaryAthlete = involved?.optJSONObject(0) ?: participants?.optJSONObject(0)?.optJSONObject("athlete")
                val secondaryAthlete = involved?.optJSONObject(1) ?: participants?.optJSONObject(1)?.optJSONObject("athlete")
                val pId = primaryAthlete?.optString("id")?.takeIf { it.isNotBlank() }
                val pName = primaryAthlete?.optString("displayName")?.ifBlank { primaryAthlete.optString("shortName") }
                val pPhoto = primaryAthlete?.optJSONObject("headshot")?.optString("href")?.takeIf { it.startsWith("http") }
                    ?: pId?.let { playerPhotoById[it] }
                    ?: pName?.let { playerPhotoByName[normalizeSimpleName(it)] }
                val pNat = primaryAthlete?.optString("citizenship")?.takeIf { it.isNotBlank() }
                    ?: pId?.let { playerNatById[it] }
                    ?: pName?.let { playerNatByName[normalizeSimpleName(it)] }
                val aId = secondaryAthlete?.optString("id")?.takeIf { it.isNotBlank() }
                val aName = secondaryAthlete?.optString("displayName")?.ifBlank { secondaryAthlete.optString("shortName") }
                val aPhoto = secondaryAthlete?.optJSONObject("headshot")?.optString("href")?.takeIf { it.startsWith("http") }
                    ?: aId?.let { playerPhotoById[it] }
                    ?: aName?.let { playerPhotoByName[normalizeSimpleName(it)] }

                val title = when (eventType) {
                    MatchEventType.GOAL -> buildString {
                        append(pName ?: "Goal")
                        if (isOwnGoal) append(" (OG)")
                        else if (isPen) append(" (Pen)")
                    }
                    MatchEventType.YELLOW_CARD -> "${pName ?: "Player"} · Yellow Card"
                    MatchEventType.RED_CARD -> "${pName ?: "Player"} · Red Card"
                    MatchEventType.SUBSTITUTION -> pName?.let { "Sub: $it" } ?: typeText
                    else -> typeText.ifBlank { pName ?: "Event" }
                }
                val subtitle = when {
                    eventType == MatchEventType.GOAL && !aName.isNullOrBlank() -> "Assist: $aName"
                    else -> typeText.takeIf { it.isNotBlank() && it != title }
                }
                val dedupKey = "${clock}_${eventType.name}_${normalizeSimpleName(pName.orEmpty())}"
                if (seenKeys.add(dedupKey)) {
                    merged.add(
                        MatchTimelineEvent(
                            minute = clock,
                            type = eventType,
                            teamSide = side,
                            title = title,
                            subtitle = subtitle,
                            playerId = pId,
                            playerName = pName,
                            playerPhotoUrl = pPhoto,
                            playerNationality = pNat,
                            assistPlayerId = aId,
                            assistPlayerName = aName,
                            assistPlayerPhotoUrl = aPhoto
                        )
                    )
                }
            }
        }

        for (play in plays) {
            if (!play.isScoringPlay && !play.isYellowCard && !play.isRedCard && !play.isSubstitution) continue
            val inferredSide = if (play.teamSide != TeamSide.NEUTRAL) {
                play.teamSide
            } else {
                inferTeamSideFromText(play.text, match.homeTeam.name, match.awayTeam.name)
            }
            val eventType = when {
                play.isScoringPlay -> MatchEventType.GOAL
                play.isRedCard -> MatchEventType.RED_CARD
                play.isYellowCard -> MatchEventType.YELLOW_CARD
                play.isSubstitution -> MatchEventType.SUBSTITUTION
                else -> MatchEventType.OTHER
            }
            val playerName = when (eventType) {
                MatchEventType.GOAL -> play.goalScorerName
                MatchEventType.SUBSTITUTION -> play.playerInName
                MatchEventType.YELLOW_CARD, MatchEventType.RED_CARD -> play.cardPlayerName
                else -> null
            }
            val dedupKey = "${play.minute}_${eventType.name}_${normalizeSimpleName(playerName.orEmpty())}"
            if (!seenKeys.add(dedupKey)) continue

            val title = when (eventType) {
                MatchEventType.GOAL -> buildString {
                    append(playerName ?: "Goal")
                    if (play.isOwnGoal) append(" (OG)")
                    else if (play.isPenaltyKick) append(" (Pen)")
                }
                MatchEventType.SUBSTITUTION -> if (!play.playerInName.isNullOrBlank()) {
                    "In: ${play.playerInName}"
                } else play.typeText.ifBlank { "Substitution" }
                MatchEventType.YELLOW_CARD -> "${playerName ?: "Player"} · Yellow Card"
                MatchEventType.RED_CARD -> "${playerName ?: "Player"} · Red Card"
                else -> play.typeText
            }
            val subtitle = when (eventType) {
                MatchEventType.GOAL -> play.assistPlayerName?.let { "Assist: $it" }
                MatchEventType.SUBSTITUTION -> play.playerOutName?.let { "Out: $it" }
                else -> null
            }
            val pPhoto = playerName?.let { playerPhotoByName[normalizeSimpleName(it)] }
            val pNat = playerName?.let { playerNatByName[normalizeSimpleName(it)] }
            val aPhoto = play.assistPlayerName?.let { playerPhotoByName[normalizeSimpleName(it)] }

            merged.add(
                MatchTimelineEvent(
                    minute = play.minute,
                    type = eventType,
                    teamSide = inferredSide,
                    title = title,
                    subtitle = subtitle,
                    playerName = playerName,
                    playerPhotoUrl = pPhoto,
                    playerNationality = pNat,
                    assistPlayerName = play.assistPlayerName,
                    assistPlayerPhotoUrl = aPhoto
                )
            )
        }

        return merged.sortedBy { parseClockMinutes(it.minute) }
    }

    private fun inferTeamSideFromText(text: String, homeName: String, awayName: String): TeamSide {
        val lower = text.lowercase(Locale.US)
        val homeLower = homeName.lowercase(Locale.US)
        val awayLower = awayName.lowercase(Locale.US)
        val homeMatches = homeLower.isNotBlank() && (
            lower.contains("($homeLower)") ||
                lower.contains("substitution, $homeLower")
            )
        val awayMatches = awayLower.isNotBlank() && (
            lower.contains("($awayLower)") ||
                lower.contains("substitution, $awayLower")
            )
        return when {
            homeMatches && !awayMatches -> TeamSide.HOME
            awayMatches && !homeMatches -> TeamSide.AWAY
            else -> {
                val homeIdx = if (homeLower.isNotBlank()) lower.indexOf(homeLower) else -1
                val awayIdx = if (awayLower.isNotBlank()) lower.indexOf(awayLower) else -1
                when {
                    homeIdx >= 0 && (awayIdx < 0 || homeIdx < awayIdx) -> TeamSide.HOME
                    awayIdx >= 0 && (homeIdx < 0 || awayIdx < homeIdx) -> TeamSide.AWAY
                    else -> TeamSide.NEUTRAL
                }
            }
        }
    }

    private fun buildFormSummaryFromString(formStr: String): TeamFormSummary {
        val chars = formStr.filter { it == 'W' || it == 'D' || it == 'L' }.takeLast(5)
        if (chars.isEmpty()) return TeamFormSummary(sampleSize = 0)
        val wins = chars.count { it == 'W' }
        val draws = chars.count { it == 'D' }
        val n = chars.length
        val matches = chars.map { ch ->
            RecentFormMatch(
                opponentName = "Match",
                scoreLabel = ch.toString(),
                result = ch.toString()
            )
        }
        return TeamFormSummary(
            sampleSize = n,
            recentMatches = matches,
            wins = wins,
            winPct = (wins * 100) / n,
            winOrDraw = wins + draws,
            winOrDrawPct = ((wins + draws) * 100) / n
        )
    }

    private fun buildFormSummaryFromEvents(events: JSONArray): TeamFormSummary? {
        if (events.length() == 0) return null
        val recent = mutableListOf<RecentFormMatch>()
        var wins = 0
        var draws = 0
        for (i in 0 until events.length()) {
            val e = events.optJSONObject(i) ?: continue
            val res = e.optString("gameResult").trim().uppercase(Locale.US)
            if (res == "W") wins++
            else if (res == "D") draws++
            val hs = e.optString("homeTeamScore")
            val ascore = e.optString("awayTeamScore")
            val opp = e.optJSONObject("opponent")?.optString("displayName").orEmpty().ifBlank { "Match" }
            recent.add(
                RecentFormMatch(
                    opponentName = opp,
                    scoreLabel = if (hs.isNotBlank() && ascore.isNotBlank()) "$hs - $ascore" else res,
                    result = res.ifBlank { "-" },
                    isHome = e.optString("homeAway").equals("home", ignoreCase = true)
                )
            )
        }
        val n = recent.size.coerceAtLeast(1)
        return TeamFormSummary(
            sampleSize = recent.size,
            recentMatches = recent,
            wins = wins,
            winPct = (wins * 100) / n,
            winOrDraw = wins + draws,
            winOrDrawPct = ((wins + draws) * 100) / n
        )
    }

    private fun parseCompetitorTeam(compObj: JSONObject): TeamInfo {
        val tObj = compObj.optJSONObject("team")
        val id = compObj.optString("id").toIntOrNull()
            ?: tObj?.optString("id")?.toIntOrNull()
            ?: tObj?.optInt("id", 0)
            ?: abs(compObj.optString("uid").hashCode())
        val name = tObj?.optString("displayName")
            ?.ifBlank { tObj.optString("shortDisplayName") }
            ?.ifBlank { tObj.optString("name") }
            .orEmpty()
            .ifBlank { "Club $id" }
        val logo = tObj?.let { extractTeamLogoUrl(it) }
        return TeamInfo(id = id, name = name, logoUrl = logo)
    }

    private fun extractTeamLogoUrl(teamObj: JSONObject): String? {
        val direct = teamObj.optString("logo").takeIf { it.startsWith("http") }
        if (direct != null) return direct
        val logos = teamObj.optJSONArray("logos") ?: return null
        return logos.optJSONObject(0)?.optString("href")?.takeIf { it.startsWith("http") }
    }

    private fun parseScoreInt(raw: Any?, status: MatchStatus): Int? {
        if (status == MatchStatus.UPCOMING || status == MatchStatus.POSTPONED) return null
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull()
            is JSONObject -> raw.optString("displayValue").trim().toIntOrNull()
                ?: raw.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.toInt()
            else -> null
        }
    }

    private fun classifyStandingZone(description: String?): StandingZoneType {
        val lower = description?.lowercase(Locale.US).orEmpty()
        return when {
            lower.contains("champions league") || lower.contains("acl") -> StandingZoneType.CHAMPIONS_LEAGUE
            lower.contains("europa league") -> StandingZoneType.EUROPA_LEAGUE
            lower.contains("conference") || lower.contains("playoff") -> StandingZoneType.CONFERENCE_LEAGUE
            lower.contains("relegat") -> StandingZoneType.RELEGATION
            else -> StandingZoneType.NONE
        }
    }

    private fun normalizePositionAbbrev(raw: String): String {
        val upper = raw.trim().uppercase(Locale.US)
        return when {
            upper == "G" || upper == "GK" || upper.contains("GOALKEEPER") -> "GK"
            upper == "D" || upper.startsWith("DEF") || upper.endsWith("B") || upper == "CB" -> "DEF"
            upper == "M" || upper.startsWith("MID") || upper.endsWith("M") -> "MID"
            upper == "F" || upper.startsWith("FOR") || upper.startsWith("STR") || upper.startsWith("ATT") ||
                upper == "ST" || upper == "CF" || upper == "LW" || upper == "RW" -> "FWD"
            else -> upper
        }
    }

    private fun citizenshipToEmoji(country: String?): String? {
        if (country.isNullOrBlank()) return null
        return when (country.trim().lowercase(Locale.US)) {
            "england" -> "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F"
            "spain" -> "\uD83C\uDDEA\uD83C\uDDF8"
            "france" -> "\uD83C\uDDEB\uD83C\uDDF7"
            "germany" -> "\uD83C\uDDE9\uD83C\uDDEA"
            "italy" -> "\uD83C\uDDEE\uD83C\uDDF9"
            "brazil" -> "\uD83C\uDDE7\uD83C\uDDF7"
            "argentina" -> "\uD83C\uDDE6\uD83C\uDDF7"
            "portugal" -> "\uD83C\uDDF5\uD83C\uDDF9"
            "netherlands" -> "\uD83C\uDDF3\uD83C\uDDF1"
            "belgium" -> "\uD83C\uDDE7\uD83C\uDDEA"
            "saudi arabia" -> "\uD83C\uDDF8\uD83C\uDDE6"
            "morocco" -> "\uD83C\uDDF2\uD83C\uDDE6"
            "egypt" -> "\uD83C\uDDEA\uD83C\uDDEC"
            "norway" -> "\uD83C\uDDF3\uD83C\uDDF4"
            "japan" -> "\uD83C\uDDEF\uD83C\uDDF5"
            "united states", "usa" -> "\uD83C\uDDFA\uD83C\uDDF8"
            else -> null
        }
    }

    private fun parseClockMinutes(clock: String): Int {
        if (clock.isBlank()) return 999
        val nums = Regex("(\\d+)").findAll(clock).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        return nums.sum().takeIf { nums.isNotEmpty() } ?: 999
    }

    private fun normalizeSimpleName(raw: String): String {
        return raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
    }

    private fun parseIsoToEpochSeconds(iso: String): Long {
        if (iso.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX",
            "yyyy-MM-dd'T'HH:mmX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)
            }.getOrNull()
            if (parsed != null) return parsed.time / 1000L
        }
        return 0L
    }

    private fun formatEpochToLocalDateKey(epochSec: Long): String {
        if (epochSec <= 0L) return ""
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }.format(java.util.Date(epochSec * 1000L))
    }

    private inline fun <T> executeGet(
        url: String,
        parser: (rawJson: String, rateLimit: FootballRateLimitStatus) -> T
    ): FootballApiResult<T> {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BeyondFootballApp/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                val maxAge = resp.header("Cache-Control")?.let { cc ->
                    Regex("max-age=(\\d+)", RegexOption.IGNORE_CASE)
                        .find(cc)
                        ?.groupValues
                        ?.getOrNull(1)
                        ?.toLongOrNull()
                }
                val retryAfter = resp.header("Retry-After")?.trim()?.toLongOrNull()
                val rateLimit = FootballRateLimitStatus(
                    limit = resp.header("RateLimit-Limit")?.trim()?.toIntOrNull(),
                    remaining = resp.header("RateLimit-Remaining")?.trim()?.toIntOrNull(),
                    resetEpochSeconds = resp.header("RateLimit-Reset")?.trim()?.toLongOrNull(),
                    retryAfterSeconds = retryAfter,
                    cacheControlMaxAgeSeconds = maxAge
                )
                if (resp.code == 429) {
                    val limitLabel = rateLimit.limit?.let { "$it req limit" } ?: "rate limit"
                    return FootballApiResult.Error(
                        message = "Football data $limitLabel reached. Retrying shortly.",
                        isRateLimited = true,
                        retryAfterSeconds = retryAfter ?: 15L
                    )
                }
                if (!resp.isSuccessful) {
                    return FootballApiResult.Error("Football data HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) {
                    return FootballApiResult.Error("Empty response from football data service")
                }
                FootballApiResult.Success(parser(body, rateLimit))
            }
        } catch (e: Exception) {
            FootballApiResult.Error(e.message ?: "Network error loading football data")
        }
    }
}
