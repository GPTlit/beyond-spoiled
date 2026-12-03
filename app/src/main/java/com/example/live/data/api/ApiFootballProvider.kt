package com.example.live.data.api

import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

class ApiFootballProvider(
    private val baseUrl: String = "https://v3.football.api-sports.io",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build(),
    private val quotaManager: ApiFootballQuotaManager = ApiFootballQuotaManager()
) : FootballDataProvider {

    private val responseAdapter by lazy {
        moshi.adapter(ApiFootballFixturesResponse::class.java)
    }

    fun quotaRemaining(): Int = quotaManager.remainingRequests()

    override suspend fun fetchFixturesByDate(
        dateIso: String,
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey

        val url = "$baseUrl/fixtures".toHttpUrl().newBuilder()
            .addQueryParameter("date", dateIso)
            .addQueryParameter("timezone", timezoneId)
            .build()

        executeFixturesRequest(url.toString(), dateIso, apiKey)
    }

    override suspend fun fetchLiveFixtures(
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey

        val url = "$baseUrl/fixtures".toHttpUrl().newBuilder()
            .addQueryParameter("live", "all")
            .addQueryParameter("timezone", timezoneId)
            .build()

        val todayIso = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone(timezoneId) }
            .format(java.util.Date())

        executeFixturesRequest(url.toString(), todayIso, apiKey)
    }

    override suspend fun fetchMatchDetails(
        match: FootballMatch,
        apiKey: String
    ): FootballApiResult<MatchDetailBundle> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext FootballApiResult.MissingApiKey
        quotaManager.getCachedMatchDetail(match.id)?.let { cached ->
            return@withContext FootballApiResult.Success(cached)
        }

        val fixtureId = match.id.removePrefix("apifb_")
        if (fixtureId.isBlank() || !fixtureId.all { it.isDigit() }) {
            return@withContext FootballApiResult.Error("Invalid API-Football fixture ID")
        }

        try {
            coroutineScope {
                val cachedLineups = quotaManager.getCachedConfirmedLineups(fixtureId)
                val shouldFetchLineups = cachedLineups == null &&
                    quotaManager.shouldFetchLineupsEndpoint(fixtureId, match)
                val isLiveOrFinished = match.status == MatchStatus.LIVE || match.status == MatchStatus.FINISHED

                val lineupsDef = if (shouldFetchLineups) {
                    async(Dispatchers.IO) {
                        quotaManager.recordRequest(1)
                        getJson("$baseUrl/fixtures/lineups?fixture=$fixtureId", apiKey)
                    }
                } else {
                    null
                }
                val statsDef = if (isLiveOrFinished && quotaManager.canSpendRequest(1)) {
                    async(Dispatchers.IO) {
                        quotaManager.recordRequest(1)
                        getJson("$baseUrl/fixtures/statistics?fixture=$fixtureId", apiKey)
                    }
                } else {
                    null
                }
                val eventsDef = if (isLiveOrFinished && quotaManager.canSpendRequest(1)) {
                    async(Dispatchers.IO) {
                        quotaManager.recordRequest(1)
                        getJson("$baseUrl/fixtures/events?fixture=$fixtureId", apiKey)
                    }
                } else {
                    null
                }

                val lineupsJson = lineupsDef?.await()
                val statsJson = statsDef?.await()
                val eventsJson = eventsDef?.await()

                val eventsList = parseApiFootballEvents(eventsJson, match)
                val subbedInSet = eventsList.filter { it.type == MatchEventType.SUBSTITUTION }.mapNotNull { it.subtitle }.toSet()
                val (homeLineup, awayLineup) = cachedLineups
                    ?: parseApiFootballLineups(lineupsJson, match, subbedInSet).also { parsed ->
                        quotaManager.cacheConfirmedLineupsIfReady(fixtureId, parsed)
                    }
                val statsList = parseApiFootballStats(statsJson, match)

                val keyPlayers = EspnSummaryParser.buildKeyPlayersComparison(homeLineup, awayLineup)
                val bundle = MatchDetailBundle(
                    matchId = match.id,
                    homeLineup = homeLineup,
                    awayLineup = awayLineup,
                    stats = statsList,
                    events = eventsList,
                    keyPlayers = keyPlayers,
                    venue = match.venueName,
                    dataProviders = listOf("API-Football")
                )
                quotaManager.cacheMatchDetailIfStable(match, bundle)
                FootballApiResult.Success(bundle)
            }
        } catch (e: Exception) {
            FootballApiResult.Error(e.message ?: "Failed to load API-Football details")
        }
    }

    private fun getJson(url: String, apiKey: String): JSONObject? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("x-apisports-key", apiKey.trim())
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseApiFootballEvents(root: JSONObject?, match: FootballMatch): List<MatchTimelineEvent> {
        val arr = root?.optJSONArray("response") ?: return emptyList()
        val list = mutableListOf<MatchTimelineEvent>()
        for (i in 0 until arr.length()) {
            val ev = arr.optJSONObject(i) ?: continue
            val elapsed = ev.optJSONObject("time")?.optInt("elapsed", 0) ?: 0
            val extra = ev.optJSONObject("time")?.optInt("extra", 0) ?: 0
            val minute = if (extra > 0) "${elapsed}+${extra}'" else "${elapsed}'"
            val typeStr = ev.optString("type").lowercase(Locale.US)
            val detail = ev.optString("detail")
            val playerObj = ev.optJSONObject("player")
            val playerId = playerObj?.optInt("id", 0)?.takeIf { it > 0 }?.toString()
            val player = playerObj?.optString("name").orEmpty()
            val assistObj = ev.optJSONObject("assist")
            val assistId = assistObj?.optInt("id", 0)?.takeIf { it > 0 }?.toString()
            val assist = assistObj?.optString("name").orEmpty()
            val teamId = ev.optJSONObject("team")?.optInt("id", 0) ?: 0
            val side = when (teamId) {
                match.homeTeam.id -> TeamSide.HOME
                match.awayTeam.id -> TeamSide.AWAY
                else -> TeamSide.NEUTRAL
            }
            val eventType = when {
                typeStr.contains("goal") -> MatchEventType.GOAL
                typeStr.contains("subst") -> MatchEventType.SUBSTITUTION
                typeStr.contains("card") && detail.contains("Red", ignoreCase = true) -> MatchEventType.RED_CARD
                typeStr.contains("card") -> MatchEventType.YELLOW_CARD
                typeStr.contains("var") -> MatchEventType.VAR
                else -> MatchEventType.OTHER
            }
            val title = when (eventType) {
                MatchEventType.SUBSTITUTION -> "In: $assist · Out: $player".trim(' ', '·')
                MatchEventType.GOAL -> if (assist.isNotBlank()) "$player (Assist: $assist)" else player
                else -> "$player ($detail)".trim()
            }
            list.add(
                MatchTimelineEvent(
                    minute = minute,
                    type = eventType,
                    teamSide = side,
                    title = title,
                    subtitle = if (eventType == MatchEventType.SUBSTITUTION) assist.takeIf { it.isNotBlank() } else detail,
                    playerId = playerId,
                    playerName = player.takeIf { it.isNotBlank() },
                    playerPhotoUrl = playerId?.let { "https://media.api-sports.io/football/players/$it.png" },
                    assistPlayerId = assistId,
                    assistPlayerName = assist.takeIf { it.isNotBlank() },
                    assistPlayerPhotoUrl = assistId?.let { "https://media.api-sports.io/football/players/$it.png" }
                )
            )
        }
        return list
    }

    private fun parseApiFootballLineups(
        root: JSONObject?,
        match: FootballMatch,
        subbedInNames: Set<String>
    ): Pair<TeamLineup?, TeamLineup?> {
        val arr = root?.optJSONArray("response") ?: return null to null
        var home: TeamLineup? = null
        var away: TeamLineup? = null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val teamObj = obj.optJSONObject("team")
            val teamId = teamObj?.optInt("id", 0) ?: 0
            val teamName = teamObj?.optString("name").orEmpty()
            val teamLogo = teamObj?.optString("logo")?.takeIf { it.isNotBlank() }
            val formation = obj.optString("formation").takeIf { it.isNotBlank() }
            val coachObj = obj.optJSONObject("coach")
            val coach = coachObj?.optString("name")?.takeIf { it.isNotBlank() }
            val coachPhoto = coachObj?.optString("photo")?.takeIf { it.isNotBlank() }
                ?: coachObj?.optInt("id", 0)?.takeIf { it > 0 }?.let { "https://media.api-sports.io/football/coachs/$it.png" }

            val starters = mutableListOf<MatchPlayer>()
            val startArr = obj.optJSONArray("startXI")
            if (startArr != null) {
                for (p in 0 until startArr.length()) {
                    val pl = startArr.optJSONObject(p)?.optJSONObject("player") ?: continue
                    val pId = pl.optInt("id", p)
                    val posNorm = EspnSummaryParser.normalizePositionCode(pl.optString("pos", "SUB"))
                    starters.add(
                        MatchPlayer(
                            id = pId.toString(),
                            name = pl.optString("name", "Player"),
                            jerseyNumber = pl.optInt("number", 0).takeIf { it > 0 }?.toString().orEmpty(),
                            position = posNorm,
                            formationPlace = p + 1,
                            isStarter = true,
                            photoUrl = if (pId > 0) "https://media.api-sports.io/football/players/$pId.png" else null,
                            teamName = teamName
                        )
                    )
                }
            }

            val subbedInList = mutableListOf<MatchPlayer>()
            val benchList = mutableListOf<MatchPlayer>()
            val subsArr = obj.optJSONArray("substitutes")
            if (subsArr != null) {
                for (s in 0 until subsArr.length()) {
                    val pl = subsArr.optJSONObject(s)?.optJSONObject("player") ?: continue
                    val pId = pl.optInt("id", 100 + s)
                    val pName = pl.optString("name", "Sub")
                    val wasSubbedIn = subbedInNames.any { it.equals(pName, ignoreCase = true) }
                    val player = MatchPlayer(
                        id = pId.toString(),
                        name = pName,
                        jerseyNumber = pl.optInt("number", 0).takeIf { it > 0 }?.toString().orEmpty(),
                        position = EspnSummaryParser.normalizePositionCode(pl.optString("pos", "SUB")),
                        isStarter = false,
                        subbedIn = wasSubbedIn,
                        photoUrl = if (pId > 0) "https://media.api-sports.io/football/players/$pId.png" else null,
                        teamName = teamName
                    )
                    if (wasSubbedIn) subbedInList.add(player) else benchList.add(player)
                }
            }

            val lineup = TeamLineup(
                teamName = teamName,
                teamLogoUrl = teamLogo,
                formation = formation,
                coachName = coach,
                coachPhotoUrl = coachPhoto,
                isProjected = false,
                confirmationStatus = LineupConfirmationStatus.CONFIRMED,
                sourceProvider = "API-Football",
                starters = starters,
                subbedInPlayers = subbedInList,
                benchPlayers = benchList,
                teamId = teamId
            )
            if (teamId == match.homeTeam.id || (home == null && i == 0)) {
                home = lineup
            } else {
                away = lineup
            }
        }
        return home to away
    }

    private fun parseApiFootballStats(root: JSONObject?, match: FootballMatch): List<MatchStatRow> {
        val arr = root?.optJSONArray("response") ?: return emptyList()
        if (arr.length() < 2) return emptyList()
        val first = arr.optJSONObject(0) ?: return emptyList()
        val second = arr.optJSONObject(1) ?: return emptyList()
        val firstId = first.optJSONObject("team")?.optInt("id", 0) ?: 0
        val (homeObj, awayObj) = if (firstId == match.awayTeam.id) second to first else first to second

        val hMap = linkedMapOf<String, String>()
        val aMap = linkedMapOf<String, String>()
        homeObj.optJSONArray("statistics")?.let { st ->
            for (i in 0 until st.length()) {
                val o = st.optJSONObject(i) ?: continue
                val t = o.optString("type")
                val v = o.opt("value")?.takeIf { it != JSONObject.NULL }?.toString()
                if (t.isNotBlank() && v != null) hMap[t] = v
            }
        }
        awayObj.optJSONArray("statistics")?.let { st ->
            for (i in 0 until st.length()) {
                val o = st.optJSONObject(i) ?: continue
                val t = o.optString("type")
                val v = o.opt("value")?.takeIf { it != JSONObject.NULL }?.toString()
                if (t.isNotBlank() && v != null) aMap[t] = v
            }
        }

        val order = listOf(
            "Ball Possession", "Total Shots", "Shots on Goal", "expected_goals",
            "Corner Kicks", "Total passes", "Passes %", "Offsides", "Fouls",
            "Yellow Cards", "Red Cards", "Goalkeeper Saves"
        )
        return order.mapNotNull { key ->
            val hv = hMap[key]
            val av = aMap[key]
            if (hv == null && av == null) null
            else {
                val hNum = hv?.replace("%", "")?.toFloatOrNull() ?: 0f
                val aNum = av?.replace("%", "")?.toFloatOrNull() ?: 0f
                val sum = hNum + aNum
                val hRatio = if (sum > 0f) hNum / sum else 0.5f
                val aRatio = if (sum > 0f) aNum / sum else 0.5f
                val displayLabel = when (key) {
                    "Ball Possession" -> "Possession"
                    "Total Shots" -> "Shots"
                    "Shots on Goal" -> "Shots on Target"
                    "expected_goals" -> "Expected Goals (xG)"
                    "Corner Kicks" -> "Corners"
                    "Total passes" -> "Passes"
                    "Passes %" -> "Pass Accuracy"
                    "Goalkeeper Saves" -> "Saves"
                    else -> key
                }
                MatchStatRow(displayLabel, hv ?: "0", av ?: "0", hRatio, aRatio)
            }
        }
    }

    private fun executeFixturesRequest(
        url: String,
        fallbackDateKey: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> {
        if (!quotaManager.canSpendRequest(1)) {
            return FootballApiResult.Error(
                "API-Football daily request budget reached (100/day). Using cached/public fixtures.",
                isRateLimited = true
            )
        }
        return try {
            quotaManager.recordRequest(1)
            val request = Request.Builder()
                .url(url)
                .header("x-apisports-key", apiKey.trim())
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { resp ->
                if (resp.code == 429) {
                    return FootballApiResult.Error("API-Football rate limit reached. Try again later.", isRateLimited = true)
                }
                if (resp.code == 401 || resp.code == 403) {
                    return FootballApiResult.Error("Invalid or unauthorized API-Football key (${resp.code}).")
                }
                if (!resp.isSuccessful) {
                    return FootballApiResult.Error("API-Football error: HTTP ${resp.code}")
                }
                val rawBody = resp.body?.string().orEmpty()
                if (rawBody.isBlank()) {
                    return FootballApiResult.Error("Empty response from API-Football.")
                }

                val parsed = responseAdapter.fromJson(rawBody)
                    ?: return FootballApiResult.Error("Unable to parse fixtures response.")

                val errors = parsed.errors
                if (!errors.isNullOrEmpty()) {
                    val firstMsg = errors.values.firstOrNull()?.toString() ?: "API-Football returned an error."
                    return FootballApiResult.Error(firstMsg)
                }

                val matches = parsed.response.orEmpty().mapNotNull { entry ->
                    entry.toDomain(fallbackDateKey)
                }
                FootballApiResult.Success(matches)
            }
        } catch (e: Exception) {
            FootballApiResult.Error(e.message ?: "Network error loading football fixtures.")
        }
    }

    private fun ApiFixtureItem.toDomain(fallbackDateKey: String): FootballMatch? {
        val f = fixture ?: return null
        val l = league ?: return null
        val home = teams?.home ?: return null
        val away = teams.away ?: return null

        val shortCode = f.status?.short?.uppercase(Locale.US).orEmpty()
        val domainStatus = when (shortCode) {
            "1H", "HT", "2H", "ET", "BT", "P", "INT", "LIVE" -> MatchStatus.LIVE
            "FT", "AET", "PEN", "AWD", "WO" -> MatchStatus.FINISHED
            "PST", "CANC", "ABD", "SUSP" -> MatchStatus.POSTPONED
            else -> MatchStatus.UPCOMING
        }

        val leagueName = l.name ?: "Competition"
        val country = l.country.orEmpty()
        val dateIso = f.date?.take(10)?.takeIf { it.length == 10 } ?: fallbackDateKey

        return FootballMatch(
            id = "apifb_${f.id}",
            competitionId = l.id ?: 0,
            competitionName = leagueName,
            competitionLogoUrl = l.logo,
            competitionCountry = country,
            competitionCategory = CompetitionCategory.fromLeague(l.id ?: 0, leagueName, country),
            homeTeam = TeamInfo(
                id = home.id ?: 0,
                name = home.name ?: "Home",
                logoUrl = home.logo
            ),
            awayTeam = TeamInfo(
                id = away.id ?: 0,
                name = away.name ?: "Away",
                logoUrl = away.logo
            ),
            kickoffEpochSeconds = f.timestamp ?: 0L,
            dateKey = dateIso,
            status = domainStatus,
            statusShort = shortCode.ifBlank { "NS" },
            elapsedMinutes = f.status?.elapsed,
            homeScore = goals?.home,
            awayScore = goals?.away,
            venueName = f.venue?.name
        )
    }
}

@JsonClass(generateAdapter = true)
data class ApiFootballFixturesResponse(
    val response: List<ApiFixtureItem>? = null,
    val errors: Map<String, Any>? = null
)

@JsonClass(generateAdapter = true)
data class ApiFixtureItem(
    val fixture: ApiFixtureMeta? = null,
    val league: ApiLeagueMeta? = null,
    val teams: ApiTeamsMeta? = null,
    val goals: ApiGoalsMeta? = null
)

@JsonClass(generateAdapter = true)
data class ApiFixtureMeta(
    val id: Long,
    val date: String? = null,
    val timestamp: Long? = null,
    val status: ApiFixtureStatus? = null,
    val venue: ApiFixtureVenue? = null
)

@JsonClass(generateAdapter = true)
data class ApiFixtureStatus(
    val long: String? = null,
    @Json(name = "short") val short: String? = null,
    val elapsed: Int? = null
)

@JsonClass(generateAdapter = true)
data class ApiFixtureVenue(
    val name: String? = null
)

@JsonClass(generateAdapter = true)
data class ApiLeagueMeta(
    val id: Int? = null,
    val name: String? = null,
    val country: String? = null,
    val logo: String? = null
)

@JsonClass(generateAdapter = true)
data class ApiTeamsMeta(
    val home: ApiTeamSide? = null,
    val away: ApiTeamSide? = null
)

@JsonClass(generateAdapter = true)
data class ApiTeamSide(
    val id: Int? = null,
    val name: String? = null,
    val logo: String? = null
)

@JsonClass(generateAdapter = true)
data class ApiGoalsMeta(
    val home: Int? = null,
    val away: Int? = null
)
