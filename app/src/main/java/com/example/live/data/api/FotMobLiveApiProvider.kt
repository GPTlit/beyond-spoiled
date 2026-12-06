package com.example.live.data.api

import com.example.BeyondApplication
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.HeadToHeadSummary
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.RecentFormMatch
import com.example.live.data.models.StatCategory
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import kotlin.math.abs

data class ExternalFixtureCandidate(
    val id: String,
    val homeName: String,
    val awayName: String,
    val kickoffEpochSeconds: Long,
    val leagueName: String = ""
)

class FotMobLiveApiProvider(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 3L,
        readTimeoutSec = 4L
    )
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://football-live-api.vercel.app"
        private const val CANDIDATE_CACHE_TTL_MS = 90_000L
        private const val DETAIL_LIVE_CACHE_TTL_MS = 45_000L
        private const val DETAIL_STATIC_CACHE_TTL_MS = 10 * 60_000L
        private const val LEAGUES_LIST_TTL_MS = 30 * 60_000L
        private const val STANDINGS_CACHE_TTL_MS = 15 * 60_000L
    }

    private data class CachedCandidates(
        val items: List<ExternalFixtureCandidate>,
        val expiresAtMs: Long
    )

    private data class CachedDetail(
        val bundle: MatchDetailBundle,
        val expiresAtMs: Long
    )

    data class RyzellxLeagueEntry(
        val id: String,
        val name: String,
        val country: String = ""
    )

    private data class CachedLeagues(
        val items: List<RyzellxLeagueEntry>,
        val expiresAtMs: Long
    )

    private data class CachedStandings(
        val split: RyzellxStandingsSplit,
        val expiresAtMs: Long
    )

    private val candidateCache = ConcurrentHashMap<String, CachedCandidates>()
    private val detailCache = ConcurrentHashMap<String, CachedDetail>()
    @Volatile
    private var leaguesCache: CachedLeagues? = null
    private val standingsCache = ConcurrentHashMap<String, CachedStandings>()

    suspend fun fetchCandidateFixtures(
        dateKey: String,
        isLive: Boolean
    ): List<ExternalFixtureCandidate> = withContext(Dispatchers.IO) {
        val compactDate = dateKey.replace("-", "").trim()
        val cacheKey = "${compactDate}_$isLive"
        val now = System.currentTimeMillis()
        candidateCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return@withContext cached.items
        }

        val primaryEndpoints = buildList {
            if (isLive) add("$baseUrl/api/matches/live")
            if (compactDate.length == 8) add("$baseUrl/api/matches?date=$compactDate")
        }.distinct()

        val parallelCollected = if (primaryEndpoints.isNotEmpty()) {
            coroutineScope {
                primaryEndpoints.map { url ->
                    async(Dispatchers.IO) {
                        val raw = executeGet(url) ?: return@async emptyList()
                        parseFixturesJson(raw)
                    }
                }.awaitAll().flatten()
            }
        } else {
            emptyList()
        }

        val finalCandidates = if (parallelCollected.isNotEmpty()) {
            parallelCollected
        } else {
            val fallbackRaw = executeGet("$baseUrl/api/matches")
            if (fallbackRaw != null) parseFixturesJson(fallbackRaw) else emptyList()
        }.distinctBy { it.id }

        if (finalCandidates.isNotEmpty()) {
            candidateCache[cacheKey] = CachedCandidates(
                items = finalCandidates,
                expiresAtMs = now + CANDIDATE_CACHE_TTL_MS
            )
        }
        finalCandidates
    }

    suspend fun fetchMatchDetail(
        externalMatchId: String,
        targetMatch: FootballMatch
    ): MatchDetailBundle? = withContext(Dispatchers.IO) {
        val cleanId = externalMatchId.trim()
        if (cleanId.isBlank()) return@withContext null

        val now = System.currentTimeMillis()
        val cacheKey = "${cleanId}_${targetMatch.id}"
        detailCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return@withContext cached.bundle
        }

        val ttl = if (targetMatch.isLive) DETAIL_LIVE_CACHE_TTL_MS else DETAIL_STATIC_CACHE_TTL_MS

        val primaryRaw = executeGet("$baseUrl/api/match/$cleanId")
            ?: executeGet("$baseUrl/match/$cleanId/overview")
            ?: executeGet("$baseUrl/api/match/$cleanId/overview")

        var bundle = primaryRaw?.let { parseMatchDetailJson(it, targetMatch) }

        val needsLineups = bundle == null ||
            (bundle.homeLineup?.starters.isNullOrEmpty() && bundle.awayLineup?.starters.isNullOrEmpty())
        val needsStats = bundle == null || bundle.stats.isEmpty()
        val needsRatings = bundle?.let { b ->
            val allPlayers = b.homeLineup?.starters.orEmpty() + b.awayLineup?.starters.orEmpty()
            allPlayers.isNotEmpty() && allPlayers.none { !it.rating.isNullOrBlank() }
        } ?: false

        if (needsLineups || needsStats || needsRatings) {
            coroutineScope {
                val lineupsDef = if (needsLineups) {
                    async(Dispatchers.IO) { executeGet("$baseUrl/api/match/$cleanId/lineups") }
                } else null
                val statsDef = if (needsStats) {
                    async(Dispatchers.IO) { executeGet("$baseUrl/api/match/$cleanId/statistics") }
                } else null
                val ratingsDef = if (needsRatings) {
                    async(Dispatchers.IO) { executeGet("$baseUrl/api/match/$cleanId/ratings") }
                } else null

                val lineupsRaw = lineupsDef?.await()
                val statsRaw = statsDef?.await()
                val ratingsRaw = ratingsDef?.await()

                if (!lineupsRaw.isNullOrBlank()) {
                    val lineupsParsed = parseMatchDetailJson(lineupsRaw, targetMatch)
                    if (lineupsParsed != null) {
                        bundle = if (bundle == null) lineupsParsed else bundle!!.copy(
                            homeLineup = bundle!!.homeLineup ?: lineupsParsed.homeLineup,
                            awayLineup = bundle!!.awayLineup ?: lineupsParsed.awayLineup
                        )
                    }
                }
                if (!statsRaw.isNullOrBlank()) {
                    val statsParsed = parseMatchDetailJson(statsRaw, targetMatch)
                    if (statsParsed != null) {
                        bundle = if (bundle == null) statsParsed else bundle!!.copy(
                            stats = if (bundle!!.stats.isEmpty()) statsParsed.stats else bundle!!.stats,
                            shotMap = if (bundle!!.shotMap.isEmpty()) statsParsed.shotMap else bundle!!.shotMap,
                            momentum = if (bundle!!.momentum.isEmpty()) statsParsed.momentum else bundle!!.momentum
                        )
                    }
                }
                if (!ratingsRaw.isNullOrBlank() && bundle != null) {
                    val ratingDict = RyzellxApiParsers.parseRatingsEndpoint(ratingsRaw)
                    if (ratingDict.isNotEmpty()) {
                        bundle = bundle!!.copy(
                            homeLineup = RyzellxApiParsers.enrichLineupFromDictionary(bundle!!.homeLineup, ratingDict),
                            awayLineup = RyzellxApiParsers.enrichLineupFromDictionary(bundle!!.awayLineup, ratingDict)
                        )
                    }
                }
            }
        }

        if (hasMeaningfulDetail(bundle) && bundle != null) {
            detailCache[cacheKey] = CachedDetail(bundle!!, now + ttl)
            return@withContext bundle
        }
        null
    }

    suspend fun fetchLeagueStandingsSplit(
        category: CompetitionCategory,
        competitionName: String,
        leagueSlug: String? = null
    ): RyzellxStandingsSplit = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext RyzellxStandingsSplit()
        val cacheKey = "${category.name}_${leagueSlug.orEmpty()}_${competitionName.lowercase(Locale.US)}"
        val now = System.currentTimeMillis()
        standingsCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { return@withContext it.split }

        val leagueEntry = resolveRyzellxLeague(category, competitionName, leagueSlug)
            ?: return@withContext RyzellxStandingsSplit()

        val split = coroutineScope {
            val allDef = async(Dispatchers.IO) { executeGet("$baseUrl/api/league/${leagueEntry.id}/table?scope=all") }
            val homeDef = async(Dispatchers.IO) { executeGet("$baseUrl/api/league/${leagueEntry.id}/table?scope=home") }
            val awayDef = async(Dispatchers.IO) { executeGet("$baseUrl/api/league/${leagueEntry.id}/table?scope=away") }

            val allRaw = allDef.await()
            val homeRaw = homeDef.await()
            val awayRaw = awayDef.await()

            val fromAll = allRaw?.let { RyzellxApiParsers.parseStandingsSplitFromJson(it) } ?: RyzellxStandingsSplit()
            val overallRows = fromAll.overall
            val homeRows = homeRaw?.let { RyzellxApiParsers.parseSingleScopeRows(it) }.orEmpty()
                .ifEmpty { fromAll.home }
            val awayRows = awayRaw?.let { RyzellxApiParsers.parseSingleScopeRows(it) }.orEmpty()
                .ifEmpty { fromAll.away }

            if (overallRows.isNotEmpty() || homeRows.isNotEmpty() || awayRows.isNotEmpty()) {
                RyzellxStandingsSplit(overall = overallRows, home = homeRows, away = awayRows)
            } else {
                val overviewRaw = executeGet("$baseUrl/api/league/${leagueEntry.id}")
                    ?: executeGet("$baseUrl/api/league/${leagueEntry.id}/overview")
                overviewRaw?.let { RyzellxApiParsers.parseStandingsSplitFromJson(it) } ?: RyzellxStandingsSplit()
            }
        }

        if (split.overall.isNotEmpty() || split.home.isNotEmpty() || split.away.isNotEmpty()) {
            standingsCache[cacheKey] = CachedStandings(split, now + STANDINGS_CACHE_TTL_MS)
        }
        split
    }

    private suspend fun resolveRyzellxLeague(
        category: CompetitionCategory,
        competitionName: String,
        leagueSlug: String?
    ): RyzellxLeagueEntry? {
        val leagues = fetchLeaguesCatalog()
        if (leagues.isEmpty()) return null

        val slugHint = leagueSlug?.lowercase(Locale.US).orEmpty()
        val expectedCountry = when {
            slugHint.startsWith("eng.") || category == CompetitionCategory.PREMIER_LEAGUE -> "england"
            slugHint.startsWith("esp.") || category == CompetitionCategory.LA_LIGA -> "spain"
            slugHint.startsWith("ita.") || category == CompetitionCategory.SERIE_A -> "italy"
            slugHint.startsWith("ger.") || category == CompetitionCategory.BUNDESLIGA -> "germany"
            slugHint.startsWith("fra.") || category == CompetitionCategory.LIGUE_1 -> "france"
            slugHint.startsWith("ksa.") || category == CompetitionCategory.SAUDI_PRO_LEAGUE -> "saudi"
            slugHint.startsWith("usa.") -> "united states"
            slugHint.startsWith("ned.") -> "netherlands"
            slugHint.startsWith("por.") -> "portugal"
            slugHint.startsWith("uefa.") || category == CompetitionCategory.CHAMPIONS_LEAGUE || category == CompetitionCategory.EUROPA_LEAGUE -> "int"
            else -> ""
        }

        val targetNames = buildList {
            if (competitionName.isNotBlank()) add(competitionName)
            if (category != CompetitionCategory.ALL && category != CompetitionCategory.OTHER) {
                add(category.displayName)
            }
            if (category == CompetitionCategory.SAUDI_PRO_LEAGUE) add("Saudi Pro League")
        }.map { normalizeLeagueToken(it) }.filter { it.isNotBlank() }

        var best: RyzellxLeagueEntry? = null
        var bestScore = 0
        for (item in leagues) {
            val itemName = normalizeLeagueToken(item.name)
            val itemCountry = item.country.lowercase(Locale.US)
            var score = 0
            for (t in targetNames) {
                if (itemName == t) score = maxOf(score, 100)
                else if (itemName.contains(t) || t.contains(itemName)) score = maxOf(score, 65)
            }
            if (score == 0) continue
            if (expectedCountry.isNotBlank()) {
                if (itemCountry.contains(expectedCountry)) score += 35
                else if (expectedCountry != "int" && itemCountry.isNotBlank()) score -= 30
            }
            if (score > bestScore) {
                bestScore = score
                best = item
            }
        }
        return if (bestScore >= 65) best else null
    }

    private fun fetchLeaguesCatalog(): List<RyzellxLeagueEntry> {
        val now = System.currentTimeMillis()
        leaguesCache?.takeIf { it.expiresAtMs > now }?.let { return it.items }

        val raw = executeGet("$baseUrl/api/leagues") ?: return emptyList()
        val entries = parseRyzellxLeaguesJson(raw)
        if (entries.isNotEmpty()) {
            leaguesCache = CachedLeagues(entries, now + LEAGUES_LIST_TTL_MS)
        }
        return entries
    }

    internal fun parseRyzellxLeaguesJson(rawJson: String): List<RyzellxLeagueEntry> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return@runCatching emptyList()
            val out = mutableListOf<RyzellxLeagueEntry>()

            fun collectArr(arr: JSONArray?, countryHint: String = "") {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val nestedLeagues = obj.optJSONArray("leagues")
                    if (nestedLeagues != null) {
                        val cName = obj.optString("name").ifBlank { obj.optString("country") }.ifBlank { countryHint }
                        collectArr(nestedLeagues, cName)
                        continue
                    }
                    val id = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                    val name = obj.optString("name").ifBlank { obj.optString("localizedName") }.trim()
                    if (name.isBlank()) continue
                    val country = obj.optString("country").ifBlank { obj.optString("ccode") }.ifBlank { countryHint }
                    out.add(RyzellxLeagueEntry(id = id, name = name, country = country))
                }
            }

            if (trimmed.startsWith("[")) {
                collectArr(JSONArray(trimmed))
            } else {
                val root = JSONObject(trimmed)
                val dataAny = root.opt("data") ?: root
                when (dataAny) {
                    is JSONArray -> collectArr(dataAny)
                    is JSONObject -> {
                        collectArr(dataAny.optJSONArray("leagues"))
                        collectArr(dataAny.optJSONArray("popular"), "")
                        collectArr(dataAny.optJSONArray("countries"))
                    }
                }
            }
            out.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    private fun normalizeLeagueToken(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace("uefa ", "")
            .replace("roshen ", "")
            .replace(Regex("[^a-z0-9]"), "")
    }

    internal fun parseFixturesJson(rawJson: String): List<ExternalFixtureCandidate> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()
            val items = mutableListOf<JSONObject>()

            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { items.add(it) }
            } else {
                val root = JSONObject(trimmed)
                val dataAny = root.opt("data") ?: root
                when (dataAny) {
                    is JSONArray -> {
                        for (i in 0 until dataAny.length()) dataAny.optJSONObject(i)?.let { items.add(it) }
                    }
                    is JSONObject -> {
                        val leaguesArr = dataAny.optJSONArray("leagues")
                        if (leaguesArr != null) {
                            for (i in 0 until leaguesArr.length()) {
                                val leagueObj = leaguesArr.optJSONObject(i) ?: continue
                                val leagueName = leagueObj.optString("name", "")
                                val matchesArr = leagueObj.optJSONArray("matches") ?: continue
                                for (j in 0 until matchesArr.length()) {
                                    matchesArr.optJSONObject(j)?.let { m ->
                                        if (!m.has("leagueName") && leagueName.isNotBlank()) {
                                            m.put("leagueName", leagueName)
                                        }
                                        items.add(m)
                                    }
                                }
                            }
                        } else {
                            val matchesArr = dataAny.optJSONArray("matches")
                                ?: root.optJSONArray("matches")
                            if (matchesArr != null) {
                                for (i in 0 until matchesArr.length()) {
                                    matchesArr.optJSONObject(i)?.let { items.add(it) }
                                }
                            }
                        }
                    }
                }
            }

            items.mapNotNull { obj ->
                val id = obj.optString("id").ifBlank { obj.optLong("id", 0L).takeIf { it > 0 }?.toString().orEmpty() }
                val homeObj = obj.optJSONObject("home") ?: obj.optJSONObject("homeTeam")
                val awayObj = obj.optJSONObject("away") ?: obj.optJSONObject("awayTeam")
                val homeName = homeObj?.optString("name")?.ifBlank { homeObj.optString("longName") }
                    ?: obj.optString("homeName").ifBlank { obj.optString("home_team") }
                val awayName = awayObj?.optString("name")?.ifBlank { awayObj.optString("longName") }
                    ?: obj.optString("awayName").ifBlank { obj.optString("away_team") }
                if (id.isBlank() || homeName.isBlank() || awayName.isBlank()) return@mapNotNull null

                val statusObj = obj.optJSONObject("status")
                val utcTime = statusObj?.optString("utcTime")
                    ?.ifBlank { obj.optString("utcTime") }
                    ?.ifBlank { obj.optString("kickoff") }
                    .orEmpty()
                val kickoffSec = parseIsoToEpochSeconds(utcTime)

                ExternalFixtureCandidate(
                    id = id,
                    homeName = homeName,
                    awayName = awayName,
                    kickoffEpochSeconds = kickoffSec,
                    leagueName = obj.optString("leagueName").ifBlank { obj.optString("league") }
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchFootballMatchesForDate(dateKey: String): List<FootballMatch> = withContext(Dispatchers.IO) {
        val compactDate = dateKey.replace("-", "").trim()
        if (compactDate.length != 8) return@withContext emptyList()
        val raw = executeGet("$baseUrl/api/matches?date=$compactDate") ?: return@withContext emptyList()
        parseFootballMatchesJson(raw, dateKey)
    }

    internal fun parseFootballMatchesJson(rawJson: String, fallbackDateKey: String): List<FootballMatch> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()
            val out = mutableListOf<FootballMatch>()
            val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getDefault()
            }

            fun collectFromMatchesArray(
                arr: JSONArray?,
                leagueName: String,
                leagueId: Int,
                country: String
            ) {
                if (arr == null) return
                val cat = CompetitionCategory.fromLeague(leagueId, leagueName, country)
                if (cat == CompetitionCategory.OTHER && leagueName.isBlank()) return
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    val idStr = m.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                    val homeObj = m.optJSONObject("home") ?: m.optJSONObject("homeTeam") ?: continue
                    val awayObj = m.optJSONObject("away") ?: m.optJSONObject("awayTeam") ?: continue
                    val homeName = homeObj.optString("name").ifBlank { homeObj.optString("longName") }.trim()
                    val awayName = awayObj.optString("name").ifBlank { awayObj.optString("longName") }.trim()
                    if (homeName.isBlank() || awayName.isBlank()) continue

                    val homeId = homeObj.optInt("id", 0)
                    val awayId = awayObj.optInt("id", 0)
                    val statusObj = m.optJSONObject("status")
                    val isCancelled = statusObj?.optBoolean("cancelled", false) == true
                    val isFinished = statusObj?.optBoolean("finished", false) == true
                    val isStarted = statusObj?.optBoolean("started", false) == true
                    val isOngoing = statusObj?.optBoolean("ongoing", false) == true
                    val status = when {
                        isCancelled -> com.example.live.data.models.MatchStatus.POSTPONED
                        isFinished -> com.example.live.data.models.MatchStatus.FINISHED
                        isOngoing || (isStarted && !isFinished) -> com.example.live.data.models.MatchStatus.LIVE
                        else -> com.example.live.data.models.MatchStatus.UPCOMING
                    }

                    val reasonShort = statusObj?.optJSONObject("reason")?.optString("short").orEmpty()
                    val liveMinStr = statusObj?.optJSONObject("liveTime")?.optString("short").orEmpty()
                    val elapsedMin = liveMinStr.filter { it.isDigit() }.toIntOrNull()
                    val statusShort = when (status) {
                        com.example.live.data.models.MatchStatus.FINISHED -> reasonShort.ifBlank { "FT" }
                        com.example.live.data.models.MatchStatus.LIVE -> liveMinStr.ifBlank { "LIVE" }
                        com.example.live.data.models.MatchStatus.POSTPONED -> reasonShort.ifBlank { "PST" }
                        com.example.live.data.models.MatchStatus.UPCOMING -> ""
                    }

                    val scoreStr = statusObj?.optString("scoreStr").orEmpty()
                    val parsedPair = if (scoreStr.contains("-")) {
                        val parts = scoreStr.split("-").mapNotNull { it.trim().toIntOrNull() }
                        if (parts.size == 2) parts[0] to parts[1] else null
                    } else null
                    val homeScore = if (homeObj.has("score") && !homeObj.isNull("score")) {
                        homeObj.optInt("score")
                    } else {
                        parsedPair?.first
                    }
                    val awayScore = if (awayObj.has("score") && !awayObj.isNull("score")) {
                        awayObj.optInt("score")
                    } else {
                        parsedPair?.second
                    }

                    val utcTime = statusObj?.optString("utcTime")
                        ?.ifBlank { m.optString("utcTime") }
                        ?.ifBlank { m.optString("kickoff") }
                        .orEmpty()
                    val kickoffSec = parseIsoToEpochSeconds(utcTime)
                    val dateKey = if (kickoffSec > 0L) {
                        dateFmt.format(Date(kickoffSec * 1000L))
                    } else {
                        fallbackDateKey
                    }

                    val homeLogo = homeObj.optString("logo").takeIf { it.startsWith("http") }
                        ?: if (homeId > 0) "https://images.fotmob.com/image_resources/logo/teamlogo/${homeId}_small.png" else null
                    val awayLogo = awayObj.optString("logo").takeIf { it.startsWith("http") }
                        ?: if (awayId > 0) "https://images.fotmob.com/image_resources/logo/teamlogo/${awayId}_small.png" else null

                    out.add(
                        FootballMatch(
                            id = "fm_$idStr",
                            competitionId = leagueId,
                            competitionName = leagueName.ifBlank { cat.displayName },
                            competitionLogoUrl = null,
                            competitionCountry = country,
                            competitionCategory = cat,
                            homeTeam = com.example.live.data.models.TeamInfo(homeId, homeName, homeLogo),
                            awayTeam = com.example.live.data.models.TeamInfo(awayId, awayName, awayLogo),
                            kickoffEpochSeconds = kickoffSec,
                            dateKey = dateKey,
                            status = status,
                            statusShort = statusShort,
                            elapsedMinutes = elapsedMin,
                            homeScore = if (status == com.example.live.data.models.MatchStatus.UPCOMING) null else homeScore,
                            awayScore = if (status == com.example.live.data.models.MatchStatus.UPCOMING) null else awayScore,
                            leagueSlug = cat.defaultSlug
                        )
                    )
                }
            }

            val root = JSONObject(trimmed)
            val dataObj = root.optJSONObject("data") ?: root
            val leaguesArr = dataObj.optJSONArray("leagues")
            if (leaguesArr != null) {
                for (i in 0 until leaguesArr.length()) {
                    val lObj = leaguesArr.optJSONObject(i) ?: continue
                    val lName = lObj.optString("name", "")
                    val lId = lObj.optInt("primaryId", lObj.optInt("id", 0))
                    val cCode = lObj.optString("ccode", "")
                    collectFromMatchesArray(lObj.optJSONArray("matches"), lName, lId, cCode)
                }
            }
            out.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    internal fun parseMatchDetailJson(rawJson: String, targetMatch: FootballMatch): MatchDetailBundle? {
        return runCatching {
            val rootRaw = JSONObject(rawJson)
            val data = rootRaw.optJSONObject("data") ?: rootRaw

            val general = data.optJSONObject("general")
            val header = data.optJSONObject("header")
            val content = data.optJSONObject("content") ?: data

            val roundLabel = general?.optString("leagueRoundName")?.takeIf { it.isNotBlank() }
                ?: content.optJSONObject("matchFacts")?.optJSONObject("infoBox")
                    ?.optJSONObject("Tournament")?.optString("round")?.takeIf { it.isNotBlank() }

            val infoBox = content.optJSONObject("matchFacts")?.optJSONObject("infoBox")
            val venue = infoBox?.optJSONObject("Stadium")?.optString("name")?.takeIf { it.isNotBlank() }
                ?: infoBox?.optString("stadium")?.takeIf { it.isNotBlank() }
            val referee = infoBox?.optJSONObject("Referee")?.optString("text")?.takeIf { it.isNotBlank() }
                ?: infoBox?.optString("referee")?.takeIf { it.isNotBlank() }
            val rawAttendance = infoBox?.opt("Attendance")?.toString()?.trim()?.takeIf {
                it.isNotBlank() && it != "null" && it != "0"
            }
            val attendance = rawAttendance?.toLongOrNull()?.let {
                java.text.NumberFormat.getIntegerInstance(Locale.US).format(it)
            } ?: rawAttendance

            // Events -> build substitution & event lookup first so lineups stay consistent
            val rawEventsObj = content.optJSONObject("matchFacts")?.optJSONObject("events")
                ?: header?.optJSONObject("events")
            val eventsArray = rawEventsObj?.optJSONArray("events")
                ?: content.optJSONArray("events")
            val events = parseEvents(eventsArray)

            val subInMapHome = HashMap<String, SubEventInfo>()
            val subInMapAway = HashMap<String, SubEventInfo>()
            val subOutMapHome = HashMap<String, SubEventInfo>()
            val subOutMapAway = HashMap<String, SubEventInfo>()
            events.filter { it.type == MatchEventType.SUBSTITUTION }.forEach { ev ->
                val inName = ev.playerName?.trim().orEmpty()
                val outName = ev.assistPlayerName?.trim().orEmpty()
                if (ev.teamSide == TeamSide.HOME) {
                    if (inName.isNotBlank()) subInMapHome[inName.lowercase(Locale.US)] = SubEventInfo(ev.minute, outName)
                    if (outName.isNotBlank()) subOutMapHome[outName.lowercase(Locale.US)] = SubEventInfo(ev.minute, inName)
                } else if (ev.teamSide == TeamSide.AWAY) {
                    if (inName.isNotBlank()) subInMapAway[inName.lowercase(Locale.US)] = SubEventInfo(ev.minute, outName)
                    if (outName.isNotBlank()) subOutMapAway[outName.lowercase(Locale.US)] = SubEventInfo(ev.minute, inName)
                }
            }

            // Lineups
            val lineupRoot = content.optJSONObject("lineup") ?: data.optJSONObject("lineup")
            var homeLineup: TeamLineup? = null
            var awayLineup: TeamLineup? = null
            if (lineupRoot != null) {
                val homeObj = lineupRoot.optJSONObject("homeTeam")
                    ?: lineupRoot.optJSONArray("lineup")?.optJSONObject(0)
                    ?: lineupRoot.optJSONArray("teams")?.optJSONObject(0)
                val awayObj = lineupRoot.optJSONObject("awayTeam")
                    ?: lineupRoot.optJSONArray("lineup")?.optJSONObject(1)
                    ?: lineupRoot.optJSONArray("teams")?.optJSONObject(1)

                homeLineup = homeObj?.let {
                    parseTeamLineup(
                        teamObj = it,
                        fallbackTeamName = targetMatch.homeTeam.name,
                        fallbackTeamLogo = targetMatch.homeTeam.logoUrl,
                        subInMap = subInMapHome,
                        subOutMap = subOutMapHome
                    )
                }
                awayLineup = awayObj?.let {
                    parseTeamLineup(
                        teamObj = it,
                        fallbackTeamName = targetMatch.awayTeam.name,
                        fallbackTeamLogo = targetMatch.awayTeam.logoUrl,
                        subInMap = subInMapAway,
                        subOutMap = subOutMapAway
                    )
                }
            }

            val playerDict = RyzellxApiParsers.parsePlayerStatsDictionary(content)
            val externalHomeId = header?.optJSONArray("teams")?.optJSONObject(0)?.optInt("id", 0)
                ?: general?.optJSONObject("homeTeam")?.optInt("id", 0)
                ?: homeLineup?.teamId
                ?: 0
            val externalAwayId = header?.optJSONArray("teams")?.optJSONObject(1)?.optInt("id", 0)
                ?: general?.optJSONObject("awayTeam")?.optInt("id", 0)
                ?: awayLineup?.teamId
                ?: 0

            val enrichedHome = RyzellxApiParsers.enrichLineupFromDictionary(homeLineup, playerDict)
            val enrichedAway = RyzellxApiParsers.enrichLineupFromDictionary(awayLineup, playerDict)

            val potmObj = content.optJSONObject("matchFacts")?.optJSONObject("playerOfTheMatch")
            val potmId = potmObj?.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" }?.let { "ext_$it" }

            // Stats
            val statsRoot = content.optJSONObject("stats") ?: data.optJSONObject("stats")
            val statsRows = parseStats(statsRoot)

            // Shot Map & Momentum
            val shotMap = RyzellxApiParsers.parseShotMap(data, content, externalHomeId, externalAwayId)
            val momentum = RyzellxApiParsers.parseMomentum(data, content)

            // Embedded league table splits (Overall / Home / Away)
            val tableSplit = RyzellxApiParsers.parseStandingsSplitFromMatch(data, content)

            // Live commentary if provided
            val commentary = mutableListOf<String>()
            val tickerArr = content.optJSONObject("liveticker")?.optJSONArray("teams")
                ?: content.optJSONArray("commentary")
            if (tickerArr != null) {
                for (i in 0 until tickerArr.length()) {
                    val obj = tickerArr.optJSONObject(i)
                    val line = obj?.optString("text")
                        ?.ifBlank { obj.optString("commentary") }
                        ?: tickerArr.optString(i)
                    if (line.isNotBlank() && !line.startsWith("{")) {
                        commentary.add(line)
                    }
                }
            }

            // H2H if provided
            val h2h = parseHeadToHead(content.optJSONObject("h2h"), targetMatch)

            MatchDetailBundle(
                matchId = targetMatch.id,
                roundLabel = roundLabel,
                homeLineup = enrichedHome,
                awayLineup = enrichedAway,
                stats = statsRows,
                events = events,
                liveCommentary = commentary,
                overallStandings = tableSplit.overall,
                homeStandings = tableSplit.home,
                awayStandings = tableSplit.away,
                homeForm = null,
                awayForm = null,
                headToHead = h2h,
                venue = venue,
                referee = referee,
                attendance = attendance,
                shotMap = shotMap,
                momentum = momentum,
                playerOfTheMatchId = potmId
            )
        }.getOrNull()
    }

    private data class SubEventInfo(val minute: String, val pairedPlayer: String)

    private fun parseTeamLineup(
        teamObj: JSONObject,
        fallbackTeamName: String,
        fallbackTeamLogo: String?,
        subInMap: Map<String, SubEventInfo>,
        subOutMap: Map<String, SubEventInfo>
    ): TeamLineup {
        val teamName = teamObj.optString("name").ifBlank { fallbackTeamName }
        val teamId = teamObj.optInt("id", 0)
        val formation = teamObj.optString("formation").takeIf { it.isNotBlank() && it != "null" }
        val coachObj = teamObj.optJSONObject("coach")
        val coachName = coachObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(
                coachObj?.optString("firstName")?.takeIf { it.isNotBlank() },
                coachObj?.optString("lastName")?.takeIf { it.isNotBlank() }
            ).joinToString(" ").takeIf { it.isNotBlank() }
        val coachId = coachObj?.optInt("id", 0)?.takeIf { it > 0 }
        val coachPhotoUrl = coachObj?.optString("imageUrl")?.takeIf { it.startsWith("http") }
            ?: coachId?.let { "https://images.fotmob.com/image_resources/playerimages/$it.png" }

        val starters = mutableListOf<MatchPlayer>()
        var starterSlotCounter = 1
        // FotMob provides starters either as a flat array or nested matrix rows of starters
        val rawStarters = teamObj.optJSONArray("starters") ?: teamObj.optJSONArray("players")
        if (rawStarters != null) {
            for (i in 0 until rawStarters.length()) {
                val elem = rawStarters.opt(i)
                when (elem) {
                    is JSONArray -> {
                        for (j in 0 until elem.length()) {
                            elem.optJSONObject(j)?.let { pObj ->
                                parsePlayerObject(
                                    pObj = pObj,
                                    isStarter = true,
                                    fallbackSlot = starterSlotCounter++,
                                    teamName = teamName,
                                    subInMap = subInMap,
                                    subOutMap = subOutMap
                                )?.let { starters.add(it) }
                            }
                        }
                    }
                    is JSONObject -> {
                        parsePlayerObject(
                            pObj = elem,
                            isStarter = true,
                            fallbackSlot = starterSlotCounter++,
                            teamName = teamName,
                            subInMap = subInMap,
                            subOutMap = subOutMap
                        )?.let { starters.add(it) }
                    }
                }
            }
        }

        val subbedInPlayers = mutableListOf<MatchPlayer>()
        val benchPlayers = mutableListOf<MatchPlayer>()
        val rawBench = teamObj.optJSONArray("bench")
            ?: teamObj.optJSONArray("substitutes")
            ?: teamObj.optJSONArray("subs")
        if (rawBench != null) {
            for (i in 0 until rawBench.length()) {
                val pObj = rawBench.optJSONObject(i) ?: continue
                val parsed = parsePlayerObject(
                    pObj = pObj,
                    isStarter = false,
                    fallbackSlot = null,
                    teamName = teamName,
                    subInMap = subInMap,
                    subOutMap = subOutMap
                ) ?: continue
                if (parsed.subbedIn) {
                    subbedInPlayers.add(parsed)
                } else {
                    benchPlayers.add(parsed)
                }
            }
        }

        // Also inspect unavailability / subbed-on players listed under `subs` if any
        val status = if (starters.isNotEmpty()) {
            LineupConfirmationStatus.CONFIRMED
        } else {
            LineupConfirmationStatus.UNAVAILABLE
        }

        return TeamLineup(
            teamName = teamName,
            teamLogoUrl = fallbackTeamLogo,
            formation = formation,
            coachName = coachName,
            coachPhotoUrl = coachPhotoUrl,
            isProjected = false,
            confirmationStatus = status,
            sourceProvider = null,
            starters = starters,
            subbedInPlayers = subbedInPlayers,
            benchPlayers = benchPlayers,
            teamId = teamId
        )
    }

    private fun parsePlayerObject(
        pObj: JSONObject,
        isStarter: Boolean,
        fallbackSlot: Int?,
        teamName: String,
        subInMap: Map<String, SubEventInfo>,
        subOutMap: Map<String, SubEventInfo>
    ): MatchPlayer? {
        val rawId = pObj.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: ""
        val firstLast = listOfNotNull(
            pObj.optString("firstName").takeIf { it.isNotBlank() },
            pObj.optString("lastName").takeIf { it.isNotBlank() }
        ).joinToString(" ").trim()
        val name = pObj.optString("name").ifBlank { firstLast }
        if (name.isBlank()) return null

        val jersey = pObj.opt("shirtNumber")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: pObj.opt("shirt")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: pObj.optString("jerseyNumber").takeIf { it.isNotBlank() }
            ?: ""

        val pos = mapPositionLabel(
            rawPos = pObj.optString("usualPosition").ifBlank {
                pObj.optString("positionStringShort").ifBlank {
                    pObj.optString("role").ifBlank { pObj.optString("position") }
                }
            },
            positionId = pObj.optInt("positionId", -1).takeIf { it >= 0 }
                ?: pObj.optInt("usualPlayingPositionId", -1),
            slot = fallbackSlot
        )

        val perfObj = pObj.optJSONObject("performance")
        val ratingVal = perfObj?.opt("rating")?.let { if (it is JSONObject) it.opt("num") else it }?.toString()?.toDoubleOrNull()
            ?: pObj.optJSONObject("ratingProps")?.opt("num")?.toString()?.toDoubleOrNull()
            ?: pObj.opt("rating")?.let { if (it is JSONObject) it.opt("num") else it }?.toString()?.toDoubleOrNull()
        val formattedRating = ratingVal
            ?.takeIf { it in 1.0..10.0 }
            ?.let { String.format(Locale.US, "%.1f", it) }

        var goals = 0
        var assists = 0
        var yellowCards = 0
        var redCards = 0
        var subInMin: String? = null
        var subOutMin: String? = null
        var subbedIn = false
        var subbedOut = false

        val perfEvents = perfObj?.optJSONArray("events") ?: pObj.optJSONArray("events")
        if (perfEvents != null) {
            for (i in 0 until perfEvents.length()) {
                val ev = perfEvents.optJSONObject(i) ?: continue
                val type = ev.optString("type").lowercase(Locale.US)
                val evTime = ev.opt("time")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                when {
                    type == "goal" || type == "penalty" -> goals++
                    type == "assist" -> assists++
                    type == "yellowcard" || type == "yellow" -> yellowCards++
                    type == "redcard" || type == "secondyellow" || type == "yellowred" -> redCards++
                    type == "subin" || type == "substitutionin" -> {
                        subbedIn = true
                        if (evTime != null) subInMin = "${evTime.removeSuffix("'")}'"
                    }
                    type == "subout" || type == "substitutionout" -> {
                        subbedOut = true
                        if (evTime != null) subOutMin = "${evTime.removeSuffix("'")}'"
                    }
                }
            }
        }

        val subEvents = perfObj?.optJSONArray("substitutionEvents")
        if (subEvents != null) {
            for (i in 0 until subEvents.length()) {
                val se = subEvents.optJSONObject(i) ?: continue
                val seType = se.optString("type").lowercase(Locale.US)
                val t = se.opt("time")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                if (seType.contains("in") || se.optString("reason") == "subIn") {
                    subbedIn = true
                    if (t != null) subInMin = "${t.removeSuffix("'")}'"
                } else if (seType.contains("out") || se.optString("reason") == "subOut") {
                    subbedOut = true
                    if (t != null) subOutMin = "${t.removeSuffix("'")}'"
                }
            }
        }

        pObj.opt("timeSubbedOn")?.toString()?.takeIf { it.isNotBlank() && it != "null" && it != "0" }?.let { t ->
            subbedIn = true
            if (subInMin == null) subInMin = "${t.removeSuffix("'")}'"
        }
        pObj.opt("timeSubbedOff")?.toString()?.takeIf { it.isNotBlank() && it != "null" && it != "0" }?.let { t ->
            subbedOut = true
            if (subOutMin == null) subOutMin = "${t.removeSuffix("'")}'"
        }

        val playerStatsArr = pObj.optJSONArray("stats")
        if (playerStatsArr != null) {
            for (i in 0 until playerStatsArr.length()) {
                val stObj = playerStatsArr.optJSONObject(i) ?: continue
                val title = stObj.optString("title").lowercase(Locale.US)
                val v = stObj.optInt("value", -1)
                if (v > 0) {
                    if (title == "goals" && goals == 0) goals = v
                    if (title == "assists" && assists == 0) assists = v
                }
            }
        }

        val lowerName = name.lowercase(Locale.US)
        val matchedIn = subInMap[lowerName]
        val matchedOut = subOutMap[lowerName]
        if (!isStarter && matchedIn != null) {
            subbedIn = true
            if (subInMin == null) subInMin = matchedIn.minute
        }
        if (isStarter && matchedOut != null) {
            subbedOut = true
            if (subOutMin == null) subOutMin = matchedOut.minute
        }

        val minutesPlayed = extractMinutesPlayed(pObj) ?: run {
            when {
                isStarter && subbedOut -> subOutMin?.filter { it.isDigit() }?.toIntOrNull()
                !isStarter && subbedIn -> {
                    val onMin = subInMin?.filter { it.isDigit() }?.toIntOrNull()
                    if (onMin != null && onMin in 1..120) (90 - onMin).coerceAtLeast(1) else null
                }
                else -> null
            }
        }

        val replacedName = when {
            subbedIn -> matchedIn?.pairedPlayer?.takeIf { it.isNotBlank() }
            subbedOut -> matchedOut?.pairedPlayer?.takeIf { it.isNotBlank() }
            else -> null
        }

        val layoutObj = pObj.optJSONObject("horizontalLayout") ?: pObj.optJSONObject("verticalLayout")
        val formationPlace = pObj.optInt("formationPlace", 0).takeIf { it in 1..11 }
            ?: layoutObj?.optInt("formationPlace", 0)?.takeIf { it in 1..11 }
            ?: fallbackSlot
        val layoutX = layoutObj?.optDouble("x", Double.NaN)
            ?.takeIf { !it.isNaN() && it in 0.0..1.0 }
            ?.toFloat()
        val layoutY = layoutObj?.optDouble("y", Double.NaN)
            ?.takeIf { !it.isNaN() && it in 0.0..1.0 }
            ?.toFloat()
        val detailedPos = pObj.optString("positionStringShort")
            .ifBlank { pObj.optString("usualPosition") }
            .ifBlank { pObj.optString("role") }
            .takeIf { it.isNotBlank() }

        val explicitPhoto = pObj.optString("imageUrl").takeIf { it.startsWith("http") }

        return MatchPlayer(
            id = if (rawId.isNotBlank()) "ext_$rawId" else "${teamName.take(3)}_$name",
            name = name,
            jerseyNumber = jersey,
            position = pos,
            formationPlace = if (isStarter) formationPlace else null,
            isStarter = isStarter,
            subbedIn = !isStarter && subbedIn,
            subbedOut = isStarter && subbedOut,
            subMinute = if (isStarter) subOutMin else subInMin,
            replacedPlayerName = replacedName,
            goals = goals,
            assists = assists,
            yellowCards = yellowCards,
            redCards = redCards,
            photoUrl = explicitPhoto,
            teamName = teamName,
            rating = formattedRating,
            minutesPlayed = minutesPlayed,
            detailedPosition = detailedPos,
            layoutX = layoutX,
            layoutY = layoutY
        )
    }

    private fun extractMinutesPlayed(pObj: JSONObject): Int? {
        val direct = pObj.optInt("minutesPlayed", -1)
        if (direct in 1..150) return direct

        val statsArr = pObj.optJSONArray("stats") ?: return null
        for (i in 0 until statsArr.length()) {
            val section = statsArr.optJSONObject(i) ?: continue
            val directTitle = section.optString("title").lowercase(Locale.US)
            if (directTitle.contains("minutes played")) {
                val v = section.optInt("value", -1)
                if (v in 1..150) return v
            }
            val subStats = section.optJSONObject("stats")
            if (subStats != null) {
                val minObj = subStats.optJSONObject("Minutes played")
                    ?: subStats.optJSONObject("minutesPlayed")
                val v = minObj?.optJSONObject("stat")?.optInt("value", -1)
                    ?: minObj?.optInt("value", -1)
                if (v != null && v in 1..150) return v
            }
        }
        return null
    }

    private fun parseStats(statsRoot: JSONObject?): List<MatchStatRow> {
        if (statsRoot == null) return emptyList()
        val sections = statsRoot.optJSONObject("Periods")?.optJSONObject("All")?.optJSONArray("stats")
            ?: statsRoot.optJSONArray("stats")
            ?: return emptyList()

        val rows = mutableListOf<MatchStatRow>()
        val seenLabels = HashSet<String>()

        fun processRowObj(item: JSONObject) {
            val rawTitle = item.optString("title").ifBlank { item.optString("key") }.trim()
            if (rawTitle.isBlank()) return
            val vals = item.optJSONArray("stats") ?: return
            if (vals.length() < 2) return
            val homeVal = vals.opt(0)?.toString()?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } ?: return
            val awayVal = vals.opt(1)?.toString()?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } ?: return

            val (canonicalLabel, category) = RyzellxApiParsers.canonicalizeStat(rawTitle) ?: return
            if (!seenLabels.add(canonicalLabel.lowercase(Locale.US))) return

            val (hr, ar) = computeStatRatios(homeVal, awayVal)
            rows.add(
                MatchStatRow(
                    label = canonicalLabel,
                    homeValue = homeVal,
                    awayValue = awayVal,
                    homeRatio = hr,
                    awayRatio = ar,
                    category = category
                )
            )
        }

        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            val innerStats = sec.optJSONArray("stats")
            if (innerStats != null && innerStats.optJSONObject(0) != null) {
                for (j in 0 until innerStats.length()) {
                    innerStats.optJSONObject(j)?.let { processRowObj(it) }
                }
            } else {
                processRowObj(sec)
            }
        }
        return rows
    }

    private fun parseEvents(eventsArray: JSONArray?): List<MatchTimelineEvent> {
        if (eventsArray == null) return emptyList()
        val list = mutableListOf<MatchTimelineEvent>()
        for (i in 0 until eventsArray.length()) {
            val ev = eventsArray.optJSONObject(i) ?: continue
            val rawType = ev.optString("type").lowercase(Locale.US)
            val eventType = when {
                rawType.contains("goal") || rawType == "penalty" -> MatchEventType.GOAL
                rawType.contains("sub") -> MatchEventType.SUBSTITUTION
                rawType == "card" -> {
                    val card = ev.optString("card").lowercase(Locale.US)
                    if (card.contains("red")) MatchEventType.RED_CARD else MatchEventType.YELLOW_CARD
                }
                rawType.contains("var") -> MatchEventType.VAR
                else -> continue
            }

            val baseTime = ev.opt("time")?.toString()?.takeIf { it != "null" && it.isNotBlank() } ?: "0"
            val addedTime = ev.opt("overloadTime")?.toString()?.takeIf { it != "null" && it.isNotBlank() && it != "0" }
            val minute = if (addedTime != null) "${baseTime}+${addedTime}'" else "${baseTime.removeSuffix("'")}'"

            val isHome = ev.optBoolean("isHome", true)
            val side = if (ev.has("isHome")) {
                if (isHome) TeamSide.HOME else TeamSide.AWAY
            } else {
                TeamSide.NEUTRAL
            }

            if (eventType == MatchEventType.SUBSTITUTION) {
                val swap = ev.optJSONArray("swap")
                val playerIn = swap?.optJSONObject(0)?.optString("name")
                    ?.ifBlank { ev.optString("playerIn") }
                    ?.ifBlank { ev.optJSONObject("player")?.optString("name") }
                    .orEmpty()
                val playerOut = swap?.optJSONObject(1)?.optString("name")
                    ?.ifBlank { ev.optString("playerOut") }
                    .orEmpty()
                if (playerIn.isBlank() && playerOut.isBlank()) continue
                list.add(
                    MatchTimelineEvent(
                        minute = minute,
                        type = MatchEventType.SUBSTITUTION,
                        teamSide = side,
                        title = playerIn.ifBlank { "Substitution" },
                        subtitle = if (playerOut.isNotBlank()) "Replaced $playerOut" else "Substitution",
                        playerName = playerIn.ifBlank { null },
                        assistPlayerName = playerOut.ifBlank { null }
                    )
                )
            } else {
                val pObj = ev.optJSONObject("player")
                val playerName = pObj?.optString("name")?.ifBlank { ev.optString("nameStr") }
                    ?: ev.optString("nameStr").ifBlank { ev.optString("playerName") }
                val assist = ev.optString("assistInput").ifBlank { ev.optString("assistStr") }
                    .takeIf { it.isNotBlank() && it != "null" }
                val ownGoal = ev.optBoolean("ownGoal", false)
                val isPen = ev.optString("goalDescription").contains("penalty", ignoreCase = true) || rawType == "penalty"
                val title = when {
                    eventType == MatchEventType.GOAL && ownGoal -> "${playerName.ifBlank { "Own Goal" }} (OG)"
                    eventType == MatchEventType.GOAL && isPen -> "${playerName.ifBlank { "Goal" }} (Pen)"
                    playerName.isNotBlank() -> playerName
                    else -> eventType.name.replace('_', ' ')
                }
                val subtitle = when (eventType) {
                    MatchEventType.GOAL -> assist?.let { "Assist: $it" } ?: "Goal"
                    MatchEventType.YELLOW_CARD -> "Yellow Card"
                    MatchEventType.RED_CARD -> "Red Card"
                    MatchEventType.VAR -> ev.optString("VARResult").ifBlank { "VAR Check" }
                    else -> null
                }
                list.add(
                    MatchTimelineEvent(
                        minute = minute,
                        type = eventType,
                        teamSide = side,
                        title = title,
                        subtitle = subtitle,
                        playerName = playerName.ifBlank { null },
                        assistPlayerName = assist
                    )
                )
            }
        }
        return list
    }

    private fun parseHeadToHead(h2hObj: JSONObject?, match: FootballMatch): HeadToHeadSummary? {
        if (h2hObj == null) return null
        val summary = h2hObj.optJSONArray("summary") ?: return null
        if (summary.length() < 3) return null
        val homeWins = summary.optInt(0, 0)
        val draws = summary.optInt(1, 0)
        val awayWins = summary.optInt(2, 0)

        val meetings = mutableListOf<RecentFormMatch>()
        val matchesArr = h2hObj.optJSONArray("matches")
        if (matchesArr != null) {
            for (i in 0 until minOf(matchesArr.length(), 6)) {
                val m = matchesArr.optJSONObject(i) ?: continue
                val statusObj = m.optJSONObject("status")
                val scoreStr = statusObj?.optString("scoreStr")?.takeIf { it.isNotBlank() } ?: continue
                val hName = m.optJSONObject("home")?.optString("name").orEmpty()
                val res = when {
                    scoreStr.contains("-") -> {
                        val parts = scoreStr.split("-").mapNotNull { it.trim().toIntOrNull() }
                        if (parts.size == 2) {
                            when {
                                parts[0] > parts[1] -> "W"
                                parts[0] < parts[1] -> "L"
                                else -> "D"
                            }
                        } else "D"
                    }
                    else -> "D"
                }
                meetings.add(
                    RecentFormMatch(
                        opponentName = match.awayTeam.name,
                        scoreLabel = scoreStr,
                        result = res,
                        isHome = hName.contains(match.homeTeam.name.take(5), ignoreCase = true)
                    )
                )
            }
        }
        return HeadToHeadSummary(
            homeWins = homeWins,
            draws = draws,
            awayWins = awayWins,
            recentMeetings = meetings
        )
    }

    private fun computeStatRatios(homeVal: String, awayVal: String): Pair<Float, Float> {
        val hNum = Regex("([0-9]+(?:\\.[0-9]+)?)").find(homeVal)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
        val aNum = Regex("([0-9]+(?:\\.[0-9]+)?)").find(awayVal)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
        val total = hNum + aNum
        return if (total > 0f) {
            (hNum / total).coerceIn(0.05f, 0.95f) to (aNum / total).coerceIn(0.05f, 0.95f)
        } else {
            0.5f to 0.5f
        }
    }

    private fun mapPositionLabel(rawPos: String, positionId: Int, slot: Int?): String {
        val upper = rawPos.trim().uppercase(Locale.US)
        return when {
            upper in setOf("GK", "GOALKEEPER") || positionId == 11 -> "GK"
            upper.contains("DEF") || upper in setOf("CB", "LB", "RB", "LWB", "RWB", "DF") || positionId in 32..38 -> "DEF"
            upper.contains("MID") || upper in setOf("CM", "CDM", "CAM", "LM", "RM", "MF") || positionId in 62..78 -> "MID"
            upper.contains("FWD") || upper.contains("STR") || upper.contains("WING") ||
                upper in setOf("ST", "CF", "LW", "RW", "FW") || positionId >= 80 -> "FWD"
            slot == 1 -> "GK"
            slot != null && slot <= 5 -> "DEF"
            slot != null && slot <= 8 -> "MID"
            slot != null -> "FWD"
            else -> "MID"
        }
    }

    private fun hasMeaningfulDetail(bundle: MatchDetailBundle?): Boolean {
        if (bundle == null) return false
        return (bundle.homeLineup?.starters?.isNotEmpty() == true) ||
            (bundle.awayLineup?.starters?.isNotEmpty() == true) ||
            bundle.stats.isNotEmpty() ||
            bundle.shotMap.isNotEmpty() ||
            bundle.momentum.isNotEmpty() ||
            bundle.overallStandings.isNotEmpty() ||
            bundle.homeStandings.isNotEmpty() ||
            bundle.awayStandings.isNotEmpty() ||
            bundle.events.isNotEmpty() ||
            !bundle.referee.isNullOrBlank() ||
            !bundle.venue.isNullOrBlank()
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
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BeyondFootball/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
