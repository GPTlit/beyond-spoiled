package com.example.live.data.repositories

import com.example.live.data.api.FootballApiResult
import com.example.live.data.api.FootballRateLimitStatus
import com.example.live.data.api.FotMobLiveApiProvider
import com.example.live.data.api.HighlightlyFootballProvider
import com.example.live.data.api.LivescoreClubSummaryItem
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.LivescorePlaySignal
import com.example.live.data.api.LivescoreStandingsResult
import com.example.live.data.api.OneXApiStreamingProvider
import com.example.live.data.api.RyzellxApiParsers
import com.example.live.data.api.RyzellxStandingsSplit
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.api.TimonFootballApiProvider
import com.example.live.data.api.YouTubeHighlightsProvider
import com.example.live.data.database.CachedFixtureDao
import com.example.live.data.database.CachedFixtureEntity
import com.example.live.data.database.CachedFootballPayloadEntity
import com.example.live.data.database.FootballCacheDao
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.models.CalendarDaySlot
import com.example.live.data.models.ClubOverviewBundle
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.CompetitionOverviewBundle
import com.example.live.data.models.FootballFreshnessInfo
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LeagueCatalogItem
import com.example.live.data.models.MatchDateFilter
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamStandingRow
import com.example.live.data.models.UpcomingRangeFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

class FootballRepository(
    private val fixtureDao: CachedFixtureDao,
    private val footballCacheDao: FootballCacheDao,
    private val credentialVault: LiveCredentialVault,
    private val provider: LivescoreFootballProvider = LivescoreFootballProvider(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val supabaseClient: SupabaseRestClient = SupabaseRestClient(credentialVault),
    private val fotMobProvider: FotMobLiveApiProvider = FotMobLiveApiProvider(),
    private val timonProvider: TimonFootballApiProvider = TimonFootballApiProvider(
        baseUrlProvider = { credentialVault.getFootballApiBaseUrl() }
    ),
    private val highlightlyProvider: HighlightlyFootballProvider = HighlightlyFootballProvider(
        apiKeyProvider = { credentialVault.getHighlightlyApiKey() }
    ),
    private val oneXApiProvider: OneXApiStreamingProvider = OneXApiStreamingProvider(
        apiKeyProvider = { credentialVault.getOneXApiKey() }
    ),
    private val youTubeHighlightsProvider: YouTubeHighlightsProvider = YouTubeHighlightsProvider(
        apiKeyProvider = { credentialVault.getYouTubeApiKey() }
    )
) {
    companion object {
        private const val META_CACHE_KEY = "meta_soccer"
        private const val LEAGUES_CACHE_KEY = "leagues_club_available"

        private const val META_TTL_MS = 90_000L
        private const val LEAGUES_TTL_MS = 30 * 60_000L
        private const val SCHEDULE_CACHE_TTL_MS = 10 * 60_000L
        private const val HISTORICAL_FIXTURES_TTL_MS = 6 * 60 * 60_000L
        private const val LIVE_CACHE_TTL_MS = 35_000L
        private const val UPCOMING_MONTH_CACHE_TTL_MS = 25 * 60_000L
        private const val STANDINGS_TTL_MS = 20 * 60_000L
        private const val CLUB_TTL_MS = 12 * 60 * 60_000L
        private const val MATCH_DETAIL_LIVE_TTL_MS = 45_000L
        private const val MATCH_DETAIL_UPCOMING_TTL_MS = 10 * 60_000L
        private const val MATCH_DETAIL_FINISHED_TTL_MS = 12 * 60 * 60_000L
        private const val HIGHLIGHTS_FOUND_TTL_MS = 24 * 60 * 60_000L
        private const val HIGHLIGHTS_EMPTY_EARLY_TTL_MS = 15 * 60_000L
        private const val HIGHLIGHTS_EMPTY_MID_TTL_MS = 60 * 60_000L
        private const val HIGHLIGHTS_EMPTY_LATE_TTL_MS = 6 * 60 * 60_000L

        const val MAX_HISTORY_DAYS_BACK = 3
        private const val MAX_CONCURRENT_LEAGUE_CALLS = 4
        private const val MAX_PRIORITIZED_LEAGUES_SYNC = 12

        private val TEAM_ALIAS_MAP = mapOf(
            "psg" to listOf("paris saint germain", "paris saint-germain", "paris sg"),
            "man city" to listOf("manchester city"),
            "man united" to listOf("manchester united", "man utd"),
            "inter milan" to listOf("inter", "internazionale", "fc internazionale"),
            "ac milan" to listOf("milan", "ac milan"),
            "al hilal" to listOf("al-hilal", "al hilal"),
            "al nassr" to listOf("al-nassr", "al nassr"),
            "al ittihad" to listOf("al-ittihad", "al ittihad"),
            "al ahli" to listOf("al-ahli", "al ahli"),
            "bayern munich" to listOf("bayern munchen", "fc bayern", "bayern munich")
        )

        fun teamMatchesStar(teamName: String, starredTeam: String): Boolean {
            val a = teamName.trim().lowercase(Locale.US)
            val b = starredTeam.trim().lowercase(Locale.US)
            if (a.isBlank() || b.isBlank()) return false
            if (a == b || a.contains(b) || b.contains(a)) return true
            val aliases = TEAM_ALIAS_MAP[b] ?: emptyList()
            if (aliases.any { alias -> a.contains(alias) }) return true
            val normA = a.replace(Regex("\\b(fc|cf|sc|ac|as|afc|ssc|cd|ud|rcd|club)\\b"), "").replace(Regex("[^a-z0-9]"), "")
            val normB = b.replace(Regex("\\b(fc|cf|sc|ac|as|afc|ssc|cd|ud|rcd|club)\\b"), "").replace(Regex("[^a-z0-9]"), "")
            return normA.isNotBlank() && normB.isNotBlank() && (normA == normB || normA.contains(normB) || normB.contains(normA))
        }

        fun isMatchAllowedByStars(
            match: FootballMatch,
            starredComps: Set<CompetitionCategory>,
            starredTeams: Set<String>
        ): Boolean {
            if (match.competitionCategory in starredComps) return true
            if (starredTeams.isEmpty()) return false
            return starredTeams.any { star ->
                teamMatchesStar(match.homeTeam.name, star) || teamMatchesStar(match.awayTeam.name, star)
            }
        }
    }

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isLoadingUpcoming = MutableStateFlow(false)
    val isLoadingUpcoming: StateFlow<Boolean> = _isLoadingUpcoming.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _freshnessInfo = MutableStateFlow(FootballFreshnessInfo())
    val freshnessInfo: StateFlow<FootballFreshnessInfo> = _freshnessInfo.asStateFlow()

    private var lastLiveRefreshMs: Long = 0L
    private var lastUpcomingMonthRefreshMs: Long = 0L
    private var lastMetaRefreshMs: Long = 0L
    private var lastLeaguesRefreshMs: Long = 0L
    @Volatile
    private var cachedLeaguesMemory: List<LeagueCatalogItem> = emptyList()
    private val lastDateRefreshMs = ConcurrentHashMap<String, Long>()
    private val secondaryDetailCache = ConcurrentHashMap<String, CachedSecondaryDetail>()
    private val finalDetailCache = ConcurrentHashMap<String, CachedFinalDetail>()

    private data class CachedSecondaryDetail(
        val bundles: List<MatchDetailBundle>,
        val expiresAtMs: Long
    )

    private data class CachedFinalDetail(
        val bundle: MatchDetailBundle,
        val expiresAtMs: Long
    )

    @Volatile
    private var rateLimitedUntilMs: Long = 0L

    private val inFlightMutex = Mutex()
    private val inFlightRequests = HashMap<String, CompletableDeferred<Any?>>()
    private val apiSemaphore = Semaphore(MAX_CONCURRENT_LEAGUE_CALLS)

    fun dateKeyFor(filter: MatchDateFilter): String = dateKeyForOffset(filter.dayOffset)

    fun dateKeyForOffset(dayOffset: Int): String {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        return formatDateKey(cal)
    }

    fun monthLabel(monthOffset: Int): String {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
        return SimpleDateFormat("MMMM yyyy", Locale.getDefault()).apply {
            timeZone = TimeZone.getDefault()
        }.format(cal.time)
    }

    fun rangeKeysForUpcomingFilter(filter: UpcomingRangeFilter): Pair<String, String> {
        val tz = TimeZone.getDefault()
        val now = Calendar.getInstance(tz)
        return when (filter) {
            UpcomingRangeFilter.TOMORROW -> {
                val key = dateKeyForOffset(1)
                key to key
            }
            UpcomingRangeFilter.NEXT_WEEK -> {
                val start = dateKeyForOffset(1)
                val end = dateKeyForOffset(7)
                start to end
            }
            UpcomingRangeFilter.THIS_MONTH -> {
                val start = formatDateKey(now)
                val endCal = (now.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                start to formatDateKey(endCal)
            }
            UpcomingRangeFilter.NEXT_MONTH -> {
                val startCal = (now.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, 1)
                }
                val endCal = (startCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                formatDateKey(startCal) to formatDateKey(endCal)
            }
        }
    }

    fun fullTwoMonthBounds(): Pair<String, String> {
        val start = dateKeyForOffset(0)
        val (_, nextMonthEnd) = rangeKeysForUpcomingFilter(UpcomingRangeFilter.NEXT_MONTH)
        return start to nextMonthEnd
    }

    fun continuousHistoryStartDateKey(daysBack: Int): String {
        return dateKeyForOffset(-daysBack.coerceIn(0, MAX_HISTORY_DAYS_BACK))
    }

    fun buildCalendarSlotsForMonth(
        monthOffset: Int,
        matchCountsByDate: Map<String, Int>
    ): List<CalendarDaySlot> {
        val tz = TimeZone.getDefault()
        val todayKey = dateKeyForOffset(0)
        val monthCal = Calendar.getInstance(tz).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
        val maxDay = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val startDay = if (monthOffset == 0) {
            Calendar.getInstance(tz).get(Calendar.DAY_OF_MONTH)
        } else {
            1
        }
        val dowFmt = SimpleDateFormat("EEE", Locale.getDefault()).apply { timeZone = tz }
        val monthFmt = SimpleDateFormat("MMM", Locale.getDefault()).apply { timeZone = tz }

        val slots = ArrayList<CalendarDaySlot>(maxDay - startDay + 1)
        for (d in startDay..maxDay) {
            monthCal.set(Calendar.DAY_OF_MONTH, d)
            val key = formatDateKey(monthCal)
            slots.add(
                CalendarDaySlot(
                    dateKey = key,
                    dayOfWeekShort = dowFmt.format(monthCal.time).take(3),
                    dayNumber = d.toString(),
                    monthShort = monthFmt.format(monthCal.time),
                    isToday = key == todayKey,
                    matchCount = matchCountsByDate[key] ?: 0
                )
            )
        }
        return slots
    }

    fun buildSixtyDayScheduleSlots(
        matchCountsByDate: Map<String, Int>,
        daysCount: Int = 60
    ): List<CalendarDaySlot> {
        val tz = TimeZone.getDefault()
        val todayKey = dateKeyForOffset(0)
        val cal = Calendar.getInstance(tz)
        val dowFmt = SimpleDateFormat("EEE", Locale.getDefault()).apply { timeZone = tz }
        val monthFmt = SimpleDateFormat("MMM", Locale.getDefault()).apply { timeZone = tz }

        val slots = ArrayList<CalendarDaySlot>(daysCount)
        for (offset in 0 until daysCount) {
            val slotCal = (cal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val key = formatDateKey(slotCal)
            slots.add(
                CalendarDaySlot(
                    dateKey = key,
                    dayOfWeekShort = dowFmt.format(slotCal.time).take(3),
                    dayNumber = slotCal.get(Calendar.DAY_OF_MONTH).toString(),
                    monthShort = monthFmt.format(slotCal.time),
                    isToday = key == todayKey,
                    matchCount = matchCountsByDate[key] ?: 0
                )
            )
        }
        return slots
    }

    fun observeFixtures(dateFilter: MatchDateFilter): Flow<List<FootballMatch>> {
        val key = dateKeyFor(dateFilter)
        return fixtureDao.observeFixturesForDate(key).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    fun observeFixturesInRange(startDateKey: String, endDateKey: String): Flow<List<FootballMatch>> {
        return fixtureDao.observeFixturesInDateRange(startDateKey, endDateKey).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    fun observeLiveFixtures(): Flow<List<FootballMatch>> {
        return fixtureDao.observeLiveFixtures().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    suspend fun refreshMeta(forceRefresh: Boolean = false): FootballFreshnessInfo {
        return coalesce("meta_$forceRefresh") {
            val now = clockMs()
            if (!forceRefresh && lastMetaRefreshMs > 0L && (now - lastMetaRefreshMs) < META_TTL_MS &&
                _freshnessInfo.value.lastSuccessfulSyncAt != null
            ) {
                return@coalesce _freshnessInfo.value
            }

            val cached = footballCacheDao.getPayload(META_CACHE_KEY)
            if (!forceRefresh && cached != null && cached.expiresAtMs > now) {
                val parsed = provider.parseMetaJson(cached.jsonPayload)
                _freshnessInfo.value = parsed
                lastMetaRefreshMs = now
                return@coalesce parsed
            }

            if (supabaseClient.isConfigured()) {
                val sbMeta = supabaseClient.fetchFootballMeta().getOrNull()
                if (sbMeta != null) {
                    lastMetaRefreshMs = now
                    _freshnessInfo.value = sbMeta
                    return@coalesce sbMeta
                }
            }

            if (isRateLimitedNow(now)) {
                return@coalesce cached?.let { provider.parseMetaJson(it.jsonPayload) } ?: _freshnessInfo.value
            }

            when (val res = provider.fetchMeta()) {
                is FootballApiResult.Success -> {
                    val payload = res.data
                    recordRateLimit(payload.rateLimit)
                    val ttl = computeTtlMs(payload.rateLimit.cacheControlMaxAgeSeconds, META_TTL_MS)
                    footballCacheDao.upsertPayload(
                        CachedFootballPayloadEntity(
                            cacheKey = META_CACHE_KEY,
                            payloadType = "META",
                            jsonPayload = payload.rawJson,
                            lastSyncedAt = payload.lastSyncedAt,
                            fetchedAtMs = now,
                            expiresAtMs = now + ttl
                        )
                    )
                    lastMetaRefreshMs = now
                    _freshnessInfo.value = payload.data
                    payload.data
                }
                is FootballApiResult.Error -> {
                    handleApiError(res)
                    val fallback = cached?.let { provider.parseMetaJson(it.jsonPayload) } ?: _freshnessInfo.value
                    fallback.copy(errorNote = res.message).also { _freshnessInfo.value = it }
                }
                is FootballApiResult.MissingApiKey -> _freshnessInfo.value
            }
        }
    }

    suspend fun getAvailableLeagues(forceRefresh: Boolean = false): List<LeagueCatalogItem> {
        return coalesce("leagues_$forceRefresh") {
            val now = clockMs()
            if (!forceRefresh && cachedLeaguesMemory.isNotEmpty() && (now - lastLeaguesRefreshMs) < LEAGUES_TTL_MS) {
                return@coalesce cachedLeaguesMemory
            }

            val cached = footballCacheDao.getPayload(LEAGUES_CACHE_KEY)
            if (!forceRefresh && cached != null && cached.expiresAtMs > now) {
                return@coalesce provider.parseLeaguesJson(cached.jsonPayload).also {
                    cachedLeaguesMemory = it
                    lastLeaguesRefreshMs = now
                }
            }

            if (supabaseClient.isConfigured()) {
                val sbLeagues = supabaseClient.fetchLeagues().getOrNull()
                if (!sbLeagues.isNullOrEmpty()) {
                    cachedLeaguesMemory = sbLeagues
                    lastLeaguesRefreshMs = now
                    return@coalesce sbLeagues
                }
            }

            if (isRateLimitedNow(now)) {
                return@coalesce cached?.let { provider.parseLeaguesJson(it.jsonPayload) } ?: cachedLeaguesMemory
            }

            when (val res = provider.fetchLeagues(kind = "club", availableOnly = true)) {
                is FootballApiResult.Success -> {
                    val payload = res.data
                    recordRateLimit(payload.rateLimit)
                    val ttl = computeTtlMs(payload.rateLimit.cacheControlMaxAgeSeconds, LEAGUES_TTL_MS)
                    footballCacheDao.upsertPayload(
                        CachedFootballPayloadEntity(
                            cacheKey = LEAGUES_CACHE_KEY,
                            payloadType = "LEAGUES",
                            jsonPayload = payload.rawJson,
                            lastSyncedAt = payload.lastSyncedAt,
                            fetchedAtMs = now,
                            expiresAtMs = now + ttl
                        )
                    )
                    cachedLeaguesMemory = payload.data
                    lastLeaguesRefreshMs = now
                    payload.data
                }
                is FootballApiResult.Error -> {
                    handleApiError(res)
                    cached?.let { provider.parseLeaguesJson(it.jsonPayload) } ?: cachedLeaguesMemory
                }
                is FootballApiResult.MissingApiKey -> cachedLeaguesMemory
            }
        }
    }

    suspend fun refreshFixturesForDate(
        dateFilter: MatchDateFilter,
        forceRefresh: Boolean = false
    ) {
        refreshFixturesForDateKey(
            dateKey = dateKeyFor(dateFilter),
            forceRefresh = forceRefresh
        )
    }

    suspend fun refreshFixturesForDateKey(
        dateKey: String,
        forceRefresh: Boolean = false
    ) {
        val todayKey = dateKeyForOffset(0)
        val yesterdayKey = dateKeyForOffset(-1)
        val isToday = dateKey == todayKey
        val isPastDate = dateKey < todayKey
        coalesce("date_${dateKey}_$forceRefresh") {
            val cachedCount = fixtureDao.countFixturesForDate(dateKey)
            val lastFetched = lastDateRefreshMs[dateKey] ?: 0L
            val ttl = when {
                isToday -> 4 * 60_000L
                dateKey == yesterdayKey -> SCHEDULE_CACHE_TTL_MS
                isPastDate -> HISTORICAL_FIXTURES_TTL_MS
                else -> SCHEDULE_CACHE_TTL_MS
            }
            val now = clockMs()
            if (!forceRefresh && cachedCount > 0 && lastFetched > 0L && (now - lastFetched) < ttl) {
                return@coalesce
            }
            if (isToday) {
                _isLoading.value = true
                _errorMessage.value = null
            }
            try {
                val meta = refreshMeta(forceRefresh = false)
                val primaryMatches = mutableListOf<FootballMatch>()
                var resolvedPrimary = false
                if (supabaseClient.isConfigured()) {
                    val sbRes = supabaseClient.fetchFixturesInRange(dateKey, dateKey)
                    if (sbRes.isSuccess) {
                        val sbMatches = deduplicateMatches(sbRes.getOrNull().orEmpty())
                        if (sbMatches.isNotEmpty() || (isToday && meta.matchesCount > 0)) {
                            primaryMatches.addAll(sbMatches)
                            resolvedPrimary = true
                        }
                    }
                }

                var firstError: FootballApiResult.Error? = null
                if (!resolvedPrimary && !isRateLimitedNow(now)) {
                    val slugs = resolvePrioritizedLeagueSlugs()
                    val compactDate = dateKey.replace("-", "")
                    val collected = mutableListOf<FootballMatch>()

                    coroutineScope {
                        slugs.map { slug ->
                            async(Dispatchers.IO) {
                                apiSemaphore.withPermit {
                                    val sbRes = provider.fetchScoreboard(slug, compactDate)
                                    when (sbRes) {
                                        is FootballApiResult.Success -> {
                                            recordRateLimit(sbRes.data.rateLimit)
                                            sbRes.data.data
                                        }
                                        is FootballApiResult.Error -> {
                                            handleApiError(sbRes)
                                            if (firstError == null) firstError = sbRes
                                            emptyList()
                                        }
                                        is FootballApiResult.MissingApiKey -> emptyList()
                                    }
                                }
                            }
                        }.awaitAll().forEach { collected.addAll(it) }
                    }
                    primaryMatches.addAll(
                        collected.filter { it.dateKey == dateKey || it.dateKey.isBlank() }
                            .map { if (it.dateKey.isBlank()) it.copy(dateKey = dateKey) else it }
                    )
                }

                val rawSupplemented = if (primaryMatches.isEmpty() || isPastDate || isToday) {
                    val fmMatches = runCatching {
                        fotMobProvider.fetchFootballMatchesForDate(dateKey)
                    }.getOrDefault(emptyList())
                        .filter { it.dateKey == dateKey || it.dateKey.isBlank() }
                        .map { if (it.dateKey.isBlank()) it.copy(dateKey = dateKey) else it }
                    deduplicateMatches(primaryMatches + fmMatches)
                } else {
                    deduplicateMatches(primaryMatches)
                }
                val supplemented = filterMatchesByUserStars(rawSupplemented)

                if (supplemented.isNotEmpty() || (!isPastDate && firstError == null)) {
                    val savedAt = clockMs()
                    lastDateRefreshMs[dateKey] = savedAt
                    if (isToday) {
                        fixtureDao.clearFixturesForDate(dateKey)
                    }
                    if (supplemented.isNotEmpty()) {
                        fixtureDao.upsertFixtures(supplemented.map { it.toEntity(savedAt) })
                    }
                } else if (isToday && cachedCount == 0 && firstError != null) {
                    _errorMessage.value = "Your internet connection is beyond our capabilities"
                }
            } finally {
                if (isToday) {
                    _isLoading.value = false
                }
            }
        }
    }

    suspend fun loadPreviousFixtureDays(
        currentDaysBack: Int,
        batchDays: Int = 3
    ): Pair<Int, Boolean> {
        val safeCurrent = currentDaysBack.coerceIn(0, MAX_HISTORY_DAYS_BACK)
        val nextDaysBack = minOf(safeCurrent + batchDays.coerceAtLeast(1), MAX_HISTORY_DAYS_BACK)
        if (nextDaysBack <= safeCurrent) {
            return MAX_HISTORY_DAYS_BACK to false
        }
        val keysToLoad = ((safeCurrent + 1)..nextDaysBack).map { offset ->
            dateKeyForOffset(-offset)
        }
        coroutineScope {
            keysToLoad.map { dateKey ->
                async(Dispatchers.IO) {
                    runCatching { refreshFixturesForDateKey(dateKey, forceRefresh = false) }
                }
            }.awaitAll()
        }
        return nextDaysBack to (nextDaysBack < MAX_HISTORY_DAYS_BACK)
    }

    suspend fun refreshLiveFixtures(forceRefresh: Boolean = false) {
        coalesce("live_$forceRefresh") {
            val now = clockMs()
            if (!forceRefresh && lastLiveRefreshMs > 0L && (now - lastLiveRefreshMs) < LIVE_CACHE_TTL_MS) {
                return@coalesce
            }
            _isLoading.value = true
            try {
                if (supabaseClient.isConfigured()) {
                    val sbLive = supabaseClient.fetchLiveFixtures()
                    if (sbLive.isSuccess) {
                        val dedupedSb = filterMatchesByUserStars(deduplicateMatches(sbLive.getOrNull().orEmpty()))
                        val metaCount = _freshnessInfo.value.matchesCount
                        if (dedupedSb.isNotEmpty() || metaCount > 0) {
                            val savedAt = clockMs()
                            lastLiveRefreshMs = savedAt
                            fixtureDao.markStaleLiveAsFinished((savedAt / 1000L) - 3 * 3600L)
                            if (dedupedSb.isNotEmpty()) {
                                fixtureDao.upsertFixtures(dedupedSb.map { it.toEntity(savedAt) })
                            }
                            _errorMessage.value = null
                            return@coalesce
                        }
                    }
                }
                if (isRateLimitedNow(now)) return@coalesce

                val slugs = resolvePrioritizedLeagueSlugs()
                val liveCollected = mutableListOf<FootballMatch>()
                var firstError: FootballApiResult.Error? = null

                coroutineScope {
                    slugs.map { slug ->
                        async(Dispatchers.IO) {
                            apiSemaphore.withPermit {
                                val res = provider.fetchFixturesPage(
                                    leagueSlug = slug,
                                    status = "live",
                                    page = 1,
                                    limit = 50
                                )
                                when (res) {
                                    is FootballApiResult.Success -> {
                                        recordRateLimit(res.data.rateLimit)
                                        res.data.data.matches
                                    }
                                    is FootballApiResult.Error -> {
                                        handleApiError(res)
                                        if (firstError == null) firstError = res
                                        emptyList()
                                    }
                                    is FootballApiResult.MissingApiKey -> emptyList()
                                }
                            }
                        }
                    }.awaitAll().forEach { liveCollected.addAll(it) }
                }

                val deduped = filterMatchesByUserStars(deduplicateMatches(liveCollected))
                val savedAt = clockMs()
                lastLiveRefreshMs = savedAt
                fixtureDao.markStaleLiveAsFinished((savedAt / 1000L) - 3 * 3600L)
                if (deduped.isNotEmpty()) {
                    fixtureDao.upsertFixtures(deduped.map { it.toEntity(savedAt) })
                    _errorMessage.value = null
                } else if (firstError != null) {
                    _errorMessage.value = "Your internet connection is beyond our capabilities"
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    suspend fun refreshUpcomingTwoMonths(forceRefresh: Boolean = false) {
        coalesce("upcoming_2m_$forceRefresh") {
            val now = clockMs()
            if (!forceRefresh && lastUpcomingMonthRefreshMs > 0L &&
                (now - lastUpcomingMonthRefreshMs) < UPCOMING_MONTH_CACHE_TTL_MS
            ) {
                return@coalesce
            }
            val (startKey, endKey) = fullTwoMonthBounds()
            val fromCompact = startKey.replace("-", "")
            val toCompact = endKey.replace("-", "")

            _isLoadingUpcoming.value = true
            try {
                if (supabaseClient.isConfigured()) {
                    val sbUpcoming = supabaseClient.fetchFixturesInRange(startKey, endKey)
                    if (sbUpcoming.isSuccess) {
                        val mergedSb = filterMatchesByUserStars(deduplicateMatches(sbUpcoming.getOrNull().orEmpty()))
                        if (mergedSb.isNotEmpty()) {
                            val savedAt = clockMs()
                            lastUpcomingMonthRefreshMs = savedAt
                            fixtureDao.upsertFixtures(mergedSb.map { it.toEntity(savedAt) })
                            _errorMessage.value = null
                            return@coalesce
                        }
                    }
                }
                if (isRateLimitedNow(now)) return@coalesce

                val slugs = resolvePrioritizedLeagueSlugs()
                val collected = mutableListOf<FootballMatch>()
                var firstError: FootballApiResult.Error? = null

                coroutineScope {
                    slugs.map { slug ->
                        async(Dispatchers.IO) {
                            apiSemaphore.withPermit {
                                val res = provider.fetchAllFixturePages(
                                    leagueSlug = slug,
                                    fromYyyymmdd = fromCompact,
                                    toYyyymmdd = toCompact,
                                    status = "all",
                                    pageLimit = 150,
                                    maxPages = 2
                                )
                                when (res) {
                                    is FootballApiResult.Success -> res.data
                                    is FootballApiResult.Error -> {
                                        handleApiError(res)
                                        if (firstError == null) firstError = res
                                        emptyList()
                                    }
                                    is FootballApiResult.MissingApiKey -> emptyList()
                                }
                            }
                        }
                    }.awaitAll().forEach { collected.addAll(it) }
                }

                val merged = filterMatchesByUserStars(deduplicateMatches(collected))
                if (merged.isNotEmpty()) {
                    val savedAt = clockMs()
                    lastUpcomingMonthRefreshMs = savedAt
                    fixtureDao.upsertFixtures(merged.map { it.toEntity(savedAt) })
                    _errorMessage.value = null
                } else if (firstError != null && lastUpcomingMonthRefreshMs == 0L) {
                    _errorMessage.value = "Your internet connection is beyond our capabilities"
                }
            } finally {
                _isLoadingUpcoming.value = false
            }
        }
    }

    suspend fun fetchMatchDetails(
        match: FootballMatch,
        forceRefresh: Boolean = false
    ): Result<MatchDetailBundle> = fetchMatchDetailsProgressive(
        match = match,
        forceRefresh = forceRefresh,
        onPartialUpdate = {}
    )

    suspend fun fetchMatchDetailsProgressive(
        match: FootballMatch,
        forceRefresh: Boolean = false,
        onPartialUpdate: suspend (MatchDetailBundle) -> Unit
    ): Result<MatchDetailBundle> {
        if (!forceRefresh) {
            val now = clockMs()
            finalDetailCache[match.id]?.takeIf { it.expiresAtMs > now }?.let { cached ->
                return Result.success(cached.bundle)
            }
        }
        return coalesce("detail_${match.id}_$forceRefresh") {
            val now = clockMs()
            val leagueSlug = resolveLeagueSlugForMatch(match)
            val rawEventId = LivescoreFootballProvider.extractRawEventId(match.id)
            val defaultDetailTtl = when (match.status) {
                MatchStatus.LIVE -> MATCH_DETAIL_LIVE_TTL_MS
                MatchStatus.FINISHED -> MATCH_DETAIL_FINISHED_TTL_MS
                else -> MATCH_DETAIL_UPCOMING_TTL_MS
            }

            var summaryJson: String? = null
            var playsList: List<LivescorePlaySignal> = emptyList()
            var errorMessage: String? = null

            val cachedSecondary = secondaryDetailCache[match.id]?.takeIf { !forceRefresh && it.expiresAtMs > now }

            coroutineScope {
                val secDeferred = async(Dispatchers.IO) {
                    cachedSecondary?.bundles ?: fetchSecondaryEnrichments(
                        match = match,
                        forceRefresh = forceRefresh,
                        includeYouTubeHighlights = false
                    ).also { fetched ->
                        if (fetched.isNotEmpty()) {
                            secondaryDetailCache[match.id] = CachedSecondaryDetail(
                                bundles = fetched,
                                expiresAtMs = now + defaultDetailTtl
                            )
                        }
                    }
                }
                val ytHighlightsDeferred = if (match.status == MatchStatus.FINISHED) {
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(9_500L) {
                            runCatching {
                                val clips = resolveYouTubeHighlightsCached(match, forceRefresh)
                                if (clips.isNotEmpty()) {
                                    MatchDetailBundle(
                                        matchId = match.id,
                                        highlights = clips
                                    )
                                } else {
                                    null
                                }
                            }.getOrNull()
                        }
                    }
                } else null
                val stDef = if (leagueSlug != null) {
                    async(Dispatchers.IO) { fetchStandingsCached(leagueSlug, forceRefresh = false).rows }
                } else null
                val hcDef = if (leagueSlug != null && match.homeTeam.id > 0) {
                    async(Dispatchers.IO) {
                        fetchClubOverviewCached(
                            leagueSlug = leagueSlug,
                            category = match.competitionCategory,
                            teamId = match.homeTeam.id,
                            teamName = match.homeTeam.name,
                            teamLogoUrl = match.homeTeam.logoUrl,
                            upcomingMatches = emptyList()
                        )?.coachName
                    }
                } else null
                val acDef = if (leagueSlug != null && match.awayTeam.id > 0) {
                    async(Dispatchers.IO) {
                        fetchClubOverviewCached(
                            leagueSlug = leagueSlug,
                            category = match.competitionCategory,
                            teamId = match.awayTeam.id,
                            teamName = match.awayTeam.name,
                            teamLogoUrl = match.awayTeam.logoUrl,
                            upcomingMatches = emptyList()
                        )?.coachName
                    }
                } else null

                if (leagueSlug != null) {
                    val summaryCacheKey = "summary_${leagueSlug}_$rawEventId"
                    val playsCacheKey = "plays_${leagueSlug}_$rawEventId"
                    val cachedSummary = footballCacheDao.getPayload(summaryCacheKey)
                    val cachedPlays = footballCacheDao.getPayload(playsCacheKey)

                    var resolvedFromSupabase = false
                    var sbSummaryJson: String? = null
                    var sbPlaysList: List<LivescorePlaySignal> = emptyList()

                    if (!forceRefresh && cachedSummary != null && cachedSummary.expiresAtMs > now) {
                        summaryJson = cachedSummary.jsonPayload
                        playsList = cachedPlays?.let { provider.parsePlaysJson(it.jsonPayload) }.orEmpty()
                    } else {
                        if (supabaseClient.isConfigured()) {
                            val sbDetail = supabaseClient.fetchMatchDetail(
                                matchId = match.id,
                                leagueSlug = leagueSlug,
                                rawEventId = rawEventId,
                                isLive = match.isLive,
                                forceRefresh = forceRefresh
                            ).getOrNull()
                            if (sbDetail != null && sbDetail.summaryJson.isNotBlank()) {
                                resolvedFromSupabase = true
                                sbSummaryJson = sbDetail.summaryJson
                                sbPlaysList = sbDetail.plays
                                footballCacheDao.upsertPayload(
                                    CachedFootballPayloadEntity(
                                        cacheKey = summaryCacheKey,
                                        payloadType = "SUMMARY",
                                        jsonPayload = sbDetail.summaryJson,
                                        lastSyncedAt = sbDetail.lastSyncedAt,
                                        fetchedAtMs = now,
                                        expiresAtMs = now + defaultDetailTtl
                                    )
                                )
                            }
                        }

                        if (resolvedFromSupabase && sbSummaryJson != null) {
                            summaryJson = sbSummaryJson
                            playsList = sbPlaysList
                        } else if (isRateLimitedNow(now) && cachedSummary != null) {
                            summaryJson = cachedSummary.jsonPayload
                            playsList = cachedPlays?.let { provider.parsePlaysJson(it.jsonPayload) }.orEmpty()
                        } else {
                            val sDef = async(Dispatchers.IO) { provider.fetchMatchSummary(leagueSlug, rawEventId) }
                            val pDef = async(Dispatchers.IO) {
                                if (cachedPlays != null && cachedPlays.expiresAtMs > now && !forceRefresh) {
                                    null
                                } else {
                                    provider.fetchMatchPlays(leagueSlug, rawEventId, page = 1, limit = 300, importantOnly = true)
                                }
                            }
                            val summaryRes = sDef.await()
                            val playsRes = pDef.await()

                            when (summaryRes) {
                                is FootballApiResult.Success -> {
                                    recordRateLimit(summaryRes.data.rateLimit)
                                    val ttl = computeTtlMs(summaryRes.data.rateLimit.cacheControlMaxAgeSeconds, defaultDetailTtl)
                                    footballCacheDao.upsertPayload(
                                        CachedFootballPayloadEntity(
                                            cacheKey = summaryCacheKey,
                                            payloadType = "SUMMARY",
                                            jsonPayload = summaryRes.data.rawJson,
                                            lastSyncedAt = summaryRes.data.lastSyncedAt,
                                            fetchedAtMs = now,
                                            expiresAtMs = now + ttl
                                        )
                                    )
                                    summaryJson = summaryRes.data.rawJson
                                }
                                is FootballApiResult.Error -> {
                                    handleApiError(summaryRes)
                                    errorMessage = summaryRes.message
                                    summaryJson = cachedSummary?.jsonPayload
                                }
                                is FootballApiResult.MissingApiKey -> {
                                    summaryJson = cachedSummary?.jsonPayload
                                }
                            }

                            playsList = when (playsRes) {
                                is FootballApiResult.Success -> {
                                    recordRateLimit(playsRes.data.rateLimit)
                                    val ttl = computeTtlMs(playsRes.data.rateLimit.cacheControlMaxAgeSeconds, defaultDetailTtl)
                                    footballCacheDao.upsertPayload(
                                        CachedFootballPayloadEntity(
                                            cacheKey = playsCacheKey,
                                            payloadType = "PLAYS",
                                            jsonPayload = playsRes.data.rawJson,
                                            lastSyncedAt = playsRes.data.lastSyncedAt,
                                            fetchedAtMs = now,
                                            expiresAtMs = now + ttl
                                        )
                                    )
                                    playsRes.data.data
                                }
                                else -> cachedPlays?.let { provider.parsePlaysJson(it.jsonPayload) }.orEmpty()
                            }
                        }
                    }
                }

                val primaryBundle: MatchDetailBundle? = if (summaryJson != null && leagueSlug != null) {
                    val standingsRes = stDef?.await().orEmpty()
                    val homeCoach = hcDef?.await()
                    val awayCoach = acDef?.await()
                    provider.parseMatchDetailJson(
                        summaryJson = summaryJson,
                        match = match,
                        plays = playsList,
                        standingsRows = standingsRes,
                        homeCoachName = homeCoach,
                        awayCoachName = awayCoach
                    )
                } else {
                    null
                }

                if (primaryBundle != null && !secDeferred.isCompleted) {
                    runCatching { onPartialUpdate(primaryBundle) }
                }

                val secondaryBundles = secDeferred.await()
                val fastMerged = FootballMatchEnricher.mergeMatchDetailBundles(
                    match = match,
                    primary = primaryBundle,
                    enrichments = secondaryBundles
                )

                val ytBundle = if (ytHighlightsDeferred != null) {
                    if (fastMerged != null && !ytHighlightsDeferred.isCompleted) {
                        runCatching { onPartialUpdate(fastMerged) }
                    }
                    ytHighlightsDeferred.await()
                } else null

                val merged = if (ytBundle != null) {
                    FootballMatchEnricher.mergeMatchDetailBundles(
                        match = match,
                        primary = primaryBundle,
                        enrichments = secondaryBundles + ytBundle
                    )
                } else {
                    fastMerged
                }

                if (merged != null) {
                    val finalTtl = if (match.status == MatchStatus.FINISHED && merged.highlights.isEmpty()) {
                        minOf(defaultDetailTtl, HIGHLIGHTS_EMPTY_EARLY_TTL_MS)
                    } else {
                        defaultDetailTtl
                    }
                    finalDetailCache[match.id] = CachedFinalDetail(
                        bundle = merged,
                        expiresAtMs = clockMs() + finalTtl
                    )
                    Result.success(merged)
                } else {
                    Result.failure(
                        IllegalStateException(errorMessage ?: "Match details unavailable right now.")
                    )
                }
            }
        }
    }

    private suspend fun fetchSecondaryEnrichments(
        match: FootballMatch,
        forceRefresh: Boolean = false,
        includeYouTubeHighlights: Boolean = true
    ): List<MatchDetailBundle> {
        return withTimeoutOrNull(4_800L) {
            coroutineScope {
                val fotMobDeferred = async(Dispatchers.IO) {
                    runCatching {
                        val candidates = fotMobProvider.fetchCandidateFixtures(
                            dateKey = match.dateKey,
                            isLive = match.isLive
                        )
                        val matched = FootballMatchEnricher.findBestFixtureMatch(match, candidates)
                            ?: return@runCatching null
                        fotMobProvider.fetchMatchDetail(matched.id, match)
                    }.getOrNull()
                }
                val timonDeferred = async(Dispatchers.IO) {
                    if (!timonProvider.isConfigured()) return@async null
                    runCatching {
                        val candidates = timonProvider.fetchCandidateFixtures(
                            queryHint = match.homeTeam.name,
                            isLive = match.isLive
                        )
                        val matched = FootballMatchEnricher.findBestFixtureMatch(match, candidates)
                            ?: return@runCatching null
                        timonProvider.fetchMatchDetail(matched.id, match)
                    }.getOrNull()
                }
                val highlightlyDeferred = async(Dispatchers.IO) {
                    if (!highlightlyProvider.isConfigured()) return@async null
                    runCatching {
                        val candidates = highlightlyProvider.fetchCandidateFixtures(
                            dateKey = match.dateKey,
                            isLive = match.isLive
                        )
                        val matched = FootballMatchEnricher.findBestFixtureMatch(match, candidates)
                            ?: return@runCatching null
                        highlightlyProvider.fetchMatchDetail(matched.id, match)
                    }.getOrNull()
                }
                val ytHighlightsDeferred = async(Dispatchers.IO) {
                    if (!includeYouTubeHighlights || match.status != MatchStatus.FINISHED) return@async null
                    runCatching {
                        val clips = resolveYouTubeHighlightsCached(match, forceRefresh)
                        if (clips.isNotEmpty()) {
                            MatchDetailBundle(
                                matchId = match.id,
                                highlights = clips
                            )
                        } else {
                            null
                        }
                    }.getOrNull()
                }
                val oneXApiDeferred = async(Dispatchers.IO) {
                    if (!oneXApiProvider.isConfigured()) return@async null
                    runCatching {
                        val candidates = oneXApiProvider.fetchCandidateFixtures(
                            dateKey = match.dateKey,
                            isLive = match.isLive
                        )
                        val matched = FootballMatchEnricher.findBestFixtureMatch(match, candidates)
                            ?: return@runCatching null
                        oneXApiProvider.fetchMatchStreamsBundle(matched.id, match)
                    }.getOrNull()
                }
                val standingsSplitDeferred = async(Dispatchers.IO) {
                    runCatching {
                        val split = fetchStandingsSplitCached(
                            category = match.competitionCategory,
                            competitionName = match.competitionName,
                            leagueSlug = resolveLeagueSlugForMatch(match),
                            forceRefresh = false
                        )
                        if (split.overall.isEmpty() && split.home.isEmpty() && split.away.isEmpty()) {
                            null
                        } else {
                            MatchDetailBundle(
                                matchId = match.id,
                                overallStandings = split.overall,
                                homeStandings = split.home,
                                awayStandings = split.away
                            )
                        }
                    }.getOrNull()
                }
                listOfNotNull(
                    fotMobDeferred.await(),
                    timonDeferred.await(),
                    highlightlyDeferred.await(),
                    ytHighlightsDeferred.await(),
                    oneXApiDeferred.await(),
                    standingsSplitDeferred.await()
                )
            }
        }.orEmpty()
    }

    suspend fun resolveYouTubeHighlightsCached(
        match: FootballMatch,
        forceRefresh: Boolean = false
    ): List<MatchHighlightClip> {
        if (match.status != MatchStatus.FINISHED) return emptyList()
        val cacheKey = "yt_hl_${match.id}"
        val now = clockMs()
        val cached = footballCacheDao.getPayload(cacheKey)
        if (!forceRefresh && cached != null && cached.expiresAtMs > now) {
            return parseCachedHighlightsJson(cached.jsonPayload)
        }

        val discovered = youTubeHighlightsProvider.discoverHighlightsForMatch(match)
        val ttl = if (discovered.isNotEmpty()) {
            HIGHLIGHTS_FOUND_TTL_MS
        } else {
            val kickoffMs = match.kickoffEpochSeconds * 1000L
            val ageSinceFinishMs = if (kickoffMs > 0L) (now - (kickoffMs + 2 * 3600_000L)).coerceAtLeast(0L) else 0L
            when {
                ageSinceFinishMs < 6 * 3600_000L -> HIGHLIGHTS_EMPTY_EARLY_TTL_MS
                ageSinceFinishMs < 36 * 3600_000L -> HIGHLIGHTS_EMPTY_MID_TTL_MS
                else -> HIGHLIGHTS_EMPTY_LATE_TTL_MS
            }
        }
        footballCacheDao.upsertPayload(
            CachedFootballPayloadEntity(
                cacheKey = cacheKey,
                payloadType = "YT_HIGHLIGHTS",
                jsonPayload = serializeHighlightsJson(discovered),
                fetchedAtMs = now,
                expiresAtMs = now + ttl
            )
        )
        if (discovered.isNotEmpty()) {
            finalDetailCache.remove(match.id)
            secondaryDetailCache.remove(match.id)
        }
        return discovered
    }

    suspend fun retryMissingHighlightsForRecentFinished(maxMatches: Int = 6): Int {
        val startKey = dateKeyForOffset(-2)
        val endKey = dateKeyForOffset(0)
        val now = clockMs()
        val recentFinished = fixtureDao.getFixturesInDateRange(startKey, endKey)
            .map { it.toDomain() }
            .filter { it.status == MatchStatus.FINISHED }
            .sortedByDescending { it.kickoffEpochSeconds }

        var checked = 0
        var discoveredCount = 0
        for (match in recentFinished) {
            if (checked >= maxMatches) break
            val cacheKey = "yt_hl_${match.id}"
            val cached = footballCacheDao.getPayload(cacheKey)
            if (cached != null && cached.expiresAtMs > now) {
                continue
            }
            checked++
            val clips = runCatching { resolveYouTubeHighlightsCached(match, forceRefresh = true) }
                .getOrDefault(emptyList())
            if (clips.isNotEmpty()) {
                discoveredCount++
            }
        }
        return discoveredCount
    }

    private fun serializeHighlightsJson(clips: List<MatchHighlightClip>): String {
        val arr = JSONArray()
        clips.forEach { clip ->
            arr.put(
                JSONObject().apply {
                    put("id", clip.id)
                    put("title", clip.title)
                    put("videoUrl", clip.videoUrl)
                    if (!clip.thumbnailUrl.isNullOrBlank()) put("thumbnailUrl", clip.thumbnailUrl)
                    if (!clip.minute.isNullOrBlank()) put("minute", clip.minute)
                    put("isEmbedOnly", clip.isEmbedOnly)
                    if (!clip.durationLabel.isNullOrBlank()) put("durationLabel", clip.durationLabel)
                    if (!clip.descriptionSummary.isNullOrBlank()) put("descriptionSummary", clip.descriptionSummary)
                    if (clip.publishedAtMs != null) put("publishedAtMs", clip.publishedAtMs)
                    if (!clip.youtubeVideoId.isNullOrBlank()) put("youtubeVideoId", clip.youtubeVideoId)
                }
            )
        }
        return arr.toString()
    }

    private fun parseCachedHighlightsJson(raw: String): List<MatchHighlightClip> {
        return runCatching {
            val arr = JSONArray(raw.ifBlank { "[]" })
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val title = obj.optString("title").trim()
                    val url = obj.optString("videoUrl").trim()
                    if (id.isBlank() || title.isBlank() || url.isBlank()) continue
                    add(
                        MatchHighlightClip(
                            id = id,
                            title = title,
                            videoUrl = url,
                            thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                            minute = obj.optString("minute").takeIf { it.isNotBlank() },
                            isEmbedOnly = obj.optBoolean("isEmbedOnly", true),
                            durationLabel = obj.optString("durationLabel").takeIf { it.isNotBlank() },
                            descriptionSummary = obj.optString("descriptionSummary").takeIf { it.isNotBlank() },
                            publishedAtMs = if (obj.has("publishedAtMs")) obj.optLong("publishedAtMs") else null,
                            youtubeVideoId = obj.optString("youtubeVideoId").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchCompetitionOverview(category: CompetitionCategory): CompetitionOverviewBundle {
        val (start, end) = fullTwoMonthBounds()
        val cachedMatches = fixtureDao.observeFixturesInDateRange(start, end).first()
            .map { it.toDomain() }
            .filter { category == CompetitionCategory.ALL || it.competitionCategory == category }
            .sortedBy { it.kickoffEpochSeconds }

        val slug = resolveLeagueSlugForCategory(category)
        if (slug == null) {
            return CompetitionOverviewBundle(
                category = category,
                competitionName = category.displayName,
                upcomingMatches = cachedMatches,
                availabilityNote = "International & continental cup tables are temporarily unavailable."
            )
        }

        val leagues = getAvailableLeagues(forceRefresh = false)
        val catalogItem = leagues.firstOrNull { it.slug == slug }
        val (standingsRes, split) = coroutineScope {
            val resDef = async(Dispatchers.IO) { fetchStandingsCached(slug, forceRefresh = false) }
            val splitDef = async(Dispatchers.IO) {
                runCatching {
                    fetchStandingsSplitCached(
                        category = category,
                        competitionName = catalogItem?.name ?: category.displayName,
                        leagueSlug = slug,
                        forceRefresh = false
                    )
                }.getOrDefault(RyzellxStandingsSplit())
            }
            resDef.await() to splitDef.await()
        }

        val overallRows = if (standingsRes.rows.isNotEmpty()) standingsRes.rows else split.overall
        return CompetitionOverviewBundle(
            category = category,
            competitionName = catalogItem?.name ?: standingsRes.leagueName ?: category.displayName,
            logoUrl = catalogItem?.logoUrl ?: cachedMatches.firstNotNullOfOrNull { it.competitionLogoUrl },
            standings = overallRows,
            topScorers = emptyList(),
            topAssists = emptyList(),
            upcomingMatches = cachedMatches,
            leagueSlug = slug,
            lastSyncedAt = standingsRes.lastSyncedAt ?: catalogItem?.lastSyncedAt,
            availabilityNote = "League-wide top scorers & assist leaderboards are unavailable for this competition.",
            homeStandings = split.home,
            awayStandings = split.away
        )
    }

    suspend fun fetchClubOverview(
        category: CompetitionCategory,
        teamId: Int,
        teamName: String,
        teamLogoUrl: String?
    ): ClubOverviewBundle {
        val (start, end) = fullTwoMonthBounds()
        val allCached = fixtureDao.observeFixturesInDateRange(start, end).first().map { it.toDomain() }
        val clubMatches = allCached.filter {
            it.homeTeam.id == teamId || it.awayTeam.id == teamId ||
                it.homeTeam.name.equals(teamName, ignoreCase = true) ||
                it.awayTeam.name.equals(teamName, ignoreCase = true)
        }.sortedBy { it.kickoffEpochSeconds }

        val inferredSlug = clubMatches.firstNotNullOfOrNull { it.resolvedLeagueSlug() }
            ?: resolveLeagueSlugForCategory(category)

        if (inferredSlug != null && teamId > 0) {
            fetchClubOverviewCached(
                leagueSlug = inferredSlug,
                category = category,
                teamId = teamId,
                teamName = teamName,
                teamLogoUrl = teamLogoUrl,
                upcomingMatches = clubMatches
            )?.let { return it }
        }

        // Fallback: try finding club by name inside league's /clubs directory
        if (inferredSlug != null && teamName.isNotBlank()) {
            val clubs = fetchClubsListCached(inferredSlug)
            val matchedClub = clubs.firstOrNull {
                it.name.equals(teamName, ignoreCase = true) ||
                    it.shortName.equals(teamName, ignoreCase = true)
            }
            if (matchedClub != null) {
                fetchClubOverviewCached(
                    leagueSlug = inferredSlug,
                    category = category,
                    teamId = matchedClub.id,
                    teamName = teamName,
                    teamLogoUrl = teamLogoUrl ?: matchedClub.logoUrl,
                    upcomingMatches = clubMatches
                )?.let { return it }
            }
        }

        return ClubOverviewBundle(
            teamId = teamId,
            teamName = teamName,
            teamLogoUrl = teamLogoUrl,
            competitionCategory = category,
            competitionName = category.displayName,
            upcomingMatches = clubMatches
        )
    }

    suspend fun clearCachedFixtures() {
        lastLiveRefreshMs = 0L
        lastUpcomingMonthRefreshMs = 0L
        lastDateRefreshMs.clear()
        fixtureDao.clearAllFixtures()
        footballCacheDao.clearAll()
    }

    private suspend fun fetchStandingsCached(
        leagueSlug: String,
        forceRefresh: Boolean
    ): LivescoreStandingsResult {
        return coalesce("standings_${leagueSlug}_$forceRefresh") {
            val now = clockMs()
            val cacheKey = "standings_$leagueSlug"
            val cached = footballCacheDao.getPayload(cacheKey)
            if (!forceRefresh && cached != null && cached.expiresAtMs > now) {
                return@coalesce provider.parseStandingsJson(cached.jsonPayload)
            }
            if (supabaseClient.isConfigured()) {
                val sbStandings = supabaseClient.fetchStandings(leagueSlug).getOrNull()
                if (sbStandings != null && sbStandings.data.rows.isNotEmpty()) {
                    footballCacheDao.upsertPayload(
                        CachedFootballPayloadEntity(
                            cacheKey = cacheKey,
                            payloadType = "STANDINGS",
                            jsonPayload = sbStandings.rawJson,
                            lastSyncedAt = sbStandings.lastSyncedAt,
                            fetchedAtMs = now,
                            expiresAtMs = now + STANDINGS_TTL_MS
                        )
                    )
                    return@coalesce sbStandings.data
                }
            }
            if (isRateLimitedNow(now)) {
                return@coalesce cached?.let { provider.parseStandingsJson(it.jsonPayload) }
                    ?: LivescoreStandingsResult(emptyList())
            }

            when (val res = provider.fetchStandings(leagueSlug)) {
                is FootballApiResult.Success -> {
                    recordRateLimit(res.data.rateLimit)
                    val ttl = computeTtlMs(res.data.rateLimit.cacheControlMaxAgeSeconds, STANDINGS_TTL_MS)
                    footballCacheDao.upsertPayload(
                        CachedFootballPayloadEntity(
                            cacheKey = cacheKey,
                            payloadType = "STANDINGS",
                            jsonPayload = res.data.rawJson,
                            lastSyncedAt = res.data.lastSyncedAt,
                            fetchedAtMs = now,
                            expiresAtMs = now + ttl
                        )
                    )
                    res.data.data
                }
                is FootballApiResult.Error -> {
                    handleApiError(res)
                    cached?.let { provider.parseStandingsJson(it.jsonPayload) }
                        ?: LivescoreStandingsResult(emptyList())
                }
                is FootballApiResult.MissingApiKey -> LivescoreStandingsResult(emptyList())
            }
        }
    }

    private suspend fun fetchStandingsSplitCached(
        category: CompetitionCategory,
        competitionName: String,
        leagueSlug: String?,
        forceRefresh: Boolean
    ): RyzellxStandingsSplit {
        if (category == CompetitionCategory.ALL && competitionName.isBlank()) {
            return RyzellxStandingsSplit()
        }
        val slugPart = leagueSlug.orEmpty().ifBlank { category.name.lowercase(Locale.US) }
        val cacheKey = "standings_split_${category.name}_$slugPart"
        return coalesce(cacheKey) {
            val now = clockMs()
            val cached = footballCacheDao.getPayload(cacheKey)
            if (!forceRefresh && cached != null && cached.expiresAtMs > now) {
                val parsed = RyzellxApiParsers.parseStandingsSplitFromJson(cached.jsonPayload)
                if (parsed.overall.isNotEmpty() || parsed.home.isNotEmpty() || parsed.away.isNotEmpty()) {
                    return@coalesce parsed
                }
            }

            val split = fotMobProvider.fetchLeagueStandingsSplit(
                category = category,
                competitionName = competitionName,
                leagueSlug = leagueSlug
            )
            if (split.overall.isNotEmpty() || split.home.isNotEmpty() || split.away.isNotEmpty()) {
                footballCacheDao.upsertPayload(
                    CachedFootballPayloadEntity(
                        cacheKey = cacheKey,
                        payloadType = "STANDINGS_SPLIT",
                        jsonPayload = serializeStandingsSplit(split),
                        lastSyncedAt = null,
                        fetchedAtMs = now,
                        expiresAtMs = now + STANDINGS_TTL_MS
                    )
                )
                split
            } else {
                cached?.let { RyzellxApiParsers.parseStandingsSplitFromJson(it.jsonPayload) }
                    ?: RyzellxStandingsSplit()
            }
        }
    }

    private fun serializeStandingsSplit(split: RyzellxStandingsSplit): String {
        fun rowsToArray(rows: List<TeamStandingRow>): org.json.JSONArray {
            val arr = org.json.JSONArray()
            rows.forEach { r ->
                arr.put(
                    org.json.JSONObject().apply {
                        put("rank", r.rank)
                        put("id", r.teamId)
                        put("name", r.teamName)
                        if (!r.teamLogoUrl.isNullOrBlank()) put("logo", r.teamLogoUrl)
                        put("played", r.played)
                        put("wins", r.wins)
                        put("draws", r.draws)
                        put("losses", r.losses)
                        put("goalsFor", r.goalsFor)
                        put("goalsAgainst", r.goalsAgainst)
                        put("goalDifference", r.goalDiff)
                        put("pts", r.points)
                        if (!r.zoneLabel.isNullOrBlank()) put("zoneLabel", r.zoneLabel)
                        if (!r.form.isNullOrBlank()) put("form", r.form)
                    }
                )
            }
            return arr
        }
        return org.json.JSONObject().apply {
            put(
                "table",
                org.json.JSONObject().apply {
                    put("all", rowsToArray(split.overall))
                    put("home", rowsToArray(split.home))
                    put("away", rowsToArray(split.away))
                }
            )
        }.toString()
    }

    private suspend fun fetchClubsListCached(leagueSlug: String): List<LivescoreClubSummaryItem> {
        return coalesce("clubs_list_$leagueSlug") {
            val now = clockMs()
            val cacheKey = "clubs_list_$leagueSlug"
            val cached = footballCacheDao.getPayload(cacheKey)
            if (cached != null && cached.expiresAtMs > now) {
                return@coalesce provider.parseClubsJson(cached.jsonPayload)
            }
            if (isRateLimitedNow(now)) {
                return@coalesce cached?.let { provider.parseClubsJson(it.jsonPayload) }.orEmpty()
            }
            when (val res = provider.fetchClubs(leagueSlug)) {
                is FootballApiResult.Success -> {
                    recordRateLimit(res.data.rateLimit)
                    footballCacheDao.upsertPayload(
                        CachedFootballPayloadEntity(
                            cacheKey = cacheKey,
                            payloadType = "CLUBS_LIST",
                            jsonPayload = res.data.rawJson,
                            fetchedAtMs = now,
                            expiresAtMs = now + CLUB_TTL_MS
                        )
                    )
                    res.data.data
                }
                is FootballApiResult.Error -> {
                    handleApiError(res)
                    cached?.let { provider.parseClubsJson(it.jsonPayload) }.orEmpty()
                }
                is FootballApiResult.MissingApiKey -> emptyList()
            }
        }
    }

    private suspend fun fetchClubOverviewCached(
        leagueSlug: String,
        category: CompetitionCategory,
        teamId: Int,
        teamName: String,
        teamLogoUrl: String?,
        upcomingMatches: List<FootballMatch>
    ): ClubOverviewBundle? {
        val rawBundle = coalesce("club_${leagueSlug}_$teamId") {
            val now = clockMs()
            val cacheKey = "club_${leagueSlug}_$teamId"
            val cached = footballCacheDao.getPayload(cacheKey)
            if (cached != null && cached.expiresAtMs > now) {
                return@coalesce provider.parseClubDetailJson(
                    rawJson = cached.jsonPayload,
                    category = category,
                    fallbackTeamId = teamId,
                    fallbackTeamName = teamName,
                    fallbackTeamLogoUrl = teamLogoUrl,
                    upcomingMatches = upcomingMatches
                )
            }
            if (supabaseClient.isConfigured()) {
                val sbClubJson = supabaseClient.fetchClubDetailJson(leagueSlug, teamId).getOrNull()
                if (!sbClubJson.isNullOrBlank()) {
                    footballCacheDao.upsertPayload(
                        CachedFootballPayloadEntity(
                            cacheKey = cacheKey,
                            payloadType = "CLUB_DETAIL",
                            jsonPayload = sbClubJson,
                            fetchedAtMs = now,
                            expiresAtMs = now + CLUB_TTL_MS
                        )
                    )
                    return@coalesce provider.parseClubDetailJson(
                        rawJson = sbClubJson,
                        category = category,
                        fallbackTeamId = teamId,
                        fallbackTeamName = teamName,
                        fallbackTeamLogoUrl = teamLogoUrl,
                        upcomingMatches = upcomingMatches
                    )
                }
            }
            if (isRateLimitedNow(now)) {
                return@coalesce cached?.let {
                    provider.parseClubDetailJson(
                        rawJson = it.jsonPayload,
                        category = category,
                        fallbackTeamId = teamId,
                        fallbackTeamName = teamName,
                        fallbackTeamLogoUrl = teamLogoUrl,
                        upcomingMatches = upcomingMatches
                    )
                }
            }

            when (val res = provider.fetchClubDetail(leagueSlug, teamId, category, teamName, teamLogoUrl, upcomingMatches)) {
                is FootballApiResult.Success -> {
                    recordRateLimit(res.data.rateLimit)
                    footballCacheDao.upsertPayload(
                        CachedFootballPayloadEntity(
                            cacheKey = cacheKey,
                            payloadType = "CLUB_DETAIL",
                            jsonPayload = res.data.rawJson,
                            lastSyncedAt = res.data.lastSyncedAt,
                            fetchedAtMs = now,
                            expiresAtMs = now + CLUB_TTL_MS
                        )
                    )
                    res.data.data
                }
                is FootballApiResult.Error -> {
                    handleApiError(res)
                    cached?.let {
                        provider.parseClubDetailJson(
                            rawJson = it.jsonPayload,
                            category = category,
                            fallbackTeamId = teamId,
                            fallbackTeamName = teamName,
                            fallbackTeamLogoUrl = teamLogoUrl,
                            upcomingMatches = upcomingMatches
                        )
                    }
                }
                is FootballApiResult.MissingApiKey -> null
            }
        }
        return rawBundle?.copy(upcomingMatches = upcomingMatches)
    }

    private suspend fun filterMatchesByUserStars(matches: List<FootballMatch>): List<FootballMatch> {
        if (matches.isEmpty()) return emptyList()
        val starredComps = runCatching { credentialVault.favoriteCompetitionsFlow.first() }
            .getOrDefault(LiveCredentialVault.DEFAULT_STARRED_COMPETITIONS)
        val starredTeams = runCatching { credentialVault.favoriteTeamsFlow.first() }
            .getOrDefault(emptySet())
        return matches.filter { isMatchAllowedByStars(it, starredComps, starredTeams) }
    }

    private suspend fun resolvePrioritizedLeagueSlugs(): List<String> {
        val favorites = runCatching { credentialVault.favoriteCompetitionsFlow.first() }
            .getOrDefault(LiveCredentialVault.DEFAULT_STARRED_COMPETITIONS)
        val starredTeams = runCatching { credentialVault.favoriteTeamsFlow.first() }
            .getOrDefault(emptySet())
        val favSlugs = favorites.mapNotNull { it.defaultSlug }.distinct()
        if (favSlugs.isEmpty() && starredTeams.isEmpty()) {
            return emptyList()
        }
        val targetSlugs = if (favSlugs.isNotEmpty()) {
            favSlugs
        } else {
            LivescoreFootballProvider.PRIORITIZED_LEAGUE_SLUGS.take(6)
        }
        val catalog = getAvailableLeagues(forceRefresh = false)
        val activeSlugs = catalog.filter { it.active }.map { it.slug }.toSet()
        val resolved = if (activeSlugs.isNotEmpty()) {
            val matching = targetSlugs.filter { it in activeSlugs }
            if (matching.isNotEmpty()) matching else targetSlugs
        } else {
            targetSlugs
        }
        return resolved.take(MAX_PRIORITIZED_LEAGUES_SYNC)
    }

    private suspend fun resolveLeagueSlugForCategory(category: CompetitionCategory): String? {
        val catalog = getAvailableLeagues(forceRefresh = false)
        val slug = category.defaultSlug ?: return null
        if (catalog.isEmpty()) {
            return if (category == CompetitionCategory.CHAMPIONS_LEAGUE || category == CompetitionCategory.EUROPA_LEAGUE) {
                null
            } else {
                slug
            }
        }
        return catalog.firstOrNull { it.slug.equals(slug, ignoreCase = true) && it.active }?.slug
    }

    private suspend fun resolveLeagueSlugForMatch(match: FootballMatch): String? {
        match.leagueSlug?.takeIf { it.isNotBlank() }?.let { return it }
        LivescoreFootballProvider.extractLeagueSlugFromMatchId(match.id)?.let { return it }
        return resolveLeagueSlugForCategory(match.competitionCategory)
    }

    private fun isRateLimitedNow(nowMs: Long): Boolean = nowMs < rateLimitedUntilMs

    private fun recordRateLimit(status: FootballRateLimitStatus) {
        status.remaining?.let { rem ->
            val current = _freshnessInfo.value
            _freshnessInfo.value = current.copy(
                rateLimitRemaining = rem,
                rateLimitLimit = status.limit ?: current.rateLimitLimit
            )
            if (rem <= 2) {
                rateLimitedUntilMs = clockMs() + 15_000L
            }
        }
    }

    private fun handleApiError(err: FootballApiResult.Error) {
        if (err.isRateLimited) {
            val backoffSec = (err.retryAfterSeconds ?: 20L).coerceIn(5L, 120L)
            rateLimitedUntilMs = clockMs() + backoffSec * 1000L
        }
    }

    private fun computeTtlMs(cacheControlMaxAgeSeconds: Long?, defaultTtlMs: Long): Long {
        val ccMs = cacheControlMaxAgeSeconds?.let { it * 1000L } ?: 0L
        return max(defaultTtlMs, ccMs)
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> coalesce(key: String, block: suspend () -> T): T {
        var isOwner = false
        val deferred = inFlightMutex.withLock {
            val existing = inFlightRequests[key]
            if (existing != null) {
                existing as CompletableDeferred<T>
            } else {
                isOwner = true
                CompletableDeferred<Any?>().also { inFlightRequests[key] = it } as CompletableDeferred<T>
            }
        }

        if (!isOwner) {
            return deferred.await()
        }

        return try {
            val result = block()
            deferred.complete(result)
            result
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightMutex.withLock {
                inFlightRequests.remove(key)
            }
        }
    }

    private fun deduplicateMatches(matches: List<FootballMatch>): List<FootballMatch> {
        val byMatchKey = linkedMapOf<String, FootballMatch>()
        for (m in matches) {
            val k = "${m.dateKey}_${normalizeTeamKey(m.homeTeam.name)}_${normalizeTeamKey(m.awayTeam.name)}"
            val existing = byMatchKey[k]
            if (existing == null) {
                byMatchKey[k] = m
            } else if (existing.venueName.isNullOrBlank() && !m.venueName.isNullOrBlank()) {
                byMatchKey[k] = existing.copy(venueName = m.venueName)
            }
        }
        return byMatchKey.values.toList()
    }

    private fun normalizeTeamKey(name: String): String {
        return name.lowercase(Locale.US)
            .replace(Regex("\\b(fc|cf|sc|ac|as|afc|ssc|cd|ud|rcd|real|club)\\b"), "")
            .replace(Regex("[^a-z0-9]"), "")
    }

    private fun formatDateKey(cal: Calendar): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }.format(cal.time)
    }

    private fun CachedFixtureEntity.toDomain(): FootballMatch {
        return FootballMatch(
            id = id,
            competitionId = competitionId,
            competitionName = competitionName,
            competitionLogoUrl = competitionLogoUrl,
            competitionCountry = competitionCountry,
            competitionCategory = runCatching { CompetitionCategory.valueOf(competitionCategory) }
                .getOrDefault(CompetitionCategory.OTHER),
            homeTeam = TeamInfo(homeTeamId, homeTeamName, homeTeamLogoUrl),
            awayTeam = TeamInfo(awayTeamId, awayTeamName, awayTeamLogoUrl),
            kickoffEpochSeconds = kickoffEpochSeconds,
            dateKey = dateKey,
            status = runCatching { MatchStatus.valueOf(status) }.getOrDefault(MatchStatus.UPCOMING),
            statusShort = statusShort,
            elapsedMinutes = elapsedMinutes,
            homeScore = homeScore,
            awayScore = awayScore,
            venueName = venueName,
            leagueSlug = leagueSlug ?: LivescoreFootballProvider.extractLeagueSlugFromMatchId(id)
        )
    }

    private fun FootballMatch.toEntity(fetchedAtMs: Long): CachedFixtureEntity {
        return CachedFixtureEntity(
            id = id,
            dateKey = dateKey,
            competitionId = competitionId,
            competitionName = competitionName,
            competitionLogoUrl = competitionLogoUrl,
            competitionCountry = competitionCountry,
            competitionCategory = competitionCategory.name,
            homeTeamId = homeTeam.id,
            homeTeamName = homeTeam.name,
            homeTeamLogoUrl = homeTeam.logoUrl,
            awayTeamId = awayTeam.id,
            awayTeamName = awayTeam.name,
            awayTeamLogoUrl = awayTeam.logoUrl,
            kickoffEpochSeconds = kickoffEpochSeconds,
            status = status.name,
            statusShort = statusShort,
            elapsedMinutes = elapsedMinutes,
            homeScore = homeScore,
            awayScore = awayScore,
            venueName = venueName,
            fetchedAtMs = fetchedAtMs,
            leagueSlug = resolvedLeagueSlug()
        )
    }
}
