package com.example.data.torrent

import android.content.Context
import android.util.Log
import com.example.BeyondApplication
import com.example.performance.AdaptiveRuntimeConfig
import com.example.performance.DevicePerformanceMonitor
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority
import kotlin.coroutines.resume
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.swig.settings_pack
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

sealed class TorrentStreamStatus {
    data object Idle : TorrentStreamStatus()
    data class Connecting(
        val message: String,
        val peers: Int = 0,
        val downloadRateKBps: Int = 0
    ) : TorrentStreamStatus()
    data class Buffering(
        val progressPercent: Int,
        val peers: Int,
        val downloadRateKBps: Int,
        val fileName: String
    ) : TorrentStreamStatus()
    data class Ready(
        val localHttpUrl: String,
        val fileName: String,
        val fileSizeBytes: Long,
        val peers: Int,
        val downloadRateKBps: Int
    ) : TorrentStreamStatus()
    data class Error(val message: String) : TorrentStreamStatus()
}

data class CachedSegment(
    val startFraction: Float,
    val endFraction: Float
)

data class TorrentLiveStats(
    val peers: Int = 0,
    val downloadRateKBps: Int = 0,
    val downloadedBytes: Long = 0L
)

class LocalTorrentStreamEngine {

    companion object {
        private const val TAG = "BeyondTorrentEngine"
        private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "webm", "mov", "m4v", "ts")
        val DEFAULT_TRACKERS = listOf(
            "https://tracker.tamersunion.org:443/announce",
            "https://tracker.gbitt.info:443/announce",
            "https://tracker.loligirl.cn:443/announce",
            "http://tracker.opentrackr.org:1337/announce",
            "http://tracker.openbittorrent.com:80/announce",
            "http://p4p.arenabg.com:1337/announce",
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.tiny-vps.com:6969/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
            "udp://open.demonii.com:1337/announce",
            "udp://explodie.org:6969/announce"
        )

        private val metadataHttpClient = BeyondApplication.sharedHttpClient.newBuilder()
            .connectTimeout(1600, TimeUnit.MILLISECONDS)
            .readTimeout(2000, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .build()

        @Volatile
        private var sharedSession: SessionManager? = null
        private val sessionLock = Any()

        @Volatile
        private var sharedInstanceRef: LocalTorrentStreamEngine? = null

        fun sharedInstance(): LocalTorrentStreamEngine {
            sharedInstanceRef?.let { return it }
            return synchronized(sessionLock) {
                sharedInstanceRef ?: LocalTorrentStreamEngine().also { sharedInstanceRef = it }
            }
        }

        fun warmUpSession() {
            try {
                getOrStartSharedSession()
            } catch (_: Throwable) {
            }
        }

        fun getOrStartSharedSession(): SessionManager {
            sharedSession?.let { if (it.isRunning) return it }
            synchronized(sessionLock) {
                sharedSession?.let { if (it.isRunning) return it }
                val cfg = DevicePerformanceMonitor.currentConfig()
                val settings = SettingsPack().apply {
                    isEnableDht = true
                    setEnableLsd(cfg.torrentEnableLsd)
                    setBoolean(settings_pack.bool_types.enable_dht.swigValue(), true)
                    setBoolean(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
                    setBoolean(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
                    setInteger(settings_pack.int_types.connections_limit.swigValue(), cfg.torrentConnectionsLimit)
                    setInteger(settings_pack.int_types.active_downloads.swigValue(), cfg.torrentActiveDownloads)
                    setInteger(settings_pack.int_types.request_timeout.swigValue(), 8)
                    setInteger(settings_pack.int_types.peer_connect_timeout.swigValue(), 4)
                    setString(
                        settings_pack.string_types.dht_bootstrap_nodes.swigValue(),
                        "router.bittorrent.com:6881,dht.transmissionbt.com:6881,router.utorrent.com:6881,dht.aelitis.com:6881"
                    )
                }
                val sm = SessionManager()
                sm.start(SessionParams(settings))
                sharedSession = sm
                return sm
            }
        }

        fun applyThermalConfig(cfg: AdaptiveRuntimeConfig) {
            val sm = sharedSession ?: return
            if (!sm.isRunning) return
            runCatching {
                val pack = SettingsPack().apply {
                    setEnableLsd(cfg.torrentEnableLsd)
                    setInteger(settings_pack.int_types.connections_limit.swigValue(), cfg.torrentConnectionsLimit)
                    setInteger(settings_pack.int_types.active_downloads.swigValue(), cfg.torrentActiveDownloads)
                }
                sm.applySettings(pack)
            }
        }

        suspend fun fetchTorrentMetadataOverHttps(infoHashLower: String): TorrentInfo? = coroutineScope {
            val upper = infoHashLower.uppercase(Locale.US)
            val urls = listOf(
                "https://itorrents.org/torrent/$upper.torrent",
                "https://torrage.info/torrent.php?h=$upper",
                "https://btcache.me/torrent/$upper"
            )
            urls.map { url ->
                async {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "Mozilla/5.0")
                        .build()
                    fetchTorrentInfoCancellable(req)
                }
            }.awaitAll().firstOrNull { it != null }
        }

        private suspend fun fetchTorrentInfoCancellable(req: Request): TorrentInfo? =
            suspendCancellableCoroutine { cont ->
                val call = metadataHttpClient.newCall(req)
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: java.io.IOException) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { resp ->
                            val info = try {
                                if (resp.isSuccessful) {
                                    val contentLen = resp.body?.contentLength() ?: -1L
                                    if (contentLen > 4L * 1024L * 1024L) {
                                        null
                                    } else {
                                        val bytes = resp.body?.source()?.let { src ->
                                            src.request(4L * 1024L * 1024L)
                                            val len = minOf(src.buffer.size, 4L * 1024L * 1024L).toInt()
                                            src.buffer.snapshot(len).toByteArray()
                                        }
                                        if (bytes != null && bytes.isNotEmpty() && bytes[0] == 'd'.code.toByte()) {
                                            TorrentInfo.bdecode(bytes)
                                        } else null
                                    }
                                } else null
                            } catch (_: Throwable) {
                                null
                            }
                            if (cont.isActive) cont.resume(info)
                        }
                    }
                })
            }

        fun selectTargetVideoFileIndex(
            fs: org.libtorrent4j.FileStorage,
            numFiles: Int,
            preferredIdx: Int?
        ): Int {
            if (preferredIdx != null && preferredIdx in 0 until numFiles) {
                return preferredIdx
            }
            var bestIdx = -1
            var bestSize = -1L
            for (i in 0 until numFiles) {
                val name = fs.fileName(i).lowercase(Locale.US)
                val ext = name.substringAfterLast('.', "")
                val size = fs.fileSize(i)
                if (ext in VIDEO_EXTENSIONS && size > bestSize) {
                    bestSize = size
                    bestIdx = i
                }
            }
            if (bestIdx >= 0) return bestIdx
            for (i in 0 until numFiles) {
                val size = fs.fileSize(i)
                if (size > bestSize) {
                    bestSize = size
                    bestIdx = i
                }
            }
            return bestIdx
        }
    }

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )
    private val _status = MutableStateFlow<TorrentStreamStatus>(TorrentStreamStatus.Idle)
    val status: StateFlow<TorrentStreamStatus> = _status.asStateFlow()

    private val _liveStats = MutableStateFlow(TorrentLiveStats())
    val liveStats: StateFlow<TorrentLiveStats> = _liveStats.asStateFlow()

    private val _cachedSegments = MutableStateFlow<List<CachedSegment>>(emptyList())
    val cachedSegments: StateFlow<List<CachedSegment>> = _cachedSegments.asStateFlow()

    private val handleLock = Any()
    @Volatile private var activeHandle: TorrentHandle? = null
    @Volatile private var activeInfoHash: String? = null
    @Volatile private var activeFileName: String = ""
    @Volatile private var activeFileSizeBytes: Long = 0L
    @Volatile private var activeLocalHttpUrl: String? = null
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var isStopped = false
    @Volatile private var activeBytePosition: Long = 0L

    private var streamJob: Job? = null
    private var prefetchJob: Job? = null
    private var serverThread: Thread? = null
    private val streamGeneration = AtomicLong(0L)
    private val clientExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "BeyondTorrentHttpWorker").apply { isDaemon = true }
    }

    private inline fun <T> withValidHandle(
        handle: TorrentHandle,
        expectedGen: Long = streamGeneration.get(),
        block: (TorrentHandle) -> T
    ): T? {
        if (isStopped || streamGeneration.get() != expectedGen) return null
        return synchronized(handleLock) {
            if (isStopped || streamGeneration.get() != expectedGen || activeHandle !== handle) return null
            runCatching {
                if (handle.isValid) block(handle) else null
            }.getOrNull()
        }
    }

    fun startStream(
        context: Context,
        infoHash: String,
        preferredFileIdx: Int? = null,
        extraTrackers: List<String> = emptyList(),
        displayTitle: String = "Beyond",
        hasFallbacks: Boolean = false
    ) {
        val cleanHash = infoHash.trim().lowercase(Locale.US)
        val existingHandle = activeHandle
        val existingServer = serverSocket
        val existingUrl = activeLocalHttpUrl

        // Resume instantaneously if the exact same torrent is already caching in the background
        if (!isStopped &&
            cleanHash.isNotEmpty() &&
            cleanHash == activeInfoHash &&
            existingHandle != null &&
            existingServer != null &&
            !existingServer.isClosed &&
            existingUrl != null &&
            _status.value !is TorrentStreamStatus.Error
        ) {
            val statusSnapshot = withValidHandle(existingHandle) { h ->
                runCatching { h.resume() }
                val st = h.status()
                st.numPeers() to (st.downloadPayloadRate() / 1024)
            }
            if (statusSnapshot != null) {
                _status.value = TorrentStreamStatus.Ready(
                    localHttpUrl = existingUrl,
                    fileName = activeFileName,
                    fileSizeBytes = activeFileSizeBytes,
                    peers = statusSnapshot.first,
                    downloadRateKBps = statusSnapshot.second
                )
                return
            }
        }

        stop()
        val myGen = streamGeneration.incrementAndGet()
        isStopped = false
        activeInfoHash = cleanHash
        activeBytePosition = 0L
        _liveStats.value = TorrentLiveStats()
        _cachedSegments.value = emptyList()
        _status.value = TorrentStreamStatus.Connecting("Connecting...")

        streamJob = scope.launch {
            try {
                if (isStopped || streamGeneration.get() != myGen) return@launch
                val saveDir = File(context.cacheDir, "beyond_torrent_cache/$cleanHash").apply {
                    mkdirs()
                }

                val sm = getOrStartSharedSession()

                val trackers = (extraTrackers.map {
                    it.removePrefix("tracker:").trim()
                } + DEFAULT_TRACKERS)
                    .filter { it.startsWith("udp://") || it.startsWith("http://") || it.startsWith("https://") }
                    .distinct()

                val encodedTitle = URLEncoder.encode(displayTitle, "UTF-8")
                val trackerQuery = trackers.joinToString("") {
                    "&tr=${URLEncoder.encode(it, "UTF-8")}"
                }
                val magnetUri = "magnet:?xt=urn:btih:$cleanHash&dn=$encodedTitle$trackerQuery"

                // 1. Parallel cancellable HTTPS .torrent lookup (<= 2.0s total)
                var torrentInfo: TorrentInfo? = withTimeoutOrNull(2_000L) {
                    fetchTorrentMetadataOverHttps(cleanHash)
                }

                // 2. Fall back to DHT/Tracker magnet resolution if not cached
                if (torrentInfo == null && !isStopped) {
                    val magnetTimeoutSec = if (hasFallbacks) 6 else 14
                    val metadataBytes = sm.fetchMagnet(magnetUri, magnetTimeoutSec, saveDir)
                    if (isStopped) return@launch
                    if (metadataBytes != null && metadataBytes.isNotEmpty()) {
                        torrentInfo = TorrentInfo.bdecode(metadataBytes)
                    }
                }

                if (isStopped) return@launch
                if (torrentInfo == null) {
                    _status.value = TorrentStreamStatus.Error("Source unavailable")
                    return@launch
                }

                val fs = torrentInfo.files()
                val numFiles = fs.numFiles()
                val targetIndex = selectTargetVideoFileIndex(fs, numFiles, preferredFileIdx)
                if (targetIndex < 0) {
                    _status.value = TorrentStreamStatus.Error("No playable video found")
                    return@launch
                }

                try {
                    sm.find(torrentInfo.infoHash())?.let { stale ->
                        if (stale.isValid) sm.remove(stale)
                    }
                } catch (_: Exception) {
                }

                sm.download(torrentInfo, saveDir)

                var handle: TorrentHandle? = null
                for (attempt in 0 until 25) {
                    if (isStopped) return@launch
                    handle = sm.find(torrentInfo.infoHash())
                    if (handle != null && handle.isValid) break
                    delay(80L)
                }

                if (handle == null || !handle.isValid) {
                    _status.value = TorrentStreamStatus.Error("Failed to initialize stream")
                    return@launch
                }
                activeHandle = handle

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

                val filePath = fs.filePath(targetIndex)
                val fileName = fs.fileName(targetIndex)
                val fileSize = fs.fileSize(targetIndex)
                val fileOffset = fs.fileOffset(targetIndex)
                val pieceLength = torrentInfo.pieceLength().toLong().coerceAtLeast(1L)
                val totalPieces = torrentInfo.numPieces()

                val firstPiece = (fileOffset / pieceLength).toInt().coerceIn(0, totalPieces - 1)
                val lastPiece = (((fileOffset + fileSize - 1L).coerceAtLeast(fileOffset)) / pieceLength).toInt()
                    .coerceIn(firstPiece, totalPieces - 1)

                // Set strict piece deadlines (enginefs-style) so header + trailer pieces finish first
                val initialHeaderCount = minOf(6, (lastPiece - firstPiece) + 1)
                for (offset in 0 until initialHeaderCount) {
                    val p = firstPiece + offset
                    handle.piecePriority(p, if (offset == 0) Priority.TOP_PRIORITY else Priority.SIX)
                    handle.setPieceDeadline(p, offset * 200)
                }
                if (lastPiece > firstPiece) {
                    handle.piecePriority(lastPiece, Priority.SIX)
                    handle.setPieceDeadline(lastPiece, 100)
                }

                val targetFile = File(saveDir, filePath)

                // Expose local HTTP/1.1 Range server IMMEDIATELY (like Stremio/enginefs)
                // so ExoPlayer can immediately request exact header & moov/cues byte ranges.
                val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
                serverSocket = server
                val port = server.localPort
                val ext = fileName.substringAfterLast('.', "mp4").lowercase(Locale.US)
                val localUrl = "http://127.0.0.1:$port/stream.$ext"

                activeFileName = fileName
                activeFileSizeBytes = fileSize
                activeLocalHttpUrl = localUrl

                prefetchJob?.cancel()
                prefetchJob = scope.launch {
                    var lastPrefetchedPlayhead = -1
                    var lastBridgeTick = 0
                    val totalTargetPieces = (lastPiece - firstPiece + 1).coerceAtLeast(1)
                    val pieceStep = ((totalTargetPieces + 399) / 400).coerceAtLeast(1)

                    while (isActive && !isStopped && streamGeneration.get() == myGen) {
                        val validSnapshot = withValidHandle(handle, myGen) { h ->
                            val st = h.status()
                            _liveStats.value = TorrentLiveStats(
                                peers = st.numPeers(),
                                downloadRateKBps = st.downloadPayloadRate() / 1024,
                                downloadedBytes = st.totalPayloadDownload()
                            )

                            // Publish normalized cached segment ranges [0f..1f] using bounded sampling
                            val segments = ArrayList<CachedSegment>()
                            var runStart = -1
                            var p = firstPiece
                            while (p <= lastPiece) {
                                val has = h.havePiece(p)
                                if (has && runStart < 0) {
                                    runStart = p
                                } else if (!has && runStart >= 0) {
                                    segments.add(
                                        CachedSegment(
                                            startFraction = (runStart - firstPiece).toFloat() / totalTargetPieces.toFloat(),
                                            endFraction = (p - firstPiece).toFloat() / totalTargetPieces.toFloat()
                                        )
                                    )
                                    runStart = -1
                                }
                                p += pieceStep
                            }
                            if (runStart >= 0) {
                                segments.add(
                                    CachedSegment(
                                        startFraction = (runStart - firstPiece).toFloat() / totalTargetPieces.toFloat(),
                                        endFraction = 1.0f
                                    )
                                )
                            }
                            _cachedSegments.value = segments
                            true
                        }
                        if (validSnapshot != true) break
                        try {

                            val playheadPiece = ((fileOffset + activeBytePosition) / pieceLength)
                                .toInt()
                                .coerceIn(firstPiece, lastPiece)

                            lastBridgeTick++
                            if (playheadPiece != lastPrefetchedPlayhead || lastBridgeTick % 3 == 0) {
                                lastPrefetchedPlayhead = playheadPiece
                                withValidHandle(handle) { h ->
                                    // 1. Immediate forward playback runway
                                    val windowEnd = (playheadPiece + 10).coerceAtMost(lastPiece)
                                    for (p in playheadPiece..windowEnd) {
                                        if (!h.havePiece(p)) {
                                            val offset = p - playheadPiece
                                            h.piecePriority(
                                                p,
                                                if (offset <= 2) Priority.TOP_PRIORITY else Priority.SIX
                                            )
                                            h.setPieceDeadline(p, offset * 180)
                                        }
                                    }

                                    // 2. Immediate backward cushion from playhead/jump for instant -10s rewind
                                    val backStart = (playheadPiece - 1).coerceAtLeast(firstPiece)
                                    val backFloor = (playheadPiece - 6).coerceAtLeast(firstPiece)
                                    for (p in backStart downTo backFloor) {
                                        if (!h.havePiece(p)) {
                                            val dist = playheadPiece - p
                                            h.piecePriority(p, Priority.SIX)
                                            h.setPieceDeadline(p, dist * 220)
                                        }
                                    }

                                    // 3. Bidirectional gap-bridging: advance earliest beginning gap forward AND
                                    // pull backward from the jump point until earlier cached data meets up.
                                    if (playheadPiece > firstPiece + 1) {
                                        var earliestGapFromStart = -1
                                        for (p in firstPiece until playheadPiece) {
                                            if (!h.havePiece(p)) {
                                                earliestGapFromStart = p
                                                break
                                            }
                                        }
                                        var latestGapBeforeJump = -1
                                        for (p in (playheadPiece - 1) downTo firstPiece) {
                                            if (!h.havePiece(p)) {
                                                latestGapBeforeJump = p
                                                break
                                            }
                                        }
                                        if (earliestGapFromStart in firstPiece until playheadPiece) {
                                            val bridgeForwardEnd = minOf(playheadPiece - 1, earliestGapFromStart + 3)
                                            for (p in earliestGapFromStart..bridgeForwardEnd) {
                                                if (!h.havePiece(p)) {
                                                    h.piecePriority(p, Priority.FIVE)
                                                }
                                            }
                                        }
                                        if (latestGapBeforeJump in firstPiece until playheadPiece) {
                                            val bridgeBackwardFloor = maxOf(firstPiece, latestGapBeforeJump - 3)
                                            for (p in latestGapBeforeJump downTo bridgeBackwardFloor) {
                                                if (!h.havePiece(p)) {
                                                    h.piecePriority(p, Priority.FIVE)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (_: Exception) {
                        }
                        val runtimeCfg = DevicePerformanceMonitor.currentConfig()
                        delay(runtimeCfg.torrentPollIntervalMs)
                    }
                }

                serverThread = Thread {
                    while (!isStopped && !server.isClosed) {
                        try {
                            val client = server.accept()
                            clientExecutor.submit {
                                serveHttpRange(
                                    socket = client,
                                    targetFile = targetFile,
                                    fileName = fileName,
                                    fileSize = fileSize,
                                    fileOffset = fileOffset,
                                    pieceLength = pieceLength,
                                    firstPiece = firstPiece,
                                    lastPiece = lastPiece,
                                    handle = handle
                                )
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                }.apply {
                    isDaemon = true
                    name = "BeyondTorrentHttpServer"
                    start()
                }

                val initialStats = withValidHandle(handle) { h ->
                    val st = h.status()
                    st.numPeers() to (st.downloadPayloadRate() / 1024)
                }
                _status.value = TorrentStreamStatus.Ready(
                    localHttpUrl = localUrl,
                    fileName = fileName,
                    fileSizeBytes = fileSize,
                    peers = initialStats?.first ?: 0,
                    downloadRateKBps = initialStats?.second ?: 0
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Torrent stream error", t)
                if (!isStopped) {
                    _status.value = TorrentStreamStatus.Error(t.message ?: "Stream unavailable")
                }
            }
        }
    }

    fun updatePlayheadFraction(fraction: Float) {
        val size = activeFileSizeBytes
        if (size > 0L) {
            activeBytePosition = (size.toDouble() * fraction.coerceIn(0f, 0.99f).toDouble()).toLong()
        }
    }

    private suspend fun resolveMetadataHttps(infoHashLower: String): TorrentInfo? {
        if (isStopped) return null
        return fetchTorrentMetadataOverHttps(infoHashLower)
    }

    private fun serveHttpRange(
        socket: Socket,
        targetFile: File,
        fileName: String,
        fileSize: Long,
        fileOffset: Long,
        pieceLength: Long,
        firstPiece: Int,
        lastPiece: Int,
        handle: TorrentHandle
    ) {
        socket.use { sock ->
            try {
                sock.soTimeout = 30_000
                sock.tcpNoDelay = true
                val reader = BufferedInputStream(sock.getInputStream()).bufferedReader()
                val requestLine = reader.readLine() ?: return
                val isHead = requestLine.startsWith("HEAD", ignoreCase = true)

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                var start = 0L
                var end = fileSize - 1L
                var isPartial = false

                if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                    val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
                    val parts = spec.split('-', limit = 2)
                    val s = parts.getOrNull(0)?.toLongOrNull()
                    val e = parts.getOrNull(1)?.toLongOrNull()
                    if (s != null) {
                        if (s >= fileSize) {
                            val out = BufferedOutputStream(sock.getOutputStream())
                            out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$fileSize\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                            out.flush()
                            return
                        }
                        start = s.coerceIn(0L, fileSize - 1L)
                        end = (e ?: (fileSize - 1L)).coerceIn(start, fileSize - 1L)
                        isPartial = true
                    } else if (e != null && e > 0) {
                        start = (fileSize - e).coerceAtLeast(0L)
                        end = fileSize - 1L
                        isPartial = true
                    }
                }

                if (!isHead && start < (fileSize - (pieceLength * 2))) {
                    activeBytePosition = start
                }

                val contentLength = (end - start + 1L).coerceAtLeast(0L)
                val mime = when (fileName.substringAfterLast('.', "mp4").lowercase(Locale.US)) {
                    "mkv" -> "video/x-matroska"
                    "webm" -> "video/webm"
                    "avi" -> "video/x-msvideo"
                    else -> "video/mp4"
                }

                val out = BufferedOutputStream(sock.getOutputStream())
                val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n"
                val headers = buildString {
                    append(statusLine)
                    append("Content-Type: $mime\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: $contentLength\r\n")
                    if (isPartial) {
                        append("Content-Range: bytes $start-$end/$fileSize\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.US_ASCII))
                out.flush()

                if (isHead || contentLength == 0L) return

                var waitAttempts = 0
                while (!targetFile.exists() && !isStopped && !sock.isClosed && waitAttempts < 350) {
                    Thread.sleep(40)
                    waitAttempts++
                }
                if (!targetFile.exists() || isStopped || sock.isClosed) return

                RandomAccessFile(targetFile, "r").use { raf ->
                    val buffer = ByteArray(64 * 1024)
                    var pos = start
                    var lastPrioritizedPiece = -1

                    while (pos <= end && !isStopped && !sock.isClosed) {
                        val pieceIdx = ((fileOffset + pos) / pieceLength).toInt()
                            .coerceIn(firstPiece, lastPiece)

                        if (pieceIdx != lastPrioritizedPiece) {
                            lastPrioritizedPiece = pieceIdx
                            withValidHandle(handle) { h ->
                                h.piecePriority(pieceIdx, Priority.TOP_PRIORITY)
                                h.setPieceDeadline(pieceIdx, 0)
                                val lookaheadEnd = (pieceIdx + 5).coerceAtMost(lastPiece)
                                for (p in (pieceIdx + 1)..lookaheadEnd) {
                                    if (!h.havePiece(p)) {
                                        h.piecePriority(p, Priority.SIX)
                                        h.setPieceDeadline(p, (p - pieceIdx) * 180)
                                    }
                                }
                            }
                        }

                        var lastPieceActivity = System.currentTimeMillis()
                        var prevPayload = withValidHandle(handle) { it.status().totalPayloadDownload() } ?: 0L
                        while ((withValidHandle(handle) { it.havePiece(pieceIdx) } == false) && !isStopped && !sock.isClosed) {
                            val nowPayload = withValidHandle(handle) { it.status().totalPayloadDownload() } ?: break
                            if (nowPayload > prevPayload) {
                                prevPayload = nowPayload
                                lastPieceActivity = System.currentTimeMillis()
                            }
                            if (System.currentTimeMillis() - lastPieceActivity > 14_000L) return
                            Thread.sleep(40)
                        }
                        if (isStopped || sock.isClosed || withValidHandle(handle) { it.isValid } != true) return

                        val pieceEndByte = ((pieceIdx + 1).toLong() * pieceLength) - fileOffset - 1L
                        val maxReadableEnd = minOf(end, pieceEndByte)
                        val chunkLimit = ((maxReadableEnd - pos + 1L).coerceAtMost(buffer.size.toLong())).toInt()
                        if (chunkLimit <= 0) break

                        raf.seek(pos)
                        var read = raf.read(buffer, 0, chunkLimit)
                        var eofRetries = 0
                        while (read <= 0 && !isStopped && !sock.isClosed && eofRetries < 25) {
                            Thread.sleep(20)
                            raf.seek(pos)
                            read = raf.read(buffer, 0, chunkLimit)
                            eofRetries++
                        }
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        out.flush()
                        pos += read
                        if (pos < (fileSize - (pieceLength * 2))) {
                            activeBytePosition = pos
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun stop() {
        streamGeneration.incrementAndGet()
        isStopped = true
        activeInfoHash = null
        activeFileName = ""
        activeFileSizeBytes = 0L
        activeLocalHttpUrl = null
        prefetchJob?.cancel()
        prefetchJob = null
        streamJob?.cancel()
        streamJob = null
        val oldServer = serverSocket
        serverSocket = null
        serverThread = null
        val oldHandle = activeHandle
        activeHandle = null
        _liveStats.value = TorrentLiveStats()
        _cachedSegments.value = emptyList()
        _status.value = TorrentStreamStatus.Idle

        if (oldServer != null || oldHandle != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { oldServer?.close() }
                if (oldHandle != null) {
                    runCatching {
                        if (oldHandle.isValid) {
                            synchronized(sessionLock) {
                                sharedSession?.remove(oldHandle)
                            }
                        }
                    }
                }
            }
        }
    }
}
