package com.example.live.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CalendarDaySlot
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.ClubOverviewBundle
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.CompetitionOverviewBundle
import com.example.live.data.models.FootballFreshnessInfo
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.models.LiveProvider
import com.example.live.data.models.MatchDateFilter
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.PlayerStatLeader
import com.example.live.data.models.RepoSyncDiagnostic
import com.example.live.data.models.UpcomingRangeFilter
import com.example.live.data.repositories.BeinEpgRepository
import com.example.live.data.repositories.FootballRepository
import com.example.live.data.repositories.IptvRepository
import com.example.live.data.repositories.NowNextEpg
import com.example.live.data.worker.LiveRefreshWorker
import com.example.live.domain.models.LiveSectionTab
import com.example.live.domain.models.MatchWithChannels
import com.example.live.domain.usecases.ChannelCategoryGrouper
import com.example.live.domain.usecases.GetMatchesWithChannelsUseCase
import com.example.live.domain.usecases.LiveCategorizedDirectoryState
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import com.example.live.portraits.PlayerIdentityMatcher
import com.example.live.portraits.PlayerLookupQuery
import com.example.live.portraits.PlayerPortraitCache
import com.example.live.portraits.PlayerPortraitRepository
import com.example.live.portraits.PlayerSearchResult
import com.example.live.portraits.PortraitStatus
import com.example.live.portraits.ResolvedPortrait
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class LiveViewModel(application: Application) : AndroidViewModel(application) {

    private val safeCoroutineHandler = CoroutineExceptionHandler { _, _ -> }
    private var matchDetailJob: Job? = null

    private fun launchSafely(block: suspend CoroutineScope.() -> Unit): Job {
        return viewModelScope.launch(safeCoroutineHandler) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Prevent background network/database failures from crashing the app process
            }
        }
    }

    private val database = LiveDatabase.getInstance(application)
    val credentialVault = LiveCredentialVault(application)

    private val portraitHttpClient = com.example.BeyondApplication.httpClient(
        connectTimeoutSec = 10L,
        readTimeoutSec = 14L
    )

    private val portraitCache = PlayerPortraitCache(application.applicationContext, portraitHttpClient)

    val portraitRepository = PlayerPortraitRepository(
        dao = database.playerPortraitDao(),
        cache = portraitCache,
        credentialVault = credentialVault,
        httpClient = portraitHttpClient
    )

    private val supabaseClient = SupabaseRestClient(credentialVault)

    val footballRepository = FootballRepository(
        fixtureDao = database.fixtureDao(),
        footballCacheDao = database.footballCacheDao(),
        credentialVault = credentialVault,
        provider = LivescoreFootballProvider(),
        supabaseClient = supabaseClient
    )

    val iptvRepository = IptvRepository(
        context = application.applicationContext,
        providerDao = database.providerDao(),
        channelDao = database.channelDao(),
        mappingDao = database.mappingDao(),
        credentialVault = credentialVault,
        supabaseClient = supabaseClient,
        epgDao = database.epgProgrammeDao()
    )

    val epgRepository = BeinEpgRepository(
        epgDao = database.epgProgrammeDao(),
        credentialVault = credentialVault
    )

    private val getMatchesWithChannels = GetMatchesWithChannelsUseCase()

    private val _selectedTab = MutableStateFlow(LiveSectionTab.LIVE_MATCHES)
    val selectedTab: StateFlow<LiveSectionTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _dateFilter = MutableStateFlow(MatchDateFilter.TODAY)
    val dateFilter: StateFlow<MatchDateFilter> = _dateFilter.asStateFlow()

    private val _selectedCompetition = MutableStateFlow(CompetitionCategory.ALL)
    val selectedCompetition: StateFlow<CompetitionCategory> = _selectedCompetition.asStateFlow()

    private val _liveOnlyFilter = MutableStateFlow(false)
    val liveOnlyFilter: StateFlow<Boolean> = _liveOnlyFilter.asStateFlow()

    private val _selectedChannelCategory = MutableStateFlow("All")
    val selectedChannelCategory: StateFlow<String> = _selectedChannelCategory.asStateFlow()

    private val _selectedCountryRegion = MutableStateFlow("All Regions")
    val selectedCountryRegion: StateFlow<String> = _selectedCountryRegion.asStateFlow()

    private val _selectedLanguageFilter = MutableStateFlow("All Languages")
    val selectedLanguageFilter: StateFlow<String> = _selectedLanguageFilter.asStateFlow()

    private val _upcomingRangeFilter = MutableStateFlow(UpcomingRangeFilter.THIS_MONTH)
    val upcomingRangeFilter: StateFlow<UpcomingRangeFilter> = _upcomingRangeFilter.asStateFlow()

    private val _displayedCalendarMonthOffset = MutableStateFlow(0)
    val displayedCalendarMonthOffset: StateFlow<Int> = _displayedCalendarMonthOffset.asStateFlow()

    val displayedCalendarMonthLabel: StateFlow<String> = _displayedCalendarMonthOffset
        .map { offset -> footballRepository.monthLabel(offset) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = footballRepository.monthLabel(0)
        )

    private val _selectedCalendarDateKey = MutableStateFlow<String?>(null)
    val selectedCalendarDateKey: StateFlow<String?> = _selectedCalendarDateKey.asStateFlow()

    private val _selectedScheduleDateKey = MutableStateFlow<String?>(null)
    val selectedScheduleDateKey: StateFlow<String?> = _selectedScheduleDateKey.asStateFlow()

    private val _loadedHistoryDaysBack = MutableStateFlow(3)
    private val _isLoadingOlderFixtures = MutableStateFlow(false)
    val isLoadingOlderFixtures: StateFlow<Boolean> = _isLoadingOlderFixtures.asStateFlow()

    private val _hasMoreOlderFixtures = MutableStateFlow(false)
    val hasMoreOlderFixtures: StateFlow<Boolean> = _hasMoreOlderFixtures.asStateFlow()

    private val _selectedMatchId = MutableStateFlow<String?>(null)
    val selectedMatchId: StateFlow<String?> = _selectedMatchId.asStateFlow()

    private val _activeLiveChannel = MutableStateFlow<LiveChannel?>(null)
    val activeLiveChannel: StateFlow<LiveChannel?> = _activeLiveChannel.asStateFlow()

    private val _inspectedChannel = MutableStateFlow<LiveChannel?>(null)
    val inspectedChannel: StateFlow<LiveChannel?> = _inspectedChannel.asStateFlow()

    private val _activeChannelAlternateSources = MutableStateFlow<List<ChannelSourceEntity>>(emptyList())
    val activeChannelAlternateSources: StateFlow<List<ChannelSourceEntity>> = _activeChannelAlternateSources.asStateFlow()

    private val _isLiveSettingsOpen = MutableStateFlow(false)
    val isLiveSettingsOpen: StateFlow<Boolean> = _isLiveSettingsOpen.asStateFlow()

    private val _isProviderBusy = MutableStateFlow(false)
    val isProviderBusy: StateFlow<Boolean> = _isProviderBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private data class PagedChannelSlice(
        val signature: String = "",
        val channels: List<LiveChannel> = emptyList()
    )

    private val _localPagedState = MutableStateFlow(PagedChannelSlice())
    private val _remotePagedChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    private val _isLoadingMoreChannels = MutableStateFlow(false)
    val isLoadingMoreChannels: StateFlow<Boolean> = _isLoadingMoreChannels.asStateFlow()
    private val _hasMoreLocalChannels = MutableStateFlow(false)
    private val _hasMoreSupabaseChannels = MutableStateFlow(false)
    val hasMoreRemoteChannels: StateFlow<Boolean> = combine(
        _hasMoreLocalChannels,
        _hasMoreSupabaseChannels
    ) { localMore, remoteMore ->
        localMore || remoteMore
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )
    private val _remoteFilterTotalCount = MutableStateFlow(0)
    val remoteFilterTotalCount: StateFlow<Int> = _remoteFilterTotalCount.asStateFlow()
    private var localDirectoryOffset: Int = 0
    private var remoteDirectoryOffset: Int = 0
    private var activeDirectoryFilterSignature: String = ""
    private var directoryQueryJob: Job? = null

    private val _matchDetailBundle = MutableStateFlow<MatchDetailBundle?>(null)
    val matchDetailBundle: StateFlow<MatchDetailBundle?> = _matchDetailBundle.asStateFlow()

    private val _isLoadingMatchDetail = MutableStateFlow(false)
    val isLoadingMatchDetail: StateFlow<Boolean> = _isLoadingMatchDetail.asStateFlow()

    private val _matchDetailError = MutableStateFlow<String?>(null)
    val matchDetailError: StateFlow<String?> = _matchDetailError.asStateFlow()

    private val _competitionOverview = MutableStateFlow<CompetitionOverviewBundle?>(null)
    val competitionOverview: StateFlow<CompetitionOverviewBundle?> = _competitionOverview.asStateFlow()

    private val _isLoadingCompetition = MutableStateFlow(false)
    val isLoadingCompetition: StateFlow<Boolean> = _isLoadingCompetition.asStateFlow()

    private val _clubOverview = MutableStateFlow<ClubOverviewBundle?>(null)
    val clubOverview: StateFlow<ClubOverviewBundle?> = _clubOverview.asStateFlow()

    private val _isLoadingClub = MutableStateFlow(false)
    val isLoadingClub: StateFlow<Boolean> = _isLoadingClub.asStateFlow()

    private val _activePlayerProfile = MutableStateFlow<MatchPlayer?>(null)
    val activePlayerProfile: StateFlow<MatchPlayer?> = _activePlayerProfile.asStateFlow()

    private val _activePlayerPortrait = MutableStateFlow<ResolvedPortrait?>(null)
    val activePlayerPortrait: StateFlow<ResolvedPortrait?> = _activePlayerPortrait.asStateFlow()

    val providers: StateFlow<List<LiveProvider>> = iptvRepository.providers.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _cmsChannelsState = MutableStateFlow(com.example.beyond.business.CmsLiveChannelsState())
    val cmsChannelsState: StateFlow<com.example.beyond.business.CmsLiveChannelsState> = _cmsChannelsState.asStateFlow()
    private var lastSyncedCmsSignature: String = ""

    fun applyCmsChannelsState(cmsState: com.example.beyond.business.CmsLiveChannelsState) {
        val catImageSig = cmsState.categories.joinToString(",") { "${it.id}:${it.displayOrder}:${it.isEnabled}:${it.imageUrl}" }
        val supSig = "${cmsState.suppressedChannelKeys.size}|${cmsState.suppressedChannelNames.size}"
        val signature = "${cmsState.channelsMasterEnabled}|${cmsState.channelsCmsVersion}|${cmsState.publishedChannels.size}|$catImageSig|$supSig"
        _cmsChannelsState.value = cmsState
        if (signature == lastSyncedCmsSignature) return
        lastSyncedCmsSignature = signature
        viewModelScope.launch(safeCoroutineHandler) {
            iptvRepository.syncCmsChannels(cmsState)
            refreshDirectoryPage(reset = true)
        }
    }

    // Bounded to priority/sports/favorites/recent channels (~800 rows max) so RAM & CPU stay cool even with 31k channels in SQLite
    val allChannels: StateFlow<List<LiveChannel>> = combine(
        iptvRepository.priorityBroadcastChannels,
        _cmsChannelsState
    ) { channels, cms ->
        ChannelCategoryGrouper.filterVisibleChannels(channels, cms)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val categorizedLiveDirectory: StateFlow<LiveCategorizedDirectoryState> = combine(
        allChannels,
        _cmsChannelsState
    ) { visible, cms ->
        ChannelCategoryGrouper.buildLiveDirectoryFolders(visible, cms)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LiveCategorizedDirectoryState()
    )

    suspend fun searchAllDirectoryChannelsForAdmin(query: String, limit: Int = 80): List<LiveChannel> {
        val local = iptvRepository.searchAdminAllLocalChannels(query, limit)
        if (local.isNotEmpty() || query.isBlank()) return local
        val q = query.trim()
        return allChannels.value.filter {
            it.name.contains(q, ignoreCase = true) || it.category.contains(q, ignoreCase = true)
        }.take(limit)
    }

    private val activeLocalChannelCount: StateFlow<Int> = iptvRepository.activeChannelCountFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val channelEpgMap: StateFlow<Map<String, NowNextEpg>> = combine(
        epgRepository.observeChannelNowNextMap(allChannels),
        iptvRepository.serverEpgMap
    ) { localEpg, serverEpg ->
        if (serverEpg.isEmpty()) localEpg else serverEpg + localEpg
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap()
    )

    private val epgMatchingProgrammes = epgRepository.observeMatchingProgrammes().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val repoDiagnostics: StateFlow<List<RepoSyncDiagnostic>> = iptvRepository.repoDiagnostics.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val mappings: StateFlow<List<ChannelMapping>> = iptvRepository.mappings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val playbackPreferences: StateFlow<LivePlaybackPreferences> = iptvRepository.playbackPreferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LivePlaybackPreferences()
    )

    val footballFreshnessInfo: StateFlow<FootballFreshnessInfo> = footballRepository.freshnessInfo

    val favoriteCompetitions: StateFlow<Set<CompetitionCategory>> = credentialVault.favoriteCompetitionsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LiveCredentialVault.DEFAULT_STARRED_COMPETITIONS
    )

    val favoriteTeams: StateFlow<Set<String>> = credentialVault.favoriteTeamsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptySet()
    )

    val isLoadingFixtures: StateFlow<Boolean> = footballRepository.isLoading
    val isLoadingUpcoming: StateFlow<Boolean> = footballRepository.isLoadingUpcoming
    val fixtureError: StateFlow<String?> = footballRepository.errorMessage

    val isSupabaseConnected: Boolean
        get() = iptvRepository.isSupabaseHybridActive()

    val totalChannelCount: StateFlow<Int> = combine(
        activeLocalChannelCount,
        iptvRepository.directoryStats,
        _remoteFilterTotalCount,
        _cmsChannelsState
    ) { localCount, stats, remoteTotal, cms ->
        if (!cms.channelsMasterEnabled) {
            cms.publishedChannels.size
        } else {
            val statsTotal = if (stats != null && stats.totalActive > 0) {
                maxOf(localCount + stats.remoteOverflowCount, stats.totalActive)
            } else {
                localCount
            }
            maxOf(statsTotal, remoteTotal)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    @Suppress("UNCHECKED_CAST")
    val displayedLiveChannels: StateFlow<List<LiveChannel>> = combine(
        allChannels,
        _localPagedState,
        _remotePagedChannels,
        _selectedChannelCategory,
        _selectedCountryRegion,
        _selectedLanguageFilter,
        _searchQuery,
        _cmsChannelsState
    ) { args ->
        val priorityCache = args[0] as List<LiveChannel>
        val localPaged = args[1] as PagedChannelSlice
        val remoteChannels = args[2] as List<LiveChannel>
        val category = args[3] as String
        val region = args[4] as String
        val lang = args[5] as String
        val query = args[6] as String
        val cms = args[7] as com.example.beyond.business.CmsLiveChannelsState

        val signature = "${query.trim()}|$category|$region|$lang"
        val rawLocalFiltered = if (localPaged.signature == signature) {
            localPaged.channels
        } else {
            LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = priorityCache,
                selectedCategory = category,
                searchQuery = query,
                selectedRegion = region,
                selectedLanguage = lang,
                featuredLimit = 60
            )
        }
        val localFiltered = ChannelCategoryGrouper.filterVisibleChannels(rawLocalFiltered, cms)
        if (!cms.channelsMasterEnabled ||
            remoteChannels.isEmpty() ||
            category.equals("Favorites", ignoreCase = true) ||
            category.equals("Recent", ignoreCase = true)
        ) {
            localFiltered.distinctBy { it.id }
        } else {
            val filteredRemote = ChannelCategoryGrouper.filterVisibleChannels(remoteChannels, cms)
            val seenIds = localFiltered.mapTo(HashSet(localFiltered.size)) { it.id }
            val seenUrls = localFiltered.mapTo(HashSet(localFiltered.size)) { it.streamUrl }
            val appendedRemote = filteredRemote.filter { ch ->
                !seenIds.contains(ch.id) && !seenUrls.contains(ch.streamUrl)
            }
            (localFiltered + appendedRemote).distinctBy { it.id }
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val availableLanguageFilters: StateFlow<List<String>> = combine(
        iptvRepository.distinctLanguagesFlow,
        allChannels
    ) { dbLangs, priority ->
        val hasArabic = priority.any { it.isArabic } || dbLangs.any { it.equals("Arabic", ignoreCase = true) }
        val langs = dbLangs.map { it.trim() }.filter { it.isNotBlank() }.distinct().sorted()
        buildList {
            add("All Languages")
            if (hasArabic || langs.isEmpty()) add("Arabic")
            if ("English" in langs || langs.isEmpty()) add("English")
            if ("French" in langs) add("French")
            if ("Spanish" in langs) add("Spanish")
            langs.forEach { if (it !in this) add(it) }
        }.take(10)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = listOf("All Languages", "Arabic", "English")
    )

    val pickerChannels: StateFlow<List<LiveChannel>> = combine(
        allChannels,
        _activeLiveChannel
    ) { channels, active ->
        LiveChannelDirectoryFilter.selectPickerChannels(
            allChannels = channels,
            activeChannel = active
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val sportsChannels: StateFlow<List<LiveChannel>> = allChannels.map { list ->
        list.filter { it.isSports || it.isFootball }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val favoriteChannels: StateFlow<List<LiveChannel>> = allChannels.map { list ->
        list.filter { it.isFavorite }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val recentChannels: StateFlow<List<LiveChannel>> = allChannels.map { list ->
        list.filter { it.lastWatchedAtMs > 0L }.sortedByDescending { it.lastWatchedAtMs }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val channelCategories: StateFlow<List<String>> = combine(
        iptvRepository.distinctCategoriesFlow,
        allChannels,
        _cmsChannelsState
    ) { dbCategories, priority, cms ->
        val cmsCats = cms.categories
            .filter { it.isEnabled && it.name.isNotBlank() }
            .sortedBy { it.displayOrder }
            .map { it.name.trim() }

        if (!cms.channelsMasterEnabled) {
            val activeCmsChannelCats = priority.map { it.category.trim() }.filter { it.isNotBlank() }.distinct()
            return@combine buildList {
                add("All")
                cmsCats.forEach { if (it !in this) add(it) }
                activeCmsChannelCats.forEach { if (it !in this) add(it) }
                add("Favorites")
                add("Recent")
            }.distinct()
        }

        val hasArabicSports = priority.any { it.isArabic && (it.isSports || it.isFootball) }
        val hasIntlSports = priority.any { !it.isArabic && (it.isSports || it.isFootball) }
        val hasWorking = priority.any { it.playbackStatus == com.example.live.data.api.ArabicSportsCatalog.STATUS_WORKING }
        val hasUnavailable = priority.any {
            it.playbackStatus == com.example.live.data.api.ArabicSportsCatalog.STATUS_UNAVAILABLE ||
                !it.isPlayableInApp
        }
        val preferredOrder = listOf(
            "Football", "Sports", "Movies", "Entertainment", "Kids", "News", "Documentary"
        )
        val present = (dbCategories + priority.map { it.category })
            .mapTo(HashSet(24)) { it.trim().ifBlank { "Entertainment" } }
        val orderedKnown = preferredOrder.filter { pref ->
            present.any { it.equals(pref, ignoreCase = true) }
        }
        buildList {
            add("All")
            cmsCats.forEach { cat -> if (none { it.equals(cat, ignoreCase = true) }) add(cat) }
            if (hasArabicSports && none { it.equals("Arabic Sports", ignoreCase = true) }) add("Arabic Sports")
            if (hasIntlSports && none { it.equals("International Sports", ignoreCase = true) }) add("International Sports")
            if (hasWorking) add("Working")
            orderedKnown.forEach { okCat -> if (none { it.equals(okCat, ignoreCase = true) }) add(okCat) }
            add("Favorites")
            add("Recent")
            if (hasUnavailable) add("Unavailable")
        }.distinct()
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = listOf("All", "Arabic Sports", "International Sports", "Working", "Movies", "News", "Favorites")
    )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val rawDateFixtures: StateFlow<List<FootballMatch>> = combine(
        _dateFilter.flatMapLatest { filter -> footballRepository.observeFixtures(filter) },
        favoriteCompetitions,
        favoriteTeams
    ) { list, comps, teams ->
        list.filter { FootballRepository.isMatchAllowedByStars(it, comps, teams) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val rawLiveFixtures: StateFlow<List<FootballMatch>> = combine(
        footballRepository.observeLiveFixtures(),
        favoriteCompetitions,
        favoriteTeams
    ) { list, comps, teams ->
        list.filter { FootballRepository.isMatchAllowedByStars(it, comps, teams) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val rawTwoMonthFixtures: StateFlow<List<FootballMatch>> = run {
        val (start, end) = footballRepository.fullTwoMonthBounds()
        combine(
            footballRepository.observeFixturesInRange(start, end),
            favoriteCompetitions,
            favoriteTeams
        ) { list, comps, teams ->
            list.filter { FootballRepository.isMatchAllowedByStars(it, comps, teams) }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val rawContinuousHistoryFixtures: StateFlow<List<FootballMatch>> = combine(
        _loadedHistoryDaysBack.flatMapLatest { daysBack ->
            val startKey = footballRepository.continuousHistoryStartDateKey(daysBack)
            val todayKey = footballRepository.dateKeyFor(MatchDateFilter.TODAY)
            footballRepository.observeFixturesInRange(startKey, todayKey)
        },
        favoriteCompetitions,
        favoriteTeams
    ) { list, comps, teams ->
        list.filter { FootballRepository.isMatchAllowedByStars(it, comps, teams) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val broadcastContextFlow = combine(
        allChannels,
        mappings,
        epgMatchingProgrammes
    ) { channels, channelMappings, programmes ->
        Triple(channels, channelMappings, programmes)
    }

    val allDateMatchesWithChannels: StateFlow<List<MatchWithChannels>> = combine(
        rawDateFixtures,
        rawLiveFixtures,
        broadcastContextFlow,
        _dateFilter
    ) { dateList, liveList, (channels, channelMappings, programmes), currentFilter ->
        val merged = if (currentFilter == MatchDateFilter.TODAY) {
            (liveList + dateList).distinctBy { it.id }
        } else {
            dateList
        }
        val sorted = merged.sortedWith(
            compareBy<FootballMatch> {
                when (it.status) {
                    MatchStatus.LIVE -> 0
                    MatchStatus.UPCOMING -> 1
                    MatchStatus.FINISHED -> 2
                    MatchStatus.POSTPONED -> 3
                }
            }.thenByDescending { it.involvesSaudiClub }
                .thenBy { it.competitionCategory.priorityRank }
                .thenBy { it.kickoffEpochSeconds }
        )
        getMatchesWithChannels(sorted, channels, channelMappings, programmes)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val twoMonthFixturesWithChannels: StateFlow<List<MatchWithChannels>> = combine(
        rawTwoMonthFixtures,
        broadcastContextFlow
    ) { fixtures, (channels, channelMappings, programmes) ->
        val sorted = fixtures.sortedWith(
            compareBy<FootballMatch> { it.kickoffEpochSeconds }
                .thenBy { it.competitionCategory.priorityRank }
                .thenByDescending { it.involvesSaudiClub }
        )
        getMatchesWithChannels(sorted, channels, channelMappings, programmes)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val calendarSlots: StateFlow<List<CalendarDaySlot>> = combine(
        _displayedCalendarMonthOffset,
        rawTwoMonthFixtures,
        _selectedCompetition
    ) { monthOffset, fixtures, selectedComp ->
        val filtered = if (selectedComp == CompetitionCategory.ALL) fixtures
        else fixtures.filter { it.competitionCategory == selectedComp }
        val countsByDate = filtered.groupingBy { it.dateKey }.eachCount()
        footballRepository.buildCalendarSlotsForMonth(monthOffset, countsByDate)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = footballRepository.buildCalendarSlotsForMonth(0, emptyMap())
    )

    val scheduleDaySlots: StateFlow<List<CalendarDaySlot>> = combine(
        rawDateFixtures,
        rawTwoMonthFixtures,
        _selectedCompetition
    ) { dateFixtures, twoMonthFixtures, selectedComp ->
        val merged = (dateFixtures + twoMonthFixtures).distinctBy { it.id }
        val filtered = if (selectedComp == CompetitionCategory.ALL) merged
        else merged.filter { it.competitionCategory == selectedComp }
        val countsByDate = filtered.groupingBy { it.dateKey }.eachCount()
        footballRepository.buildSixtyDayScheduleSlots(countsByDate)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = footballRepository.buildSixtyDayScheduleSlots(emptyMap())
    )

    val upcomingFilteredMatches: StateFlow<List<MatchWithChannels>> = combine(
        twoMonthFixturesWithChannels,
        _upcomingRangeFilter,
        _selectedCalendarDateKey,
        _selectedCompetition,
        _searchQuery
    ) { allUpcoming, rangeFilter, selectedDateKey, competition, query ->
        val (rangeStart, rangeEnd) = footballRepository.rangeKeysForUpcomingFilter(rangeFilter)
        val trimmed = query.trim().lowercase()
        allUpcoming.filter { mwc ->
            val m = mwc.match
            val datePass = if (!selectedDateKey.isNullOrBlank()) {
                m.dateKey == selectedDateKey
            } else {
                m.dateKey >= rangeStart && m.dateKey <= rangeEnd
            }
            val compPass = competition == CompetitionCategory.ALL || m.competitionCategory == competition
            val queryPass = trimmed.isBlank() ||
                m.homeTeam.name.lowercase().contains(trimmed) ||
                m.awayTeam.name.lowercase().contains(trimmed) ||
                m.competitionName.lowercase().contains(trimmed)
            datePass && compPass && queryPass
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val scheduleFilteredBaseMatches: kotlinx.coroutines.flow.Flow<List<MatchWithChannels>> = combine(
        allDateMatchesWithChannels,
        twoMonthFixturesWithChannels,
        _selectedScheduleDateKey
    ) { dateMatches, upcomingMatches, selectedScheduleKey ->
        if (selectedScheduleKey.isNullOrBlank()) {
            dateMatches
        } else {
            (dateMatches + upcomingMatches)
                .distinctBy { it.match.id }
                .filter { it.match.dateKey == selectedScheduleKey }
        }
    }

    val liveMatchesWithChannels: StateFlow<List<MatchWithChannels>> = combine(
        rawLiveFixtures,
        broadcastContextFlow
    ) { liveList, (channels, channelMappings, programmes) ->
        val sorted = liveList.sortedWith(
            compareByDescending<FootballMatch> { it.involvesSaudiClub }
                .thenBy { it.competitionCategory.priorityRank }
                .thenBy { it.kickoffEpochSeconds }
        )
        getMatchesWithChannels(sorted, channels, channelMappings, programmes)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val filteredMatches: StateFlow<List<MatchWithChannels>> = combine(
        scheduleFilteredBaseMatches,
        liveMatchesWithChannels,
        _selectedCompetition,
        _liveOnlyFilter,
        _searchQuery
    ) { list, livePool, competition, liveOnly, query ->
        val trimmed = query.trim().lowercase()
        val sourceList = if (liveOnly) {
            (livePool + list.filter { it.match.isLive }).distinctBy { it.match.id }
        } else {
            list
        }
        sourceList.filter { mwc ->
            val m = mwc.match
            val compPass = competition == CompetitionCategory.ALL || m.competitionCategory == competition
            val livePass = !liveOnly || m.isLive
            val queryPass = trimmed.isBlank() ||
                m.homeTeam.name.lowercase().contains(trimmed) ||
                m.awayTeam.name.lowercase().contains(trimmed) ||
                m.competitionName.lowercase().contains(trimmed)
            compPass && livePass && queryPass
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val continuousRawMatches: kotlinx.coroutines.flow.Flow<List<FootballMatch>> = combine(
        rawLiveFixtures,
        rawDateFixtures,
        rawContinuousHistoryFixtures,
        rawTwoMonthFixtures,
        favoriteCompetitions,
        favoriteTeams
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val liveList = args[0] as List<FootballMatch>
        @Suppress("UNCHECKED_CAST")
        val dateList = args[1] as List<FootballMatch>
        @Suppress("UNCHECKED_CAST")
        val historyList = args[2] as List<FootballMatch>
        @Suppress("UNCHECKED_CAST")
        val upcomingTwoMonth = args[3] as List<FootballMatch>
        @Suppress("UNCHECKED_CAST")
        val favorites = args[4] as Set<CompetitionCategory>
        @Suppress("UNCHECKED_CAST")
        val favTeams = args[5] as Set<String>
        val todayKey = footballRepository.dateKeyFor(MatchDateFilter.TODAY)
        sortContinuousFixtures(
            matches = (liveList + dateList + historyList + upcomingTwoMonth).distinctBy { it.id },
            todayKey = todayKey,
            favorites = favorites,
            favoriteTeams = favTeams
        )
    }.flowOn(Dispatchers.Default)

    fun todayDateKey(): String = footballRepository.dateKeyFor(MatchDateFilter.TODAY)

    val continuousFixtures: StateFlow<List<MatchWithChannels>> = combine(
        continuousRawMatches,
        broadcastContextFlow,
        _searchQuery,
        _liveOnlyFilter
    ) { matches, (channels, channelMappings, programmes), query, liveOnly ->
        val trimmed = query.trim().lowercase()
        val filtered = matches.filter { m ->
            val livePass = !liveOnly || m.isLive
            val queryPass = trimmed.isBlank() ||
                m.homeTeam.name.lowercase().contains(trimmed) ||
                m.awayTeam.name.lowercase().contains(trimmed) ||
                m.competitionName.lowercase().contains(trimmed)
            livePass && queryPass
        }
        getMatchesWithChannels(filtered, channels, channelMappings, programmes)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val selectedMatchDetail: StateFlow<MatchWithChannels?> = combine(
        _selectedMatchId,
        allDateMatchesWithChannels,
        liveMatchesWithChannels,
        twoMonthFixturesWithChannels,
        continuousFixtures
    ) { matchId, dateMatches, liveMatches, upcomingMatches, continuousList ->
        if (matchId == null) null
        else liveMatches.firstOrNull { it.match.id == matchId }
            ?: dateMatches.firstOrNull { it.match.id == matchId }
            ?: continuousList.firstOrNull { it.match.id == matchId }
            ?: upcomingMatches.firstOrNull { it.match.id == matchId }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    init {
        val startupCfg = com.example.performance.DevicePerformanceMonitor.currentConfig()
        runCatching { LiveRefreshWorker.schedulePeriodicRefresh(application) }
        launchSafely {
            iptvRepository.syncImportedPriorityChannels(validateStreams = false)
            iptvRepository.syncExtendedLiveChannels(validateStreams = false)
            refreshDirectoryPage(reset = true)
        }
        launchSafely {
            if (startupCfg.coolDownMode) {
                delay(400L)
            }
            footballRepository.refreshFixturesForDate(MatchDateFilter.TODAY, forceRefresh = false)
            footballRepository.refreshLiveFixtures(forceRefresh = false)
            runCatching { com.example.widget.BeyondWidgetHelpers.requestAllUpdates(getApplication()) }
            delay(startupCfg.staggerStartupDelayMs)
            val (daysLoaded, hasMore) = footballRepository.loadPreviousFixtureDays(
                currentDaysBack = 0,
                batchDays = 3
            )
            if (daysLoaded > _loadedHistoryDaysBack.value) {
                _loadedHistoryDaysBack.value = daysLoaded
            }
            _hasMoreOlderFixtures.value = hasMore
            footballRepository.refreshUpcomingTwoMonths(forceRefresh = false)
        }
        launchSafely {
            delay(startupCfg.staggerStartupDelayMs)
            iptvRepository.ensurePublicIptvSourceIfNeeded(forceRestore = false)
            refreshDirectoryPage(reset = true)
            epgRepository.refreshForBackgroundMatching()
            val probeLimit = com.example.performance.DevicePerformanceMonitor.currentConfig().startupProbeLimit
            if (probeLimit > 0) {
                iptvRepository.validateSportsAndHighlightedSources(force = false, maxToProbe = probeLimit)
            }
        }
        launchSafely {
            combine(
                _selectedTab,
                _searchQuery,
                _selectedChannelCategory,
                _selectedCountryRegion,
                _selectedLanguageFilter
            ) { tab, query, category, region, language ->
                listOf(tab.name, query.trim(), category, region, language)
            }
                .distinctUntilChanged()
                .collect {
                    val hasActiveQuery = _searchQuery.value.isNotBlank()
                    if (_selectedTab.value == LiveSectionTab.ALL_CHANNELS || hasActiveQuery) {
                        refreshDirectoryPage(reset = true, debounceMs = if (hasActiveQuery) 220L else 0L)
                    }
                }
        }
    }

    fun loadMoreRemoteChannels() {
        if (_isLoadingMoreChannels.value || !hasMoreRemoteChannels.value) return
        refreshDirectoryPage(reset = false)
    }

    private fun refreshDirectoryPage(reset: Boolean, debounceMs: Long = 0L) {
        val category = _selectedChannelCategory.value
        val region = _selectedCountryRegion.value
        val language = _selectedLanguageFilter.value
        val query = _searchQuery.value.trim()
        val signature = "$query|$category|$region|$language"

        if (reset) {
            directoryQueryJob?.cancel()
            val signatureChanged = signature != activeDirectoryFilterSignature
            activeDirectoryFilterSignature = signature
            localDirectoryOffset = 0
            remoteDirectoryOffset = 0
            if (signatureChanged) {
                _localPagedState.value = PagedChannelSlice(signature = signature, channels = emptyList())
                _remotePagedChannels.value = emptyList()
            }
        }

        val requestLocalOffset = if (reset) 0 else localDirectoryOffset
        val requestRemoteOffset = if (reset) 0 else remoteDirectoryOffset
        val pageSize = 60

        directoryQueryJob = viewModelScope.launch(safeCoroutineHandler) {
            if (debounceMs > 0L) delay(debounceMs)
            _isLoadingMoreChannels.value = true
            try {
                // 1. Paginate local SQLite catalog (handles 31k+ channels smoothly in ~2-5ms per page)
                val masterEnabled = _cmsChannelsState.value.channelsMasterEnabled
                val shouldFetchLocal = reset || _hasMoreLocalChannels.value
                if (shouldFetchLocal) {
                    val localPage = iptvRepository.queryLocalDirectoryPage(
                        query = query,
                        category = category,
                        region = region,
                        language = language,
                        limit = pageSize,
                        offset = requestLocalOffset
                    )
                    if (activeDirectoryFilterSignature != signature) return@launch
                    val filteredSlice = if (masterEnabled) {
                        localPage.channels
                    } else {
                        localPage.channels.filter { it.providerId == IptvRepository.CMS_PROVIDER_ID }
                    }
                    val mergedLocal = if (reset) {
                        filteredSlice.distinctBy { it.id }
                    } else {
                        (_localPagedState.value.channels + filteredSlice).distinctBy { it.id }
                    }
                    _localPagedState.value = PagedChannelSlice(signature = signature, channels = mergedLocal)
                    localDirectoryOffset = requestLocalOffset + localPage.channels.size
                    _hasMoreLocalChannels.value = masterEnabled && localPage.hasMore
                }

                // 2. Also paginate remote Supabase directory ONLY if master switch enabled AND populated
                val skipRemote = !masterEnabled ||
                    category.equals("Favorites", ignoreCase = true) ||
                    category.equals("Recent", ignoreCase = true) ||
                    !iptvRepository.isSupabaseHybridActive() ||
                    !iptvRepository.isSupabaseRemoteDirectoryPopulated()

                if (skipRemote) {
                    _remotePagedChannels.value = emptyList()
                    _hasMoreSupabaseChannels.value = false
                    _remoteFilterTotalCount.value = 0
                } else if (reset || _hasMoreSupabaseChannels.value) {
                    val res = iptvRepository.fetchRemoteDirectoryPage(
                        query = query,
                        category = category,
                        region = region,
                        language = language,
                        excludePriority = query.isBlank(),
                        limit = pageSize,
                        offset = requestRemoteOffset
                    )
                    if (activeDirectoryFilterSignature != signature) return@launch
                    res.onSuccess { page ->
                        val newItems = page.channels.map { it.channel }
                        val merged = if (reset) {
                            newItems.distinctBy { it.id }
                        } else {
                            (_remotePagedChannels.value + newItems).distinctBy { it.id }
                        }
                        _remotePagedChannels.value = merged
                        remoteDirectoryOffset = requestRemoteOffset + newItems.size
                        _remoteFilterTotalCount.value = page.totalCount
                        _hasMoreSupabaseChannels.value = newItems.isNotEmpty() && remoteDirectoryOffset < page.totalCount
                    }.onFailure {
                        if (reset) {
                            _hasMoreSupabaseChannels.value = false
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (reset) {
                    _hasMoreLocalChannels.value = false
                    _hasMoreSupabaseChannels.value = false
                }
            } finally {
                if (activeDirectoryFilterSignature == signature) {
                    _isLoadingMoreChannels.value = false
                }
            }
        }
    }

    fun onLiveHubOpened() {
        launchSafely {
            footballRepository.refreshFixturesForDate(MatchDateFilter.TODAY, forceRefresh = false)
            footballRepository.refreshLiveFixtures(forceRefresh = false)
            val (daysLoaded, hasMore) = footballRepository.loadPreviousFixtureDays(
                currentDaysBack = 0,
                batchDays = 3
            )
            if (daysLoaded > _loadedHistoryDaysBack.value) {
                _loadedHistoryDaysBack.value = daysLoaded
            }
            if (!_hasMoreOlderFixtures.value && hasMore) {
                _hasMoreOlderFixtures.value = true
            }
            footballRepository.refreshUpcomingTwoMonths(forceRefresh = false)
            runCatching { com.example.widget.BeyondWidgetHelpers.requestAllUpdates(getApplication()) }
            launchSafely {
                footballRepository.retryMissingHighlightsForRecentFinished(maxMatches = 4)
            }
        }
    }

    fun loadOlderFixtures() {
        if (_isLoadingOlderFixtures.value || !_hasMoreOlderFixtures.value) return
        viewModelScope.launch(safeCoroutineHandler) {
            _isLoadingOlderFixtures.value = true
            try {
                val (nextDaysBack, hasMore) = footballRepository.loadPreviousFixtureDays(
                    currentDaysBack = _loadedHistoryDaysBack.value,
                    batchDays = 3
                )
                _loadedHistoryDaysBack.value = nextDaysBack
                _hasMoreOlderFixtures.value = hasMore
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep existing cached days untouched on transient error
            } finally {
                _isLoadingOlderFixtures.value = false
            }
        }
    }

    fun toggleFavoriteCompetition(category: CompetitionCategory) {
        launchSafely {
            credentialVault.toggleFavoriteCompetition(category)
            refreshStarredFeedsImmediate()
            com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueImmediate(getApplication())
        }
    }

    fun toggleFavoriteTeam(teamName: String) {
        launchSafely {
            credentialVault.toggleFavoriteTeam(teamName)
            refreshStarredFeedsImmediate()
            com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueImmediate(getApplication())
        }
    }

    private suspend fun refreshStarredFeedsImmediate() {
        footballRepository.refreshFixturesForDate(MatchDateFilter.TODAY, forceRefresh = true)
        footballRepository.refreshLiveFixtures(forceRefresh = true)
        footballRepository.loadPreviousFixtureDays(currentDaysBack = 0, batchDays = 3)
        footballRepository.refreshUpcomingTwoMonths(forceRefresh = true)
        runCatching { com.example.widget.BeyondWidgetHelpers.requestAllUpdates(getApplication()) }
    }

    fun selectTab(tab: LiveSectionTab) {
        _selectedTab.value = tab
        if (tab == LiveSectionTab.ALL_CHANNELS &&
            _localPagedState.value.channels.isEmpty() &&
            !_isLoadingMoreChannels.value
        ) {
            refreshDirectoryPage(reset = true)
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectDateFilter(filter: MatchDateFilter) {
        _selectedScheduleDateKey.value = null
        _dateFilter.value = filter
        launchSafely {
            footballRepository.refreshFixturesForDate(filter, forceRefresh = false)
        }
    }

    fun selectScheduleDateKey(dateKey: String?) {
        val next = if (_selectedScheduleDateKey.value == dateKey) null else dateKey
        _selectedScheduleDateKey.value = next
        if (next != null) {
            val matchingFilter = MatchDateFilter.entries.firstOrNull {
                footballRepository.dateKeyFor(it) == next
            }
            if (matchingFilter != null) {
                _dateFilter.value = matchingFilter
            }
            launchSafely {
                footballRepository.refreshUpcomingTwoMonths(forceRefresh = false)
            }
        }
    }

    fun selectUpcomingRangeFilter(filter: UpcomingRangeFilter) {
        _upcomingRangeFilter.value = filter
        _selectedCalendarDateKey.value = null
        _displayedCalendarMonthOffset.value = if (filter == UpcomingRangeFilter.NEXT_MONTH) 1 else 0
        launchSafely {
            footballRepository.refreshUpcomingTwoMonths(forceRefresh = false)
        }
    }

    fun selectCalendarMonthOffset(offset: Int) {
        val clamped = offset.coerceIn(0, 1)
        _displayedCalendarMonthOffset.value = clamped
        _selectedCalendarDateKey.value = null
        _upcomingRangeFilter.value = if (clamped == 1) {
            UpcomingRangeFilter.NEXT_MONTH
        } else {
            UpcomingRangeFilter.THIS_MONTH
        }
    }

    fun selectCalendarDay(dateKey: String?) {
        _selectedCalendarDateKey.value = if (_selectedCalendarDateKey.value == dateKey) null else dateKey
    }

    fun refreshUpcomingFixtures(forceRefresh: Boolean = true) {
        launchSafely {
            footballRepository.refreshUpcomingTwoMonths(forceRefresh = forceRefresh)
        }
    }

    fun selectCompetition(category: CompetitionCategory) {
        _selectedCompetition.value = category
    }

    fun toggleLiveOnlyFilter() {
        val next = !_liveOnlyFilter.value
        _liveOnlyFilter.value = next
        if (next) {
            launchSafely {
                footballRepository.refreshLiveFixtures(forceRefresh = true)
            }
        }
    }

    fun selectChannelCategory(category: String) {
        _selectedChannelCategory.value = category
    }

    fun selectCountryRegion(region: String) {
        _selectedCountryRegion.value = if (_selectedCountryRegion.value == region) "All Regions" else region
    }

    fun selectLanguageFilter(language: String) {
        _selectedLanguageFilter.value = if (_selectedLanguageFilter.value == language) "All Languages" else language
    }

    fun applyChannelFilters(
        category: String,
        region: String,
        language: String,
        liveOnly: Boolean? = null
    ) {
        _selectedChannelCategory.value = category.ifBlank { "All" }
        _selectedCountryRegion.value = region.ifBlank { "All Regions" }
        _selectedLanguageFilter.value = language.ifBlank { "All Languages" }
        if (liveOnly != null) {
            _liveOnlyFilter.value = liveOnly
            if (liveOnly) {
                launchSafely {
                    footballRepository.refreshLiveFixtures(forceRefresh = true)
                }
            }
        }
    }

    fun resetChannelFilters() {
        _selectedChannelCategory.value = "All"
        _selectedCountryRegion.value = "All Regions"
        _selectedLanguageFilter.value = "All Languages"
        _liveOnlyFilter.value = false
    }

    fun openMatchDetail(matchId: String) {
        _selectedMatchId.value = matchId
        _matchDetailBundle.value = null
        _matchDetailError.value = null
        val match = liveMatchesWithChannels.value.firstOrNull { it.match.id == matchId }?.match
            ?: allDateMatchesWithChannels.value.firstOrNull { it.match.id == matchId }?.match
            ?: continuousFixtures.value.firstOrNull { it.match.id == matchId }?.match
            ?: twoMonthFixturesWithChannels.value.firstOrNull { it.match.id == matchId }?.match
            ?: rawLiveFixtures.value.firstOrNull { it.id == matchId }
            ?: rawDateFixtures.value.firstOrNull { it.id == matchId }
            ?: rawContinuousHistoryFixtures.value.firstOrNull { it.id == matchId }
            ?: rawTwoMonthFixtures.value.firstOrNull { it.id == matchId }
        if (match != null) {
            loadMatchDetails(match)
        }
    }

    fun openMatchDetail(match: FootballMatch) {
        _selectedMatchId.value = match.id
        _matchDetailBundle.value = null
        _matchDetailError.value = null
        loadMatchDetails(match)
    }

    fun loadMatchDetails(match: FootballMatch) {
        matchDetailJob?.cancel()
        matchDetailJob = viewModelScope.launch(safeCoroutineHandler) {
            _isLoadingMatchDetail.value = true
            _matchDetailError.value = null
            try {
                val res = footballRepository.fetchMatchDetailsProgressive(match) { partial ->
                    if (_selectedMatchId.value == match.id) {
                        _matchDetailBundle.value = partial
                    }
                }
                res.fold(
                    onSuccess = { bundle ->
                        if (_selectedMatchId.value == match.id) {
                            _matchDetailBundle.value = bundle
                            launchSafely { enrichMatchBundlePortraits(match, bundle) }
                        }
                    },
                    onFailure = { err ->
                        if (_selectedMatchId.value == match.id && _matchDetailBundle.value == null) {
                            _matchDetailError.value = err.message ?: "Unable to load match lineups & stats"
                        }
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (_selectedMatchId.value == match.id && _matchDetailBundle.value == null) {
                    _matchDetailError.value = t.message ?: "Unable to load match lineups & stats"
                }
            } finally {
                if (_selectedMatchId.value == match.id) {
                    _isLoadingMatchDetail.value = false
                }
            }
        }
    }

    private suspend fun enrichMatchBundlePortraits(
        match: FootballMatch,
        bundle: MatchDetailBundle
    ) {
        val queries = linkedMapOf<String, PlayerLookupQuery>()

        fun addPlayerQuery(
            id: String,
            name: String,
            dob: String? = null,
            nat: String? = null,
            club: String? = null,
            existingUrl: String? = null
        ) {
            if (name.isBlank()) return
            val stableId = stablePortraitKey(id, name)
            if (!queries.containsKey(stableId)) {
                queries[stableId] = PlayerLookupQuery(
                    internalPlayerId = stableId,
                    displayName = name,
                    dateOfBirth = dob,
                    nationality = nat,
                    clubName = club,
                    playerSourceId = id.takeIf { it.isNotBlank() && it.all(Char::isDigit) },
                    existingPhotoUrl = existingUrl
                )
            }
        }

        bundle.homeLineup?.let { lineup ->
            val club = lineup.teamName.ifBlank { match.homeTeam.name }
            (lineup.starters + lineup.subbedInPlayers + lineup.benchPlayers).forEach { p ->
                addPlayerQuery(p.id, p.name, p.dateOfBirth, p.nationality, p.teamName ?: club, p.photoUrl)
            }
            if (!lineup.coachName.isNullOrBlank()) {
                addPlayerQuery("coach_${lineup.coachName}", lineup.coachName, null, null, club, lineup.coachPhotoUrl)
            }
        }
        bundle.awayLineup?.let { lineup ->
            val club = lineup.teamName.ifBlank { match.awayTeam.name }
            (lineup.starters + lineup.subbedInPlayers + lineup.benchPlayers).forEach { p ->
                addPlayerQuery(p.id, p.name, p.dateOfBirth, p.nationality, p.teamName ?: club, p.photoUrl)
            }
            if (!lineup.coachName.isNullOrBlank()) {
                addPlayerQuery("coach_${lineup.coachName}", lineup.coachName, null, null, club, lineup.coachPhotoUrl)
            }
        }
        bundle.keyPlayers.forEach { kp ->
            kp.homePlayer?.let { p ->
                addPlayerQuery(p.id, p.name, null, p.nationality, match.homeTeam.name, p.photoUrl)
            }
            kp.awayPlayer?.let { p ->
                addPlayerQuery(p.id, p.name, null, p.nationality, match.awayTeam.name, p.photoUrl)
            }
        }
        bundle.events.forEach { ev ->
            if (!ev.playerName.isNullOrBlank()) {
                val club = when (ev.teamSide) {
                    com.example.live.data.models.TeamSide.HOME -> match.homeTeam.name
                    com.example.live.data.models.TeamSide.AWAY -> match.awayTeam.name
                    else -> null
                }
                addPlayerQuery(ev.playerId ?: ev.playerName, ev.playerName, null, ev.playerNationality, club, ev.playerPhotoUrl)
            }
            if (!ev.assistPlayerName.isNullOrBlank()) {
                addPlayerQuery(ev.assistPlayerId ?: ev.assistPlayerName, ev.assistPlayerName, null, null, null, ev.assistPlayerPhotoUrl)
            }
        }
        (bundle.topScorers + bundle.topAssists).forEach { l ->
            addPlayerQuery(l.playerId, l.name, null, l.nationality, l.teamName, l.photoUrl)
        }

        if (queries.isEmpty()) return
        val resolvedMap = portraitRepository.resolveBatch(queries.values.toList())

        fun bestUrl(id: String?, name: String?, currentUrl: String?): String? {
            if (name.isNullOrBlank()) return currentUrl
            val key = stablePortraitKey(id.orEmpty(), name)
            val resolved = resolvedMap[key] ?: return currentUrl
            return resolved.toUiModelUri() ?: currentUrl
        }

        fun mapPlayer(p: MatchPlayer): MatchPlayer {
            val key = stablePortraitKey(p.id, p.name)
            val resolved = resolvedMap[key]
            val url = resolved?.toUiModelUri() ?: p.photoUrl
            return p.copy(
                photoUrl = url,
                portraitAttribution = resolved?.attribution ?: p.portraitAttribution
            )
        }

        fun mapLineup(l: com.example.live.data.models.TeamLineup?): com.example.live.data.models.TeamLineup? {
            if (l == null) return null
            val coachPhoto = bestUrl("coach_${l.coachName}", l.coachName, l.coachPhotoUrl)
            return l.copy(
                coachPhotoUrl = coachPhoto,
                starters = l.starters.map(::mapPlayer),
                subbedInPlayers = l.subbedInPlayers.map(::mapPlayer),
                benchPlayers = l.benchPlayers.map(::mapPlayer)
            )
        }

        fun mapLeader(leader: PlayerStatLeader): PlayerStatLeader {
            val url = bestUrl(leader.playerId, leader.name, leader.photoUrl)
            return leader.copy(photoUrl = url)
        }

        val updated = bundle.copy(
            homeLineup = mapLineup(bundle.homeLineup),
            awayLineup = mapLineup(bundle.awayLineup),
            keyPlayers = bundle.keyPlayers.map { kp ->
                kp.copy(
                    homePlayer = kp.homePlayer?.let { p ->
                        p.copy(photoUrl = bestUrl(p.id, p.name, p.photoUrl))
                    },
                    awayPlayer = kp.awayPlayer?.let { p ->
                        p.copy(photoUrl = bestUrl(p.id, p.name, p.photoUrl))
                    }
                )
            },
            events = bundle.events.map { ev ->
                ev.copy(
                    playerPhotoUrl = bestUrl(ev.playerId, ev.playerName, ev.playerPhotoUrl),
                    assistPlayerPhotoUrl = bestUrl(ev.assistPlayerId, ev.assistPlayerName, ev.assistPlayerPhotoUrl)
                )
            },
            topScorers = bundle.topScorers.map(::mapLeader),
            topAssists = bundle.topAssists.map(::mapLeader)
        )

        if (_selectedMatchId.value == match.id) {
            _matchDetailBundle.value = updated
        }
    }

    fun openCompetitionOverview(category: CompetitionCategory) {
        if (category == CompetitionCategory.ALL || category == CompetitionCategory.OTHER) return
        viewModelScope.launch(safeCoroutineHandler) {
            _isLoadingCompetition.value = true
            try {
                val bundle = footballRepository.fetchCompetitionOverview(category)
                _competitionOverview.value = bundle
                val leaderQueries = (bundle.topScorers + bundle.topAssists)
                    .distinctBy { it.playerId.ifBlank { it.name } }
                    .map { l ->
                        PlayerLookupQuery(
                            internalPlayerId = stablePortraitKey(l.playerId, l.name),
                            displayName = l.name,
                            nationality = l.nationality,
                            clubName = l.teamName,
                            playerSourceId = l.playerId.takeIf { it.all(Char::isDigit) },
                            existingPhotoUrl = l.photoUrl
                        )
                    }
                if (leaderQueries.isNotEmpty()) {
                    val resolved = portraitRepository.resolveBatch(leaderQueries)
                    val cur = _competitionOverview.value
                    if (cur != null && cur.category == category) {
                        _competitionOverview.value = cur.copy(
                            topScorers = cur.topScorers.map { l ->
                                val r = resolved[stablePortraitKey(l.playerId, l.name)]
                                l.copy(photoUrl = r?.toUiModelUri() ?: l.photoUrl)
                            },
                            topAssists = cur.topAssists.map { l ->
                                val r = resolved[stablePortraitKey(l.playerId, l.name)]
                                l.copy(photoUrl = r?.toUiModelUri() ?: l.photoUrl)
                            }
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            } finally {
                _isLoadingCompetition.value = false
            }
        }
    }

    fun dismissCompetitionOverview() {
        _competitionOverview.value = null
    }

    fun openClubOverview(
        category: CompetitionCategory,
        teamId: Int,
        teamName: String,
        teamLogoUrl: String?
    ) {
        if (teamId <= 0 && teamName.isBlank()) return
        viewModelScope.launch(safeCoroutineHandler) {
            _isLoadingClub.value = true
            try {
                val bundle = footballRepository.fetchClubOverview(category, teamId, teamName, teamLogoUrl)
                _clubOverview.value = bundle
                val queries = bundle.squad.map { p ->
                    PlayerLookupQuery(
                        internalPlayerId = stablePortraitKey(p.id, p.name),
                        displayName = p.name,
                        dateOfBirth = p.dateOfBirth,
                        nationality = p.nationality,
                        clubName = teamName,
                        playerSourceId = p.id.takeIf { it.all(Char::isDigit) },
                        existingPhotoUrl = p.photoUrl
                    )
                }
                if (queries.isNotEmpty()) {
                    val resolved = portraitRepository.resolveBatch(queries)
                    val cur = _clubOverview.value
                    if (cur != null && cur.teamName == teamName) {
                        _clubOverview.value = cur.copy(
                            squad = cur.squad.map { p ->
                                val r = resolved[stablePortraitKey(p.id, p.name)]
                                p.copy(
                                    photoUrl = r?.toUiModelUri() ?: p.photoUrl,
                                    portraitAttribution = r?.attribution ?: p.portraitAttribution
                                )
                            }
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            } finally {
                _isLoadingClub.value = false
            }
        }
    }

    fun dismissClubOverview() {
        _clubOverview.value = null
    }

    fun openPlayerProfile(player: MatchPlayer) {
        _activePlayerProfile.value = player
        _activePlayerPortrait.value = null
        launchSafely {
            val resolved = portraitRepository.resolvePortrait(
                PlayerLookupQuery(
                    internalPlayerId = stablePortraitKey(player.id, player.name),
                    displayName = player.name,
                    dateOfBirth = player.dateOfBirth,
                    nationality = player.nationality,
                    clubName = player.teamName,
                    playerSourceId = player.id.takeIf { it.isNotBlank() && it.all(Char::isDigit) },
                    existingPhotoUrl = player.photoUrl
                )
            )
            _activePlayerPortrait.value = resolved
            val cur = _activePlayerProfile.value
            if (cur != null && cur.id == player.id && cur.name == player.name) {
                val best = resolved.toUiModelUri(preferFull = true) ?: cur.photoUrl
                _activePlayerProfile.value = cur.copy(
                    photoUrl = best,
                    portraitAttribution = resolved.attribution ?: cur.portraitAttribution
                )
            }
        }
    }

    fun openPlayerProfileFromLeader(leader: PlayerStatLeader) {
        openPlayerProfile(
            MatchPlayer(
                id = leader.playerId,
                name = leader.name,
                jerseyNumber = "",
                position = leader.position,
                goals = leader.goals,
                assists = leader.assists,
                appearances = leader.appearances,
                photoUrl = leader.photoUrl,
                countryFlagEmoji = leader.countryFlagEmoji,
                nationality = leader.nationality,
                teamName = leader.teamName
            )
        )
    }

    fun openPlayerProfileFromSearch(result: PlayerSearchResult) {
        openPlayerProfile(
            MatchPlayer(
                id = result.playerSourceId ?: result.internalPlayerId,
                name = result.displayName,
                jerseyNumber = result.jerseyNumber.orEmpty(),
                position = result.position,
                goals = result.goals,
                assists = result.assists,
                appearances = result.appearances,
                photoUrl = result.photoUrl,
                nationality = result.nationality,
                dateOfBirth = result.dateOfBirth,
                teamName = result.clubName
            )
        )
    }

    fun dismissPlayerProfile() {
        _activePlayerProfile.value = null
        _activePlayerPortrait.value = null
    }

    suspend fun searchLiveChannels(query: String, limit: Int = 40): List<LiveChannel> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val masterEnabled = _cmsChannelsState.value.channelsMasterEnabled
        val localMatches = iptvRepository.queryLocalDirectoryPage(
            query = trimmed,
            limit = limit,
            offset = 0
        ).channels.let { list ->
            if (masterEnabled) list else list.filter { it.providerId == IptvRepository.CMS_PROVIDER_ID }
        }
        if (!masterEnabled || !iptvRepository.isSupabaseHybridActive() || !iptvRepository.isSupabaseRemoteDirectoryPopulated()) {
            return localMatches
        }
        val remoteMatches = iptvRepository.fetchRemoteDirectoryPage(
            query = trimmed,
            excludePriority = false,
            limit = limit,
            offset = 0
        ).getOrNull()?.channels?.map { it.channel }.orEmpty()

        if (remoteMatches.isEmpty()) return localMatches
        val seenIds = localMatches.mapTo(HashSet(localMatches.size)) { it.id }
        val seenUrls = localMatches.mapTo(HashSet(localMatches.size)) { it.streamUrl }
        val combined = localMatches + remoteMatches.filter { !seenIds.contains(it.id) && !seenUrls.contains(it.streamUrl) }
        return combined.take(limit)
    }

    suspend fun searchPlayers(query: String): List<PlayerSearchResult> {
        val known = buildList {
            _matchDetailBundle.value?.let { b ->
                b.homeLineup?.let { addAll(it.starters + it.subbedInPlayers + it.benchPlayers) }
                b.awayLineup?.let { addAll(it.starters + it.subbedInPlayers + it.benchPlayers) }
            }
            _clubOverview.value?.let { addAll(it.squad) }
        }
        return portraitRepository.searchPlayers(query, known)
    }

    private fun stablePortraitKey(id: String, name: String): String {
        return PlayerIdentityMatcher.buildStableInternalId(
            displayName = name,
            playerSourceId = id.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
        )
    }

    private fun ResolvedPortrait.toUiModelUri(preferFull: Boolean = false): String? {
        if (status != PortraitStatus.VERIFIED) return null
        val path = if (preferFull) localFullPath ?: localThumbPath else localThumbPath ?: localFullPath
        if (!path.isNullOrBlank() && File(path).let { it.exists() && it.length() > 0L }) {
            return if (path.startsWith("file://")) path else "file://$path"
        }
        return remoteUrl?.takeIf { it.isNotBlank() }
    }

    fun dismissMatchDetail() {
        _selectedMatchId.value = null
        _matchDetailBundle.value = null
        _matchDetailError.value = null
        _isLoadingMatchDetail.value = false
    }

    fun playLiveChannel(channel: LiveChannel) {
        if (!channel.isPlayableInApp || channel.playbackStatus == com.example.live.data.api.ArabicSportsCatalog.STATUS_UNAVAILABLE) {
            inspectChannel(channel)
            return
        }
        _inspectedChannel.value = null
        _activeLiveChannel.value = channel
        launchSafely {
            iptvRepository.markChannelWatched(channel.id)
            _activeChannelAlternateSources.value = iptvRepository.getAlternateSourcesForChannel(channel)
        }
    }

    fun playVerifiedMirrorUrl(channel: LiveChannel, source: ChannelSourceEntity) {
        if (source.sourceType == "OFFICIAL_LINK" ||
            source.sourceType == "UNSUPPORTED" ||
            source.validationStatus == com.example.live.data.api.StreamValidationService.STATUS_UNSUPPORTED
        ) {
            _statusMessage.value = "Mirror is not playable inside Beyond Player"
            return
        }
        _inspectedChannel.value = null
        val mirrorChannel = channel.copy(
            streamUrl = source.streamUrl,
            audioStreamUrl = if (source.streamUrl == channel.streamUrl) {
                source.audioStreamUrl ?: channel.audioStreamUrl
            } else {
                source.audioStreamUrl
            },
            userAgent = source.userAgent ?: channel.userAgent,
            referer = source.referer ?: channel.referer,
            sourceRepo = source.sourceRepo
        )
        _activeLiveChannel.value = mirrorChannel
        launchSafely {
            iptvRepository.markChannelWatched(channel.id)
            _activeChannelAlternateSources.value = iptvRepository.getAlternateSourcesForChannel(mirrorChannel)
        }
    }

    fun inspectChannel(channel: LiveChannel) {
        _inspectedChannel.value = channel
        launchSafely {
            _activeChannelAlternateSources.value = iptvRepository.getAlternateSourcesForChannel(channel)
        }
    }

    fun dismissChannelInspection() {
        _inspectedChannel.value = null
    }

    fun dismissLivePlayer() {
        _activeLiveChannel.value = null
    }

    fun reportSourceSuccess(streamUrl: String) {
        launchSafely {
            iptvRepository.markSourceWorking(streamUrl)
        }
    }

    suspend fun reportSourceFailure(
        channel: LiveChannel,
        failedStreamUrl: String,
        reason: String
    ): ChannelSourceEntity? {
        return try {
            iptvRepository.markSourceFailed(failedStreamUrl, reason)
            iptvRepository.getFailoverSource(channel, failedStreamUrl)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    fun openSettings() {
        _isLiveSettingsOpen.value = true
    }

    fun dismissSettings() {
        _isLiveSettingsOpen.value = false
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun toggleFavorite(channel: LiveChannel) {
        launchSafely {
            val nextFav = !channel.isFavorite
            iptvRepository.toggleFavorite(channel.id, channel.isFavorite)
            val updated = _activeLiveChannel.value
            if (updated != null && updated.id == channel.id) {
                _activeLiveChannel.value = updated.copy(isFavorite = nextFav)
            }
            val inspected = _inspectedChannel.value
            if (inspected != null && inspected.id == channel.id) {
                _inspectedChannel.value = inspected.copy(isFavorite = nextFav)
            }
            val currentSlice = _localPagedState.value
            if (currentSlice.channels.any { it.id == channel.id }) {
                _localPagedState.value = currentSlice.copy(
                    channels = currentSlice.channels.map {
                        if (it.id == channel.id) it.copy(isFavorite = nextFav) else it
                    }
                )
            }
            if (_selectedChannelCategory.value.equals("Favorites", ignoreCase = true)) {
                refreshDirectoryPage(reset = true)
            }
        }
    }

    fun validateStreamsNow() {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val results = iptvRepository.validateSportsAndHighlightedSources(force = true, maxToProbe = 40)
                val working = results.values.count { it.status == com.example.live.data.api.StreamValidationService.STATUS_WORKING }
                _statusMessage.value = "Probed ${results.size} streams ($working working)"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Stream probe failed: ${t.message ?: "Network error"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun syncEpgNow() {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val report = epgRepository.syncNow()
                _statusMessage.value = if (report.error != null) {
                    "Broadcast matcher sync: ${report.error}"
                } else {
                    "Synced ${report.programmeCount} background broadcast listings"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Broadcast matcher sync failed: ${t.message ?: "Network error"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun refreshAll() {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                footballRepository.refreshFixturesForDate(_dateFilter.value, forceRefresh = true)
                footballRepository.refreshLiveFixtures(forceRefresh = true)
                footballRepository.refreshUpcomingTwoMonths(forceRefresh = true)
                iptvRepository.refreshAllEnabledProviders()
                epgRepository.refreshForBackgroundMatching()
                refreshDirectoryPage(reset = true)
                _statusMessage.value = "Live schedules and multi-repo channels refreshed"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Refresh failed: ${t.message ?: "Network error"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun restorePublicIptvSource() {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val res = iptvRepository.ensurePublicIptvSourceIfNeeded(forceRestore = true)
                refreshDirectoryPage(reset = true)
                _statusMessage.value = res?.fold(
                    onSuccess = { count -> "Loaded $count public Live TV & sports channels" },
                    onFailure = { err -> "Public IPTV sync failed: ${err.message ?: "Network error"}" }
                ) ?: "Public Live TV source enabled"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Public IPTV sync failed: ${t.message ?: "Network error"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun syncFootballDataNow() {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                footballRepository.refreshMeta(forceRefresh = true)
                footballRepository.refreshFixturesForDate(_dateFilter.value, forceRefresh = true)
                footballRepository.refreshLiveFixtures(forceRefresh = true)
                footballRepository.refreshUpcomingTwoMonths(forceRefresh = true)
                _statusMessage.value = "Synced football fixtures"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Football sync failed: ${t.message ?: "Network error"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun addRemoteM3uProvider(name: String, url: String, userAgent: String?, referer: String?) {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val headers = buildMap {
                    if (!userAgent.isNullOrBlank()) put("User-Agent", userAgent.trim())
                    if (!referer.isNullOrBlank()) put("Referer", referer.trim())
                }
                val res = iptvRepository.addRemoteM3uProvider(name, url, headers)
                if (res.isSuccess) refreshDirectoryPage(reset = true)
                _statusMessage.value = res.fold(
                    onSuccess = { count -> "Added M3U source ($count channels)" },
                    onFailure = { err -> "Failed to load M3U: ${err.message ?: "Check URL"}" }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Failed to load M3U: ${t.message ?: "Check URL"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun importLocalM3u(name: String, uri: Uri) {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val res = iptvRepository.importLocalM3uPlaylist(name, uri)
                if (res.isSuccess) refreshDirectoryPage(reset = true)
                _statusMessage.value = res.fold(
                    onSuccess = { count -> "Imported $count channels from M3U file" },
                    onFailure = { err -> "Import failed: ${err.message ?: "Invalid file"}" }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Import failed: ${t.message ?: "Invalid file"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun addXtreamProvider(name: String, serverUrl: String, username: String, password: String) {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val res = iptvRepository.addXtreamProvider(name, serverUrl, username, password)
                if (res.isSuccess) refreshDirectoryPage(reset = true)
                _statusMessage.value = res.fold(
                    onSuccess = { count -> "Xtream connected ($count live channels)" },
                    onFailure = { err -> "Xtream error: ${err.message ?: "Check credentials"}" }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Xtream error: ${t.message ?: "Check credentials"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun addManualChannel(
        name: String,
        streamUrl: String,
        logoUrl: String?,
        category: String,
        userAgent: String?,
        referer: String?
    ) {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val res = iptvRepository.addManualChannel(
                    channelName = name,
                    streamUrl = streamUrl,
                    logoUrl = logoUrl,
                    category = category,
                    userAgent = userAgent,
                    referer = referer
                )
                if (res.isSuccess) refreshDirectoryPage(reset = true)
                _statusMessage.value = res.fold(
                    onSuccess = { ch -> "Added channel \"${ch.name}\"" },
                    onFailure = { err -> err.message ?: "Unable to add channel" }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = t.message ?: "Unable to add channel"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun refreshProvider(providerId: String) {
        viewModelScope.launch(safeCoroutineHandler) {
            _isProviderBusy.value = true
            try {
                val res = iptvRepository.refreshProvider(providerId)
                if (res.isSuccess) refreshDirectoryPage(reset = true)
                _statusMessage.value = res.fold(
                    onSuccess = { count -> "Updated provider ($count channels)" },
                    onFailure = { err -> "Refresh failed: ${err.message ?: "Network error"}" }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = "Refresh failed: ${t.message ?: "Network error"}"
            } finally {
                _isProviderBusy.value = false
            }
        }
    }

    fun setProviderEnabled(providerId: String, enabled: Boolean) {
        launchSafely {
            iptvRepository.setProviderEnabled(providerId, enabled)
            refreshDirectoryPage(reset = true)
        }
    }

    fun renameProvider(providerId: String, newName: String) {
        launchSafely {
            iptvRepository.renameProvider(providerId, newName)
        }
    }

    fun deleteProvider(providerId: String) {
        launchSafely {
            iptvRepository.deleteProvider(providerId)
            refreshDirectoryPage(reset = true)
            _statusMessage.value = "Source removed"
        }
    }

    fun saveManualMapping(
        channelId: String,
        matchId: String? = null,
        competitionCategory: CompetitionCategory? = null,
        notes: String? = null
    ) {
        launchSafely {
            iptvRepository.saveManualMapping(
                channelId = channelId,
                matchId = matchId,
                competitionName = competitionCategory?.takeIf { it != CompetitionCategory.ALL }?.displayName,
                competitionCategory = competitionCategory,
                notes = notes
            )
            _statusMessage.value = "Broadcast channel mapping saved"
        }
    }

    fun deleteMapping(mappingId: String) {
        launchSafely {
            iptvRepository.deleteMapping(mappingId)
        }
    }

    fun updatePlaybackPreferences(
        defaultUserAgent: String? = null,
        autoReconnect: Boolean? = null,
        enablePip: Boolean? = null,
        xtreamStreamFormat: String? = null
    ) {
        launchSafely {
            credentialVault.updatePlaybackPreferences(
                defaultUserAgent = defaultUserAgent,
                autoReconnect = autoReconnect,
                enablePip = enablePip,
                xtreamStreamFormat = xtreamStreamFormat
            )
        }
    }

    fun clearAllCaches() {
        launchSafely {
            footballRepository.clearCachedFixtures()
            _statusMessage.value = "Cleared cached match schedules"
        }
    }
}

internal fun sortContinuousFixtures(
    matches: List<FootballMatch>,
    todayKey: String,
    favorites: Set<CompetitionCategory>,
    favoriteTeams: Set<String> = emptySet()
): List<FootballMatch> {
    fun hasStarredTeam(m: FootballMatch): Boolean {
        if (favoriteTeams.isEmpty()) return false
        return favoriteTeams.any { star ->
            FootballRepository.teamMatchesStar(m.homeTeam.name, star) ||
                FootballRepository.teamMatchesStar(m.awayTeam.name, star)
        }
    }
    return matches
        .asSequence()
        .sortedWith { a, b ->
            val dateCmp = a.dateKey.compareTo(b.dateKey)
            if (dateCmp != 0) return@sortedWith dateCmp

            if (a.dateKey == todayKey || a.isLive || b.isLive) {
                // Today section: Live -> Upcoming -> Finished -> Postponed
                val aStatusRank = when (a.status) {
                    MatchStatus.LIVE -> 0
                    MatchStatus.UPCOMING -> 1
                    MatchStatus.FINISHED -> 2
                    MatchStatus.POSTPONED -> 3
                }
                val bStatusRank = when (b.status) {
                    MatchStatus.LIVE -> 0
                    MatchStatus.UPCOMING -> 1
                    MatchStatus.FINISHED -> 2
                    MatchStatus.POSTPONED -> 3
                }
                val statusCmp = aStatusRank.compareTo(bStatusRank)
                if (statusCmp != 0) return@sortedWith statusCmp
            }

            val teamStarCmp = hasStarredTeam(b).compareTo(hasStarredTeam(a))
            if (teamStarCmp != 0) return@sortedWith teamStarCmp

            val favCmp = favorites.contains(b.competitionCategory)
                .compareTo(favorites.contains(a.competitionCategory))
            if (favCmp != 0) return@sortedWith favCmp

            val saudiCmp = b.involvesSaudiClub.compareTo(a.involvesSaudiClub)
            if (saudiCmp != 0) return@sortedWith saudiCmp

            val compCmp = a.competitionCategory.priorityRank.compareTo(b.competitionCategory.priorityRank)
            if (compCmp != 0) return@sortedWith compCmp

            a.kickoffEpochSeconds.compareTo(b.kickoffEpochSeconds)
        }
        .toList()
}


