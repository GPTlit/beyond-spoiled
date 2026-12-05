package com.example.ui.home

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.GoogleAuthManager
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedMediaEntity
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.repository.MediaRepository
import com.example.data.stremio.model.AddonCatalogFeed
import com.example.data.stremio.model.StremioMetaDetail
import com.example.data.stremio.model.StremioStream
import com.example.data.stremio.model.StremioSubtitle
import com.example.data.stremio.model.StremioVideoEpisode
import com.example.media.LocalMediaEntry
import com.example.media.LocalMediaQueueStore
import com.example.prefs.AppLanguage
import com.example.prefs.ThemeMode
import com.example.prefs.UserPreferencesStore
import com.example.reminders.ReleaseReminderItem
import com.example.reminders.ReleaseReminderManager
import com.example.reminders.ReleaseReminderStore
import com.example.social.PublicLibraryItemDoc
import com.example.social.PublicProfileDoc
import com.example.social.SocialProfileRepository
import com.example.social.SocialUiState
import com.example.social.UserPublicBundle
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

data class DetailMediaShelves(
    val similarMovies: List<MediaItem> = emptyList(),
    val recommendedMovies: List<MediaItem> = emptyList(),
    val topRatedMovies: List<MediaItem> = emptyList(),
    val anime: List<MediaItem> = emptyList()
)

internal fun buildDetailMediaShelves(
    selected: MediaItem?,
    feeds: List<AddonCatalogFeed>,
    greatMovies: List<MediaItem>,
    animeCatalog: List<MediaItem>,
    continueWatching: List<MediaItem>,
    animeFallback: List<MediaItem> = emptyList()
): DetailMediaShelves {
    if (selected == null) return DetailMediaShelves()

    val feedItems = feeds.flatMap { it.items }
    val allPool = (feedItems + greatMovies + animeCatalog + continueWatching + animeFallback)
        .filter {
            it.id != selected.id &&
                !it.title.equals(selected.title, ignoreCase = true) &&
                it.title.isNotBlank()
        }
        .distinctBy { it.id }

    val moviePool = allPool.filter { it.type == MediaType.MOVIE }.ifEmpty { allPool }
    val selectedYear = selected.year.take(4).toIntOrNull()
    val genericTokens = setOf("movies", "movie", "series", "show", "tv", "entertainment", "popular", "featured", "top", "trending")
    val selectedGenreTokens = selected.category
        .split(",", "·", "/", "|")
        .map { it.trim().lowercase() }
        .filter { it.isNotBlank() && it !in genericTokens }
    val selectedOverviewTokens = selected.overview
        .lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 5 }
        .toSet()

    val similarCandidatePool = when (selected.type) {
        MediaType.MOVIE -> moviePool
        else -> allPool.filter { it.type == selected.type }.ifEmpty { allPool }
    }

    val similarMovies = similarCandidatePool
        .sortedByDescending { candidate ->
            var score = 0
            val candidateCat = candidate.category.lowercase()
            if (selectedGenreTokens.any { token -> candidateCat.contains(token) }) {
                score += 25
            }
            if (selectedOverviewTokens.isNotEmpty() && candidate.overview.isNotBlank()) {
                val candWords = candidate.overview.lowercase().split(Regex("[^a-z0-9]+"))
                val overlap = candWords.count { it.length >= 5 && it in selectedOverviewTokens }
                score += (overlap.coerceAtMost(3) * 8)
            }
            val candYear = candidate.year.take(4).toIntOrNull()
            if (selectedYear != null && candYear != null && kotlin.math.abs(selectedYear - candYear) <= 5) {
                score += 8
            }
            val ratingNum = candidate.rating.toDoubleOrNull() ?: 0.0
            if (ratingNum >= 7.0) score += 4
            if (!candidate.posterUrl.isNullOrBlank()) score += 3
            score * 100.0 + ratingNum
        }
        .take(15)

    val similarIds = similarMovies.map { it.id }.toSet()
    val nonSimilarMovies = moviePool.filter { it.id !in similarIds }
    val recommendedPool = if (nonSimilarMovies.size >= 6) nonSimilarMovies else moviePool

    val recommendedMovies = recommendedPool
        .sortedByDescending { candidate ->
            val ratingNum = candidate.rating.toDoubleOrNull() ?: 0.0
            var score = ratingNum * 5.0
            if (!candidate.posterUrl.isNullOrBlank()) score += 10.0
            if (!candidate.landscapeUrl.isNullOrBlank()) score += 6.0
            if (candidate.id !in similarIds) score += 12.0
            if (selectedGenreTokens.none { candidate.category.lowercase().contains(it) }) score += 2.0
            score
        }
        .take(15)

    val shownEarlyIds = (similarMovies.take(4) + recommendedMovies.take(4)).map { it.id }.toSet()
    val topRatedMovies = moviePool
        .sortedWith(
            compareByDescending<MediaItem> { it.rating.toDoubleOrNull() ?: 0.0 }
                .thenByDescending { if (it.id !in shownEarlyIds) 1 else 0 }
                .thenByDescending { if (!it.posterUrl.isNullOrBlank()) 1 else 0 }
        )
        .take(15)

    val animeFromFeeds = feeds
        .filter { it.type.equals("anime", ignoreCase = true) || it.catalogName.contains("anime", ignoreCase = true) }
        .flatMap { it.items }
    val animeFromPool = allPool.filter {
        it.type == MediaType.ANIME ||
            it.category.contains("anime", ignoreCase = true) ||
            it.category.contains("animation", ignoreCase = true)
    }
    val animeShelf = (animeCatalog + animeFromFeeds + animeFallback + animeFromPool)
        .filter {
            it.id != selected.id &&
                !it.title.equals(selected.title, ignoreCase = true) &&
                it.title.isNotBlank()
        }
        .distinctBy { it.id }
        .take(15)

    return DetailMediaShelves(
        similarMovies = similarMovies,
        recommendedMovies = recommendedMovies,
        topRatedMovies = topRatedMovies,
        anime = animeShelf
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val safeCoroutineHandler = CoroutineExceptionHandler { _, _ -> }

    private fun launchSafely(
        context: CoroutineContext = EmptyCoroutineContext,
        block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit
    ) {
        viewModelScope.launch(context + safeCoroutineHandler) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
    }

    private val database = AppDatabase.getInstance(application)
    val repository = MediaRepository(database, application.applicationContext)
    val googleAuthManager = GoogleAuthManager(application.applicationContext)
    val preferencesStore = UserPreferencesStore(application.applicationContext)
    val socialRepository = SocialProfileRepository(application.applicationContext)

    private val _currentUser = MutableStateFlow<FirebaseUser?>(googleAuthManager.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = preferencesStore.themeMode
    val appLanguage: StateFlow<AppLanguage> = preferencesStore.appLanguage
    val reminders: StateFlow<List<ReleaseReminderItem>> = ReleaseReminderStore.reminders
    val localMediaQueue: StateFlow<List<LocalMediaEntry>> = LocalMediaQueueStore.queue

    val ownProfileState: StateFlow<SocialUiState<PublicProfileDoc?>> = _currentUser
        .map { it?.uid }
        .distinctUntilChanged()
        .flatMapLatest { uid -> socialRepository.observeOwnProfile(uid) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SocialUiState.Idle
        )

    val ownLibraryState: StateFlow<SocialUiState<List<PublicLibraryItemDoc>>> = _currentUser
        .map { it?.uid }
        .distinctUntilChanged()
        .flatMapLatest { uid -> socialRepository.observeOwnLibrary(uid) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SocialUiState.Success(emptyList())
        )

    private val _userSearchResults = MutableStateFlow<SocialUiState<List<PublicProfileDoc>>>(SocialUiState.Idle)
    val userSearchResults: StateFlow<SocialUiState<List<PublicProfileDoc>>> = _userSearchResults.asStateFlow()

    private val _selectedPublicUser = MutableStateFlow<SocialUiState<UserPublicBundle>?>(null)
    val selectedPublicUser: StateFlow<SocialUiState<UserPublicBundle>?> = _selectedPublicUser.asStateFlow()

    private val _socialStatusMessage = MutableStateFlow<String?>(null)
    val socialStatusMessage: StateFlow<String?> = _socialStatusMessage.asStateFlow()

    private val _isAuthBusy = MutableStateFlow(false)
    val isAuthBusy: StateFlow<Boolean> = _isAuthBusy.asStateFlow()

    private var removeAuthListener: (() -> Unit)? = null

    val continueWatching: StateFlow<List<MediaItem>> = repository.continueWatching.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val greatMovies: StateFlow<List<MediaItem>> = repository.greatMovies.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val topDownloads: StateFlow<List<MediaItem>> = repository.topDownloads.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val animeCatalog: StateFlow<List<MediaItem>> = repository.animeCatalog

    val bookmarks: StateFlow<List<MediaItem>> = repository.bookmarks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val bookmarkedIds: StateFlow<Set<String>> = bookmarks.map { list ->
        list.map { it.id }.toSet()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptySet()
    )

    val addonFeeds: StateFlow<List<AddonCatalogFeed>> = repository.addonFeeds
    val isLoadingFeeds: StateFlow<Boolean> = repository.isLoadingFeeds

    val heroSpotlightItems: StateFlow<List<MediaItem>> = combine(
        addonFeeds,
        greatMovies
    ) { feeds, movies ->
        val moviePool = (feeds.filter { it.type.equals("movie", ignoreCase = true) }.flatMap { it.items } + movies)
            .filter { it.type == MediaType.MOVIE && (!it.posterUrl.isNullOrBlank() || !it.landscapeUrl.isNullOrBlank()) }
            .distinctBy { it.id }

        val blockbusterKeywords = listOf(
            "spider-man", "spider man", "dune", "avengers", "doomsday", "batman",
            "interstellar", "inception", "superman", "avatar", "deadpool", "wicked",
            "gladiator", "oppenheimer", "mission: impossible", "john wick", "jurassic",
            "fantastic four", "f1", "sinners", "thunderbolts", "sonic"
        )

        val sorted = moviePool.sortedByDescending { candidate ->
            val titleLower = candidate.title.lowercase()
            val blockbusterScore = if (blockbusterKeywords.any { titleLower.contains(it) }) 100 else 0
            val ratingScore = ((candidate.rating.toDoubleOrNull() ?: 0.0) * 10.0).toInt()
            val landscapeBonus = if (!candidate.landscapeUrl.isNullOrBlank()) 5 else 0
            blockbusterScore + ratingScore + landscapeBonus
        }

        (if (sorted.isNotEmpty()) sorted else feeds.flatMap { it.items }.distinctBy { it.id })
            .take(8)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val downloadedMedia: Flow<List<DownloadedMediaEntity>> = repository.downloadManager?.downloads ?: emptyFlow()
    val downloadCacheBytes: StateFlow<Long> = repository.downloadManager?.cacheSizeBytes
        ?: MutableStateFlow(0L).asStateFlow()
    val storageSummary: StateFlow<com.example.data.download.DeviceStorageSummary> =
        repository.downloadManager?.storageSummary
            ?: MutableStateFlow(com.example.data.download.DeviceStorageSummary()).asStateFlow()

    private val _mediaDetailStack = MutableStateFlow<List<MediaItem>>(emptyList())
    val selectedMedia: StateFlow<MediaItem?> = _mediaDetailStack
        .map { it.lastOrNull() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    private val _detailAnimeFallback = MutableStateFlow<List<MediaItem>>(emptyList())

    val detailShelves: StateFlow<DetailMediaShelves> = combine(
        selectedMedia,
        addonFeeds,
        greatMovies,
        animeCatalog,
        continueWatching,
        _detailAnimeFallback
    ) { values ->
        val selected = values[0] as MediaItem?
        @Suppress("UNCHECKED_CAST")
        val feeds = values[1] as List<AddonCatalogFeed>
        @Suppress("UNCHECKED_CAST")
        val movies = values[2] as List<MediaItem>
        @Suppress("UNCHECKED_CAST")
        val anime = values[3] as List<MediaItem>
        @Suppress("UNCHECKED_CAST")
        val cw = values[4] as List<MediaItem>
        @Suppress("UNCHECKED_CAST")
        val animeFallback = values[5] as List<MediaItem>
        buildDetailMediaShelves(
            selected = selected,
            feeds = feeds,
            greatMovies = movies,
            animeCatalog = anime,
            continueWatching = cw,
            animeFallback = animeFallback
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DetailMediaShelves()
    )

    val recommendedMedia: StateFlow<List<MediaItem>> = detailShelves
        .map { it.recommendedMovies }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _activePlayerMedia = MutableStateFlow<MediaItem?>(null)
    val activePlayerMedia: StateFlow<MediaItem?> = _activePlayerMedia.asStateFlow()

    private val _activeEpisodes = MutableStateFlow<List<StremioVideoEpisode>>(emptyList())
    val activeEpisodes: StateFlow<List<StremioVideoEpisode>> = _activeEpisodes.asStateFlow()

    private val _activeEpisodeIndex = MutableStateFlow(-1)
    val activeEpisodeIndex: StateFlow<Int> = _activeEpisodeIndex.asStateFlow()

    private val _overflowMedia = MutableStateFlow<MediaItem?>(null)
    val overflowMedia: StateFlow<MediaItem?> = _overflowMedia.asStateFlow()

    private val _isCastDialogOpen = MutableStateFlow(false)
    val isCastDialogOpen: StateFlow<Boolean> = _isCastDialogOpen.asStateFlow()

    private val _isProfileOpen = MutableStateFlow(false)
    val isProfileOpen: StateFlow<Boolean> = _isProfileOpen.asStateFlow()

    private val _isFmhyOpen = MutableStateFlow(false)
    val isFmhyOpen: StateFlow<Boolean> = _isFmhyOpen.asStateFlow()

    private val _isAddonsOpen = MutableStateFlow(false)
    val isAddonsOpen: StateFlow<Boolean> = _isAddonsOpen.asStateFlow()

    init {
        launchSafely(Dispatchers.IO) {
            ReleaseReminderStore.loadIfNeeded(application.applicationContext)
            LocalMediaQueueStore.loadIfNeeded(application.applicationContext)
        }
        removeAuthListener = googleAuthManager.observeAuthState { user ->
            _currentUser.value = user
            if (user != null) {
                launchSafely {
                    socialRepository.ensureUserBootstrapped(
                        user = user,
                        favoriteCompetitions = emptySet(),
                        themeMode = themeMode.value,
                        appLanguage = appLanguage.value
                    )
                }
            }
        }
        launchSafely(Dispatchers.IO) {
            heroSpotlightItems.collect { spotlight ->
                persistWidgetCatalogSnapshot(spotlight)
            }
        }
    }

    private fun persistWidgetCatalogSnapshot(items: List<MediaItem>) {
        if (items.isEmpty()) return
        try {
            val prefs = getApplication<Application>().getSharedPreferences("beyond_widget_catalog", Context.MODE_PRIVATE)
            val arr = org.json.JSONArray()
            items.take(10).forEach { m ->
                val obj = org.json.JSONObject().apply {
                    put("id", m.id)
                    put("imdbId", m.imdbId ?: m.id)
                    put("title", m.title)
                    put("posterUrl", m.landscapeUrl ?: m.posterUrl ?: "")
                    put("year", m.year)
                    put("rating", m.rating)
                    put("category", m.category)
                    put("overview", m.overview)
                }
                arr.put(obj)
            }
            prefs.edit().putString("movies_json", arr.toString()).apply()
            com.example.widget.BeyondMovieWidgetProvider.requestUpdate(getApplication())
        } catch (_: Throwable) {
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        preferencesStore.setThemeMode(mode)
        if (_currentUser.value != null) {
            viewModelScope.launch {
                socialRepository.syncAccountPreferences(mode, appLanguage.value)
            }
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        preferencesStore.setAppLanguage(language)
        if (_currentUser.value != null) {
            viewModelScope.launch {
                socialRepository.syncAccountPreferences(themeMode.value, language)
            }
        }
    }

    fun clearSocialStatusMessage() {
        _socialStatusMessage.value = null
    }

    fun updateProfileCustomization(
        displayName: String,
        handle: String,
        bio: String,
        avatarUri: String?,
        discoverable: Boolean,
        favoriteCompetitions: List<String>
    ) {
        viewModelScope.launch {
            val res = socialRepository.updateCustomProfile(
                displayName = displayName,
                handle = handle,
                bio = bio,
                avatarUri = avatarUri,
                discoverable = discoverable,
                favoriteCompetitions = favoriteCompetitions
            )
            _socialStatusMessage.value = res.fold(
                onSuccess = { "Profile updated" },
                onFailure = { it.message ?: "Unable to update profile" }
            )
        }
    }

    fun syncFavoriteCompetitionsToCloud(competitions: Set<String>) {
        if (_currentUser.value == null) return
        viewModelScope.launch {
            socialRepository.syncFavoriteCompetitions(competitions)
        }
    }

    fun searchPublicUsers(query: String) {
        if (_currentUser.value == null) {
            _userSearchResults.value = SocialUiState.Error("Sign in with Google to search community profiles.")
            return
        }
        viewModelScope.launch {
            _userSearchResults.value = SocialUiState.Loading
            val res = socialRepository.searchPublicProfiles(query)
            _userSearchResults.value = res.fold(
                onSuccess = { SocialUiState.Success(it) },
                onFailure = { SocialUiState.Error(it.message ?: "Unable to search profiles right now") }
            )
        }
    }

    fun openPublicUserProfile(userId: String) {
        viewModelScope.launch {
            _selectedPublicUser.value = SocialUiState.Loading
            val res = socialRepository.fetchPublicUserBundle(userId)
            _selectedPublicUser.value = res.fold(
                onSuccess = { SocialUiState.Success(it) },
                onFailure = { SocialUiState.Error(it.message ?: "Unable to open user profile") }
            )
        }
    }

    fun dismissPublicUserProfile() {
        _selectedPublicUser.value = null
    }

    fun openMovieFromWidget(
        id: String,
        title: String,
        posterUrl: String?,
        year: String,
        overview: String
    ) {
        if (id.isBlank() || title.isBlank()) return
        val existing = (greatMovies.value + addonFeeds.value.flatMap { it.items })
            .firstOrNull { it.id == id || it.imdbId == id }
        val target = existing ?: MediaItem(
            id = id,
            imdbId = id,
            title = title,
            type = MediaType.MOVIE,
            provider = "Beyond",
            posterUrl = posterUrl?.takeIf { it.isNotBlank() },
            landscapeUrl = posterUrl?.takeIf { it.isNotBlank() },
            year = year,
            overview = overview,
            category = "Movies"
        )
        quickPlayOrOpenDetails(target)
    }

    private fun warmUpTorrentLazily() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                com.example.data.torrent.LocalTorrentStreamEngine.warmUpSession()
            } catch (_: Throwable) {
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        removeAuthListener?.invoke()
    }

    fun refreshFeeds() {
        viewModelScope.launch {
            try {
                repository.refreshAddonFeeds(force = true)
            } catch (_: Exception) {
            }
        }
    }

    fun onMediaClicked(item: MediaItem) {
        warmUpTorrentLazily()
        val current = _mediaDetailStack.value
        if (current.lastOrNull()?.id != item.id) {
            _mediaDetailStack.value = current + item
        }
        if (animeCatalog.value.isEmpty() && _detailAnimeFallback.value.isEmpty()) {
            viewModelScope.launch {
                val catalogAnime = runCatching { repository.fetchCatalogItems("anime") }.getOrDefault(emptyList())
                if (catalogAnime.isNotEmpty()) {
                    _detailAnimeFallback.value = catalogAnime
                } else {
                    val searchedAnime = runCatching { repository.searchOnlineStremio("anime") }
                        .getOrDefault(emptyList())
                        .distinctBy { it.id }
                        .take(15)
                    if (searchedAnime.isNotEmpty()) {
                        _detailAnimeFallback.value = searchedAnime
                    }
                }
            }
        }
    }

    fun playMedia(
        item: MediaItem,
        episodes: List<StremioVideoEpisode> = emptyList(),
        episodeIndex: Int = -1
    ) {
        warmUpTorrentLazily()
        _mediaDetailStack.value = emptyList()
        _activeEpisodes.value = episodes
        _activeEpisodeIndex.value = episodeIndex
        _activePlayerMedia.value = item
    }

    fun quickPlayOrOpenDetails(item: MediaItem) {
        if (!item.streamUrl.isNullOrBlank() || !item.infoHash.isNullOrBlank()) {
            playMedia(item)
            return
        }
        playMedia(item)
    }

    fun playEpisodeAt(index: Int) {
        val current = _activePlayerMedia.value ?: return
        val episodes = _activeEpisodes.value
        val ep = episodes.getOrNull(index) ?: return
        launchSafely {
            val epLabel = "S${"%02d".format(ep.season ?: 1)}E${"%02d".format(ep.episode ?: 1)}"
            val targetMedia = current.copy(
                seasonNumber = ep.season,
                episodeNumber = ep.episode,
                episodeInfo = epLabel,
                streamUrl = null,
                infoHash = null,
                resolvedStreams = emptyList(),
                currentPositionMs = 0L
            )
            val streams = repository.fetchStreamsForMedia(targetMedia, ep.id)
            val recommended = com.example.data.stremio.StreamDetector
                .filterAndRank(streams, targetMedia, com.example.data.stremio.StreamFilterMode.RECOMMENDED)
                .map { it.stream }
            val fallbackAll = com.example.data.stremio.StreamDetector
                .filterAndRank(streams, targetMedia, com.example.data.stremio.StreamFilterMode.ALL)
                .map { it.stream }
            val orderedStreams = (recommended + fallbackAll)
                .distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }
            val best = orderedStreams.firstOrNull()
            val subs = repository.fetchSubtitlesForMedia("series", ep.id)
            _activeEpisodeIndex.value = index
            _activePlayerMedia.value = targetMedia.copy(
                streamUrl = best?.url,
                infoHash = best?.infoHash,
                fileIdx = best?.fileIdx,
                torrentTrackers = best?.sources ?: emptyList(),
                headers = best?.getResolvedHeaders(),
                subtitles = (best?.subtitles ?: emptyList()) + subs,
                resolvedStreams = orderedStreams,
                currentPositionMs = 0L
            )
        }
    }

    fun playNextEpisode() {
        val next = _activeEpisodeIndex.value + 1
        if (next in _activeEpisodes.value.indices) {
            playEpisodeAt(next)
        }
    }

    fun playPreviousEpisode() {
        val prev = _activeEpisodeIndex.value - 1
        if (prev in _activeEpisodes.value.indices) {
            playEpisodeAt(prev)
        }
    }

    fun dismissPlayer() {
        _activePlayerMedia.value = null
        _activeEpisodes.value = emptyList()
        _activeEpisodeIndex.value = -1
    }

    fun dismissDetail() {
        val current = _mediaDetailStack.value
        if (current.isNotEmpty()) {
            _mediaDetailStack.value = current.dropLast(1)
        }
    }

    fun openOverflow(item: MediaItem) {
        _overflowMedia.value = item
    }

    fun dismissOverflow() {
        _overflowMedia.value = null
    }

    fun removeFromContinueWatching(item: MediaItem) {
        viewModelScope.launch {
            repository.removeFromContinueWatching(item.id)
            _overflowMedia.value = null
        }
    }

    fun toggleBookmark(item: MediaItem) {
        val wasBookmarked = bookmarkedIds.value.contains(item.id)
        viewModelScope.launch {
            repository.toggleBookmark(item)
            if (_currentUser.value != null) {
                socialRepository.upsertLibraryItem(
                    item = item,
                    favorite = !wasBookmarked,
                    watchlist = !wasBookmarked
                )
            }
        }
    }

    fun toggleAnticipated(item: MediaItem) {
        val libList = (ownLibraryState.value as? SocialUiState.Success)?.data.orEmpty()
        val key = socialRepository.safeDocId(item.id.ifBlank { item.imdbId ?: item.title })
        val currentlyAnticipated = libList.firstOrNull { it.docId == key || it.mediaId == item.id }?.anticipated ?: false
        if (_currentUser.value == null) {
            _socialStatusMessage.value = "Sign in with Google to save to your Anticipation list"
            return
        }
        viewModelScope.launch {
            val res = socialRepository.upsertLibraryItem(
                item = item,
                anticipated = !currentlyAnticipated
            )
            _socialStatusMessage.value = res.fold(
                onSuccess = { if (!currentlyAnticipated) "Added to Anticipation" else "Removed from Anticipation" },
                onFailure = { it.message ?: "Unable to update Anticipation" }
            )
        }
    }

    fun toggleReleaseReminder(item: MediaItem): Boolean {
        val appCtx = getApplication<Application>().applicationContext
        val currentlyArmed = ReleaseReminderStore.isReminderArmed(appCtx, item.id)
        val nextState = !currentlyArmed
        if (nextState) {
            val typeStr = when (item.type) {
                MediaType.TV_SHOW -> "TV_SHOW"
                MediaType.ANIME -> "ANIME"
                else -> "MOVIE"
            }
            ReleaseReminderManager.scheduleReminder(
                context = appCtx,
                mediaId = item.id,
                title = item.title,
                mediaType = typeStr
            )
        } else {
            ReleaseReminderManager.cancelReminder(appCtx, item.id)
        }
        if (_currentUser.value != null) {
            viewModelScope.launch {
                socialRepository.upsertLibraryItem(
                    item = item,
                    remindRelease = nextState,
                    anticipated = if (nextState) true else null
                )
            }
        }
        return nextState
    }

    fun saveRatingAndComment(item: MediaItem, rating: Double?, comment: String) {
        if (_currentUser.value == null) {
            _socialStatusMessage.value = "Sign in with Google to rate and comment on titles"
            return
        }
        viewModelScope.launch {
            val res = socialRepository.upsertLibraryItem(
                item = item,
                rating = rating,
                comment = comment,
                favorite = if ((rating ?: 0.0) >= 7.0) true else null
            )
            _socialStatusMessage.value = res.fold(
                onSuccess = { "Saved rating & comment to Profile" },
                onFailure = { it.message ?: "Unable to save review" }
            )
        }
    }

    fun importLocalMediaUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val added = LocalMediaQueueStore.addPickedUris(getApplication(), uris)
            if (added.isNotEmpty()) {
                _socialStatusMessage.value = "Added ${added.size} file(s) to Device Media Queue"
            }
        }
    }

    fun playLocalMediaEntry(entry: LocalMediaEntry) {
        playMedia(entry.toMediaItem())
    }

    fun removeLocalMediaEntry(id: String) {
        LocalMediaQueueStore.removeEntry(getApplication(), id)
    }

    fun openCastDialog() {
        _isCastDialogOpen.value = true
    }

    fun dismissCastDialog() {
        _isCastDialogOpen.value = false
    }

    fun openProfile() {
        _isProfileOpen.value = true
    }

    fun dismissProfile() {
        _isProfileOpen.value = false
    }

    fun openFmhy() {
        _isFmhyOpen.value = true
    }

    fun dismissFmhy() {
        _isFmhyOpen.value = false
    }

    fun openAddons() {
        _isAddonsOpen.value = true
    }

    fun dismissAddons() {
        _isAddonsOpen.value = false
    }

    fun startDownload(item: MediaItem, streamUrl: String, headers: Map<String, String>? = null) {
        warmUpTorrentLazily()
        repository.downloadManager?.startDownload(item, streamUrl, headers)
    }

    fun startBestDownload(item: MediaItem, streams: List<StremioStream>): Boolean {
        warmUpTorrentLazily()
        val started = repository.downloadManager?.startBestDownload(
            item = item,
            streams = streams,
            extras = com.example.data.download.DownloadMetadataExtras(
                backdropUrl = item.landscapeUrl ?: item.backgroundUrl ?: item.posterUrl
            )
        ) ?: false
        return started
    }

    fun startBatchEpisodeDownloads(seriesItem: MediaItem, request: com.example.ui.details.BatchDownloadRequest) {
        warmUpTorrentLazily()
        repository.downloadManager?.startBatchEpisodeDownloads(
            seriesItem = seriesItem,
            episodes = request.episodes,
            qualityTier = request.qualityTier,
            audioLanguage = request.audioLanguage,
            subtitleLanguage = request.subtitleLanguage,
            fetchStreams = { media, epId -> repository.fetchStreamsForMedia(media, epId) },
            fetchSubtitles = { media, epId -> fetchSubtitles(media, epId) }
        )
    }

    fun pauseDownload(downloadId: String) {
        repository.downloadManager?.pauseDownload(downloadId)
    }

    fun resumeDownload(entity: DownloadedMediaEntity) {
        warmUpTorrentLazily()
        repository.downloadManager?.resumeDownload(entity)
    }

    fun deleteDownload(downloadId: String) {
        viewModelScope.launch {
            repository.downloadManager?.deleteDownload(downloadId)
        }
    }

    fun deleteDownloads(downloadIds: List<String>) {
        viewModelScope.launch {
            repository.downloadManager?.deleteDownloads(downloadIds)
        }
    }

    fun downloadSubtitleForOfflineItem(entity: DownloadedMediaEntity, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = repository.downloadManager?.downloadSubtitleForOfflineItem(
                downloadId = entity.id,
                languageCode = "ara",
                fetchSubtitles = { media, epId -> fetchSubtitles(media, epId) }
            ) ?: false
            onDone(ok)
        }
    }

    fun clearDownloadCache() {
        viewModelScope.launch {
            repository.downloadManager?.clearDownloadCache()
        }
    }

    fun signInWithGoogle(activityContext: Context, onComplete: ((Result<FirebaseUser>) -> Unit)? = null) {
        if (_isAuthBusy.value) return
        val authManager = GoogleAuthManager(activityContext)
        viewModelScope.launch {
            _isAuthBusy.value = true
            try {
                val result = authManager.signInWithGoogle()
                if (result.isSuccess) {
                    val signedInUser = result.getOrNull()
                    _currentUser.value = signedInUser
                    if (signedInUser != null) {
                        socialRepository.ensureUserBootstrapped(
                            user = signedInUser,
                            favoriteCompetitions = emptySet(),
                            themeMode = themeMode.value,
                            appLanguage = appLanguage.value
                        )
                    }
                }
                onComplete?.invoke(result)
            } finally {
                _isAuthBusy.value = false
            }
        }
    }

    fun onUserAuthenticatedFromRemoteQr(signedInUser: FirebaseUser) {
        _currentUser.value = signedInUser
        launchSafely {
            socialRepository.ensureUserBootstrapped(
                user = signedInUser,
                favoriteCompetitions = emptySet(),
                themeMode = themeMode.value,
                appLanguage = appLanguage.value
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            googleAuthManager.signOut()
            _currentUser.value = null
            _selectedPublicUser.value = null
            _userSearchResults.value = SocialUiState.Idle
        }
    }

    suspend fun fetchStreams(item: MediaItem, episodeId: String? = null): List<StremioStream> {
        return repository.fetchStreamsForMedia(item, episodeId)
    }

    suspend fun fetchMediaDetails(item: MediaItem): StremioMetaDetail? {
        val targetId = item.imdbId ?: item.id
        val targetType = if (item.type == MediaType.TV_SHOW) "series" else "movie"
        return repository.fetchMetaForMedia(targetType, targetId)
    }

    suspend fun fetchSubtitles(item: MediaItem, episodeId: String? = null): List<StremioSubtitle> {
        val targetId = episodeId ?: item.imdbId ?: item.id
        val targetType = if (item.type == MediaType.TV_SHOW) "series" else "movie"
        return repository.fetchSubtitlesForMedia(targetType, targetId)
    }

    fun loadCatalogs(type: String = "movie", genre: String? = null) {
        viewModelScope.launch {
            repository.fetchCatalogItems(type, genre)
        }
    }

    fun updateWatchProgress(item: MediaItem, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            repository.updateWatchProgress(item, positionMs, durationMs)
        }
    }

    suspend fun searchOnlineStremio(query: String): List<MediaItem> {
        return repository.searchOnlineStremio(query)
    }
}
