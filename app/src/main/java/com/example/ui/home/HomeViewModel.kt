package com.example.ui.home

import android.app.Application
import android.content.Context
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
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    val repository = MediaRepository(database, application.applicationContext)
    val googleAuthManager = GoogleAuthManager(application.applicationContext)

    private val _currentUser = MutableStateFlow<FirebaseUser?>(googleAuthManager.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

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

        val spotlight = (if (sorted.isNotEmpty()) sorted else feeds.flatMap { it.items }.distinctBy { it.id })
            .take(8)
        persistWidgetCatalogSnapshot(spotlight)
        spotlight
    }.stateIn(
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

    val recommendedMedia: StateFlow<List<MediaItem>> = combine(
        selectedMedia,
        addonFeeds,
        greatMovies,
        animeCatalog,
        continueWatching
    ) { selected, feeds, movies, anime, cw ->
        if (selected == null) return@combine emptyList()
        val pool = (feeds.flatMap { it.items } + movies + anime + cw)
            .filter { it.id != selected.id && it.title.isNotBlank() }
            .distinctBy { it.id }

        val selectedGenres = selected.category.split(",", "·", "/")
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }

        pool.sortedByDescending { candidate ->
            var score = 0
            if (candidate.type == selected.type) score += 10
            val candidateCat = candidate.category.lowercase()
            if (selectedGenres.any { g -> candidateCat.contains(g) }) score += 8
            if (!candidate.posterUrl.isNullOrBlank()) score += 2
            score
        }.take(15)
    }.stateIn(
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
        removeAuthListener = googleAuthManager.observeAuthState { user ->
            _currentUser.value = user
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
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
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
        // Immediately enter the player with the circular Beyond loader while resolving & ranking all sources
        playMedia(item)
    }

    fun playEpisodeAt(index: Int) {
        val current = _activePlayerMedia.value ?: return
        val episodes = _activeEpisodes.value
        val ep = episodes.getOrNull(index) ?: return
        viewModelScope.launch {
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
        viewModelScope.launch {
            repository.toggleBookmark(item)
        }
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
        val authManager = GoogleAuthManager(activityContext)
        viewModelScope.launch {
            val result = authManager.signInWithGoogle()
            if (result.isSuccess) {
                _currentUser.value = result.getOrNull()
            }
            onComplete?.invoke(result)
        }
    }

    fun signOut() {
        viewModelScope.launch {
            googleAuthManager.signOut()
            _currentUser.value = null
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
