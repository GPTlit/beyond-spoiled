package com.example.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import com.example.R
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.example.data.model.MediaItem
import com.example.data.stremio.StreamDetector
import com.example.data.stremio.StreamFilterMode
import com.example.data.stremio.model.StremioStream
import com.example.data.stremio.model.StremioSubtitle
import com.example.data.torrent.CachedSegment
import com.example.data.torrent.LocalTorrentStreamEngine
import com.example.data.torrent.TorrentStreamStatus
import com.example.performance.DevicePerformanceMonitor
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.player.BeyondMediaPlaybackService
import com.example.player.PlaybackMediaCommand
import com.example.remote.BeyondRemoteCoordinator
import com.example.remote.RemoteSection
import com.example.remote.TvRemoteAction
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.tv.tvFocusable
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
private enum class AspectResizeOption(val label: String, val mode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
}

private enum class PlayerMenuType {
    NONE, SUBTITLES, SPEED, AUDIO_QUALITY
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    item: MediaItem,
    isBookmarked: Boolean = false,
    hasPreviousEpisode: Boolean = false,
    hasNextEpisode: Boolean = false,
    onPreviousEpisode: (() -> Unit)? = null,
    onNextEpisode: (() -> Unit)? = null,
    onToggleBookmark: ((MediaItem) -> Unit)? = null,
    onFetchStreams: (suspend (MediaItem) -> List<StremioStream>)? = null,
    onFetchSubtitles: (suspend (MediaItem) -> List<StremioSubtitle>)? = null,
    onBack: () -> Unit,
    onUpdateProgress: ((positionMs: Long, durationMs: Long) -> Unit)? = null
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val rootFocusRequester = remember { FocusRequester() }
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    val canonicalTitle = remember(item.title, item.episodeInfo) {
        if (!item.episodeInfo.isNullOrBlank()) {
            "${item.title} - ${item.episodeInfo}"
        } else {
            item.title
        }
    }

    val initialCandidates = remember(item.id, item.episodeInfo, item.streamUrl, item.infoHash, item.resolvedStreams) {
        buildCandidateQueue(item)
    }
    var candidateStreams by remember(item.id, item.episodeInfo, item.streamUrl, item.infoHash) {
        mutableStateOf(initialCandidates)
    }
    var resolvedSubtitles by remember(item.id, item.episodeInfo) {
        mutableStateOf(item.subtitles)
    }
    var isDiscoveringStreams by remember(item.id, item.episodeInfo) {
        mutableStateOf(initialCandidates.isEmpty() && onFetchStreams != null)
    }
    var noPlayableSourcesFound by remember(item.id, item.episodeInfo) {
        mutableStateOf(false)
    }
    var retryNonce by remember(item.id, item.episodeInfo) {
        mutableIntStateOf(0)
    }
    var candidateIndex by remember(item.id, item.episodeInfo, item.streamUrl, item.infoHash) {
        mutableIntStateOf(0)
    }
    var selectedQualityTier by remember(item.id, item.episodeInfo) {
        mutableStateOf(StreamQualityTier.AUTO)
    }
    var resumePositionMs by remember(item.id, item.episodeInfo) {
        mutableLongStateOf(item.currentPositionMs.coerceAtLeast(0L))
    }

    val isLocalOfflineSource = remember(initialCandidates) {
        initialCandidates.any { cand ->
            val u = cand.url?.trim().orEmpty()
            u.startsWith("/") || u.startsWith("file://")
        }
    }

    // Automatically discover & rank all playable streams in background (hidden from UI)
    LaunchedEffect(item.id, item.episodeInfo, retryNonce, isLocalOfflineSource) {
        if (isLocalOfflineSource) {
            isDiscoveringStreams = false
            return@LaunchedEffect
        }
        if ((candidateStreams.isEmpty() || candidateStreams.size <= 1) && onFetchStreams != null) {
            if (candidateStreams.isEmpty()) {
                isDiscoveringStreams = true
            }
            noPlayableSourcesFound = false
            val fetched = try {
                onFetchStreams(item)
            } catch (_: Exception) {
                emptyList()
            }
            val recommended = StreamDetector.filterAndRank(fetched, item, StreamFilterMode.RECOMMENDED)
                .map { it.stream }
            val fallbackAll = StreamDetector.filterAndRank(fetched, item, StreamFilterMode.ALL)
                .map { it.stream }
            val ordered = (candidateStreams + recommended + fallbackAll)
                .filter { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }
                .distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }
                .take(15)

            if (ordered.isNotEmpty()) {
                val keepCurrentFirst = candidateStreams.getOrNull(candidateIndex)?.let { current ->
                    listOf(current) + ordered.filterNot {
                        (it.url != null && it.url == current.url) ||
                            (!it.infoHash.isNullOrBlank() && it.infoHash == current.infoHash)
                    }
                } ?: ordered
                candidateStreams = keepCurrentFirst
                if (candidateIndex >= keepCurrentFirst.size) candidateIndex = 0
                noPlayableSourcesFound = false
            } else if (candidateStreams.isEmpty()) {
                noPlayableSourcesFound = true
            }
            isDiscoveringStreams = false
        }
        if (onFetchSubtitles != null) {
            val fetchedSubs = try {
                onFetchSubtitles(item)
            } catch (_: Exception) {
                emptyList()
            }
            if (fetchedSubs.isNotEmpty()) {
                resolvedSubtitles = (resolvedSubtitles + fetchedSubs).distinctBy { it.url }
            }
        }
    }

    val activeCandidate = candidateStreams.getOrNull(candidateIndex)
    val autoFailoverLimit = minOf(5, candidateStreams.size)
    val hasMoreCandidates = candidateIndex < (autoFailoverLimit - 1)

    val directStreamUri = activeCandidate?.url?.trim().orEmpty()
    val infoHash = activeCandidate?.infoHash?.trim().orEmpty()
    val isTorrentStream = directStreamUri.isBlank() && infoHash.isNotBlank()
    val activeHeaders = remember(activeCandidate, item.headers) {
        activeCandidate?.getResolvedHeaders()?.ifEmpty { item.headers ?: emptyMap() } ?: (item.headers ?: emptyMap())
    }
    val offlineSub = remember(item.localSubtitlePath) {
        val path = item.localSubtitlePath?.takeIf { File(it).exists() }
        path?.let {
            StremioSubtitle(
                id = "offline_sub",
                url = Uri.fromFile(File(it)).toString(),
                lang = "Offline",
                label = "Saved Offline Subtitle"
            )
        }
    }
    val activeSubtitles = remember(offlineSub, activeCandidate, resolvedSubtitles) {
        (listOfNotNull(offlineSub) + (activeCandidate?.subtitles ?: emptyList()) + resolvedSubtitles)
            .distinctBy { it.url }
    }

    // Persistent singleton engine keeps active torrent caching even if paused or backed out
    val torrentEngine = remember { LocalTorrentStreamEngine.sharedInstance() }
    val torrentStatus by torrentEngine.status.collectAsState()
    val torrentCachedSegments by torrentEngine.cachedSegments.collectAsState()

    LaunchedEffect(item.id, candidateIndex, directStreamUri, infoHash, activeCandidate?.fileIdx, hasMoreCandidates) {
        if (isTorrentStream) {
            torrentEngine.startStream(
                context = context,
                infoHash = infoHash,
                preferredFileIdx = activeCandidate?.fileIdx ?: item.fileIdx,
                extraTrackers = activeCandidate?.sources ?: item.torrentTrackers,
                displayTitle = canonicalTitle,
                hasFallbacks = hasMoreCandidates
            )
        } else if (directStreamUri.isNotBlank()) {
            torrentEngine.stop()
        }
    }

    LaunchedEffect(
        isTorrentStream,
        runtimeConfig.torrentConnectionsLimit,
        runtimeConfig.torrentActiveDownloads,
        runtimeConfig.torrentEnableLsd
    ) {
        if (isTorrentStream) {
            LocalTorrentStreamEngine.applyThermalConfig(runtimeConfig)
        }
    }

    // True full-screen immersive mode + keep screen on during video playback
    var systemBarsRevealedNonce by remember { mutableIntStateOf(0) }
    DisposableEffect(activity, view) {
        val window = activity?.window
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
                if (insets.isVisible(WindowInsetsCompat.Type.statusBars()) ||
                    insets.isVisible(WindowInsetsCompat.Type.navigationBars())
                ) {
                    systemBarsRevealedNonce++
                }
                ViewCompat.onApplyWindowInsets(v, insets)
            }
        }
        onDispose {
            val w = activity?.window
            if (w != null) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                ViewCompat.setOnApplyWindowInsetsListener(view, null)
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
                w.attributes = w.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    LaunchedEffect(systemBarsRevealedNonce) {
        if (systemBarsRevealedNonce > 0) {
            delay(3_500L)
            activity?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Automatic failover if a torrent candidate fails while healthier candidates remain
    LaunchedEffect(torrentStatus, candidateIndex, autoFailoverLimit) {
        if (isTorrentStream && torrentStatus is TorrentStreamStatus.Error && hasMoreCandidates) {
            torrentEngine.stop()
            candidateIndex++
        }
    }

    val resolvedStreamUri = when {
        directStreamUri.isNotBlank() -> directStreamUri
        torrentStatus is TorrentStreamStatus.Ready -> (torrentStatus as TorrentStreamStatus.Ready).localHttpUrl
        else -> ""
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockButton by remember { mutableStateOf(false) }
    var activeMenu by remember { mutableStateOf(PlayerMenuType.NONE) }

    var isPlaying by remember(resolvedStreamUri) { mutableStateOf(false) }
    var isBuffering by remember(resolvedStreamUri) { mutableStateOf(resolvedStreamUri.isNotBlank()) }
    var hasReachedReady by remember(resolvedStreamUri) { mutableStateOf(false) }
    var hasRenderedFirstFrame by remember(resolvedStreamUri) { mutableStateOf(false) }
    var forceHlsMime by remember(item.id, candidateIndex, resolvedStreamUri) { mutableStateOf(false) }
    var playerErrorMessage by remember(resolvedStreamUri) { mutableStateOf<String?>(null) }
    var transientRetryCount by remember(resolvedStreamUri) { mutableIntStateOf(0) }

    var currentPositionMs by remember(resolvedStreamUri) { mutableLongStateOf(resumePositionMs) }
    var durationMs by remember(resolvedStreamUri) { mutableLongStateOf(item.totalDurationMs.coerceAtLeast(0L)) }
    var httpBufferedFraction by remember(resolvedStreamUri) { mutableFloatStateOf(0f) }
    var httpMaxPlayedFraction by remember(resolvedStreamUri) { mutableFloatStateOf(0f) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var aspectOptionIndex by remember { mutableIntStateOf(0) }
    val aspectOption = AspectResizeOption.entries[aspectOptionIndex]
    var isLandscape by remember { mutableStateOf(false) }
    var currentTracks by remember(resolvedStreamUri) { mutableStateOf(Tracks.EMPTY) }
    var subtitlesEnabled by remember(item.id, resolvedStreamUri) { mutableStateOf(activeSubtitles.isNotEmpty()) }
    var selectedOnlineSubUrl by remember(item.id, item.episodeInfo) {
        mutableStateOf<String?>(activeSubtitles.firstOrNull()?.url)
    }
    var subtitleStyle by remember { mutableStateOf(loadSubtitleStyle(context)) }

    // Double-tap seek feedback state (keeps main controls bar hidden)
    var doubleTapFeedbackSideRight by remember { mutableStateOf<Boolean?>(null) }
    var doubleTapDeltaSec by remember { mutableIntStateOf(0) }
    var doubleTapNonce by remember { mutableIntStateOf(0) }

    // Hold & slide gesture state for Brightness (Left) & Volume (Right)
    var playerBoxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeGestureIsVolume by remember { mutableStateOf<Boolean?>(null) }
    var gestureMeterVisible by remember { mutableStateOf(false) }
    var gestureVolumeFraction by remember { mutableFloatStateOf(0.5f) }
    var gestureBrightnessFraction by remember { mutableFloatStateOf(0.5f) }
    var gestureHideNonce by remember { mutableIntStateOf(0) }

    var isPlayerReleased by remember { mutableStateOf(false) }
    val isPlayerReleasedRef = remember { AtomicBoolean(false) }

    val httpDataSourceFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent(com.example.data.stremio.client.StremioApiClient.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(15_000)
    }

    // Single reused ExoPlayer with tier- and thermal-bounded LoadControl to avoid OOM/LMK/overheating
    val exoPlayer = remember {
        val initialCfg = DevicePerformanceMonitor.currentConfig()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                initialCfg.vodMinBufferMs,
                initialCfg.vodMaxBufferMs,
                500,    // bufferForPlaybackMs (immediate playback as first frames arrive)
                1_500   // bufferForPlaybackAfterRebufferMs
            )
            .setTargetBufferBytes(initialCfg.vodTargetBufferBytes)
            .setBackBuffer(initialCfg.vodBackBufferMs, false)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(BeyondRemoteCoordinator.createTvAudioProcessor()))
                    .build()
            }
        }.setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .build()
    }

    val remoteTvAudioState by BeyondRemoteCoordinator.currentTvState.collectAsState()
    LaunchedEffect(
        exoPlayer,
        remoteTvAudioState.audioToPhoneActive,
        remoteTvAudioState.muteTvSpeakersForAudioBridge
    ) {
        if (!isPlayerReleasedRef.get() && !isPlayerReleased) {
            val muteTv = remoteTvAudioState.audioToPhoneActive && remoteTvAudioState.muteTvSpeakersForAudioBridge
            runCatching { exoPlayer.volume = if (muteTv) 0f else 1f }
        }
    }

    LaunchedEffect(exoPlayer, runtimeConfig.maxVideoHeightPx, selectedQualityTier) {
        if (isPlayerReleasedRef.get() || isPlayerReleased) return@LaunchedEffect
        val userMaxH = selectedQualityTier.maxHeight
        val effectiveMaxH = when {
            userMaxH != null && runtimeConfig.maxVideoHeightPx < Int.MAX_VALUE -> minOf(userMaxH, runtimeConfig.maxVideoHeightPx)
            userMaxH != null -> userMaxH
            else -> runtimeConfig.maxVideoHeightPx
        }
        runCatching {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            if (effectiveMaxH < Int.MAX_VALUE) {
                builder.setMaxVideoSize(Int.MAX_VALUE, effectiveMaxH)
            } else {
                builder.clearVideoSizeConstraints()
            }
            exoPlayer.trackSelectionParameters = builder.build()
        }
    }

    var activeMediaSourceFactory by remember { mutableStateOf<DefaultMediaSourceFactory?>(null) }

    val latestHasMoreCandidates by rememberUpdatedState(hasMoreCandidates)
    val latestIsTorrentStream by rememberUpdatedState(isTorrentStream)
    val latestResolvedStreamUri by rememberUpdatedState(resolvedStreamUri)
    val latestForceHlsMime by rememberUpdatedState(forceHlsMime)
    val latestActiveSubtitles by rememberUpdatedState(activeSubtitles)
    val latestOnUpdateProgress by rememberUpdatedState(onUpdateProgress)
    val latestCurrentPositionMs by rememberUpdatedState(currentPositionMs)

    LaunchedEffect(item.id, candidateIndex, resolvedStreamUri, forceHlsMime, activeHeaders) {
        if (isPlayerReleasedRef.get() || isPlayerReleased) return@LaunchedEffect
        if (resolvedStreamUri.isBlank()) {
            runCatching {
                if (!isPlayerReleasedRef.get()) {
                    exoPlayer.stop()
                    exoPlayer.clearMediaItems()
                }
            }
            return@LaunchedEffect
        }

        val customUa = activeHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
            ?: com.example.data.stremio.client.StremioApiClient.USER_AGENT
        val filteredHeaders = if (directStreamUri.isNotBlank()) {
            activeHeaders.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        } else {
            emptyMap()
        }
        httpDataSourceFactory
            .setUserAgent(customUa)
            .setReadTimeoutMs(if (isTorrentStream) 18_000 else 12_000)
            .setDefaultRequestProperties(filteredHeaders)

        val maxRetries = if (hasMoreCandidates) 1 else 2
        val retryPolicy = object : DefaultLoadErrorHandlingPolicy(maxRetries) {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                return (600L * loadErrorInfo.errorCount).coerceAtMost(2_000L)
            }
        }

        val isLocalFile = resolvedStreamUri.startsWith("/") || resolvedStreamUri.startsWith("file://")
        val isHlsOrDash = forceHlsMime ||
            resolvedStreamUri.contains(".m3u8", ignoreCase = true) ||
            resolvedStreamUri.contains(".mpd", ignoreCase = true) ||
            resolvedStreamUri.contains("/hls", ignoreCase = true)
        val upstreamFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
        val cachedDataSourceFactory = PlayerMediaCache.buildDataSourceFactory(
            context = context,
            upstreamFactory = upstreamFactory,
            bypassDiskCache = isTorrentStream || isLocalFile || isHlsOrDash
        )
        val mediaSourceFactory = DefaultMediaSourceFactory(cachedDataSourceFactory)
            .setLoadErrorHandlingPolicy(retryPolicy)
        activeMediaSourceFactory = mediaSourceFactory

        val subtitleConfigs = activeSubtitles.take(5).mapIndexed { idx, sub ->
            val mimeType = when {
                sub.url.contains(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
                sub.url.contains(".ass", ignoreCase = true) || sub.url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }

            ExoMediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(mimeType)
                .setLanguage(sub.lang)
                .setLabel(sub.label ?: sub.lang)
                .apply {
                    if (idx == 0) setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                }
                .build()
        }

        val parsedUri = if (resolvedStreamUri.startsWith("/")) {
            Uri.fromFile(File(resolvedStreamUri))
        } else {
            Uri.parse(resolvedStreamUri)
        }

        val mediaBuilder = ExoMediaItem.Builder()
            .setUri(parsedUri)
            .setSubtitleConfigurations(subtitleConfigs)

        if (forceHlsMime || resolvedStreamUri.contains(".m3u8", ignoreCase = true) || resolvedStreamUri.contains("/hls", ignoreCase = true)) {
            mediaBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (resolvedStreamUri.contains(".mpd", ignoreCase = true)) {
            mediaBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        val mediaSource = mediaSourceFactory.createMediaSource(mediaBuilder.build())
        if (isPlayerReleasedRef.get() || isPlayerReleased) return@LaunchedEffect
        runCatching {
            val startPos = resumePositionMs
            if (startPos > 0L) {
                exoPlayer.setMediaSource(mediaSource, startPos)
            } else {
                exoPlayer.setMediaSource(mediaSource)
            }
            exoPlayer.setPlaybackSpeed(playbackSpeed)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    // Progress-aware startup stall guard
    LaunchedEffect(exoPlayer, resolvedStreamUri, hasReachedReady, candidateIndex, hasMoreCandidates, isTorrentStream) {
        if (resolvedStreamUri.isNotBlank() && !hasReachedReady) {
            val startMs = System.currentTimeMillis()
            var lastProgressMs = startMs
            var lastBufferedPos = runCatching { exoPlayer.bufferedPosition }.getOrDefault(0L)
            var lastDownloadedBytes = torrentEngine.liveStats.value.downloadedBytes

            val idleLimitMs = when {
                isTorrentStream && hasMoreCandidates -> 14_000L
                isTorrentStream -> 22_000L
                hasMoreCandidates -> 10_000L
                else -> 16_000L
            }
            val hardCeilingMs = if (isTorrentStream) 45_000L else 24_000L

            while (!hasReachedReady && !isPlayerReleased) {
                delay(1_000L)
                if (hasReachedReady || isPlayerReleased) break

                val now = System.currentTimeMillis()
                val curBuffered = runCatching { exoPlayer.bufferedPosition }.getOrDefault(0L)
                val curStats = torrentEngine.liveStats.value

                if (curBuffered > lastBufferedPos + 250L) {
                    lastBufferedPos = curBuffered
                    lastProgressMs = now
                }
                if (isTorrentStream && (curStats.downloadedBytes > lastDownloadedBytes || curStats.downloadRateKBps > 5)) {
                    lastDownloadedBytes = curStats.downloadedBytes
                    lastProgressMs = now
                }

                val idleMs = now - lastProgressMs
                val totalMs = now - startMs
                if (idleMs >= idleLimitMs || totalMs >= hardCeilingMs) {
                    if (hasMoreCandidates) {
                        torrentEngine.stop()
                        candidateIndex++
                    } else {
                        isBuffering = false
                        playerErrorMessage = "Stream timed out while buffering. Please tap Retry."
                    }
                    break
                }
            }
        }
    }

    // Audio-only / unsupported video codec guard: failover to next source if audio plays with zero video size
    LaunchedEffect(exoPlayer, resolvedStreamUri, hasReachedReady, hasRenderedFirstFrame, candidateIndex, hasMoreCandidates) {
        if (resolvedStreamUri.isNotBlank() && hasReachedReady && !hasRenderedFirstFrame && hasMoreCandidates) {
            delay(3_200L)
            if (!isPlayerReleased && hasReachedReady && !hasRenderedFirstFrame && hasMoreCandidates) {
                val videoW = runCatching { exoPlayer.videoSize.width }.getOrDefault(0)
                val playingAudio = runCatching { exoPlayer.isPlaying }.getOrDefault(false)
                if (videoW <= 0 && playingAudio) {
                    torrentEngine.stop()
                    candidateIndex++
                }
            }
        }
    }

    // Lifecycle awareness: release single ExoPlayer ONLY on exit while saving watch progress cleanly
    DisposableEffect(lifecycleOwner, exoPlayer) {
        fun releasePlayerSafely() {
            if (isPlayerReleasedRef.compareAndSet(false, true)) {
                isPlayerReleased = true
                runCatching {
                    val currentPos = exoPlayer.currentPosition
                    val duration = exoPlayer.duration
                    if (duration > 0) {
                        latestOnUpdateProgress?.invoke(currentPos, duration)
                    }
                }
                runCatching { exoPlayer.stop() }
                runCatching { exoPlayer.release() }
            }
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (!isPlayerReleasedRef.get()) {
                        runCatching {
                            val currentPos = exoPlayer.currentPosition
                            val duration = exoPlayer.duration
                            if (duration > 0) {
                                latestOnUpdateProgress?.invoke(currentPos, duration)
                            }
                            exoPlayer.pause()
                        }
                    }
                }
                Lifecycle.Event.ON_DESTROY -> {
                    releasePlayerSafely()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    isBuffering = false
                }
            }

            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
                isBuffering = false
                playerErrorMessage = null
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    hasRenderedFirstFrame = true
                    if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying) {
                        isBuffering = false
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING && !exoPlayer.isPlaying
                if (playbackState == Player.STATE_READY) {
                    hasReachedReady = true
                    isBuffering = false
                    playerErrorMessage = null
                    transientRetryCount = 0
                    val vs = runCatching { exoPlayer.videoSize }.getOrNull()
                    if (vs != null && vs.width > 0 && vs.height > 0) {
                        hasRenderedFirstFrame = true
                    }
                    val dur = runCatching { exoPlayer.duration }.getOrDefault(C.TIME_UNSET)
                    if (dur != C.TIME_UNSET && dur > 0) {
                        durationMs = dur
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    isBuffering = false
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                val textActive = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
                val disabled = runCatching {
                    exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                }.getOrDefault(false)
                if (!disabled) {
                    subtitlesEnabled = textActive || latestActiveSubtitles.isNotEmpty()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isPlayerReleasedRef.get()) return
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    runCatching {
                        exoPlayer.seekToDefaultPosition()
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }
                    return
                }
                val curUri = latestResolvedStreamUri
                if (!latestIsTorrentStream &&
                    !latestForceHlsMime &&
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
                    curUri.isNotBlank()
                ) {
                    forceHlsMime = true
                } else if (latestHasMoreCandidates) {
                    torrentEngine.stop()
                    candidateIndex++
                } else if (transientRetryCount < 2 && curUri.isNotBlank() && !isPlayerReleasedRef.get()) {
                    transientRetryCount++
                    isBuffering = true
                    runCatching {
                        val resumeAt = latestCurrentPositionMs.coerceAtLeast(0L)
                        if (resumeAt > 0L) {
                            exoPlayer.seekTo(resumeAt)
                        }
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }
                } else {
                    isBuffering = false
                    playerErrorMessage = error.localizedMessage ?: "Unable to play this stream."
                }
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            releasePlayerSafely()
        }
    }

    // Restore normal orientation on exit
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Poll playback position + HTTP cached ranges smoothly & checkpoint watch progress every 30s
    LaunchedEffect(exoPlayer, resolvedStreamUri, isTorrentStream) {
        var lastSavedCheckpointMs = System.currentTimeMillis()
        while (!isPlayerReleased) {
            if (!isScrubbing && resolvedStreamUri.isNotBlank()) {
                runCatching {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration
                    currentPositionMs = pos
                    resumePositionMs = pos
                    if (dur != C.TIME_UNSET && dur > 0) {
                        durationMs = dur
                        if (!isTorrentStream) {
                            val playedFrac = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                            val bufFrac = (exoPlayer.bufferedPosition.toFloat() / dur.toFloat()).coerceIn(playedFrac, 1f)
                            httpBufferedFraction = bufFrac
                            if (playedFrac > httpMaxPlayedFraction) {
                                httpMaxPlayedFraction = playedFrac
                            }
                        }
                        val now = System.currentTimeMillis()
                        if (exoPlayer.isPlaying && now - lastSavedCheckpointMs >= 30_000L) {
                            lastSavedCheckpointMs = now
                            latestOnUpdateProgress?.invoke(pos, dur)
                        }
                    }
                }
            }
            delay(runtimeConfig.playerPollIntervalMs)
        }
    }

    // Auto-hide controls during active playback
    LaunchedEffect(controlsVisible, isPlaying, isLocked, activeMenu) {
        if (controlsVisible && isPlaying && !isLocked && activeMenu == PlayerMenuType.NONE && resolvedStreamUri.isNotBlank()) {
            delay(4000L)
            controlsVisible = false
        }
    }

    // Auto-hide Unlock pill when locked
    LaunchedEffect(showUnlockButton, isLocked) {
        if (isLocked && showUnlockButton) {
            delay(3000L)
            showUnlockButton = false
        }
    }

    // Auto-hide double-tap skip pill without touching controls bar
    LaunchedEffect(doubleTapNonce) {
        if (doubleTapNonce > 0) {
            delay(850L)
            doubleTapFeedbackSideRight = null
            doubleTapDeltaSec = 0
        }
    }

    // Auto-hide Volume/Brightness gesture meter after finger lift
    LaunchedEffect(gestureHideNonce) {
        if (gestureHideNonce > 0) {
            delay(900L)
            gestureMeterVisible = false
            activeGestureIsVolume = null
        }
    }

    BackHandler {
        if (activeMenu != PlayerMenuType.NONE) {
            activeMenu = PlayerMenuType.NONE
        } else if (isLocked) {
            showUnlockButton = true
        } else {
            onBack()
        }
    }

    val torrentError = if (!hasMoreCandidates) (torrentStatus as? TorrentStreamStatus.Error)?.message else null
    val displayError = playerErrorMessage ?: torrentError ?: if (noPlayableSourcesFound) "" else null
    val isPreparingStream = computeIsPreparingStream(
        resolvedStreamUri = resolvedStreamUri,
        displayError = displayError
    )
    val showCenterBufferingOverlay = computeShowCenterBufferingOverlay(
        isPreparingStream = isPreparingStream,
        displayError = displayError,
        isBuffering = isBuffering,
        isPlaying = isPlaying,
        controlsVisible = controlsVisible,
        hasRenderedFirstFrame = hasRenderedFirstFrame
    )

    val displayCachedSegments = remember(isTorrentStream, torrentCachedSegments, httpMaxPlayedFraction, httpBufferedFraction, durationMs, currentPositionMs) {
        if (isTorrentStream) {
            torrentCachedSegments
        } else if (durationMs > 0L) {
            val curFrac = (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            buildList {
                if (httpMaxPlayedFraction > 0.005f) {
                    add(CachedSegment(0f, httpMaxPlayedFraction))
                }
                if (httpBufferedFraction > curFrac) {
                    add(CachedSegment(curFrac, httpBufferedFraction))
                }
            }
        } else {
            emptyList()
        }
    }

    fun seekByDelta(deltaMs: Long) {
        if (isPlayerReleasedRef.get()) return
        runCatching {
            val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
            val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, maxPos)
            exoPlayer.seekTo(target)
            currentPositionMs = target
            resumePositionMs = target
            if (isTorrentStream && durationMs > 0L) {
                torrentEngine.updatePlayheadFraction(target.toFloat() / durationMs.toFloat())
            }
        }
    }

    val edgeGuardPx = with(density) { 28.dp.toPx() }

    LaunchedEffect(controlsVisible, isLocked, activeMenu) {
        if (!controlsVisible && !isLocked && activeMenu == PlayerMenuType.NONE) {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isPlaying, playbackSpeed, canonicalTitle) {
        val currentState = BeyondRemoteCoordinator.currentTvState.value
        BeyondRemoteCoordinator.publishTvState(
            context = context,
            activeSection = currentState.activeSection,
            activeSubTab = currentState.activeSubTab,
            isSearchOpen = false,
            searchQuery = currentState.searchQuery,
            isPlayingVideo = true,
            isVideoPaused = !isPlaying,
            playbackSpeed = playbackSpeed,
            mediaTitle = canonicalTitle,
            signedInAccountName = currentState.signedInAccountName
        )
    }

    LaunchedEffect(exoPlayer) {
        BeyondRemoteCoordinator.tvActions.collect { action ->
            if (isPlayerReleasedRef.get()) return@collect
            when (action) {
                TvRemoteAction.MediaPlayPause -> {
                    runCatching {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    }
                    controlsVisible = true
                }
                is TvRemoteAction.MediaSeekDelta -> {
                    seekByDelta(action.deltaMs)
                    val deltaSec = (action.deltaMs / 1000L).toInt()
                    val isForward = action.deltaMs >= 0L
                    doubleTapDeltaSec = if (doubleTapFeedbackSideRight == isForward) {
                        doubleTapDeltaSec + deltaSec
                    } else {
                        deltaSec
                    }
                    doubleTapFeedbackSideRight = isForward
                    doubleTapNonce++
                }
                is TvRemoteAction.MediaSetSpeed -> {
                    val speed = action.speed.coerceIn(0.5f, 3.0f)
                    playbackSpeed = speed
                    runCatching { exoPlayer.setPlaybackSpeed(speed) }
                }
                is TvRemoteAction.TouchTap -> {
                    controlsVisible = !controlsVisible
                }
                TvRemoteAction.NavigateBack -> {
                    onBack()
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(canonicalTitle, isPlaying, item.posterUrl, item.year, durationMs) {
        BeyondMediaPlaybackService.startOrUpdate(
            context = context,
            title = canonicalTitle,
            subtitle = listOfNotNull(
                item.year?.takeIf { it.isNotBlank() },
                item.type.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
            ).joinToString(" · "),
            artworkUrl = item.backgroundUrl ?: item.landscapeUrl ?: item.posterUrl,
            isPlaying = isPlaying,
            isLive = false,
            positionMs = currentPositionMs,
            durationMs = durationMs,
            route = "home"
        )
    }

    LaunchedEffect(exoPlayer) {
        BeyondMediaPlaybackService.commands.collect { cmd ->
            if (isPlayerReleasedRef.get()) return@collect
            when (cmd) {
                PlaybackMediaCommand.PLAY_PAUSE -> {
                    runCatching { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }
                    controlsVisible = true
                }
                PlaybackMediaCommand.SEEK_BACK -> seekByDelta(-10_000L)
                PlaybackMediaCommand.SEEK_FORWARD -> seekByDelta(10_000L)
                PlaybackMediaCommand.STOP -> onBack()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            BeyondMediaPlaybackService.stop(context)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action != AndroidKeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (native.keyCode) {
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (!isLocked && resolvedStreamUri.isNotBlank() && !isPlayerReleasedRef.get()) {
                            runCatching {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                            controlsVisible = true
                            return@onPreviewKeyEvent true
                        }
                        false
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> {
                        if (!isLocked && resolvedStreamUri.isNotBlank() && !isPlayerReleasedRef.get()) {
                            runCatching { exoPlayer.play() }
                            controlsVisible = true
                            return@onPreviewKeyEvent true
                        }
                        false
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (!isLocked && resolvedStreamUri.isNotBlank() && !isPlayerReleasedRef.get()) {
                            runCatching { exoPlayer.pause() }
                            controlsVisible = true
                            return@onPreviewKeyEvent true
                        }
                        false
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (!isLocked && resolvedStreamUri.isNotBlank()) {
                            seekByDelta(10_000L)
                            doubleTapDeltaSec = if (doubleTapFeedbackSideRight == true) doubleTapDeltaSec + 10 else 10
                            doubleTapFeedbackSideRight = true
                            doubleTapNonce++
                            return@onPreviewKeyEvent true
                        }
                        false
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (!isLocked && resolvedStreamUri.isNotBlank()) {
                            seekByDelta(-10_000L)
                            doubleTapDeltaSec = if (doubleTapFeedbackSideRight == false) doubleTapDeltaSec - 10 else -10
                            doubleTapFeedbackSideRight = false
                            doubleTapNonce++
                            return@onPreviewKeyEvent true
                        }
                        false
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!isLocked && activeMenu == PlayerMenuType.NONE && !controlsVisible && resolvedStreamUri.isNotBlank()) {
                            seekByDelta(-10_000L)
                            doubleTapDeltaSec = if (doubleTapFeedbackSideRight == false) doubleTapDeltaSec - 10 else -10
                            doubleTapFeedbackSideRight = false
                            doubleTapNonce++
                            true
                        } else {
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!isLocked && activeMenu == PlayerMenuType.NONE && !controlsVisible && resolvedStreamUri.isNotBlank()) {
                            seekByDelta(10_000L)
                            doubleTapDeltaSec = if (doubleTapFeedbackSideRight == true) doubleTapDeltaSec + 10 else 10
                            doubleTapFeedbackSideRight = true
                            doubleTapNonce++
                            true
                        } else {
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER -> {
                        if (!isLocked && activeMenu == PlayerMenuType.NONE && !controlsVisible && resolvedStreamUri.isNotBlank()) {
                            if (!isPlayerReleasedRef.get()) {
                                runCatching {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                            }
                            controlsVisible = true
                            true
                        } else if (isLocked) {
                            showUnlockButton = true
                            true
                        } else {
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_UP,
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!isLocked && activeMenu == PlayerMenuType.NONE && !controlsVisible && resolvedStreamUri.isNotBlank()) {
                            controlsVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .onSizeChanged { playerBoxSize = it }
            .pointerInput(isLocked, resolvedStreamUri, durationMs, isTorrentStream) {
                detectTapGestures(
                    onTap = {
                        if (isLocked) {
                            showUnlockButton = !showUnlockButton
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    },
                    onDoubleTap = { offset ->
                        if (!isLocked && resolvedStreamUri.isNotBlank()) {
                            val isRightSide = offset.x >= (size.width / 2f)
                            val deltaMs = if (isRightSide) 10_000L else -10_000L
                            seekByDelta(deltaMs)
                            val deltaSec = if (isRightSide) 10 else -10
                            doubleTapDeltaSec = if (doubleTapFeedbackSideRight == isRightSide) {
                                doubleTapDeltaSec + deltaSec
                            } else {
                                deltaSec
                            }
                            doubleTapFeedbackSideRight = isRightSide
                            doubleTapNonce++
                        }
                    }
                )
            }
            .pointerInput(isLocked, resolvedStreamUri, playerBoxSize) {
                var draggingIsRight = true
                var ignoreDrag = false
                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        ignoreDrag = isLocked ||
                            resolvedStreamUri.isBlank() ||
                            startOffset.y < edgeGuardPx
                        if (!ignoreDrag) {
                            val w = playerBoxSize.width.coerceAtLeast(1)
                            draggingIsRight = startOffset.x >= (w / 2f)
                            activeGestureIsVolume = draggingIsRight
                            gestureMeterVisible = true
                            if (draggingIsRight) {
                                val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                                val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2)
                                gestureVolumeFraction = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
                            } else {
                                val curAttr = activity?.window?.attributes?.screenBrightness ?: -1f
                                gestureBrightnessFraction = if (curAttr in 0f..1f) {
                                    curAttr
                                } else {
                                    val sys = try {
                                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                                    } catch (_: Exception) {
                                        128
                                    }
                                    (sys / 255f).coerceIn(0.05f, 1f)
                                }
                            }
                        }
                    },
                    onVerticalDrag = { _, dragAmount ->
                        if (ignoreDrag) return@detectVerticalDragGestures
                        val h = playerBoxSize.height.coerceAtLeast(300).toFloat()
                        val deltaFraction = -dragAmount / (h * 0.55f)
                        if (draggingIsRight) {
                            val next = (gestureVolumeFraction + deltaFraction).coerceIn(0f, 1f)
                            gestureVolumeFraction = next
                            audioManager?.let { am ->
                                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val targetIdx = (next * maxVol).roundToInt().coerceIn(0, maxVol)
                                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetIdx, 0)
                            }
                        } else {
                            val next = (gestureBrightnessFraction + deltaFraction).coerceIn(0.02f, 1f)
                            gestureBrightnessFraction = next
                            activity?.window?.let { w ->
                                val lp = w.attributes
                                lp.screenBrightness = next
                                w.attributes = lp
                            }
                        }
                    },
                    onDragEnd = {
                        if (!ignoreDrag) {
                            gestureHideNonce++
                        }
                    },
                    onDragCancel = {
                        if (!ignoreDrag) {
                            gestureHideNonce++
                        }
                    }
                )
            }
            .testTag("video_player_screen")
    ) {
        AndroidView(
            factory = { ctx ->
                val inflated = runCatching {
                    LayoutInflater.from(ctx).inflate(R.layout.beyond_texture_player_view, null, false) as? PlayerView
                }.getOrNull()
                (inflated ?: PlayerView(ctx)).apply {
                    player = exoPlayer
                    useController = false
                    keepScreenOn = true
                    resizeMode = aspectOption.mode
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { viewRef ->
                if (!isPlayerReleasedRef.get()) {
                    if (viewRef.player !== exoPlayer) {
                        viewRef.player = exoPlayer
                    }
                    viewRef.keepScreenOn = true
                    viewRef.resizeMode = aspectOption.mode
                }
                viewRef.subtitleView?.apply {
                    setApplyEmbeddedStyles(false)
                    setApplyEmbeddedFontSizes(false)
                    setStyle(
                        CaptionStyleCompat(
                            subtitleStyle.textColorArgb,
                            subtitleStyle.backgroundMode.argb,
                            AndroidColor.TRANSPARENT,
                            if (subtitleStyle.strokeEnabled) {
                                CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            } else {
                                CaptionStyleCompat.EDGE_TYPE_NONE
                            },
                            AndroidColor.BLACK,
                            null
                        )
                    )
                    setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleStyle.textSizeSp)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Sleek circular low-opacity spinning "Beyond" loading screen ONLY while URI is still unresolved
        if (isPreparingStream) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .displayCutoutPadding()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = canonicalTitle,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                BeyondWaveLoader(
                    tint = Color.White,
                    subtitleColor = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // Double-Tap Skip Floating Feedback (-10s Left / +10s Right) WITHOUT opening controls bar
        AnimatedVisibility(
            visible = doubleTapFeedbackSideRight != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(
                    if (doubleTapFeedbackSideRight == true) Alignment.CenterEnd else Alignment.CenterStart
                )
                .padding(horizontal = 42.dp)
        ) {
            val isRight = doubleTapFeedbackSideRight == true
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0x881C1C1E))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag(if (isRight) "double_tap_forward_pill" else "double_tap_rewind_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isRight) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                    contentDescription = if (isRight) "Fast forward 10 seconds" else "Rewind 10 seconds",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                val absSec = kotlin.math.abs(doubleTapDeltaSec)
                Text(
                    text = if (isRight) "+${absSec}s" else "-${absSec}s",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Hold & Slide Vertical Gesture Bar: Left = Brightness, Right = Volume
        AnimatedVisibility(
            visible = gestureMeterVisible && activeGestureIsVolume != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(
                    if (activeGestureIsVolume == true) Alignment.CenterEnd else Alignment.CenterStart
                )
                .padding(horizontal = 24.dp)
        ) {
            val isVol = activeGestureIsVolume == true
            VerticalGestureMeter(
                icon = if (isVol) Icons.Rounded.VolumeUp else Icons.Rounded.Brightness6,
                fraction = if (isVol) gestureVolumeFraction else gestureBrightnessFraction,
                label = if (isVol) "Volume" else "Brightness",
                modifier = Modifier.testTag(
                    if (isVol) "player_volume_gesture_bar" else "player_brightness_gesture_bar"
                )
            )
        }

        // Error state ONLY after all candidate streams & retries are exhausted
        if (displayError != null) {
            com.example.ui.components.BeyondConnectionErrorView(
                detailText = displayError,
                onGoBack = onBack,
                onTryAgain = {
                    transientRetryCount = 0
                    playerErrorMessage = null
                    hasReachedReady = false
                    if (candidateStreams.isEmpty()) {
                        noPlayableSourcesFound = false
                        retryNonce++
                    } else if (candidateIndex != 0) {
                        candidateIndex = 0
                    } else if (isTorrentStream) {
                        torrentEngine.stop()
                        torrentEngine.startStream(
                            context = context,
                            infoHash = infoHash,
                            preferredFileIdx = activeCandidate?.fileIdx ?: item.fileIdx,
                            extraTrackers = activeCandidate?.sources ?: item.torrentTrackers,
                            displayTitle = canonicalTitle,
                            hasFallbacks = hasMoreCandidates
                        )
                    } else if (resolvedStreamUri.isNotBlank() && !isPlayerReleasedRef.get()) {
                        isBuffering = true
                        runCatching {
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        }
                    }
                },
                modifier = Modifier.displayCutoutPadding()
            )
        }

        // Screen Locked Floating Unlock Button
        AnimatedVisibility(
            visible = isLocked && showUnlockButton,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .displayCutoutPadding()
                .padding(16.dp)
        ) {
            Button(
                onClick = {
                    isLocked = false
                    showUnlockButton = false
                    controlsVisible = true
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xCC1C1C1E),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.testTag("player_unlock_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Unlock screen",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Unlock", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Main Controls Overlay
        AnimatedVisibility(
            visible = !isLocked && controlsVisible && displayError == null && resolvedStreamUri.isNotBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Control Bar (edge-to-edge full screen with cutout awareness)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xDD000000), Color(0x88000000), Color.Transparent)
                            )
                        )
                        .displayCutoutPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusable(shape = CircleShape)
                                .testTag("player_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = canonicalTitle,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("player_canonical_title")
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                onToggleBookmark?.invoke(item)
                                Toast.makeText(
                                    context,
                                    if (isBookmarked) "Removed from Profile" else "Saved to Profile",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusable(shape = CircleShape)
                                .testTag("player_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = if (isBookmarked) "Remove Bookmark" else "Save to Profile",
                                tint = if (isBookmarked) Color(0xFF38BDF8) else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                isLocked = true
                                controlsVisible = false
                                showUnlockButton = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusable(shape = CircleShape)
                                .testTag("player_lock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = "Lock screen controls",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Center Playback Controls
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isEpisode = hasPreviousEpisode || hasNextEpisode
                    if (isEpisode && onPreviousEpisode != null) {
                        IconButton(
                            onClick = onPreviousEpisode,
                            enabled = hasPreviousEpisode,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusable(shape = CircleShape)
                                .testTag("player_prev_episode")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous Episode",
                                tint = if (hasPreviousEpisode) Color.White else Color(0x55FFFFFF),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { seekByDelta(-10_000L) },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0x66000000))
                            .tvFocusable(shape = CircleShape)
                            .testTag("player_rewind_10")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = "Rewind 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000))
                            .tvFocusable(shape = CircleShape)
                            .clickable {
                                if (!isPlayerReleasedRef.get()) {
                                    runCatching {
                                        if (exoPlayer.isPlaying) {
                                            exoPlayer.pause()
                                        } else {
                                            exoPlayer.play()
                                        }
                                    }
                                }
                            }
                            .testTag("player_play_pause"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering && !isPlaying && !showCenterBufferingOverlay) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = Color.White,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { seekByDelta(10_000L) },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0x66000000))
                            .tvFocusable(shape = CircleShape)
                            .testTag("player_forward_10")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    if (isEpisode && onNextEpisode != null) {
                        IconButton(
                            onClick = onNextEpisode,
                            enabled = hasNextEpisode,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusable(shape = CircleShape)
                                .testTag("player_next_episode")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next Episode",
                                tint = if (hasNextEpisode) Color.White else Color(0x55FFFFFF),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                // Bottom Bar: Skinny Seek Timeline with Cached Segment Highlights + Utility Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xAA000000), Color(0xEE000000))
                            )
                        )
                        .displayCutoutPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    val displayPos = if (isScrubbing) scrubPositionMs else currentPositionMs
                    SkinnyCachedSeekBar(
                        currentPositionMs = currentPositionMs,
                        durationMs = durationMs,
                        cachedSegments = displayCachedSegments,
                        isScrubbing = isScrubbing,
                        scrubPositionMs = scrubPositionMs,
                        onScrubChange = { targetMs ->
                            isScrubbing = true
                            scrubPositionMs = targetMs
                        },
                        onScrubFinish = { targetMs ->
                            if (!isPlayerReleasedRef.get()) {
                                runCatching { exoPlayer.seekTo(targetMs) }
                            }
                            currentPositionMs = targetMs
                            resumePositionMs = targetMs
                            isScrubbing = false
                            if (isTorrentStream && durationMs > 0L) {
                                torrentEngine.updatePlayheadFraction(targetMs.toFloat() / durationMs.toFloat())
                            }
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatTimeMs(displayPos)} / ${formatTimeMs(durationMs)}",
                            color = Color(0xFFE5E5EA),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerUtilityChip(
                                icon = if (subtitlesEnabled) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                                label = "CC",
                                isActive = subtitlesEnabled,
                                onClick = { activeMenu = PlayerMenuType.SUBTITLES },
                                testTag = "player_subtitles_button"
                            )

                            PlayerUtilityChip(
                                icon = Icons.Rounded.Speed,
                                label = if (playbackSpeed == 1.0f) "1x" else "${playbackSpeed}x",
                                isActive = playbackSpeed != 1.0f,
                                onClick = { activeMenu = PlayerMenuType.SPEED },
                                testTag = "player_speed_button"
                            )

                            PlayerUtilityChip(
                                icon = Icons.Rounded.HighQuality,
                                label = when (selectedQualityTier) {
                                    StreamQualityTier.AUTO -> "Quality"
                                    StreamQualityTier.Q_1080P -> "1080p"
                                    StreamQualityTier.Q_720P -> "720p"
                                    StreamQualityTier.Q_480P -> "480p"
                                },
                                isActive = selectedQualityTier != StreamQualityTier.AUTO,
                                onClick = { activeMenu = PlayerMenuType.AUDIO_QUALITY },
                                testTag = "player_tracks_button"
                            )

                            PlayerUtilityChip(
                                icon = Icons.Rounded.AspectRatio,
                                label = aspectOption.label,
                                isActive = aspectOption != AspectResizeOption.FIT,
                                onClick = {
                                    aspectOptionIndex = (aspectOptionIndex + 1) % AspectResizeOption.entries.size
                                },
                                testTag = "player_aspect_button"
                            )

                            IconButton(
                                onClick = {
                                    isLandscape = !isLandscape
                                    activity?.requestedOrientation = if (isLandscape) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusable(shape = CircleShape)
                                    .testTag("player_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = "Toggle Fullscreen Orientation",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Genuine Buffering Waves ONLY when rebuffering and not actively playing
        if (showCenterBufferingOverlay) {
            BeyondWaveLoader(
                tint = Color.White,
                subtitleColor = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Menus: Subtitles + Style, Speed, Quality + Audio
        when (activeMenu) {
            PlayerMenuType.SUBTITLES -> {
                SubtitleMenuDialog(
                    tracks = currentTracks,
                    subtitlesEnabled = subtitlesEnabled,
                    subtitleStyle = subtitleStyle,
                    onSubtitleStyleChange = { updated ->
                        subtitleStyle = updated
                        saveSubtitleStyle(context, updated)
                    },
                    onDisableSubtitles = {
                        subtitlesEnabled = false
                        if (!isPlayerReleasedRef.get()) {
                            runCatching {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .build()
                            }
                        }
                        activeMenu = PlayerMenuType.NONE
                    },
                    onSelectSubtitleTrack = { group, trackIndex ->
                        subtitlesEnabled = true
                        if (!isPlayerReleasedRef.get()) {
                            runCatching {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                                    .build()
                            }
                        }
                        activeMenu = PlayerMenuType.NONE
                    },
                    onDismiss = { activeMenu = PlayerMenuType.NONE },
                    onlineSubtitles = activeSubtitles,
                    selectedOnlineSubUrl = selectedOnlineSubUrl,
                    onSelectOnlineSubtitle = { chosenSub ->
                        selectedOnlineSubUrl = chosenSub.url
                        subtitlesEnabled = true
                        if (resolvedStreamUri.isNotBlank() && !isPlayerReleasedRef.get()) {
                            runCatching {
                                val reordered = (listOf(chosenSub) + activeSubtitles).distinctBy { it.url }.take(6)
                                val subtitleConfigs = reordered.mapIndexed { idx, sub ->
                                    val mimeType = when {
                                        sub.url.contains(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
                                        sub.url.contains(".ass", ignoreCase = true) || sub.url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
                                        else -> MimeTypes.APPLICATION_SUBRIP
                                    }
                                    ExoMediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                                        .setMimeType(mimeType)
                                        .setLanguage(sub.lang)
                                        .setLabel(sub.label ?: sub.lang)
                                        .apply { if (idx == 0) setSelectionFlags(C.SELECTION_FLAG_DEFAULT) }
                                        .build()
                                }
                                val parsedUri = if (resolvedStreamUri.startsWith("/")) {
                                    Uri.fromFile(File(resolvedStreamUri))
                                } else {
                                    Uri.parse(resolvedStreamUri)
                                }
                                val pos = exoPlayer.currentPosition.coerceAtLeast(currentPositionMs)
                                val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                                val builder = ExoMediaItem.Builder()
                                    .setUri(parsedUri)
                                    .setSubtitleConfigurations(subtitleConfigs)
                                if (forceHlsMime || resolvedStreamUri.contains(".m3u8", ignoreCase = true) || resolvedStreamUri.contains("/hls", ignoreCase = true)) {
                                    builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                                } else if (resolvedStreamUri.contains(".mpd", ignoreCase = true)) {
                                    builder.setMimeType(MimeTypes.APPLICATION_MPD)
                                }
                                val factory = activeMediaSourceFactory
                                if (factory != null) {
                                    exoPlayer.setMediaSource(factory.createMediaSource(builder.build()), pos)
                                } else {
                                    exoPlayer.setMediaItem(builder.build(), pos)
                                }
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .build()
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = wasPlaying
                            }
                        }
                        activeMenu = PlayerMenuType.NONE
                    }
                )
            }
            PlayerMenuType.SPEED -> {
                SpeedMenuDialog(
                    currentSpeed = playbackSpeed,
                    onSelectSpeed = { speed ->
                        playbackSpeed = speed
                        if (!isPlayerReleasedRef.get()) {
                            runCatching { exoPlayer.setPlaybackSpeed(speed) }
                        }
                        activeMenu = PlayerMenuType.NONE
                    },
                    onDismiss = { activeMenu = PlayerMenuType.NONE }
                )
            }
            PlayerMenuType.AUDIO_QUALITY -> {
                AudioQualityDialog(
                    tracks = currentTracks,
                    selectedQualityTier = selectedQualityTier,
                    candidateStreams = candidateStreams,
                    onSelectQualityTier = { tier ->
                        selectedQualityTier = tier
                        val targetHeight = tier.maxHeight
                        val videoGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                        val hasAdaptiveTracks = videoGroups.sumOf { it.length } > 1

                        if (tier == StreamQualityTier.AUTO && hasAdaptiveTracks) {
                            if (!isPlayerReleasedRef.get()) {
                                runCatching {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                        .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                                        .build()
                                }
                            }
                        } else if (targetHeight != null && hasAdaptiveTracks) {
                            if (!isPlayerReleasedRef.get()) {
                                runCatching {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                        .setMaxVideoSize(Int.MAX_VALUE, targetHeight)
                                        .build()
                                }
                            }
                        } else {
                            val matchingCandidateIdx = findCandidateIndexForQuality(candidateStreams, tier)
                            if (matchingCandidateIdx != null && matchingCandidateIdx != candidateIndex) {
                                resumePositionMs = if (!isPlayerReleasedRef.get()) {
                                    runCatching { exoPlayer.currentPosition }.getOrDefault(currentPositionMs).coerceAtLeast(currentPositionMs)
                                } else currentPositionMs
                                hasReachedReady = false
                                isBuffering = true
                                torrentEngine.stop()
                                candidateIndex = matchingCandidateIdx
                            }
                        }
                        activeMenu = PlayerMenuType.NONE
                    },
                    onSelectAudioTrack = { group, trackIndex ->
                        if (!isPlayerReleasedRef.get()) {
                            runCatching {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                                    .build()
                            }
                        }
                        activeMenu = PlayerMenuType.NONE
                    },
                    onSelectVideoTrack = { group, trackIndex ->
                        selectedQualityTier = StreamQualityTier.AUTO
                        if (!isPlayerReleasedRef.get()) {
                            runCatching {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                                    .build()
                            }
                        }
                        activeMenu = PlayerMenuType.NONE
                    },
                    onDismiss = { activeMenu = PlayerMenuType.NONE }
                )
            }
            PlayerMenuType.NONE -> Unit
        }
    }
}

private fun buildCandidateQueue(item: MediaItem): List<StremioStream> {
    val primary = if (!item.streamUrl.isNullOrBlank() || !item.infoHash.isNullOrBlank()) {
        listOf(
            StremioStream(
                name = item.provider,
                title = item.streamTitle ?: item.title,
                url = item.streamUrl,
                infoHash = item.infoHash,
                fileIdx = item.fileIdx,
                sources = item.torrentTrackers.takeIf { it.isNotEmpty() },
                subtitles = item.subtitles.takeIf { it.isNotEmpty() }
            )
        )
    } else {
        emptyList()
    }
    val rankedRest = if (item.resolvedStreams.isNotEmpty()) {
        val recommended = StreamDetector.filterAndRank(item.resolvedStreams, item, StreamFilterMode.RECOMMENDED)
            .map { it.stream }
        val all = StreamDetector.filterAndRank(item.resolvedStreams, item, StreamFilterMode.ALL)
            .map { it.stream }
        recommended + all
    } else {
        emptyList()
    }
    return (primary + rankedRest)
        .filter { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }
        .distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }
        .take(15)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun computeIsPreparingStream(
    resolvedStreamUri: String?,
    displayError: String?
): Boolean = resolvedStreamUri.isNullOrBlank() && displayError == null

internal fun computeShowCenterBufferingOverlay(
    isPreparingStream: Boolean,
    displayError: String?,
    isBuffering: Boolean,
    isPlaying: Boolean,
    controlsVisible: Boolean,
    hasRenderedFirstFrame: Boolean
): Boolean {
    if (isPreparingStream || displayError != null) return false
    if (controlsVisible || isPlaying) return false
    return isBuffering
}
