package com.example.live.data.api

import com.example.BeyondApplication
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.SupabaseConfig
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballFreshnessInfo
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LeagueCatalogItem
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.repositories.NowNextEpg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class SupabaseChannelSearchResult(
    val channels: List<LiveChannelWithServerEpg>,
    val totalCount: Int
)

data class LiveChannelWithServerEpg(
    val channel: com.example.live.data.models.LiveChannel,
    val nowNextEpg: NowNextEpg?
)

data class SupabaseDirectoryStats(
    val totalActive: Int,
    val priorityCount: Int,
    val remoteOverflowCount: Int,
    val workingCount: Int,
    val lastUpdatedAt: String? = null
)

data class SupabaseMatchDetailPayload(
    val summaryJson: String,
    val plays: List<LivescorePlaySignal>,
    val lastSyncedAt: String? = null
)

/**
 * Lightweight PostgREST / Edge Function client for the hybrid Supabase backend.
 * Reads pre-aggregated priority channels, paginated public IPTV directory (~24k overflow),
 * server-processed Now/Next EPG metadata, and shared football fixtures/standings/details.
 * Never uploads personal Xtream/M3U credentials and never proxies video playback.
 */
class SupabaseRestClient(
    private val configProvider: () -> SupabaseConfig,
    private val client: OkHttpClient = defaultClient,
    private val livescoreParser: LivescoreFootballProvider = LivescoreFootballProvider()
) {
    constructor(
        credentialVault: LiveCredentialVault,
        client: OkHttpClient = defaultClient
    ) : this(
        configProvider = { credentialVault.getSupabaseConfig() },
        client = client
    )

    companion object {
        const val SUPABASE_PRIORITY_PROVIDER_ID = "prov_supabase_priority_iptv"
        const val SUPABASE_PRIORITY_PROVIDER_NAME = "Beyond Hybrid Priority TV"
        const val SUPABASE_REMOTE_PROVIDER_ID = "prov_supabase_directory"

        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val defaultClient: OkHttpClient by lazy {
            BeyondApplication.httpClient(connectTimeoutSec = 10L, readTimeoutSec = 20L)
        }
    }

    fun isConfigured(): Boolean {
        val cfg = configProvider()
        return cfg.baseUrl.isNotBlank() && cfg.anonKey.isNotBlank()
    }

    suspend fun fetchPriorityChannels(limit: Int = 450): Result<SupabaseChannelSearchResult> {
        return queryChannelsRpc(
            query = "",
            category = "All",
            region = "All Regions",
            language = "All Languages",
            onlyPriority = true,
            excludePriority = false,
            limit = limit.coerceIn(1, 500),
            offset = 0,
            providerId = SUPABASE_PRIORITY_PROVIDER_ID
        )
    }

    suspend fun searchRemoteChannels(
        query: String = "",
        category: String = "All",
        region: String = "All Regions",
        language: String = "All Languages",
        excludePriority: Boolean = true,
        limit: Int = 40,
        offset: Int = 0
    ): Result<SupabaseChannelSearchResult> {
        return queryChannelsRpc(
            query = query,
            category = category,
            region = region,
            language = language,
            onlyPriority = false,
            excludePriority = excludePriority,
            limit = limit.coerceIn(1, 200),
            offset = offset.coerceAtLeast(0),
            providerId = SUPABASE_REMOTE_PROVIDER_ID
        )
    }

    private suspend fun queryChannelsRpc(
        query: String,
        category: String,
        region: String,
        language: String,
        onlyPriority: Boolean,
        excludePriority: Boolean,
        limit: Int,
        offset: Int,
        providerId: String
    ): Result<SupabaseChannelSearchResult> = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
        }

        try {
            val rpcUrl = "${cfg.baseUrl}/rest/v1/rpc/search_iptv_channels"
            val payload = JSONObject().apply {
                put("p_query", query.trim())
                put("p_category", category.trim().ifBlank { "All" })
                put("p_region", region.trim().ifBlank { "All Regions" })
                put("p_language", language.trim().ifBlank { "All Languages" })
                put("p_only_priority", onlyPriority)
                put("p_exclude_priority", excludePriority)
                put("p_limit", limit)
                put("p_offset", offset)
            }.toString()

            val req = baseRequestBuilder(rpcUrl, cfg)
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 404) {
                    return@withContext queryChannelsPostgrestTableFallback(
                        cfg = cfg,
                        query = query,
                        category = category,
                        region = region,
                        language = language,
                        onlyPriority = onlyPriority,
                        excludePriority = excludePriority,
                        limit = limit,
                        offset = offset,
                        providerId = providerId
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Supabase RPC HTTP ${resp.code}: $raw"))
                }
                val arr = JSONArray(raw.ifBlank { "[]" })
                val items = ArrayList<LiveChannelWithServerEpg>(arr.length())
                var totalCount = 0

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (totalCount == 0 && obj.has("total_matches")) {
                        totalCount = obj.optInt("total_matches", 0)
                    }
                    items.add(parseChannelRow(obj, providerId))
                }
                if (totalCount == 0) totalCount = items.size
                Result.success(SupabaseChannelSearchResult(channels = items, totalCount = totalCount))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun queryChannelsPostgrestTableFallback(
        cfg: SupabaseConfig,
        query: String,
        category: String,
        region: String,
        language: String,
        onlyPriority: Boolean,
        excludePriority: Boolean,
        limit: Int,
        offset: Int,
        providerId: String
    ): Result<SupabaseChannelSearchResult> {
        val baseParsed = "${cfg.baseUrl}/rest/v1/public_iptv_channels".toHttpUrlOrNull()
            ?: return Result.failure(IllegalStateException("Invalid Supabase URL"))
        val urlBuilder = baseParsed.newBuilder()
            .addQueryParameter("select", "*")
            .addQueryParameter("is_active", "eq.true")
            .addQueryParameter("playback_status", "neq.UNSUPPORTED")
            .addQueryParameter("order", "is_priority.desc,priority_rank.asc,name.asc")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())

        if (onlyPriority) {
            urlBuilder.addQueryParameter("is_priority", "eq.true")
        } else if (excludePriority) {
            urlBuilder.addQueryParameter("is_priority", "eq.false")
        }

        val orClauses = mutableListOf<String>()

        val cat = category.trim()
        when {
            cat.equals("Arabic Sports", ignoreCase = true) -> {
                urlBuilder.addQueryParameter("is_arabic", "eq.true")
                orClauses.add("(is_sports.eq.true,is_football.eq.true)")
            }
            cat.equals("International Sports", ignoreCase = true) -> {
                urlBuilder.addQueryParameter("is_arabic", "eq.false")
                orClauses.add("(is_sports.eq.true,is_football.eq.true)")
            }
            cat.equals("Working", ignoreCase = true) -> {
                urlBuilder.addQueryParameter("playback_status", "eq.WORKING")
            }
            cat.equals("Unavailable", ignoreCase = true) -> {
                urlBuilder.addQueryParameter("playback_status", "eq.UNAVAILABLE")
            }
            cat.equals("Football", ignoreCase = true) -> {
                urlBuilder.addQueryParameter("is_football", "eq.true")
            }
            cat.equals("Sports", ignoreCase = true) -> {
                orClauses.add("(is_sports.eq.true,is_football.eq.true)")
            }
            cat.isNotBlank() && !cat.equals("All", ignoreCase = true) -> {
                urlBuilder.addQueryParameter("category", "ilike.$cat")
            }
        }

        val reg = region.trim()
        if (reg.isNotBlank() && !reg.equals("All Regions", ignoreCase = true)) {
            orClauses.add("(country_region.ilike.$reg,country_name.ilike.$reg)")
        }

        val lang = language.trim()
        if (lang.isNotBlank() && !lang.equals("All Languages", ignoreCase = true)) {
            if (lang.equals("Arabic", ignoreCase = true)) {
                orClauses.add("(is_arabic.eq.true,language_code.ilike.ara)")
            } else {
                orClauses.add("(language_name.ilike.$lang,language_code.ilike.$lang)")
            }
        }

        val q = query.trim()
            .replace("*", "")
            .replace(",", " ")
            .replace("(", "")
            .replace(")", "")
            .replace(";", "")
        if (q.isNotBlank()) {
            orClauses.add(
                "(name.ilike.*$q*,original_name.ilike.*$q*,category.ilike.*$q*,country_name.ilike.*$q*,tvg_id.ilike.*$q*)"
            )
        }

        when {
            orClauses.size == 1 -> urlBuilder.addQueryParameter("or", orClauses.first())
            orClauses.size > 1 -> urlBuilder.addQueryParameter(
                "and",
                "(${orClauses.joinToString(",") { "or$it" }})"
            )
        }

        val req = baseRequestBuilder(urlBuilder.build().toString(), cfg)
            .header("Prefer", "count=exact")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return Result.failure(IllegalStateException("Supabase table HTTP ${resp.code}: $raw"))
            }
            val arr = JSONArray(raw.ifBlank { "[]" })
            val items = ArrayList<LiveChannelWithServerEpg>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                items.add(parseChannelRow(obj, providerId))
            }
            val parsedTotal = parseContentRangeTotal(resp.header("Content-Range")) ?: (offset + items.size)
            return Result.success(SupabaseChannelSearchResult(channels = items, totalCount = parsedTotal))
        }
    }

    private fun parseContentRangeTotal(header: String?): Int? {
        if (header.isNullOrBlank()) return null
        val totalPart = header.substringAfter('/', "").trim()
        return totalPart.toIntOrNull()
    }

    suspend fun fetchDirectoryStats(): Result<SupabaseDirectoryStats> = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
        }
        try {
            val url = "${cfg.baseUrl}/rest/v1/rpc/get_iptv_directory_stats"
            val req = baseRequestBuilder(url, cfg)
                .post("{}".toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 404) {
                    val countReq = baseRequestBuilder(
                        "${cfg.baseUrl}/rest/v1/public_iptv_channels?select=id&is_active=eq.true&playback_status=neq.UNSUPPORTED&limit=1",
                        cfg
                    ).header("Prefer", "count=exact").get().build()
                    client.newCall(countReq).execute().use { countResp ->
                        if (!countResp.isSuccessful) {
                            return@withContext Result.failure(IllegalStateException("Stats fallback HTTP ${countResp.code}"))
                        }
                        val total = parseContentRangeTotal(countResp.header("Content-Range")) ?: 0
                        return@withContext Result.success(
                            SupabaseDirectoryStats(
                                totalActive = total,
                                priorityCount = 0,
                                remoteOverflowCount = total,
                                workingCount = 0,
                                lastUpdatedAt = null
                            )
                        )
                    }
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Stats HTTP ${resp.code}"))
                }
                val arr = JSONArray(raw.ifBlank { "[]" })
                val obj = arr.optJSONObject(0) ?: JSONObject()
                Result.success(
                    SupabaseDirectoryStats(
                        totalActive = obj.optInt("total_active", 0),
                        priorityCount = obj.optInt("priority_count", 0),
                        remoteOverflowCount = obj.optInt("remote_overflow_count", 0),
                        workingCount = obj.optInt("working_count", 0),
                        lastUpdatedAt = obj.optString("last_updated_at").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchFootballMeta(): Result<FootballFreshnessInfo> = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
        try {
            val url = "${cfg.baseUrl}/rest/v1/football_sync_meta?id=eq.soccer&select=*&limit=1"
            client.newCall(baseRequestBuilder(url, cfg).get().build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Meta HTTP ${resp.code}"))
                val arr = JSONArray(raw.ifBlank { "[]" })
                val obj = arr.optJSONObject(0)
                    ?: return@withContext Result.failure(IllegalStateException("No football meta row yet"))
                Result.success(
                    FootballFreshnessInfo(
                        sourceName = "Live Schedule",
                        sourceRepoUrl = obj.optString("source_repo_url", LivescoreFootballProvider.REPO_URL),
                        lastSuccessfulSyncAt = obj.optString("last_successful_sync_at").takeIf { it.isNotBlank() && it != "null" },
                        generatedAt = obj.optString("generated_at").takeIf { it.isNotBlank() && it != "null" },
                        competitionsCount = obj.optInt("competitions_count", 0),
                        activeClubCompetitions = obj.optInt("active_club_competitions", 0),
                        activeInternationalCompetitions = obj.optInt("active_international_competitions", 0),
                        matchesCount = obj.optInt("matches_count", 0),
                        upstreamCallsDuringRequest = false
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchLeagues(): Result<List<LeagueCatalogItem>> = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
        try {
            val url = "${cfg.baseUrl}/rest/v1/football_leagues?active=eq.true&select=*&order=name.asc"
            client.newCall(baseRequestBuilder(url, cfg).get().build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Leagues HTTP ${resp.code}"))
                val arr = JSONArray(raw.ifBlank { "[]" })
                val list = ArrayList<LeagueCatalogItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val slug = obj.optString("slug")
                    if (slug.isBlank()) continue
                    list.add(
                        LeagueCatalogItem(
                            slug = slug,
                            id = obj.optString("league_id"),
                            name = obj.optString("name", slug),
                            abbreviation = obj.optString("abbreviation").ifBlank { obj.optString("name", slug) },
                            country = obj.optString("country"),
                            kind = obj.optString("kind", "club"),
                            logoUrl = obj.optString("logo_url").takeIf { it.isNotBlank() && it != "null" },
                            seasonYear = obj.optInt("season_year").takeIf { !obj.isNull("season_year") && it > 0 },
                            active = obj.optBoolean("active", true),
                            lastSyncedAt = obj.optString("last_synced_at").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchFixturesInRange(fromDateKey: String, toDateKey: String): Result<List<FootballMatch>> =
        withContext(Dispatchers.IO) {
            val cfg = configProvider()
            if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
            try {
                val url = "${cfg.baseUrl}/rest/v1/football_fixtures".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("date_key", "gte.$fromDateKey")
                    .addQueryParameter("date_key", "lte.$toDateKey")
                    .addQueryParameter("select", "*")
                    .addQueryParameter("order", "kickoff_epoch_seconds.asc")
                    .addQueryParameter("limit", "500")
                    .build()
                    .toString()
                executeFixturesQuery(url, cfg)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun fetchLiveFixtures(): Result<List<FootballMatch>> = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
        try {
            val url = "${cfg.baseUrl}/rest/v1/football_fixtures?status=eq.LIVE&select=*&order=kickoff_epoch_seconds.asc&limit=100"
            executeFixturesQuery(url, cfg)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchStandings(leagueSlug: String): Result<LivescoreApiPayload<LivescoreStandingsResult>?> =
        withContext(Dispatchers.IO) {
            val cfg = configProvider()
            if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
            try {
                val url = "${cfg.baseUrl}/rest/v1/football_standings".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("league_slug", "eq.$leagueSlug")
                    .addQueryParameter("select", "*")
                    .addQueryParameter("limit", "1")
                    .build()
                    .toString()
                client.newCall(baseRequestBuilder(url, cfg).get().build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Standings HTTP ${resp.code}"))
                    val arr = JSONArray(raw.ifBlank { "[]" })
                    val row = arr.optJSONObject(0) ?: return@withContext Result.success(null)
                    val rawJson = row.opt("raw_json")?.toString()
                        ?: row.opt("rows_json")?.toString()
                        ?: return@withContext Result.success(null)
                    val parsed = livescoreParser.parseStandingsJson(rawJson)
                    val syncedAt = row.optString("last_synced_at").takeIf { it.isNotBlank() && it != "null" }
                    Result.success(
                        LivescoreApiPayload(
                            data = parsed.copy(lastSyncedAt = syncedAt ?: parsed.lastSyncedAt),
                            rawJson = rawJson,
                            lastSyncedAt = syncedAt ?: parsed.lastSyncedAt
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun fetchMatchDetail(
        matchId: String,
        leagueSlug: String,
        rawEventId: String,
        isLive: Boolean,
        forceRefresh: Boolean = false
    ): Result<SupabaseMatchDetailPayload?> = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))

        // 1. Check cached table row first
        if (!forceRefresh) {
            try {
                val url = "${cfg.baseUrl}/rest/v1/football_match_details".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("match_id", "eq.$matchId")
                    .addQueryParameter("select", "*")
                    .addQueryParameter("limit", "1")
                    .build()
                    .toString()
                client.newCall(baseRequestBuilder(url, cfg).get().build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONArray(resp.body?.string().orEmpty().ifBlank { "[]" })
                        val row = arr.optJSONObject(0)
                        if (row != null && !isLive) {
                            val summaryJson = row.opt("summary_json")?.toString().orEmpty()
                            val playsJson = row.opt("plays_json")?.toString().orEmpty()
                            if (summaryJson.isNotBlank() && summaryJson != "{}") {
                                val plays = if (playsJson.isNotBlank()) livescoreParser.parsePlaysJson(playsJson) else emptyList()
                                return@withContext Result.success(
                                    SupabaseMatchDetailPayload(
                                        summaryJson = summaryJson,
                                        plays = plays,
                                        lastSyncedAt = row.optString("last_synced_at").takeIf { it.isNotBlank() && it != "null" }
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Fall through to Edge Function
            }
        }

        // 2. Call read-through Edge Function (shared server cache across all users)
        try {
            val fnUrl = "${cfg.baseUrl}/functions/v1/get-match-detail".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("match_id", matchId)
                .addQueryParameter("league_slug", leagueSlug)
                .addQueryParameter("raw_event_id", rawEventId)
                .apply { if (forceRefresh) addQueryParameter("force", "true") }
                .build()
                .toString()
            client.newCall(baseRequestBuilder(fnUrl, cfg).get().build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Match detail HTTP ${resp.code}"))
                val detail = JSONObject(raw).optJSONObject("detail") ?: return@withContext Result.success(null)
                val summaryJson = detail.opt("summary_json")?.toString().orEmpty()
                val playsJson = detail.opt("plays_json")?.toString().orEmpty()
                if (summaryJson.isBlank()) return@withContext Result.success(null)
                val plays = if (playsJson.isNotBlank()) livescoreParser.parsePlaysJson(playsJson) else emptyList()
                Result.success(
                    SupabaseMatchDetailPayload(
                        summaryJson = summaryJson,
                        plays = plays,
                        lastSyncedAt = detail.optString("last_synced_at").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchClubDetailJson(leagueSlug: String, teamId: Int): Result<String?> = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
        try {
            val clubKey = "${leagueSlug}_$teamId"
            val url = "${cfg.baseUrl}/rest/v1/football_clubs".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("club_key", "eq.$clubKey")
                .addQueryParameter("select", "club_detail_json")
                .addQueryParameter("limit", "1")
                .build()
                .toString()
            client.newCall(baseRequestBuilder(url, cfg).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Club HTTP ${resp.code}"))
                val arr = JSONArray(resp.body?.string().orEmpty().ifBlank { "[]" })
                val raw = arr.optJSONObject(0)?.opt("club_detail_json")?.toString()
                Result.success(raw?.takeIf { it.isNotBlank() && it != "{}" })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun executeFixturesQuery(url: String, cfg: SupabaseConfig): Result<List<FootballMatch>> {
        client.newCall(baseRequestBuilder(url, cfg).get().build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return Result.failure(IllegalStateException("Fixtures HTTP ${resp.code}"))
            }
            val arr = JSONArray(raw.ifBlank { "[]" })
            val matches = ArrayList<FootballMatch>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseFixtureRow(obj)?.let(matches::add)
            }
            return Result.success(matches)
        }
    }

    private fun parseFixtureRow(obj: JSONObject): FootballMatch? {
        val id = obj.optString("id")
        if (id.isBlank()) return null
        val slug = obj.optString("league_slug").takeIf { it.isNotBlank() && it != "null" }
        val compCategory = runCatching {
            CompetitionCategory.valueOf(obj.optString("competition_category"))
        }.getOrElse {
            CompetitionCategory.fromSlug(
                slug.orEmpty(),
                obj.optString("competition_name"),
                obj.optString("competition_country")
            )
        }
        return FootballMatch(
            id = id,
            competitionId = obj.optInt("competition_id", 0),
            competitionName = obj.optString("competition_name", compCategory.displayName),
            competitionLogoUrl = obj.optString("competition_logo_url").takeIf { it.isNotBlank() && it != "null" },
            competitionCountry = obj.optString("competition_country"),
            competitionCategory = compCategory,
            homeTeam = TeamInfo(
                id = obj.optInt("home_team_id", 0),
                name = obj.optString("home_team_name", "Home"),
                logoUrl = obj.optString("home_team_logo_url").takeIf { it.isNotBlank() && it != "null" }
            ),
            awayTeam = TeamInfo(
                id = obj.optInt("away_team_id", 0),
                name = obj.optString("away_team_name", "Away"),
                logoUrl = obj.optString("away_team_logo_url").takeIf { it.isNotBlank() && it != "null" }
            ),
            kickoffEpochSeconds = obj.optLong("kickoff_epoch_seconds", 0L),
            dateKey = obj.optString("date_key"),
            status = runCatching { MatchStatus.valueOf(obj.optString("status")) }
                .getOrDefault(MatchStatus.UPCOMING),
            statusShort = obj.optString("status_short"),
            elapsedMinutes = obj.optInt("elapsed_minutes").takeIf { !obj.isNull("elapsed_minutes") && it > 0 },
            homeScore = if (obj.isNull("home_score")) null else obj.optInt("home_score"),
            awayScore = if (obj.isNull("away_score")) null else obj.optInt("away_score"),
            venueName = obj.optString("venue_name").takeIf { it.isNotBlank() && it != "null" },
            leagueSlug = slug
        )
    }

    private fun parseChannelRow(obj: JSONObject, providerId: String): LiveChannelWithServerEpg {
        val headersObj = obj.optJSONObject("headers_json")
        val headersMap = if (headersObj != null) {
            buildMap {
                headersObj.keys().forEach { k -> put(k, headersObj.optString(k)) }
            }
        } else {
            emptyMap()
        }
        val channelId = obj.optString("id")
        val channelName = obj.optString("name", "Live TV")
        val channel = com.example.live.data.models.LiveChannel(
            id = channelId,
            providerId = providerId,
            name = channelName,
            originalName = obj.optString("original_name").takeIf { it.isNotBlank() && it != "null" },
            logoUrl = obj.optString("logo_url").takeIf { it.isNotBlank() && it != "null" },
            streamUrl = obj.optString("stream_url"),
            category = obj.optString("category", "Entertainment"),
            countryCode = obj.optString("country_code").takeIf { it.isNotBlank() && it != "null" },
            countryName = obj.optString("country_name").takeIf { it.isNotBlank() && it != "null" },
            languageCode = obj.optString("language_code").takeIf { it.isNotBlank() && it != "null" },
            languageName = obj.optString("language_name").takeIf { it.isNotBlank() && it != "null" },
            streamFormat = obj.optString("stream_format", "HLS"),
            sourceRepo = obj.optString("source_repo", "Supabase Directory"),
            verifiedCompetitions = obj.optString("verified_competitions").takeIf { it.isNotBlank() && it != "null" },
            playbackStatus = obj.optString("playback_status", ArabicSportsCatalog.STATUS_UNVERIFIED),
            lastHealthCheckMs = obj.optLong("last_health_check_epoch_ms", 0L),
            latencyMs = obj.optLong("latency_ms", 0L),
            isArabic = obj.optBoolean("is_arabic", false),
            tvgId = obj.optString("tvg_id").takeIf { it.isNotBlank() && it != "null" },
            isSports = obj.optBoolean("is_sports", false),
            isFootball = obj.optBoolean("is_football", false),
            isFavorite = false,
            userAgent = obj.optString("user_agent").takeIf { it.isNotBlank() && it != "null" },
            referer = obj.optString("referer").takeIf { it.isNotBlank() && it != "null" },
            headers = headersMap
        )

        val nowTitle = obj.optString("now_playing_title").takeIf { it.isNotBlank() && it != "null" }
        val nextTitle = obj.optString("next_up_title").takeIf { it.isNotBlank() && it != "null" }
        val epgId = channel.tvgId ?: obj.optString("canonical_key", channelId)
        val nowEntity = nowTitle?.let {
            val startMs = obj.optLong("now_playing_start_epoch_ms", System.currentTimeMillis() - 1800_000L)
            val endMs = obj.optLong("now_playing_end_epoch_ms", System.currentTimeMillis() + 1800_000L)
            EpgProgrammeEntity(
                id = "sb_now_${channelId}_$startMs",
                channelEpgId = epgId,
                channelDisplayName = channelName,
                title = it,
                startEpochMs = startMs,
                endEpochMs = endMs,
                isFootballMatch = channel.isFootball
            )
        }
        val nextEntity = nextTitle?.let {
            val startMs = obj.optLong("next_up_start_epoch_ms", System.currentTimeMillis() + 1800_000L)
            EpgProgrammeEntity(
                id = "sb_next_${channelId}_$startMs",
                channelEpgId = epgId,
                channelDisplayName = channelName,
                title = it,
                startEpochMs = startMs,
                endEpochMs = startMs + 3600_000L,
                isFootballMatch = channel.isFootball
            )
        }
        val nowNext = if (nowEntity != null || nextEntity != null || !channel.verifiedCompetitions.isNullOrBlank()) {
            NowNextEpg(
                nowPlaying = nowEntity,
                nextUp = nextEntity,
                upcomingSchedule = listOfNotNull(nextEntity),
                verifiedCompetitions = channel.verifiedCompetitions
            )
        } else {
            null
        }
        return LiveChannelWithServerEpg(channel = channel, nowNextEpg = nowNext)
    }

    private fun baseRequestBuilder(url: String, cfg: SupabaseConfig): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("apikey", cfg.cleanAnonKey)
            .header("Accept", "application/json")
        if (cfg.isJwtKey) {
            builder.header("Authorization", "Bearer ${cfg.cleanAnonKey}")
        }
        return builder
    }
}
