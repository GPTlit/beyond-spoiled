package com.example.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.example.BeyondApplication
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadedMediaEntity
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.stremio.StreamDetector
import com.example.data.stremio.StreamFilterMode
import com.example.data.stremio.client.StremioApiClient
import com.example.data.stremio.model.StremioStream
import com.example.data.stremio.model.StremioSubtitle
import com.example.data.stremio.model.StremioVideoEpisode
import com.example.data.torrent.LocalTorrentStreamEngine
import com.example.widget.BeyondAppWidgetProvider
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class ActiveDownloadNotificationState(
    val activeCount: Int = 0,
    val primaryTitle: String = "",
    val subtitle: String = "",
    val overallPercent: Int = 0,
    val lastCompletedTitle: String? = null
)

data class DeviceStorageSummary(
    val phoneUsedBytes: Long = 0L,
    val phoneTotalBytes: Long = 0L,
    val beyondUsedBytes: Long = 0L
)

data class DownloadMetadataExtras(
    val seriesId: String? = null,
    val seriesTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val backdropUrl: String? = null,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val subtitleLocalPath: String? = null
)

class RealDownloadManager(
    context: Context,
    private val downloadDao: DownloadDao,
    private val okHttpClient: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 20L,
        readTimeoutSec = 60L
    ),
    private val scope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )
) {
    private val appContext = context.applicationContext
    private val headersPrefs by lazy {
        appContext.getSharedPreferences("beyond_download_headers", Context.MODE_PRIVATE)
    }
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeHandles = ConcurrentHashMap<String, TorrentHandle>()
    private val pausedByUserIds = ConcurrentHashMap.newKeySet<String>()
    private val activeProgress = ConcurrentHashMap<String, Pair<String, Int>>()

    private val _activeNotificationsState = MutableStateFlow(ActiveDownloadNotificationState())
    val activeNotificationsState: StateFlow<ActiveDownloadNotificationState> = _activeNotificationsState.asStateFlow()

    val downloadCacheDir: File
        get() = File(appContext.cacheDir, "beyond_download_cache").apply { mkdirs() }

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _storageSummary = MutableStateFlow(DeviceStorageSummary())
    val storageSummary: StateFlow<DeviceStorageSummary> = _storageSummary.asStateFlow()

    init {
        scope.launch {
            runCatching { refreshCacheSize() }
            runCatching {
                val interrupted = downloadDao.getInterruptedDownloads()
                if (interrupted.isNotEmpty()) {
                    DownloadRecoveryWorker.enqueueIfNeeded(appContext)
                }
            }
        }
    }

    val downloads: Flow<List<DownloadedMediaEntity>> = downloadDao.getAllDownloads().map { list ->
        list.filter { entity ->
            if (entity.status == "DOWNLOADING" || entity.status == "PAUSED" || entity.status == "FAILED") {
                true
            } else {
                val file = File(entity.filePath)
                file.exists() && file.length() > 0
            }
        }
    }

    fun startBestDownload(
        item: MediaItem,
        streams: List<StremioStream>,
        extras: DownloadMetadataExtras? = null
    ): Boolean {
        val recommended = StreamDetector.filterAndRank(streams, item, StreamFilterMode.RECOMMENDED)
            .map { it.stream }
        val all = StreamDetector.filterAndRank(streams, item, StreamFilterMode.ALL)
            .map { it.stream }
        val pool = (recommended + all)
            .distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }

        // 1. Prefer direct progressive HTTP file (.mp4/.mkv/redirectable file)
        val directProgressive = pool.firstOrNull { stream ->
            val u = stream.url?.trim().orEmpty()
            u.startsWith("http", ignoreCase = true) &&
                !u.contains(".m3u8", ignoreCase = true) &&
                !u.contains(".mpd", ignoreCase = true) &&
                !u.contains("/hls", ignoreCase = true)
        }
        if (directProgressive?.url != null) {
            startDownload(item, directProgressive.url, directProgressive.getResolvedHeaders(), extras)
            return true
        }

        // 2. Otherwise pick the best healthy Torrent (e.g. 1080p Blu-ray / top seeder)
        val bestTorrent = pool.firstOrNull { !it.infoHash.isNullOrBlank() }
        if (bestTorrent?.infoHash != null) {
            startTorrentDownload(
                item = item,
                infoHash = bestTorrent.infoHash,
                preferredFileIdx = bestTorrent.fileIdx,
                extraTrackers = bestTorrent.sources ?: emptyList(),
                extras = extras
            )
            return true
        }

        // 3. Fallback to any HTTP URL on item/pool
        val fallbackHttp = pool.firstOrNull { !it.url.isNullOrBlank() }
        val fallbackUrl = fallbackHttp?.url ?: item.streamUrl
        if (!fallbackUrl.isNullOrBlank() && fallbackUrl.startsWith("http", ignoreCase = true)) {
            startDownload(item, fallbackUrl, fallbackHttp?.getResolvedHeaders() ?: item.headers, extras)
            return true
        }

        // 4. Fallback to item's own torrent hash if present
        if (!item.infoHash.isNullOrBlank()) {
            startTorrentDownload(
                item = item,
                infoHash = item.infoHash,
                preferredFileIdx = item.fileIdx,
                extraTrackers = item.torrentTrackers,
                extras = extras
            )
            return true
        }

        return false
    }

    fun startDownload(
        item: MediaItem,
        streamUrl: String,
        headers: Map<String, String>? = null,
        extras: DownloadMetadataExtras? = null
    ) {
        val downloadId = "dl_${item.id}_${System.currentTimeMillis()}"
        startHttpDownloadInternal(
            downloadId = downloadId,
            item = item,
            streamUrl = streamUrl,
            headers = headers,
            existingTargetPath = null,
            extras = extras
        )
    }

    fun startBatchEpisodeDownloads(
        seriesItem: MediaItem,
        episodes: List<StremioVideoEpisode>,
        qualityTier: String,
        audioLanguage: String,
        subtitleLanguage: String?,
        fetchStreams: suspend (MediaItem, String?) -> List<StremioStream>,
        fetchSubtitles: suspend (MediaItem, String?) -> List<StremioSubtitle>
    ) {
        if (episodes.isEmpty()) return
        scope.launch {
            episodes.forEach { ep ->
                val season = ep.season ?: 1
                val episodeNum = ep.episode ?: 1
                val epCode = "S${"%02d".format(season)}E${"%02d".format(episodeNum)}"
                val epDisplayTitle = buildString {
                    append(seriesItem.title)
                    append(" · ")
                    append(epCode)
                    ep.title?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                }
                val epItem = seriesItem.copy(
                    id = ep.id,
                    title = epDisplayTitle,
                    seasonNumber = season,
                    episodeNumber = episodeNum,
                    episodeInfo = epCode
                )

                val streams = runCatching { fetchStreams(epItem, ep.id) }.getOrDefault(emptyList())
                val bestStream = pickStreamForPreferences(streams, epItem, qualityTier, audioLanguage)
                val downloadId = "dl_${ep.id}_${System.currentTimeMillis()}"

                var localSubPath: String? = null
                if (!subtitleLanguage.isNullOrBlank()) {
                    val subs = runCatching { fetchSubtitles(epItem, ep.id) }.getOrDefault(emptyList())
                    localSubPath = fetchAndSaveBestSubtitle(downloadId, subs, subtitleLanguage)
                }

                val extras = DownloadMetadataExtras(
                    seriesId = seriesItem.imdbId ?: seriesItem.id,
                    seriesTitle = seriesItem.title,
                    seasonNumber = season,
                    episodeNumber = episodeNum,
                    backdropUrl = seriesItem.landscapeUrl ?: seriesItem.backgroundUrl ?: seriesItem.posterUrl,
                    audioLanguage = audioLanguage,
                    subtitleLanguage = subtitleLanguage,
                    subtitleLocalPath = localSubPath
                )

                when {
                    bestStream?.url != null && bestStream.url.startsWith("http", ignoreCase = true) &&
                        !bestStream.url.contains(".m3u8", ignoreCase = true) -> {
                        startHttpDownloadInternal(
                            downloadId = downloadId,
                            item = epItem,
                            streamUrl = bestStream.url,
                            headers = bestStream.getResolvedHeaders(),
                            existingTargetPath = null,
                            extras = extras
                        )
                    }
                    !bestStream?.infoHash.isNullOrBlank() -> {
                        startTorrentDownload(
                            item = epItem,
                            infoHash = bestStream!!.infoHash!!,
                            preferredFileIdx = bestStream.fileIdx,
                            extraTrackers = bestStream.sources ?: emptyList(),
                            extras = extras,
                            existingDownloadId = downloadId
                        )
                    }
                    else -> {
                        startBestDownload(epItem, streams, extras)
                    }
                }
                delay(250L)
            }
        }
    }

    suspend fun downloadSubtitleForOfflineItem(
        downloadId: String,
        languageCode: String = "ara",
        fetchSubtitles: suspend (MediaItem, String?) -> List<StremioSubtitle>
    ): Boolean = withContext(Dispatchers.IO) {
        val entity = downloadDao.getDownload(downloadId) ?: return@withContext false
        val item = MediaItem(
            id = entity.mediaId,
            imdbId = entity.seriesId ?: entity.mediaId,
            title = entity.seriesTitle ?: entity.title,
            type = if (entity.seriesId != null || entity.seasonNumber != null) MediaType.TV_SHOW else MediaType.MOVIE,
            seasonNumber = entity.seasonNumber,
            episodeNumber = entity.episodeNumber
        )
        val subs = runCatching { fetchSubtitles(item, entity.mediaId) }.getOrDefault(emptyList())
        if (subs.isEmpty()) return@withContext false
        val savedPath = fetchAndSaveBestSubtitle(downloadId, subs, languageCode)
            ?: fetchAndSaveBestSubtitle(downloadId, subs, "eng")
            ?: return@withContext false
        downloadDao.updateSubtitle(downloadId, languageCode, savedPath)
        true
    }

    suspend fun fetchAndSaveBestSubtitle(
        downloadId: String,
        subtitles: List<StremioSubtitle>,
        preferredLang: String
    ): String? = withContext(Dispatchers.IO) {
        if (subtitles.isEmpty()) return@withContext null
        val targetLower = preferredLang.lowercase(Locale.US)
        val sorted = subtitles.sortedBy { sub ->
            val lang = sub.lang.lowercase(Locale.US)
            val lbl = (sub.label ?: "").lowercase(Locale.US)
            when {
                targetLower.startsWith("ar") && (lang == "ara" || lang == "ar" || lang.contains("arab") || lbl.contains("arab")) -> 0
                targetLower.startsWith("en") && (lang == "eng" || lang == "en" || lbl.contains("english")) -> 0
                lang.contains(targetLower) || lbl.contains(targetLower) -> 0
                lang == "ara" || lang == "ar" -> 1
                lang == "eng" || lang == "en" -> 2
                else -> 3
            }
        }
        val chosen = sorted.firstOrNull { it.url.startsWith("http", ignoreCase = true) } ?: return@withContext null
        return@withContext runCatching {
            val req = Request.Builder()
                .url(chosen.url)
                .header("User-Agent", StremioApiClient.USER_AGENT)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.isEmpty()) return@runCatching null
                val subDir = File(
                    appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.filesDir,
                    "subtitles"
                ).apply { mkdirs() }
                val ext = if (chosen.url.contains(".vtt", ignoreCase = true)) "vtt" else "srt"
                val outFile = File(subDir, "${downloadId}_${preferredLang.take(3)}.$ext")
                outFile.writeBytes(bytes)
                outFile.absolutePath
            }
        }.getOrNull()
    }

    private fun saveHeadersForDownload(downloadId: String, headers: Map<String, String>?) {
        if (headers.isNullOrEmpty()) return
        runCatching {
            val json = JSONObject().apply {
                headers.forEach { (k, v) -> put(k, v) }
            }.toString()
            headersPrefs.edit().putString(downloadId, json).apply()
        }
    }

    private fun loadHeadersForDownload(downloadId: String): Map<String, String>? {
        val raw = headersPrefs.getString(downloadId, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val v = obj.optString(key)
                    if (v.isNotBlank()) put(key, v)
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun clearHeadersForDownload(downloadId: String) {
        runCatching {
            headersPrefs.edit().remove(downloadId).apply()
        }
    }

    fun pauseDownload(downloadId: String) {
        pausedByUserIds.add(downloadId)
        activeJobs.remove(downloadId)?.cancel()
        activeProgress.remove(downloadId)
        val pausedHandle = activeHandles.remove(downloadId)
        var handleDone = -1L
        var handleWanted = -1L
        if (pausedHandle != null) {
            runCatching {
                if (pausedHandle.isValid) {
                    val st = pausedHandle.status()
                    handleDone = st.totalWantedDone().coerceAtLeast(0L)
                    handleWanted = st.totalWanted().coerceAtLeast(0L)
                    pausedHandle.pause()
                }
            }
        }
        scope.launch {
            val entity = downloadDao.getDownload(downloadId)
            if (entity != null) {
                val diskBytes = File(entity.filePath).takeIf { it.exists() }?.length() ?: 0L
                val exactDone = maxOf(handleDone, diskBytes, entity.fileSizeBytes)
                val exactTotal = maxOf(handleWanted, entity.totalBytes)
                val pct = if (exactTotal > 0L && exactDone > 0L) {
                    (exactDone.toFloat() / exactTotal.toFloat()).coerceIn(0.01f, 0.99f)
                } else {
                    entity.downloadProgress
                }
                downloadDao.updateProgressWithStats(
                    id = downloadId,
                    progress = pct,
                    fileSize = exactDone,
                    totalBytes = exactTotal,
                    speedBps = 0L,
                    status = "PAUSED"
                )
            } else {
                downloadDao.pauseDownload(downloadId)
            }
            emitNotificationState(subtitle = "Paused")
            refreshStorageSummary()
        }
    }

    fun resumeDownload(entity: DownloadedMediaEntity) {
        pausedByUserIds.remove(entity.id)
        val extras = DownloadMetadataExtras(
            seriesId = entity.seriesId,
            seriesTitle = entity.seriesTitle,
            seasonNumber = entity.seasonNumber,
            episodeNumber = entity.episodeNumber,
            backdropUrl = entity.backdropUrl,
            audioLanguage = entity.audioLanguage,
            subtitleLanguage = entity.subtitleLanguage,
            subtitleLocalPath = entity.subtitleLocalPath
        )
        if (entity.streamUrl.startsWith("magnet:", ignoreCase = true)) {
            val hashMatch = Regex("btih:([a-fA-F0-9]+)").find(entity.streamUrl)?.groupValues?.getOrNull(1)
            if (!hashMatch.isNullOrBlank()) {
                val item = MediaItem(
                    id = entity.mediaId,
                    title = entity.title,
                    posterUrl = entity.posterUrl,
                    landscapeUrl = entity.backdropUrl,
                    year = entity.year,
                    category = entity.category
                )
                startTorrentDownload(
                    item = item,
                    infoHash = hashMatch,
                    extras = extras,
                    existingDownloadId = entity.id
                )
            }
            return
        }
        val item = MediaItem(
            id = entity.mediaId,
            title = entity.title,
            posterUrl = entity.posterUrl,
            landscapeUrl = entity.backdropUrl,
            year = entity.year,
            category = entity.category
        )
        val savedHeaders = loadHeadersForDownload(entity.id)
        startHttpDownloadInternal(
            downloadId = entity.id,
            item = item,
            streamUrl = entity.streamUrl,
            headers = savedHeaders,
            existingTargetPath = entity.filePath,
            extras = extras
        )
    }

    suspend fun resumeInterruptedDownloads(): Int = withContext(Dispatchers.IO) {
        val interrupted = runCatching { downloadDao.getInterruptedDownloads() }.getOrDefault(emptyList())
        var count = 0
        interrupted.forEach { entity ->
            if (!activeJobs.containsKey(entity.id) &&
                !pausedByUserIds.contains(entity.id) &&
                entity.streamUrl.isNotBlank()
            ) {
                resumeDownload(entity)
                count++
            }
        }
        count
    }

    private fun startHttpDownloadInternal(
        downloadId: String,
        item: MediaItem,
        streamUrl: String,
        headers: Map<String, String>?,
        existingTargetPath: String?,
        extras: DownloadMetadataExtras? = null
    ) {
        pausedByUserIds.remove(downloadId)
        activeJobs.remove(downloadId)?.cancel()
        saveHeadersForDownload(downloadId, headers)
        val resolvedHeaders = headers ?: loadHeadersForDownload(downloadId)
        val downloadDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: appContext.filesDir
        downloadDir.mkdirs()

        val sanitizedTitle = item.title.replace(Regex("[^a-zA-Z0-9.-]"), "_").take(32)
        val ext = streamUrl.substringBefore('?').substringAfterLast('.', "mp4")
            .lowercase(Locale.US)
            .takeIf { it in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v") } ?: "mp4"
        val targetFile = if (!existingTargetPath.isNullOrBlank()) {
            File(existingTargetPath)
        } else {
            File(downloadDir, "${sanitizedTitle}_${System.currentTimeMillis() % 100000}.$ext")
        }
        targetFile.parentFile?.mkdirs()

        // Migrate any legacy .part file directly into targetFile so partial bytes are always playable & resumable
        val legacyPartFile = File(downloadCacheDir, "${downloadId}.part")
        if (legacyPartFile.exists() && legacyPartFile.length() > 0L && (!targetFile.exists() || targetFile.length() == 0L)) {
            runCatching {
                if (!legacyPartFile.renameTo(targetFile)) {
                    legacyPartFile.copyTo(targetFile, overwrite = true)
                    legacyPartFile.delete()
                }
            }
        }

        val preExistingBytes = if (targetFile.exists()) targetFile.length() else 0L
        activeProgress[downloadId] = item.title to 0
        emitNotificationState(subtitle = if (preExistingBytes > 0L) "Resuming download..." else "Starting download...")
        DownloadForegroundService.startOrUpdate(
            appContext,
            item.title,
            if (preExistingBytes > 0L) "Resuming download..." else "Starting download...",
            0
        )

        val job = scope.launch {
            val existingEntity = downloadDao.getDownload(downloadId)
            val diskBytes = if (targetFile.exists()) targetFile.length() else 0L
            val priorTotalBytes = existingEntity?.totalBytes?.takeIf { it > 0L } ?: 0L
            val initialProgress = when {
                priorTotalBytes > 0L && diskBytes > 0L -> (diskBytes.toFloat() / priorTotalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                existingEntity != null && existingEntity.downloadProgress > 0f -> existingEntity.downloadProgress
                else -> 0.01f
            }

            val initialEntity = DownloadedMediaEntity(
                id = downloadId,
                mediaId = item.id,
                title = item.title,
                posterUrl = item.posterUrl ?: existingEntity?.posterUrl,
                backdropUrl = extras?.backdropUrl ?: item.landscapeUrl ?: item.backgroundUrl ?: existingEntity?.backdropUrl,
                year = item.year,
                category = item.category,
                filePath = targetFile.absolutePath,
                fileSizeBytes = diskBytes,
                totalBytes = priorTotalBytes,
                downloadSpeedBps = 0L,
                streamUrl = streamUrl,
                status = "DOWNLOADING",
                downloadProgress = initialProgress,
                downloadedAt = existingEntity?.downloadedAt ?: System.currentTimeMillis(),
                seriesId = extras?.seriesId ?: existingEntity?.seriesId,
                seriesTitle = extras?.seriesTitle ?: existingEntity?.seriesTitle,
                seasonNumber = extras?.seasonNumber ?: item.seasonNumber ?: existingEntity?.seasonNumber,
                episodeNumber = extras?.episodeNumber ?: item.episodeNumber ?: existingEntity?.episodeNumber,
                audioLanguage = extras?.audioLanguage ?: existingEntity?.audioLanguage,
                subtitleLanguage = extras?.subtitleLanguage ?: existingEntity?.subtitleLanguage,
                subtitleLocalPath = extras?.subtitleLocalPath ?: existingEntity?.subtitleLocalPath
            )
            downloadDao.insertOrUpdate(initialEntity)

            try {
                val existingBytes = if (targetFile.exists()) targetFile.length() else 0L
                val reqBuilder = Request.Builder()
                    .url(streamUrl)
                    .header("User-Agent", StremioApiClient.USER_AGENT)

                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                resolvedHeaders?.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
                    ?.forEach { (k, v) ->
                        reqBuilder.header(k, v)
                    }

                okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    // 416 Range Not Satisfiable when file on disk is already full length -> finalize cleanly
                    if (response.code == 416 && existingBytes > 0L && (priorTotalBytes <= 0L || existingBytes >= priorTotalBytes)) {
                        val completedTotal = maxOf(existingBytes, priorTotalBytes)
                        exportVideoToPublicMoviesGallery(targetFile, item.title)
                        clearHeadersForDownload(downloadId)
                        downloadDao.updateProgressWithStats(downloadId, 1.0f, existingBytes, completedTotal, 0L, "COMPLETED")
                        activeProgress.remove(downloadId)
                        emitNotificationState(subtitle = "Download complete", completedTitle = item.title)
                        refreshCacheSize()
                        BeyondAppWidgetProvider.requestUpdate(appContext)
                        return@launch
                    }

                    if (!response.isSuccessful) {
                        val preservedStatus = if (pausedByUserIds.contains(downloadId) || existingBytes > 0L) "PAUSED" else "FAILED"
                        val preservedPct = if (priorTotalBytes > 0L && existingBytes > 0L) {
                            (existingBytes.toFloat() / priorTotalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                        } else {
                            existingEntity?.downloadProgress ?: 0f
                        }
                        downloadDao.updateProgressWithStats(
                            id = downloadId,
                            progress = preservedPct,
                            fileSize = existingBytes,
                            totalBytes = priorTotalBytes,
                            speedBps = 0L,
                            status = preservedStatus
                        )
                        activeProgress.remove(downloadId)
                        emitNotificationState(subtitle = if (preservedStatus == "PAUSED") "Paused" else "Download failed")
                        refreshCacheSize()
                        return@launch
                    }

                    val body = response.body ?: run {
                        val preservedStatus = if (existingBytes > 0L) "PAUSED" else "FAILED"
                        downloadDao.updateProgressWithStats(downloadId, initialProgress, existingBytes, priorTotalBytes, 0L, preservedStatus)
                        activeProgress.remove(downloadId)
                        emitNotificationState(subtitle = if (preservedStatus == "PAUSED") "Paused" else "Download failed")
                        return@launch
                    }

                    val contentRangeHeader = response.header("Content-Range")
                    val rangeStartByte = contentRangeHeader?.let {
                        Regex("bytes\\s+(\\d+)-", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    }
                    val contentRangeTotal = contentRangeHeader
                        ?.substringAfterLast('/')
                        ?.toLongOrNull()
                        ?.takeIf { it > 0L }
                    val remainingLength = body.contentLength()

                    // If server ignored Range (200) and file on disk already matches server's full size, mark complete
                    if (response.code == 200 && existingBytes > 0L && remainingLength > 0L && existingBytes == remainingLength) {
                        exportVideoToPublicMoviesGallery(targetFile, item.title)
                        clearHeadersForDownload(downloadId)
                        downloadDao.updateProgressWithStats(downloadId, 1.0f, existingBytes, remainingLength, 0L, "COMPLETED")
                        activeProgress.remove(downloadId)
                        emitNotificationState(subtitle = "Download complete", completedTitle = item.title)
                        refreshCacheSize()
                        BeyondAppWidgetProvider.requestUpdate(appContext)
                        return@launch
                    }

                    val (isAppend, bytesToSkipFromStream, startOffsetBytes) = when {
                        response.code == 206 && existingBytes > 0L -> {
                            val rStart = rangeStartByte ?: existingBytes
                            when {
                                rStart == existingBytes -> Triple(true, 0L, existingBytes)
                                rStart in 0L until existingBytes -> Triple(true, existingBytes - rStart, existingBytes)
                                else -> Triple(false, 0L, 0L)
                            }
                        }
                        response.code == 200 && existingBytes > 0L && (remainingLength <= 0L || existingBytes < remainingLength) -> {
                            // Server ignored Range header and restarted from byte 0: skip already-downloaded bytes instead of wiping progress
                            Triple(true, existingBytes, existingBytes)
                        }
                        else -> Triple(false, 0L, 0L)
                    }

                    val totalBytes = when {
                        contentRangeTotal != null -> contentRangeTotal
                        response.code == 206 && remainingLength > 0L -> (rangeStartByte ?: existingBytes) + remainingLength
                        remainingLength > 0L -> remainingLength
                        else -> priorTotalBytes
                    }
                    var downloadedBytes = startOffsetBytes
                    var interruptedDuringSkip = false

                    body.byteStream().use { input ->
                        val skipBuf = if (bytesToSkipFromStream > 0L) ByteArray(32 * 1024) else null
                        var remainingToSkip = bytesToSkipFromStream
                        while (remainingToSkip > 0L && isActive && !pausedByUserIds.contains(downloadId)) {
                            val toRead = minOf(remainingToSkip, (skipBuf?.size ?: 0).toLong()).toInt()
                            val skipped = input.read(skipBuf!!, 0, toRead)
                            if (skipped == -1) {
                                interruptedDuringSkip = true
                                break
                            }
                            remainingToSkip -= skipped
                        }

                        if (!interruptedDuringSkip && isActive && !pausedByUserIds.contains(downloadId)) {
                            FileOutputStream(targetFile, isAppend).use { output ->
                                val buffer = ByteArray(32 * 1024)
                                var lastUpdateMs = System.currentTimeMillis()
                                var lastBytesAtUpdate = downloadedBytes

                                while (isActive && !pausedByUserIds.contains(downloadId)) {
                                    val bytesRead = input.read(buffer)
                                    if (bytesRead == -1) break
                                    output.write(buffer, 0, bytesRead)
                                    downloadedBytes += bytesRead

                                    val now = System.currentTimeMillis()
                                    val elapsedMs = now - lastUpdateMs
                                    if (elapsedMs > 500) {
                                        output.flush()
                                        val deltaBytes = (downloadedBytes - lastBytesAtUpdate).coerceAtLeast(0L)
                                        val speedBps = (deltaBytes * 1000L) / elapsedMs.coerceAtLeast(1L)
                                        val progress = if (totalBytes > 0) {
                                            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                                        } else {
                                            0.15f
                                        }
                                        val pct = (progress * 100).toInt().coerceIn(1, 99)
                                        downloadDao.updateProgressWithStats(
                                            id = downloadId,
                                            progress = progress,
                                            fileSize = downloadedBytes,
                                            totalBytes = totalBytes,
                                            speedBps = speedBps,
                                            status = "DOWNLOADING"
                                        )
                                        activeProgress[downloadId] = item.title to pct
                                        val sizeText = if (totalBytes > 0) {
                                            "${formatFileSize(downloadedBytes)} / ${formatFileSize(totalBytes)}"
                                        } else {
                                            formatFileSize(downloadedBytes)
                                        }
                                        emitNotificationState(subtitle = "$pct% · $sizeText · ${formatSpeed(speedBps)}")
                                        refreshCacheSize()
                                        lastUpdateMs = now
                                        lastBytesAtUpdate = downloadedBytes
                                    }
                                }
                                output.flush()
                            }
                        }
                    }

                    if (interruptedDuringSkip || !isActive || pausedByUserIds.contains(downloadId)) {
                        val partial = targetFile.takeIf { it.exists() }?.length() ?: downloadedBytes
                        val resolvedTotal = maxOf(totalBytes, priorTotalBytes)
                        val pct = if (resolvedTotal > 0L) {
                            (partial.toFloat() / resolvedTotal.toFloat()).coerceIn(0.01f, 0.99f)
                        } else {
                            initialProgress
                        }
                        downloadDao.updateProgressWithStats(downloadId, pct, partial, resolvedTotal, 0L, "PAUSED")
                        refreshCacheSize()
                        return@launch
                    }

                    val finalSize = targetFile.length()
                    if (finalSize > 0) {
                        exportVideoToPublicMoviesGallery(targetFile, item.title)
                        clearHeadersForDownload(downloadId)
                        val resolvedFinalTotal = maxOf(finalSize, totalBytes)
                        downloadDao.updateProgressWithStats(downloadId, 1.0f, finalSize, resolvedFinalTotal, 0L, "COMPLETED")
                        activeProgress.remove(downloadId)
                        emitNotificationState(
                            subtitle = "Download complete",
                            completedTitle = item.title
                        )
                        BeyondAppWidgetProvider.requestUpdate(appContext)
                    } else {
                        targetFile.delete()
                        downloadDao.updateProgressWithStats(downloadId, 0f, 0L, 0L, 0L, "FAILED")
                        activeProgress.remove(downloadId)
                        emitNotificationState(subtitle = "Download failed")
                    }
                    refreshCacheSize()
                }
            } catch (_: Exception) {
                val partial = targetFile.takeIf { it.exists() }?.length() ?: 0L
                val preservedTotal = maxOf(priorTotalBytes, existingEntity?.totalBytes ?: 0L)
                val preservedProgress = when {
                    preservedTotal > 0L && partial > 0L -> (partial.toFloat() / preservedTotal.toFloat()).coerceIn(0.01f, 0.99f)
                    partial > 0L -> initialProgress
                    else -> 0f
                }
                val status = if (pausedByUserIds.contains(downloadId) || partial > 0L) "PAUSED" else "FAILED"
                downloadDao.updateProgressWithStats(downloadId, preservedProgress, partial, preservedTotal, 0L, status)
                activeProgress.remove(downloadId)
                emitNotificationState(subtitle = if (status == "PAUSED") "Paused" else "Download failed")
                refreshCacheSize()
            } finally {
                activeJobs.remove(downloadId)
            }
        }
        activeJobs[downloadId] = job
    }

    fun startTorrentDownload(
        item: MediaItem,
        infoHash: String,
        preferredFileIdx: Int? = null,
        extraTrackers: List<String> = emptyList(),
        extras: DownloadMetadataExtras? = null,
        existingDownloadId: String? = null
    ) {
        val cleanHash = infoHash.trim().lowercase(Locale.US)
        if (cleanHash.isBlank()) return

        val downloadId = existingDownloadId ?: "dl_${item.id}_${System.currentTimeMillis()}"
        pausedByUserIds.remove(downloadId)
        activeJobs.remove(downloadId)?.cancel()

        val downloadDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: appContext.filesDir
        downloadDir.mkdirs()
        val sanitizedTitle = item.title.replace(Regex("[^a-zA-Z0-9.-]"), "_").take(32)
        val stageDir = File(downloadCacheDir, ".beyond_dl_$cleanHash").apply { mkdirs() }
        val finalBasePath = File(downloadDir, "${sanitizedTitle}_${cleanHash.take(6)}.mp4")

        activeProgress[downloadId] = item.title to 0
        emitNotificationState(subtitle = "Connecting peers & caching...")
        DownloadForegroundService.startOrUpdate(appContext, item.title, "Connecting peers & caching...", 0)

        val job = scope.launch {
            var torrentHandle: TorrentHandle? = null
            try {
                val existingEntity = downloadDao.getDownload(downloadId)
                val initialPct = ((existingEntity?.downloadProgress ?: 0f) * 100).toInt().coerceIn(0, 99)
                activeProgress[downloadId] = item.title to initialPct
                downloadDao.insertOrUpdate(
                    DownloadedMediaEntity(
                        id = downloadId,
                        mediaId = item.id,
                        title = item.title,
                        posterUrl = item.posterUrl ?: existingEntity?.posterUrl,
                        backdropUrl = extras?.backdropUrl ?: item.landscapeUrl ?: item.backgroundUrl ?: existingEntity?.backdropUrl,
                        year = item.year,
                        category = item.category,
                        filePath = existingEntity?.filePath ?: finalBasePath.absolutePath,
                        fileSizeBytes = existingEntity?.fileSizeBytes ?: 0L,
                        totalBytes = existingEntity?.totalBytes ?: 0L,
                        downloadSpeedBps = 0L,
                        streamUrl = "magnet:?xt=urn:btih:$cleanHash",
                        status = "DOWNLOADING",
                        downloadProgress = existingEntity?.downloadProgress ?: 0f,
                        downloadedAt = existingEntity?.downloadedAt ?: System.currentTimeMillis(),
                        seriesId = extras?.seriesId ?: existingEntity?.seriesId,
                        seriesTitle = extras?.seriesTitle ?: existingEntity?.seriesTitle,
                        seasonNumber = extras?.seasonNumber ?: item.seasonNumber ?: existingEntity?.seasonNumber,
                        episodeNumber = extras?.episodeNumber ?: item.episodeNumber ?: existingEntity?.episodeNumber,
                        audioLanguage = extras?.audioLanguage ?: existingEntity?.audioLanguage,
                        subtitleLanguage = extras?.subtitleLanguage ?: existingEntity?.subtitleLanguage,
                        subtitleLocalPath = extras?.subtitleLocalPath ?: existingEntity?.subtitleLocalPath
                    )
                )

                val sm = LocalTorrentStreamEngine.getOrStartSharedSession()
                val trackers = (extraTrackers.map { it.removePrefix("tracker:").trim() } +
                    LocalTorrentStreamEngine.DEFAULT_TRACKERS)
                    .filter { it.startsWith("udp://") || it.startsWith("http://") || it.startsWith("https://") }
                    .distinct()

                val encodedTitle = URLEncoder.encode(item.title, "UTF-8")
                val trackerQuery = trackers.joinToString("") { "&tr=${URLEncoder.encode(it, "UTF-8")}" }
                val magnetUri = "magnet:?xt=urn:btih:$cleanHash&dn=$encodedTitle$trackerQuery"

                var torrentInfo: TorrentInfo? = withTimeoutOrNull(2_500L) {
                    LocalTorrentStreamEngine.fetchTorrentMetadataOverHttps(cleanHash)
                }
                if (torrentInfo == null && isActive && !pausedByUserIds.contains(downloadId)) {
                    val bytes = sm.fetchMagnet(magnetUri, 20, stageDir)
                    if (bytes != null && bytes.isNotEmpty()) {
                        torrentInfo = TorrentInfo.bdecode(bytes)
                    }
                }
                if (torrentInfo == null || !isActive || pausedByUserIds.contains(downloadId)) {
                    val nextStatus = if (pausedByUserIds.contains(downloadId) || (existingEntity?.fileSizeBytes ?: 0L) > 0L) "PAUSED" else "FAILED"
                    downloadDao.updateProgressWithStats(
                        id = downloadId,
                        progress = existingEntity?.downloadProgress ?: 0f,
                        fileSize = existingEntity?.fileSizeBytes ?: 0L,
                        totalBytes = existingEntity?.totalBytes ?: 0L,
                        speedBps = 0L,
                        status = nextStatus
                    )
                    activeProgress.remove(downloadId)
                    emitNotificationState(subtitle = if (nextStatus == "PAUSED") "Paused" else "Metadata unavailable")
                    return@launch
                }

                val fs = torrentInfo.files()
                val numFiles = fs.numFiles()
                val targetIndex = LocalTorrentStreamEngine.selectTargetVideoFileIndex(fs, numFiles, preferredFileIdx)
                if (targetIndex < 0) {
                    downloadDao.updateProgressWithStats(downloadId, 0f, 0L, 0L, 0L, "FAILED")
                    activeProgress.remove(downloadId)
                    emitNotificationState(subtitle = "No playable video file")
                    return@launch
                }

                sm.download(torrentInfo, stageDir)
                for (attempt in 0 until 25) {
                    if (!isActive || pausedByUserIds.contains(downloadId)) return@launch
                    torrentHandle = sm.find(torrentInfo.infoHash())
                    if (torrentHandle != null && torrentHandle.isValid) break
                    delay(80L)
                }
                val handle = torrentHandle ?: run {
                    downloadDao.updateProgressWithStats(downloadId, 0f, 0L, 0L, 0L, "FAILED")
                    activeProgress.remove(downloadId)
                    emitNotificationState(subtitle = "Download failed")
                    return@launch
                }
                activeHandles[downloadId] = handle

                trackers.forEach { trackerUrl ->
                    try {
                        handle.addTracker(AnnounceEntry(trackerUrl))
                    } catch (_: Exception) {
                    }
                }

                val priorities = Priority.array(Priority.IGNORE, numFiles)
                priorities[targetIndex] = Priority.DEFAULT
                handle.prioritizeFiles(priorities)
                handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                try {
                    handle.resume()
                    handle.forceReannounce()
                } catch (_: Exception) {
                }

                val sourceFilePath = fs.filePath(targetIndex)
                val sourceFileName = fs.fileName(targetIndex)
                val sourceExt = sourceFileName.substringAfterLast('.', "mp4")
                    .lowercase(Locale.US)
                    .takeIf { it in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v") } ?: "mp4"
                val finalOutputFile = File(downloadDir, "${sanitizedTitle}_${cleanHash.take(6)}.$sourceExt")
                val expectedBytes = fs.fileSize(targetIndex).coerceAtLeast(1L)
                val stagedVideoFile = File(stageDir, sourceFilePath)

                downloadDao.insertOrUpdate(
                    DownloadedMediaEntity(
                        id = downloadId,
                        mediaId = item.id,
                        title = item.title,
                        posterUrl = item.posterUrl ?: existingEntity?.posterUrl,
                        backdropUrl = extras?.backdropUrl ?: item.landscapeUrl ?: item.backgroundUrl ?: existingEntity?.backdropUrl,
                        year = item.year,
                        category = item.category,
                        filePath = stagedVideoFile.absolutePath,
                        fileSizeBytes = existingEntity?.fileSizeBytes ?: 0L,
                        totalBytes = expectedBytes,
                        downloadSpeedBps = 0L,
                        streamUrl = magnetUri,
                        status = "DOWNLOADING",
                        downloadProgress = existingEntity?.downloadProgress ?: 0.01f,
                        downloadedAt = existingEntity?.downloadedAt ?: System.currentTimeMillis(),
                        seriesId = extras?.seriesId ?: existingEntity?.seriesId,
                        seriesTitle = extras?.seriesTitle ?: existingEntity?.seriesTitle,
                        seasonNumber = extras?.seasonNumber ?: item.seasonNumber ?: existingEntity?.seasonNumber,
                        episodeNumber = extras?.episodeNumber ?: item.episodeNumber ?: existingEntity?.episodeNumber,
                        audioLanguage = extras?.audioLanguage ?: existingEntity?.audioLanguage,
                        subtitleLanguage = extras?.subtitleLanguage ?: existingEntity?.subtitleLanguage,
                        subtitleLocalPath = extras?.subtitleLocalPath ?: existingEntity?.subtitleLocalPath
                    )
                )

                while (isActive && !pausedByUserIds.contains(downloadId) && handle.isValid) {
                    val status = handle.status()
                    val wanted = status.totalWanted().coerceAtLeast(expectedBytes)
                    val done = status.totalWantedDone().coerceAtLeast(0L)
                    val fraction = (done.toFloat() / wanted.toFloat()).coerceIn(0.01f, 0.99f)
                    val pct = (fraction * 100).toInt().coerceIn(1, 99)
                    val speedBps = status.downloadPayloadRate().toLong().coerceAtLeast(0L)

                    val isComplete = status.isFinished ||
                        (done >= wanted && stagedVideoFile.exists() && stagedVideoFile.length() >= wanted)
                    if (isComplete) {
                        if (stagedVideoFile.exists()) {
                            finalOutputFile.parentFile?.mkdirs()
                            if (!stagedVideoFile.renameTo(finalOutputFile)) {
                                stagedVideoFile.copyTo(finalOutputFile, overwrite = true)
                            }
                        }
                        try {
                            sm.remove(handle)
                        } catch (_: Exception) {
                        }
                        activeHandles.remove(downloadId)
                        stageDir.deleteRecursively()

                        val finalSize = finalOutputFile.length().coerceAtLeast(done)
                        exportVideoToPublicMoviesGallery(finalOutputFile, item.title)
                        val latestEntity = downloadDao.getDownload(downloadId)
                        if (latestEntity != null) {
                            downloadDao.insertOrUpdate(
                                latestEntity.copy(
                                    filePath = finalOutputFile.absolutePath,
                                    fileSizeBytes = finalSize,
                                    totalBytes = finalSize,
                                    downloadSpeedBps = 0L,
                                    downloadProgress = 1.0f,
                                    status = "COMPLETED"
                                )
                            )
                        } else {
                            downloadDao.updateProgressWithStats(downloadId, 1.0f, finalSize, finalSize, 0L, "COMPLETED")
                        }
                        activeProgress.remove(downloadId)
                        emitNotificationState(
                            subtitle = "Download complete",
                            completedTitle = item.title
                        )
                        refreshCacheSize()
                        BeyondAppWidgetProvider.requestUpdate(appContext)
                        return@launch
                    }

                    downloadDao.updateProgressWithStats(downloadId, fraction, done, wanted, speedBps, "DOWNLOADING")
                    activeProgress[downloadId] = item.title to pct
                    emitNotificationState(
                        subtitle = "$pct% · ${formatFileSize(done)} / ${formatFileSize(wanted)} · ${formatSpeed(speedBps)}"
                    )
                    refreshCacheSize()
                    delay(800L)
                }

                if (pausedByUserIds.contains(downloadId) || !isActive) {
                    val status = runCatching { handle.status() }.getOrNull()
                    val latestEntity = downloadDao.getDownload(downloadId)
                    val done = status?.totalWantedDone()?.takeIf { it > 0L } ?: latestEntity?.fileSizeBytes ?: 0L
                    val wanted = status?.totalWanted()?.coerceAtLeast(expectedBytes) ?: latestEntity?.totalBytes ?: expectedBytes
                    val fraction = if (wanted > 0L && done > 0L) (done.toFloat() / wanted.toFloat()).coerceIn(0.01f, 0.99f) else latestEntity?.downloadProgress ?: 0.01f
                    downloadDao.updateProgressWithStats(downloadId, fraction, done, wanted, 0L, "PAUSED")
                    refreshCacheSize()
                }
            } catch (_: Exception) {
                val latestEntity = downloadDao.getDownload(downloadId)
                val done = latestEntity?.fileSizeBytes ?: 0L
                val total = latestEntity?.totalBytes ?: 0L
                val pct = if (total > 0L && done > 0L) (done.toFloat() / total.toFloat()).coerceIn(0.01f, 0.99f) else latestEntity?.downloadProgress ?: 0f
                val status = if (pausedByUserIds.contains(downloadId) || done > 0L) "PAUSED" else "FAILED"
                downloadDao.updateProgressWithStats(downloadId, pct, done, total, 0L, status)
                activeProgress.remove(downloadId)
                emitNotificationState(subtitle = if (status == "PAUSED") "Paused" else "Download failed")
                refreshCacheSize()
            } finally {
                activeJobs.remove(downloadId)
                activeHandles.remove(downloadId)
                activeProgress.remove(downloadId)
            }
        }
        activeJobs[downloadId] = job
    }

    fun exportVideoToPublicMoviesGallery(sourceFile: File, displayTitle: String): Boolean {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return false
        val cleanName = displayTitle.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "Beyond_Video" }
        val ext = sourceFile.extension.lowercase(Locale.US).ifBlank { "mp4" }
        val fileName = "${cleanName}_${sourceFile.name.takeLast(8).substringBefore('.')}.$ext"
        val mimeType = when (ext) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = appContext.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Beyond")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                val updateValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, updateValues, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val publicMovies = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "Beyond"
                )
                publicMovies.mkdirs()
                val dest = File(publicMovies, fileName)
                sourceFile.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(appContext, arrayOf(dest.absolutePath), arrayOf(mimeType), null)
                true
            }
        }.getOrDefault(false)
    }

    fun cancelAllActiveDownloads() {
        val ids = activeJobs.keys.toList()
        ids.forEach { id ->
            pausedByUserIds.add(id)
            activeJobs.remove(id)?.cancel()
            activeProgress.remove(id)
            activeHandles.remove(id)?.let { handle ->
                try {
                    if (handle.isValid) {
                        handle.pause()
                    }
                } catch (_: Exception) {
                }
            }
        }
        emitNotificationState(subtitle = "Paused")
        refreshCacheSize()
    }

    suspend fun clearDownloadCache() = withContext(Dispatchers.IO) {
        val activeIds = activeJobs.keys.toSet()
        downloadCacheDir.listFiles()?.forEach { f ->
            val name = f.name
            val keep = activeIds.any { id -> name.startsWith(id) }
            if (!keep) {
                if (f.isDirectory) f.deleteRecursively() else f.delete()
            }
        }
        File(appContext.cacheDir, "beyond_torrent_cache").takeIf { it.exists() }?.let { dir ->
            if (activeHandles.isEmpty()) {
                dir.deleteRecursively()
            }
        }
        refreshCacheSize()
    }

    suspend fun deleteDownload(id: String) = withContext(Dispatchers.IO) {
        pausedByUserIds.remove(id)
        activeJobs.remove(id)?.cancel()
        activeProgress.remove(id)
        clearHeadersForDownload(id)
        activeHandles.remove(id)?.let { handle ->
            try {
                if (handle.isValid) {
                    LocalTorrentStreamEngine.getOrStartSharedSession().remove(handle)
                }
            } catch (_: Exception) {
            }
        }
        File(downloadCacheDir, "$id.part").takeIf { it.exists() }?.delete()
        val download = downloadDao.getDownload(id)
        if (download != null) {
            val file = File(download.filePath)
            if (file.exists()) {
                file.delete()
            }
            download.subtitleLocalPath?.let { subPath ->
                File(subPath).takeIf { it.exists() }?.delete()
            }
            downloadDao.deleteDownload(id)
        }
        emitNotificationState(subtitle = "")
        refreshCacheSize()
        BeyondAppWidgetProvider.requestUpdate(appContext)
    }

    suspend fun deleteDownloads(ids: List<String>) = withContext(Dispatchers.IO) {
        ids.forEach { deleteDownload(it) }
    }

    private fun pickStreamForPreferences(
        streams: List<StremioStream>,
        item: MediaItem,
        qualityTier: String,
        audioLanguage: String
    ): StremioStream? {
        val ranked = (StreamDetector.filterAndRank(streams, item, StreamFilterMode.RECOMMENDED).map { it.stream } +
            StreamDetector.filterAndRank(streams, item, StreamFilterMode.ALL).map { it.stream })
            .distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }
        if (ranked.isEmpty()) return null

        val qualityToken = when {
            qualityTier.contains("1080") -> "1080"
            qualityTier.contains("720") -> "720"
            qualityTier.contains("480") -> "480"
            else -> ""
        }
        val audioTokens = when {
            audioLanguage.contains("Arabic", ignoreCase = true) -> listOf("ara", "arabic", "dub")
            audioLanguage.contains("English", ignoreCase = true) -> listOf("eng", "english", "dub")
            audioLanguage.contains("Japanese", ignoreCase = true) -> listOf("jpn", "japanese", "sub", "raw")
            audioLanguage.contains("Korean", ignoreCase = true) -> listOf("kor", "korean", "sub")
            else -> listOf("original", "dual", "multi")
        }

        return ranked.maxByOrNull { stream ->
            val label = "${stream.name.orEmpty()} ${stream.title.orEmpty()}".lowercase(Locale.US)
            var score = 0
            if (qualityToken.isNotBlank() && label.contains(qualityToken)) score += 30
            if (audioTokens.any { label.contains(it) }) score += 20
            val u = stream.url.orEmpty()
            if (u.startsWith("http", ignoreCase = true) && !u.contains(".m3u8", ignoreCase = true)) score += 10
            score
        }
    }

    private fun emitNotificationState(subtitle: String, completedTitle: String? = null) {
        val entries = activeProgress.entries.toList()
        val count = entries.size
        val primary = entries.firstOrNull()?.value?.first.orEmpty()
        val avgPct = if (count == 0) 0 else entries.sumOf { it.value.second } / count
        _activeNotificationsState.value = ActiveDownloadNotificationState(
            activeCount = count,
            primaryTitle = primary,
            subtitle = subtitle,
            overallPercent = avgPct,
            lastCompletedTitle = completedTitle
        )
    }

    private fun computeStorageSummary(): DeviceStorageSummary {
        val downloadsRoot = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.filesDir
        val beyondBytes = dirSize(downloadsRoot) + dirSize(downloadCacheDir)
        return runCatching {
            val stat = StatFs(downloadsRoot.absolutePath)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val avail = stat.availableBytes.coerceIn(0L, total)
            val occupied = (total - avail - beyondBytes).coerceAtLeast(0L)
            DeviceStorageSummary(
                phoneUsedBytes = occupied,
                phoneTotalBytes = total,
                beyondUsedBytes = beyondBytes
            )
        }.getOrElse {
            DeviceStorageSummary(
                phoneUsedBytes = 0L,
                phoneTotalBytes = 0L,
                beyondUsedBytes = beyondBytes
            )
        }
    }

    fun refreshStorageSummary() {
        _storageSummary.value = computeStorageSummary()
    }

    private fun computeCacheSizeBytes(): Long {
        var total = dirSize(downloadCacheDir)
        val torrentCache = File(appContext.cacheDir, "beyond_torrent_cache")
        if (torrentCache.exists()) total += dirSize(torrentCache)
        return total
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    private fun refreshCacheSize() {
        _cacheSizeBytes.value = computeCacheSizeBytes()
        _storageSummary.value = computeStorageSummary()
    }

    companion object {
        @Volatile
        private var INSTANCE: RealDownloadManager? = null

        fun getInstance(context: Context, downloadDao: DownloadDao): RealDownloadManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: RealDownloadManager(context.applicationContext, downloadDao).also {
                    INSTANCE = it
                }
            }
        }

        @androidx.annotation.VisibleForTesting
        internal fun resetForTests() {
            synchronized(this) {
                INSTANCE = null
            }
        }

        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0) return "0 MB"
            val mb = bytes.toDouble() / (1024 * 1024)
            return if (mb >= 1024) {
                String.format(Locale.US, "%.2f GB", mb / 1024)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }

        fun formatSpeed(bytesPerSecond: Long): String {
            if (bytesPerSecond <= 0L) return ""
            val kbps = bytesPerSecond / 1024.0
            return if (kbps >= 1024.0) {
                String.format(Locale.US, "%.1f MB/s", kbps / 1024.0)
            } else {
                String.format(Locale.US, "%.0f KB/s", kbps)
            }
        }
    }
}
