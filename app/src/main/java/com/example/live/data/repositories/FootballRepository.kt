package com.example.live.data.repositories

import com.example.live.data.api.ApiFootballQuotaManager
import com.example.live.data.api.FootballApiNetProvider
import com.example.live.data.api.FootballApiResult
import com.example.live.data.api.FootballDataOrgProvider
import com.example.live.data.api.FootballDataProvider
import com.example.live.data.api.OpenMatchdayProvider
import com.example.live.data.api.PublicEspnFootballProvider
import com.example.live.data.api.SportmonksFootballProvider
import com.example.live.data.api.StatsBombOpenDataProvider
import com.example.live.data.database.CachedFixtureDao
import com.example.live.data.database.CachedFixtureEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.models.CalendarDaySlot
import com.example.live.data.models.ClubOverviewBundle
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.CompetitionOverviewBundle
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDateFilter
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.UpcomingRangeFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class FootballRepository(
    private val fixtureDao: CachedFixtureDao,
    private val credentialVault: LiveCredentialVault,
    private val provider: FootballDataProvider,
    private val fallbackProvider: FootballDataProvider = PublicEspnFootballProvider(),
    private val quotaManager: ApiFootballQuotaManager = ApiFootballQuotaManager(),
    private val footballDataOrgProvider: FootballDataOrgProvider = FootballDataOrgProvider(),
    private val footballApiNetProvider: FootballApiNetProvider = FootballApiNetProvider(),
    private val sportmonksProvider: SportmonksFootballProvider = SportmonksFootballProvider(),
    private val openMatchdayProvider: OpenMatchdayProvider = OpenMatchdayProvider(),
    @Suppress("unused")
    private val statsBombProvider: StatsBombOpenDataProvider = StatsBombOpenDataProvider()
) {
    companion object {
        private const val SCHEDULE_CACHE_TTL_MS = 10 * 60_000L
        private const val LIVE_CACHE_TTL_MS = 60_000L
        private const val UPCOMING_MONTH_CACHE_TTL_MS = 25 * 60_000L
    }

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isLoadingUpcoming = MutableStateFlow(false)
    val isLoadingUpcoming: StateFlow<Boolean> = _isLoadingUpcoming.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var lastLiveRefreshMs: Long = 0L
    private var lastUpcomingMonthRefreshMs: Long = 0L
    private val lastDateRefreshMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    val hasApiKeyFlow: Flow<Boolean> = credentialVault.hasFootballApiKeyFlow
    val hasFootballDataOrgKeyFlow: Flow<Boolean> = credentialVault.hasFootballDataOrgKeyFlow
    val hasSportmonksTokenFlow: Flow<Boolean> = credentialVault.hasSportmonksTokenFlow
    val hasFootballApiNetKeyFlow: Flow<Boolean> = credentialVault.hasFootballApiNetKeyFlow

    private val publicEspnProvider: PublicEspnFootballProvider
        get() = (fallbackProvider as? PublicEspnFootballProvider) ?: PublicEspnFootballProvider()

    fun dateKeyFor(filter: MatchDateFilter): String {
        return dateKeyForOffset(filter.dayOffset)
    }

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

    suspend fun refreshFixturesForDate(
        dateFilter: MatchDateFilter,
        forceRefresh: Boolean = false
    ) {
        val dateKey = dateKeyFor(dateFilter)
        val cachedCount = fixtureDao.countFixturesForDate(dateKey)
        val lastFetched = lastDateRefreshMs[dateKey] ?: 0L
        val ttl = if (dateFilter == MatchDateFilter.TODAY) 4 * 60_000L else SCHEDULE_CACHE_TTL_MS
        if (!forceRefresh && cachedCount > 0 && lastFetched > 0L && (System.currentTimeMillis() - lastFetched) < ttl) {
            return
        }

        val apiKey = credentialVault.getFootballApiKey()
        val fdOrgKey = credentialVault.getFootballDataOrgKey()
        val activeProvider = if (apiKey.isNotBlank()) provider else fallbackProvider

        _isLoading.value = true
        _errorMessage.value = null
        try {
            val tz = TimeZone.getDefault().id
            val primaryRes = activeProvider.fetchFixturesByDate(dateKey, tz, apiKey)
            val supplemental = if (fdOrgKey.isNotBlank()) {
                when (val fdRes = footballDataOrgProvider.fetchFixturesByDate(dateKey, tz, fdOrgKey)) {
                    is FootballApiResult.Success -> fdRes.data
                    else -> emptyList()
                }
            } else {
                emptyList()
            }

            when (primaryRes) {
                is FootballApiResult.Success -> {
                    val merged = deduplicateMatches(primaryRes.data + supplemental)
                    val now = System.currentTimeMillis()
                    lastDateRefreshMs[dateKey] = now
                    fixtureDao.clearFixturesForDate(dateKey)
                    if (merged.isNotEmpty()) {
                        fixtureDao.upsertFixtures(merged.map { it.toEntity(now) })
                    }
                }
                is FootballApiResult.MissingApiKey -> {
                    if (supplemental.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        lastDateRefreshMs[dateKey] = now
                        fixtureDao.clearFixturesForDate(dateKey)
                        fixtureDao.upsertFixtures(supplemental.map { it.toEntity(now) })
                    }
                }
                is FootballApiResult.Error -> {
                    if (supplemental.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        lastDateRefreshMs[dateKey] = now
                        fixtureDao.clearFixturesForDate(dateKey)
                        fixtureDao.upsertFixtures(supplemental.map { it.toEntity(now) })
                    } else {
                        _errorMessage.value = primaryRes.message
                    }
                }
            }
        } finally {
            _isLoading.value = false
        }
    }

    suspend fun refreshUpcomingTwoMonths(forceRefresh: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && lastUpcomingMonthRefreshMs > 0L &&
            (now - lastUpcomingMonthRefreshMs) < UPCOMING_MONTH_CACHE_TTL_MS
        ) {
            return
        }
        val (startKey, endKey) = fullTwoMonthBounds()
        _isLoadingUpcoming.value = true
        try {
            val fdOrgKey = credentialVault.getFootballDataOrgKey()
            coroutineScope {
                val espnDef = async(Dispatchers.IO) {
                    publicEspnProvider.fetchFixturesByDateRange(startKey, endKey)
                }
                val fdOrgDef = if (fdOrgKey.isNotBlank()) {
                    async(Dispatchers.IO) {
                        footballDataOrgProvider.fetchFixturesInRange(startKey, endKey, TimeZone.getDefault().id, fdOrgKey)
                    }
                } else {
                    null
                }

                val res = espnDef.await()
                val fdMatches = when (val fd = fdOrgDef?.await()) {
                    is FootballApiResult.Success -> fd.data
                    else -> emptyList()
                }

                when (res) {
                    is FootballApiResult.Success -> {
                        val merged = deduplicateMatches(res.data + fdMatches)
                        lastUpcomingMonthRefreshMs = System.currentTimeMillis()
                        if (merged.isNotEmpty()) {
                            fixtureDao.upsertFixtures(merged.map { it.toEntity(lastUpcomingMonthRefreshMs) })
                        }
                        _errorMessage.value = null
                    }
                    is FootballApiResult.MissingApiKey -> Unit
                    is FootballApiResult.Error -> {
                        if (fdMatches.isNotEmpty()) {
                            lastUpcomingMonthRefreshMs = System.currentTimeMillis()
                            fixtureDao.upsertFixtures(fdMatches.map { it.toEntity(lastUpcomingMonthRefreshMs) })
                            _errorMessage.value = null
                        } else if (lastUpcomingMonthRefreshMs == 0L) {
                            _errorMessage.value = res.message
                        }
                    }
                }
            }
        } finally {
            _isLoadingUpcoming.value = false
        }
    }

    suspend fun refreshLiveFixtures(forceRefresh: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && (now - lastLiveRefreshMs) < LIVE_CACHE_TTL_MS) {
            return
        }
        val apiKey = credentialVault.getFootballApiKey()
        val fdOrgKey = credentialVault.getFootballDataOrgKey()
        val activeProvider = if (apiKey.isNotBlank()) provider else fallbackProvider

        _isLoading.value = true
        try {
            val tz = TimeZone.getDefault().id
            val res = activeProvider.fetchLiveFixtures(tz, apiKey)
            val fdLive = if (fdOrgKey.isNotBlank()) {
                when (val fd = footballDataOrgProvider.fetchLiveFixtures(tz, fdOrgKey)) {
                    is FootballApiResult.Success -> fd.data
                    else -> emptyList()
                }
            } else {
                emptyList()
            }

            when (res) {
                is FootballApiResult.Success -> {
                    val merged = deduplicateMatches(res.data + fdLive)
                    lastLiveRefreshMs = System.currentTimeMillis()
                    fixtureDao.markStaleLiveAsFinished((lastLiveRefreshMs / 1000L) - 3 * 3600L)
                    if (merged.isNotEmpty()) {
                        fixtureDao.upsertFixtures(merged.map { it.toEntity(lastLiveRefreshMs) })
                    }
                    _errorMessage.value = null
                }
                is FootballApiResult.MissingApiKey -> Unit
                is FootballApiResult.Error -> {
                    if (fdLive.isNotEmpty()) {
                        lastLiveRefreshMs = System.currentTimeMillis()
                        fixtureDao.markStaleLiveAsFinished((lastLiveRefreshMs / 1000L) - 3 * 3600L)
                        fixtureDao.upsertFixtures(fdLive.map { it.toEntity(lastLiveRefreshMs) })
                        _errorMessage.value = null
                    } else {
                        _errorMessage.value = res.message
                    }
                }
            }
        } finally {
            _isLoading.value = false
        }
    }

    suspend fun fetchMatchDetails(match: FootballMatch): Result<MatchDetailBundle> {
        quotaManager.getCachedMatchDetail(match.id)?.let { cached ->
            return Result.success(cached)
        }

        val apiKey = credentialVault.getFootballApiKey()
        val fdOrgKey = credentialVault.getFootballDataOrgKey()
        val fbNetKey = credentialVault.getFootballApiNetKey()
        val smToken = credentialVault.getSportmonksApiToken()

        val activeProvider: FootballDataProvider
        val activeKey: String
        when {
            match.id.startsWith("apifb_") && apiKey.isNotBlank() -> {
                activeProvider = provider
                activeKey = apiKey
            }
            match.id.startsWith("fdorg_") && fdOrgKey.isNotBlank() -> {
                activeProvider = footballDataOrgProvider
                activeKey = fdOrgKey
            }
            match.id.startsWith("fbanet_") && fbNetKey.isNotBlank() -> {
                activeProvider = footballApiNetProvider
                activeKey = fbNetKey
            }
            else -> {
                activeProvider = fallbackProvider
                activeKey = apiKey
            }
        }

        val primaryResult = activeProvider.fetchMatchDetails(match, activeKey)
        val baseBundle = when (primaryResult) {
            is FootballApiResult.Success -> primaryResult.data
            is FootballApiResult.MissingApiKey -> return Result.failure(IllegalStateException("API key required"))
            is FootballApiResult.Error -> {
                val secondaryFallback = if (activeProvider !== fallbackProvider) {
                    fallbackProvider.fetchMatchDetails(match, apiKey)
                } else {
                    null
                }
                if (secondaryFallback is FootballApiResult.Success) {
                    secondaryFallback.data
                } else {
                    return Result.failure(IllegalStateException(primaryResult.message))
                }
            }
        }

        val merged = coroutineScope {
            val needConfirmedHome = baseBundle.homeLineup?.confirmationStatus != LineupConfirmationStatus.CONFIRMED ||
                baseBundle.homeLineup?.starters.isNullOrEmpty()
            val needConfirmedAway = baseBundle.awayLineup?.confirmationStatus != LineupConfirmationStatus.CONFIRMED ||
                baseBundle.awayLineup?.starters.isNullOrEmpty()

            val smDef = if ((needConfirmedHome || needConfirmedAway) && smToken.isNotBlank()) {
                async(Dispatchers.IO) {
                    runCatching {
                        sportmonksProvider.fetchMatchDetailsByTeams(match, smToken)
                    }.getOrNull()
                }
            } else null

            val fdDef = if (fdOrgKey.isNotBlank() &&
                activeProvider !== footballDataOrgProvider &&
                (baseBundle.overallStandings.isEmpty() || baseBundle.headToHead == null || baseBundle.roundLabel.isNullOrBlank())
            ) {
                async(Dispatchers.IO) {
                    runCatching {
                        footballDataOrgProvider.fetchMatchDetails(match, fdOrgKey)
                    }.getOrNull()
                }
            } else null

            // Open Matchday CSV gives historical match stats/round only — SUPPORTS_LINEUPS is false
            val omdDef = if (match.status == MatchStatus.FINISHED &&
                !OpenMatchdayProvider.SUPPORTS_LINEUPS &&
                (baseBundle.stats.isEmpty() || baseBundle.roundLabel.isNullOrBlank())
            ) {
                async(Dispatchers.IO) {
                    runCatching { openMatchdayProvider.findMatchStatsAndRound(match) }.getOrNull()
                }
            } else null

            var acc = baseBundle
            val providersUsed = acc.dataProviders.toMutableList()

            val smRes = smDef?.await()
            if (smRes is FootballApiResult.Success) {
                val b = smRes.data
                val nextHome = chooseHigherPriorityLineup(acc.homeLineup, b.homeLineup)
                val nextAway = chooseHigherPriorityLineup(acc.awayLineup, b.awayLineup)
                acc = acc.copy(
                    homeLineup = nextHome,
                    awayLineup = nextAway,
                    venue = acc.venue ?: b.venue
                )
                providersUsed.addAll(b.dataProviders)
            }

            val fdRes = fdDef?.await()
            if (fdRes is FootballApiResult.Success) {
                val b = fdRes.data
                acc = acc.copy(
                    roundLabel = acc.roundLabel ?: b.roundLabel,
                    overallStandings = acc.overallStandings.ifEmpty { b.overallStandings },
                    headToHead = acc.headToHead ?: b.headToHead,
                    venue = acc.venue ?: b.venue,
                    topScorers = acc.topScorers.ifEmpty { b.topScorers }
                )
                providersUsed.addAll(b.dataProviders)
            }

            val omdRec = omdDef?.await()
            if (omdRec != null) {
                acc = acc.copy(
                    roundLabel = acc.roundLabel ?: omdRec.matchday?.let { "Matchday $it" },
                    stats = acc.stats.ifEmpty { omdRec.stats }
                )
                providersUsed.add("Open Matchday")
            }

            acc.copy(dataProviders = providersUsed.distinct())
        }

        quotaManager.cacheMatchDetailIfStable(match, merged)
        return Result.success(merged)
    }

    private fun chooseHigherPriorityLineup(
        current: TeamLineup?,
        candidate: TeamLineup?
    ): TeamLineup? {
        if (candidate == null || candidate.starters.isEmpty()) return current
        if (current == null || current.starters.isEmpty()) return candidate
        fun rank(status: LineupConfirmationStatus): Int = when (status) {
            LineupConfirmationStatus.CONFIRMED -> 3
            LineupConfirmationStatus.HISTORICAL_REFERENCE -> 2
            LineupConfirmationStatus.PROBABLE -> 1
            LineupConfirmationStatus.UNAVAILABLE -> 0
        }
        return if (rank(candidate.confirmationStatus) > rank(current.confirmationStatus)) {
            candidate
        } else {
            current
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

    suspend fun fetchCompetitionOverview(category: CompetitionCategory): CompetitionOverviewBundle {
        val (start, end) = fullTwoMonthBounds()
        val cachedMatches = fixtureDao.observeFixturesInDateRange(start, end).first()
            .map { it.toDomain() }
            .filter { category == CompetitionCategory.ALL || it.competitionCategory == category }
            .sortedBy { it.kickoffEpochSeconds }
        return publicEspnProvider.fetchCompetitionOverview(category, cachedMatches)
    }

    suspend fun fetchClubOverview(
        category: CompetitionCategory,
        teamId: Int,
        teamName: String,
        teamLogoUrl: String?
    ): ClubOverviewBundle {
        val (start, end) = fullTwoMonthBounds()
        val clubMatches = fixtureDao.observeFixturesInDateRange(start, end).first()
            .map { it.toDomain() }
            .filter {
                it.homeTeam.id == teamId || it.awayTeam.id == teamId ||
                    it.homeTeam.name.equals(teamName, ignoreCase = true) ||
                    it.awayTeam.name.equals(teamName, ignoreCase = true)
            }
            .sortedBy { it.kickoffEpochSeconds }
        return publicEspnProvider.fetchClubOverview(category, teamId, teamName, teamLogoUrl, clubMatches)
    }

    suspend fun clearCachedFixtures() {
        lastLiveRefreshMs = 0L
        lastUpcomingMonthRefreshMs = 0L
        lastDateRefreshMs.clear()
        fixtureDao.clearAllFixtures()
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
            venueName = venueName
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
            fetchedAtMs = fetchedAtMs
        )
    }
}
