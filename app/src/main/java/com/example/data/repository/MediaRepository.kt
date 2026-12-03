package com.example.data.repository

import android.content.Context
import com.example.data.download.RealDownloadManager
import com.example.data.local.AppDatabase
import com.example.data.local.BookmarkEntity
import com.example.data.local.WatchProgressEntity
import com.example.data.model.FmhyResource
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.stremio.AddonManager
import com.example.data.stremio.client.StremioApiClient
import com.example.data.stremio.model.AddonCatalogFeed
import com.example.data.stremio.model.StremioCatalogDefinition
import com.example.data.stremio.model.StremioMetaDetail
import com.example.data.stremio.model.StremioStream
import com.example.data.stremio.model.StremioSubtitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MediaRepository(
    private val database: AppDatabase,
    val context: Context? = null,
    val addonManager: AddonManager = AddonManager(database.addonDao()),
    val apiClient: StremioApiClient = StremioApiClient(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {
    val downloadManager: RealDownloadManager? = context?.let {
        RealDownloadManager.getInstance(it, database.downloadDao())
    }

    private val feedRefreshMutex = Mutex()
    @Volatile
    private var lastFeedRefreshAtMs: Long = 0L
    @Volatile
    private var lastAddonKey: String = ""

    private val _addonFeeds = MutableStateFlow<List<AddonCatalogFeed>>(emptyList())
    val addonFeeds: StateFlow<List<AddonCatalogFeed>> = _addonFeeds.asStateFlow()

    private val _isLoadingFeeds = MutableStateFlow(true)
    val isLoadingFeeds: StateFlow<Boolean> = _isLoadingFeeds.asStateFlow()

    private val _greatMovies = MutableStateFlow<List<MediaItem>>(emptyList())
    val greatMovies: Flow<List<MediaItem>> = _greatMovies.asStateFlow()

    private val _animeCatalog = MutableStateFlow<List<MediaItem>>(emptyList())
    val animeCatalog: StateFlow<List<MediaItem>> = _animeCatalog.asStateFlow()

    // Real Continue Watching backed strictly by Room WatchProgressEntity (zero fake shows)
    val continueWatching: Flow<List<MediaItem>> = database.watchProgressDao().getAllProgress().map { rows ->
        rows.map { row ->
            MediaItem(
                id = row.mediaId,
                imdbId = row.mediaId,
                title = row.title,
                type = when (row.type) {
                    "series" -> MediaType.TV_SHOW
                    "anime" -> MediaType.ANIME
                    else -> MediaType.MOVIE
                },
                provider = row.provider.ifBlank { "Stremio" },
                posterUrl = row.posterUrl,
                landscapeUrl = row.landscapeUrl ?: row.posterUrl,
                episodeInfo = row.episodeInfo,
                progressFraction = row.progressFraction,
                currentPositionMs = row.lastPositionMs,
                totalDurationMs = row.totalDurationMs,
                category = row.category,
                year = row.year,
                streamUrl = row.streamUrl
            )
        }
    }

    // Real Bookmarks / Watchlist backed by Room BookmarkEntity
    val bookmarks: Flow<List<MediaItem>> = database.bookmarkDao().getAllBookmarks().map { rows ->
        rows.map { row ->
            MediaItem(
                id = row.mediaId,
                imdbId = row.mediaId,
                title = row.title,
                type = when (row.type) {
                    "series" -> MediaType.TV_SHOW
                    "anime" -> MediaType.ANIME
                    else -> MediaType.MOVIE
                },
                provider = row.provider.ifBlank { "Stremio" },
                posterUrl = row.posterUrl,
                year = row.year,
                rating = row.rating,
                category = row.category,
                overview = row.overview
            )
        }
    }

    val topDownloads: Flow<List<MediaItem>> = database.downloadDao().getAllDownloads().map { rows ->
        rows.mapIndexed { idx, row ->
            MediaItem(
                id = row.mediaId,
                imdbId = row.mediaId,
                title = row.title,
                provider = "Phone Storage",
                posterUrl = row.posterUrl,
                rank = idx + 1,
                category = row.category,
                year = row.year,
                streamUrl = row.filePath
            )
        }
    }

    init {
        scope.launch {
            addonManager.installedAddons.collect { addons ->
                val key = addons.filter { it.isEnabled }.joinToString(",") { it.id }
                val force = key != lastAddonKey
                lastAddonKey = key
                refreshAddonFeeds(force = force)
            }
        }
    }

    val fmhyResources = listOf(
        FmhyResource(
            id = "fmhy_stremio_guide",
            category = "Streaming",
            title = "Stremio Community Addons Guide",
            description = "Comprehensive guide for Torrentio, Cyberflix, OpenSubtitles, and anime addons.",
            url = "https://fmhy.net/videopiracyguide#stremio"
        ),
        FmhyResource(
            id = "fmhy_manga_sources",
            category = "Manga & Comics",
            title = "Mangayomi & Mihon Extensions",
            description = "Curated multi-source repositories for MangaDex, MangaLife, and Webtoons.",
            url = "https://fmhy.net/readingpiracyguide#manga"
        ),
        FmhyResource(
            id = "fmhy_newpipe_audio",
            category = "Audio & Video",
            title = "NewPipe & PipePipe Extractor",
            description = "Open source frontends for YouTube, PeerTube, and SoundCloud with background play.",
            url = "https://fmhy.net/audiopiracyguide#youtube-downloaders"
        ),
        FmhyResource(
            id = "fmhy_streamrip",
            category = "Lossless Audio",
            title = "StreamRIP High-Res Audio Downloader",
            description = "CLI and script integrations for Qobuz, Tidal, and Deezer lossless media.",
            url = "https://github.com/nathom/streamrip"
        )
    )

    suspend fun fetchStreamsForMedia(item: MediaItem, episodeId: String? = null): List<StremioStream> = coroutineScope {
        val targetId = episodeId ?: item.imdbId ?: item.id
        val targetType = when {
            item.type == MediaType.TV_SHOW -> "series"
            item.type == MediaType.ANIME && targetId.startsWith("tt", ignoreCase = true) -> "series"
            item.type == MediaType.ANIME -> "anime"
            else -> "movie"
        }

        val activeProviders = addonManager.awaitStreamProvidersFor(targetType, targetId)
        val streamJobs = activeProviders.map { addon ->
            async {
                withTimeoutOrNull(9_000L) {
                    apiClient.fetchStreams(addon.manifestUrl, targetType, targetId).getOrNull()
                } ?: emptyList()
            }
        }

        val rawStreams = streamJobs.awaitAll().flatten()
            .filter { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }

        com.example.data.stremio.StreamDetector.filterAndRank(
            streams = rawStreams,
            item = item,
            mode = com.example.data.stremio.StreamFilterMode.ALL
        ).map { it.stream }
    }

    suspend fun fetchMetaForMedia(type: String, id: String): StremioMetaDetail? = coroutineScope {
        val metaProviders = addonManager.getMetaProvidersFor(type, id)
        for (addon in metaProviders) {
            val result = withTimeoutOrNull(6000L) {
                apiClient.fetchMeta(addon.manifestUrl, type, id)
            }
            if (result != null && result.isSuccess) {
                return@coroutineScope result.getOrNull()
            }
        }
        null
    }

    suspend fun fetchSubtitlesForMedia(type: String, id: String): List<StremioSubtitle> = coroutineScope {
        val subtitleProviders = addonManager.getSubtitleProvidersFor(type, id)
        val jobs = subtitleProviders.map { addon ->
            async {
                withTimeoutOrNull(6000L) {
                    apiClient.fetchSubtitles(addon.manifestUrl, type, id).getOrNull()
                } ?: emptyList()
            }
        }
        jobs.awaitAll().flatten().sortedBy { sub ->
            val lang = sub.lang.lowercase()
            val lbl = (sub.label ?: "").lowercase()
            when {
                lang == "ara" || lang == "ar" || lang.contains("arab") || lbl.contains("arab") -> 0
                lang == "eng" || lang == "en" || lbl.contains("english") -> 1
                else -> 2
            }
        }
    }

    suspend fun fetchCatalogItems(
        type: String = "movie",
        genre: String? = null,
        skip: Int = 0
    ): List<MediaItem> = coroutineScope {
        val catalogProviders = addonManager.getActiveCatalogProviders()
        val jobs = catalogProviders.flatMap { addon ->
            val matchingCatalogs = addon.manifest?.catalogs?.filter { it.type.equals(type, ignoreCase = true) }
                ?: listOf(StremioCatalogDefinition(type, "top", "Top $type"))

            matchingCatalogs.map { catalog ->
                async {
                    val result = withTimeoutOrNull(7000L) {
                        apiClient.fetchCatalog(
                            manifestUrl = addon.manifestUrl,
                            type = catalog.type,
                            catalogId = catalog.id,
                            genre = genre,
                            skip = skip
                        )
                    }
                    val metas = result?.getOrNull() ?: emptyList()
                    metas.map { meta ->
                        MediaItem(
                            id = meta.id,
                            imdbId = meta.imdb_id ?: meta.id,
                            title = meta.name,
                            type = if (meta.type == "series") MediaType.TV_SHOW else if (meta.type == "anime") MediaType.ANIME else MediaType.MOVIE,
                            provider = addon.name,
                            posterUrl = meta.poster,
                            landscapeUrl = meta.banner ?: meta.poster,
                            year = meta.year ?: meta.releaseInfo ?: "",
                            rating = meta.imdbRating ?: "",
                            overview = meta.description ?: "",
                            category = meta.genres?.firstOrNull() ?: genre ?: "Entertainment"
                        )
                    }
                }
            }
        }

        val allItems = jobs.awaitAll().flatten().distinctBy { it.id }
        if (allItems.isNotEmpty() && type == "movie") {
            _greatMovies.value = allItems
        } else if (allItems.isNotEmpty() && type == "anime") {
            _animeCatalog.value = allItems
        }
        allItems
    }

    suspend fun refreshAddonFeeds(force: Boolean = false) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && _addonFeeds.value.isNotEmpty() && (now - lastFeedRefreshAtMs) < 90_000L) {
            _isLoadingFeeds.value = false
            return@withContext
        }
        feedRefreshMutex.withLock {
            val lockedNow = System.currentTimeMillis()
            if (!force && _addonFeeds.value.isNotEmpty() && (lockedNow - lastFeedRefreshAtMs) < 90_000L) {
                _isLoadingFeeds.value = false
                return@withLock
            }
            if (_addonFeeds.value.isEmpty()) {
                _isLoadingFeeds.value = true
            }
            try {
                addonManager.awaitInitialSeed()
                val activeCatalogAddons = addonManager.getActiveCatalogProviders()
                    .sortedBy { it.orderIndex }

                val feedJobs = activeCatalogAddons.flatMap { addon ->
                    val catalogs = addon.manifest?.catalogs?.ifEmpty {
                        listOf(
                            StremioCatalogDefinition("movie", "top", "Popular Movies"),
                            StremioCatalogDefinition("series", "top", "Trending Series")
                        )
                    } ?: listOf(
                        StremioCatalogDefinition("movie", "top", "Popular Movies"),
                        StremioCatalogDefinition("series", "top", "Trending Series")
                    )

                    catalogs.take(3).map { catalog ->
                        async {
                            val result = withTimeoutOrNull(7000L) {
                                apiClient.fetchCatalog(
                                    manifestUrl = addon.manifestUrl,
                                    type = catalog.type,
                                    catalogId = catalog.id
                                )
                            }
                            val metas = result?.getOrNull() ?: emptyList()
                            if (metas.isNotEmpty()) {
                                val mediaItems = metas.map { meta ->
                                    MediaItem(
                                        id = meta.id,
                                        imdbId = meta.imdb_id ?: meta.id,
                                        title = meta.name,
                                        type = if (meta.type == "series") MediaType.TV_SHOW else if (meta.type == "anime") MediaType.ANIME else MediaType.MOVIE,
                                        provider = addon.name,
                                        posterUrl = meta.poster,
                                        landscapeUrl = meta.banner ?: meta.poster,
                                        year = meta.year ?: meta.releaseInfo ?: "",
                                        rating = meta.imdbRating ?: "",
                                        overview = meta.description ?: "",
                                        category = meta.genres?.firstOrNull() ?: catalog.name
                                    )
                                }.distinctBy { it.id }
                                AddonCatalogFeed(
                                    addonId = addon.id,
                                    addonName = addon.name,
                                    addonIcon = null,
                                    catalogId = catalog.id,
                                    catalogName = formatCleanCatalogTitle(catalog.name, catalog.type),
                                    type = catalog.type,
                                    items = mediaItems,
                                    orderIndex = addon.orderIndex
                                )
                            } else null
                        }
                    }
                }

                val allFeeds = feedJobs.awaitAll().filterNotNull()
                _addonFeeds.value = allFeeds
                if (allFeeds.isNotEmpty()) {
                    lastFeedRefreshAtMs = System.currentTimeMillis()
                    val primaryMovies = allFeeds.filter { it.type == "movie" }.flatMap { it.items }.distinctBy { it.id }
                    _greatMovies.value = primaryMovies.ifEmpty { allFeeds.first().items }

                    val animeItems = allFeeds.filter { it.type.equals("anime", ignoreCase = true) }
                        .flatMap { it.items }
                        .distinctBy { it.id }
                    if (animeItems.isNotEmpty()) {
                        _animeCatalog.value = animeItems
                    }
                }
            } finally {
                _isLoadingFeeds.value = false
            }
        }
    }

    suspend fun searchOnlineStremio(query: String): List<MediaItem> = coroutineScope {
        if (query.isBlank()) return@coroutineScope emptyList()

        val catalogProviders = addonManager.getActiveCatalogProviders()
        val searchJobs = catalogProviders.flatMap { addon ->
            val searchableCatalogs = addon.manifest?.catalogs?.filter {
                it.extra?.any { extra -> extra.name == "search" } == true
            } ?: listOf(
                StremioCatalogDefinition("movie", "top", "Movies"),
                StremioCatalogDefinition("series", "top", "Series")
            )

            searchableCatalogs.map { catalog ->
                async {
                    val res = withTimeoutOrNull(7000L) {
                        apiClient.fetchCatalog(
                            manifestUrl = addon.manifestUrl,
                            type = catalog.type,
                            catalogId = catalog.id,
                            searchQuery = query
                        )
                    }
                    val metas = res?.getOrNull() ?: emptyList()
                    metas.map { meta ->
                        MediaItem(
                            id = meta.id,
                            imdbId = meta.imdb_id ?: meta.id,
                            title = meta.name,
                            type = if (meta.type == "series") MediaType.TV_SHOW else if (meta.type == "anime") MediaType.ANIME else MediaType.MOVIE,
                            provider = addon.name,
                            posterUrl = meta.poster,
                            landscapeUrl = meta.banner ?: meta.poster,
                            year = meta.year ?: meta.releaseInfo ?: "",
                            rating = meta.imdbRating ?: "",
                            overview = meta.description ?: "",
                            category = meta.genres?.firstOrNull() ?: "Entertainment"
                        )
                    }
                }
            }
        }

        searchJobs.awaitAll().flatten().distinctBy { it.id }
    }

    suspend fun updateWatchProgress(item: MediaItem, positionMs: Long, durationMs: Long) {
        val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        database.watchProgressDao().saveProgress(
            WatchProgressEntity(
                mediaId = item.id,
                title = item.title,
                lastPositionMs = positionMs,
                totalDurationMs = durationMs,
                progressFraction = fraction,
                posterUrl = item.posterUrl,
                landscapeUrl = item.landscapeUrl ?: item.posterUrl,
                year = item.year,
                category = item.category,
                provider = item.provider,
                type = when (item.type) {
                    MediaType.TV_SHOW -> "series"
                    MediaType.ANIME -> "anime"
                    else -> "movie"
                },
                episodeInfo = item.episodeInfo,
                streamUrl = item.streamUrl
            )
        )
        context?.let { com.example.widget.BeyondAppWidgetProvider.requestUpdate(it) }
    }

    suspend fun removeFromContinueWatching(id: String) {
        database.watchProgressDao().deleteProgress(id)
    }

    suspend fun isBookmarked(mediaId: String): Boolean {
        return database.bookmarkDao().isBookmarked(mediaId)
    }

    suspend fun toggleBookmark(item: MediaItem): Boolean {
        val currentlySaved = database.bookmarkDao().isBookmarked(item.id)
        return if (currentlySaved) {
            database.bookmarkDao().removeBookmark(item.id)
            false
        } else {
            database.bookmarkDao().addBookmark(
                BookmarkEntity(
                    mediaId = item.id,
                    title = item.title,
                    category = item.category,
                    type = when (item.type) {
                        MediaType.TV_SHOW -> "series"
                        MediaType.ANIME -> "anime"
                        else -> "movie"
                    },
                    posterUrl = item.posterUrl,
                    year = item.year,
                    rating = item.rating,
                    provider = item.provider,
                    overview = item.overview
                )
            )
            true
        }
    }

    fun searchAll(query: String): List<MediaItem> {
        if (query.isBlank()) return emptyList()
        val feedItems = _addonFeeds.value.flatMap { it.items }
        val all = (_greatMovies.value + feedItems + _animeCatalog.value).distinctBy { it.id }
        return all.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true)
        }
    }

    private fun formatCleanCatalogTitle(rawName: String, type: String): String {
        val clean = rawName.trim()
        val lower = clean.lowercase()
        val typeLabel = when {
            type.equals("series", ignoreCase = true) -> "Series"
            type.equals("anime", ignoreCase = true) -> "Anime"
            else -> "Movies"
        }
        return when {
            lower == "popular" || lower == "top" -> "Popular $typeLabel"
            lower == "featured" -> "Trending $typeLabel"
            lower == "new" -> "New $typeLabel"
            lower.contains("genre") || lower.contains("categor") -> "Categories"
            else -> clean.replace(" - ", " ").trim()
        }
    }
}
