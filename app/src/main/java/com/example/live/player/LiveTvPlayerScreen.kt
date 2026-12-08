package com.example.live.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import com.example.R
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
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
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.runtime.rememberCoroutineScope
import android.media.MediaCodecList
import android.view.KeyEvent as AndroidKeyEvent
import coil.compose.AsyncImage
import com.example.BeyondApplication
import com.example.live.data.api.LiveStreamResolveResult
import com.example.live.data.api.LiveStreamResolver
import com.example.live.data.api.ResolvedLivePlayback
import com.example.live.data.api.StreamValidationService
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.player.BeyondMediaPlaybackService
import com.example.player.PlaybackMediaCommand
import com.example.remote.BeyondRemoteCoordinator
import com.example.remote.TvRemoteAction
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.SurfaceCard
import com.example.ui.tv.tvFocusable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(UnstableApi::class)
private enum class LiveAspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
}

private data class LiveTrackOption(
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val selected: Boolean
)

@OptIn(UnstableApi::class)
@Composable
fun LiveTvPlayerScreen(
    channel: LiveChannel,
    allChannels: List<LiveChannel>,
    preferences: LivePlaybackPreferences,
    isInPipMode: Boolean = false,
    alternateSources: List<ChannelSourceEntity> = emptyList(),
    onReportSourceSuccess: (String) -> Unit = {},
    onReportSourceFailure: (suspend (LiveChannel, String, String) -> ChannelSourceEntity?)? = null,
    onSelectChannel: (LiveChannel) -> Unit,
    onToggleFavorite: (LiveChannel) -> Unit,
    onSearchChannels: (suspend (String) -> List<LiveChannel>)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val rootFocusRequester = remember { FocusRequester() }

    var activeStreamUrl by remember(channel.id, channel.streamUrl) { mutableStateOf(channel.streamUrl) }
    var activeAudioStreamUrl by remember(channel.id, channel.audioStreamUrl) { mutableStateOf(channel.audioStreamUrl) }
    var activeUserAgent by remember(channel.id, channel.userAgent) { mutableStateOf(channel.userAgent) }
    var activeReferer by remember(channel.id, channel.referer) { mutableStateOf(channel.referer) }
    var failedUrlsInSession by remember(channel.id) { mutableStateOf(emptySet<String>()) }

    var showControls by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(true) }
    var aspectMode by remember { mutableStateOf(LiveAspectMode.FIT) }
    var retryToken by remember { mutableIntStateOf(0) }
    var reconnectAttempt by remember { mutableIntStateOf(0) }
    var playerError by remember { mutableStateOf<String?>(null) }

    var showChannelDrawer by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<LiveTrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<LiveTrackOption>>(emptyList()) }

    val latestChannel by rememberUpdatedState(channel)
    val latestActiveStreamUrl by rememberUpdatedState(activeStreamUrl)
    val latestIsInPipMode by rememberUpdatedState(isInPipMode)
    val latestPreferences by rememberUpdatedState(preferences)
    val latestOnReportSourceSuccess by rememberUpdatedState(onReportSourceSuccess)
    val latestOnReportSourceFailure by rememberUpdatedState(onReportSourceFailure)
    val streamResolver = remember {
        LiveStreamResolver(
            BeyondApplication.httpClient(connectTimeoutSec = 8L, readTimeoutSec = 12L)
        )
    }
    val isPlayerReleased = remember { AtomicBoolean(false) }

    BackHandler {
        when {
            showChannelDrawer -> showChannelDrawer = false
            showAudioDialog -> showAudioDialog = false
            showSubtitleDialog -> showSubtitleDialog = false
            showSourceDialog -> showSourceDialog = false
            else -> onBack()
        }
    }

    // Keep screen awake cleanly for entire lifetime of Live TV player
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                runCatching {
                    WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
                }
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Apply orientation & immersive bars without dropping keepScreenOn or recreating player
    LaunchedEffect(activity, isLandscape) {
        val window = activity?.window
        if (window != null) {
            runCatching {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (activity != null) {
            activity.requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // Single reused ExoPlayer instance with tier- and thermal-bounded live buffer thresholds
    val exoPlayer = remember {
        val initialCfg = com.example.performance.DevicePerformanceMonitor.currentConfig()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                initialCfg.liveMinBufferMs,
                initialCfg.liveMaxBufferMs,
                1_500,  // bufferForPlaybackMs (fast channel zap)
                3_000   // bufferForPlaybackAfterRebufferMs
            )
            .setTargetBufferBytes(initialCfg.liveTargetBufferBytes)
            .setBackBuffer(0, false)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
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
            .setAudioAttributes(audioAttributes, true)
            .build()
    }

    val remoteTvAudioState by BeyondRemoteCoordinator.currentTvState.collectAsState()
    LaunchedEffect(
        exoPlayer,
        remoteTvAudioState.audioToPhoneActive,
        remoteTvAudioState.muteTvSpeakersForAudioBridge
    ) {
        if (!isPlayerReleased.get()) {
            val muteTv = remoteTvAudioState.audioToPhoneActive && remoteTvAudioState.muteTvSpeakersForAudioBridge
            runCatching { exoPlayer.volume = if (muteTv) 0f else 1f }
        }
    }

    // Dynamically adjust max video resolution under thermal pressure or low-budget tier
    LaunchedEffect(exoPlayer, runtimeConfig.maxVideoHeightPx) {
        if (isPlayerReleased.get()) return@LaunchedEffect
        runCatching {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            when {
                runtimeConfig.maxVideoHeightPx <= 720 -> builder.setMaxVideoSize(1280, 720)
                runtimeConfig.maxVideoHeightPx <= 1080 -> builder.setMaxVideoSize(1920, 1080)
                runtimeConfig.maxVideoHeightPx < Int.MAX_VALUE -> builder.setMaxVideoSize(Int.MAX_VALUE, runtimeConfig.maxVideoHeightPx)
                else -> builder.clearVideoSizeConstraints()
            }
            exoPlayer.trackSelectionParameters = builder.build()
        }
    }

    // Ensure root Box receives D-pad events whenever HUD overlays close
    LaunchedEffect(showControls, showChannelDrawer, showAudioDialog, showSubtitleDialog, showSourceDialog) {
        if (!showControls && !showChannelDrawer && !showAudioDialog && !showSubtitleDialog && !showSourceDialog) {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isPlayerReleased.get()) return
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playerError = null
                    reconnectAttempt = 0
                    latestOnReportSourceSuccess(latestActiveStreamUrl)
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audios = mutableListOf<LiveTrackOption>()
                val subs = mutableListOf<LiveTrackOption>()
                tracks.groups.forEachIndexed { gIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                val lang = fmt.language?.uppercase() ?: "AUD"
                                val label = fmt.label ?: "$lang (${fmt.channelCount}ch)"
                                audios.add(LiveTrackOption(label, gIdx, tIdx, group.isTrackSelected(tIdx)))
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                val lang = fmt.language?.uppercase() ?: "CC"
                                val label = fmt.label ?: lang
                                subs.add(LiveTrackOption(label, gIdx, tIdx, group.isTrackSelected(tIdx)))
                            }
                        }
                    }
                }
                audioTracks = audios
                subtitleTracks = subs
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isPlayerReleased.get()) return
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    playerError = null
                    isBuffering = true
                    runCatching {
                        exoPlayer.seekToDefaultPosition()
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }
                    return
                }

                val failedUrl = latestActiveStreamUrl
                val (readableMsg, isTerminalCodecOrFormat) = formatPlaybackErrorMessage(error, failedUrl)
                failedUrlsInSession = failedUrlsInSession + failedUrl
                val prefs = latestPreferences
                val curChannel = latestChannel
                coroutineScope.launch {
                    if (isPlayerReleased.get()) return@launch
                    val failover = latestOnReportSourceFailure?.invoke(curChannel, failedUrl, readableMsg)
                    if (isPlayerReleased.get()) return@launch
                    if (failover != null &&
                        failover.streamUrl != failedUrl &&
                        !failedUrlsInSession.contains(failover.streamUrl)
                    ) {
                        activeStreamUrl = failover.streamUrl
                        activeAudioStreamUrl = failover.audioStreamUrl
                        activeUserAgent = failover.userAgent ?: curChannel.userAgent
                        activeReferer = failover.referer ?: curChannel.referer
                        reconnectAttempt = 0
                        playerError = null
                        retryToken += 1
                    } else if (!isTerminalCodecOrFormat && prefs.autoReconnect && reconnectAttempt < 3) {
                        reconnectAttempt += 1
                        playerError = "Reconnecting ($reconnectAttempt/3)..."
                    } else {
                        playerError = readableMsg
                        isBuffering = false
                    }
                }
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !latestIsInPipMode && !isPlayerReleased.get()) {
                runCatching { exoPlayer.playWhenReady = false }
            }
        }
        exoPlayer.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            if (isPlayerReleased.compareAndSet(false, true)) {
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                runCatching { exoPlayer.removeListener(listener) }
                runCatching { exoPlayer.stop() }
                runCatching { exoPlayer.release() }
            }
        }
    }

    // Resolve live URL & headers natively off main thread, then prepare inside single ExoPlayer
    LaunchedEffect(channel.id, activeStreamUrl, activeAudioStreamUrl, activeUserAgent, activeReferer, retryToken) {
        if (isPlayerReleased.get()) return@LaunchedEffect
        val rawUrl = activeStreamUrl.trim()
        val rawAudioUrl = activeAudioStreamUrl?.trim()?.takeIf { it.isNotBlank() }

        if (rawUrl.startsWith("official://", ignoreCase = true) ||
            com.example.live.data.api.ArabicSportsCatalog.isBrowserOnlyHost(rawUrl)
        ) {
            runCatching { if (!isPlayerReleased.get()) exoPlayer.stop() }
            isBuffering = false
            playerError = "This source does not provide a direct in-app video stream."
            return@LaunchedEffect
        }
        if (rawUrl.contains("hevc", ignoreCase = true) && !isDeviceHevcSupported()) {
            runCatching { if (!isPlayerReleased.get()) exoPlayer.stop() }
            isBuffering = false
            playerError = "HEVC (H.265) video stream is not supported by this device decoder."
            return@LaunchedEffect
        }

        isBuffering = true
        val effectiveUa = activeUserAgent?.takeIf { it.isNotBlank() }
            ?: preferences.defaultUserAgent.ifBlank { LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT }

        val resolved = withContext(Dispatchers.IO) {
            streamResolver.resolveForPlayback(
                streamUrl = rawUrl,
                audioStreamUrl = rawAudioUrl,
                userAgent = effectiveUa,
                referer = activeReferer,
                headers = channel.headers
            )
        }
        if (isPlayerReleased.get()) return@LaunchedEffect

        when (resolved) {
            is ResolvedLivePlayback.Failed -> {
                val failUrl = activeStreamUrl
                if (!resolved.isUnsupported && preferences.autoReconnect && reconnectAttempt < 3) {
                    reconnectAttempt += 1
                    playerError = "Reconnecting ($reconnectAttempt/3)..."
                } else {
                    isBuffering = false
                    playerError = resolved.reason
                    if (!failedUrlsInSession.contains(failUrl)) {
                        failedUrlsInSession = failedUrlsInSession + failUrl
                        coroutineScope.launch {
                            val failover = onReportSourceFailure?.invoke(channel, failUrl, resolved.reason)
                            if (failover != null &&
                                failover.streamUrl != failUrl &&
                                !failedUrlsInSession.contains(failover.streamUrl)
                            ) {
                                activeStreamUrl = failover.streamUrl
                                activeAudioStreamUrl = failover.audioStreamUrl
                                activeUserAgent = failover.userAgent ?: channel.userAgent
                                activeReferer = failover.referer ?: channel.referer
                                reconnectAttempt = 0
                                playerError = null
                                retryToken += 1
                            }
                        }
                    }
                }
            }
            is ResolvedLivePlayback.SplitHlsAudioVideo -> {
                val videoDsFactory = buildLiveDataSourceFactory(
                    context = context,
                    userAgent = resolved.video.userAgent,
                    referer = resolved.video.referer,
                    origin = resolved.video.origin,
                    extraHeaders = resolved.video.headers
                )
                val audioDsFactory = buildLiveDataSourceFactory(
                    context = context,
                    userAgent = resolved.audio.userAgent,
                    referer = resolved.audio.referer,
                    origin = resolved.audio.origin,
                    extraHeaders = resolved.audio.headers
                )
                val videoSource = buildExplicitHlsSource(videoDsFactory, resolved.video.manifestUrl)
                val audioSource = buildExplicitHlsSource(audioDsFactory, resolved.audio.manifestUrl)
                val mergedSource: MediaSource = MergingMediaSource(true, true, videoSource, audioSource)
                if (!isPlayerReleased.get()) {
                    runCatching {
                        exoPlayer.setMediaSource(mergedSource, true)
                        exoPlayer.playWhenReady = true
                        exoPlayer.prepare()
                    }
                }
            }
            is ResolvedLivePlayback.Single -> {
                val source = when (val primary = resolved.primary) {
                    is LiveStreamResolveResult.PlayableHls -> {
                        val dsFactory = buildLiveDataSourceFactory(
                            context = context,
                            userAgent = primary.userAgent,
                            referer = primary.referer,
                            origin = primary.origin,
                            extraHeaders = primary.headers
                        )
                        buildExplicitHlsSource(dsFactory, primary.manifestUrl)
                    }
                    is LiveStreamResolveResult.PlayableDash -> {
                        val dsFactory = buildLiveDataSourceFactory(
                            context = context,
                            userAgent = primary.userAgent,
                            referer = primary.referer,
                            origin = primary.origin,
                            extraHeaders = primary.headers
                        )
                        val itemBuilder = MediaItem.Builder()
                            .setUri(Uri.parse(primary.manifestUrl))
                            .setMimeType(MimeTypes.APPLICATION_MPD)
                        val licenseUrl = primary.drmLicenseUrl?.trim()
                        if (primary.drmScheme == "clearkey" &&
                            !licenseUrl.isNullOrBlank() &&
                            (licenseUrl.startsWith("http://", ignoreCase = true) ||
                                licenseUrl.startsWith("https://", ignoreCase = true))
                        ) {
                            itemBuilder.setDrmConfiguration(
                                MediaItem.DrmConfiguration.Builder(C.CLEARKEY_UUID)
                                    .setLicenseUri(licenseUrl)
                                    .build()
                            )
                        }
                        DashMediaSource.Factory(dsFactory)
                            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))
                            .createMediaSource(itemBuilder.build())
                    }
                    is LiveStreamResolveResult.PlayableDirect -> {
                        val dsFactory = buildLiveDataSourceFactory(
                            context = context,
                            userAgent = primary.userAgent,
                            referer = primary.referer,
                            origin = primary.origin,
                            extraHeaders = primary.headers
                        )
                        DefaultMediaSourceFactory(dsFactory)
                            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))
                            .createMediaSource(MediaItem.fromUri(Uri.parse(primary.mediaUrl)))
                    }
                    is LiveStreamResolveResult.Unavailable,
                    is LiveStreamResolveResult.Unsupported -> null
                }
                if (source != null && !isPlayerReleased.get()) {
                    runCatching {
                        exoPlayer.setMediaSource(source, true)
                        exoPlayer.playWhenReady = true
                        exoPlayer.prepare()
                    }
                }
            }
        }
    }

    // Automatic backoff reconnect when playerError begins with "Reconnecting"
    LaunchedEffect(reconnectAttempt, playerError) {
        if (reconnectAttempt in 1..3 && playerError?.startsWith("Reconnecting") == true) {
            delay(1800L * reconnectAttempt)
            retryToken += 1
        }
    }

    // Auto-hide controls after inactivity
    LaunchedEffect(showControls, showChannelDrawer, isPlaying) {
        if (showControls && !showChannelDrawer && isPlaying) {
            delay(4200)
            showControls = false
        }
    }

    fun stepLiveChannel(delta: Int) {
        if (allChannels.size <= 1) return
        val curIdx = allChannels.indexOfFirst { it.id == channel.id }.takeIf { it >= 0 } ?: 0
        val nextIdx = (curIdx + delta + allChannels.size) % allChannels.size
        onSelectChannel(allChannels[nextIdx])
    }

    var remotePlaybackSpeed by remember { mutableStateOf(1.0f) }

    LaunchedEffect(channel.name, isPlaying, remotePlaybackSpeed) {
        val currentState = BeyondRemoteCoordinator.currentTvState.value
        BeyondRemoteCoordinator.publishTvState(
            context = context,
            activeSection = currentState.activeSection,
            activeSubTab = currentState.activeSubTab,
            isSearchOpen = false,
            searchQuery = currentState.searchQuery,
            isPlayingVideo = true,
            isVideoPaused = !isPlaying,
            playbackSpeed = remotePlaybackSpeed,
            mediaTitle = channel.name,
            signedInAccountName = currentState.signedInAccountName
        )
    }

    LaunchedEffect(Unit) {
        BeyondRemoteCoordinator.tvActions.collect { action ->
            if (isPlayerReleased.get()) return@collect
            when (action) {
                TvRemoteAction.MediaPlayPause -> {
                    runCatching {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    }
                    showControls = true
                }
                is TvRemoteAction.MediaSetSpeed -> {
                    val speed = action.speed.coerceIn(0.5f, 3.0f)
                    remotePlaybackSpeed = speed
                    runCatching { exoPlayer.setPlaybackSpeed(speed) }
                }
                is TvRemoteAction.MediaSeekDelta -> {
                    runCatching {
                        val pos = (exoPlayer.currentPosition + action.deltaMs).coerceAtLeast(0L)
                        exoPlayer.seekTo(pos)
                    }
                }
                is TvRemoteAction.TouchTap -> {
                    showControls = !showControls
                }
                TvRemoteAction.NavigateBack -> {
                    onBack()
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(channel.id, channel.name, channel.category, channel.logoUrl, isPlaying) {
        BeyondMediaPlaybackService.startOrUpdate(
            context = context,
            title = channel.name,
            subtitle = channel.category.ifBlank { "Live TV" },
            artworkUrl = channel.logoUrl,
            isPlaying = isPlaying,
            isLive = true,
            positionMs = 0L,
            durationMs = 0L,
            route = "live"
        )
    }

    LaunchedEffect(exoPlayer) {
        BeyondMediaPlaybackService.commands.collect { cmd ->
            if (isPlayerReleased.get()) return@collect
            when (cmd) {
                PlaybackMediaCommand.PLAY_PAUSE -> {
                    runCatching { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }
                    showControls = true
                }
                PlaybackMediaCommand.STOP -> onBack()
                else -> Unit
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
                        if (!isPlayerReleased.get()) {
                            runCatching {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                        }
                        showControls = true
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> {
                        if (!isPlayerReleased.get()) runCatching { exoPlayer.play() }
                        showControls = true
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (!isPlayerReleased.get()) runCatching { exoPlayer.pause() }
                        showControls = true
                        true
                    }
                    AndroidKeyEvent.KEYCODE_CHANNEL_UP,
                    AndroidKeyEvent.KEYCODE_PAGE_UP -> {
                        stepLiveChannel(-1)
                        true
                    }
                    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN,
                    AndroidKeyEvent.KEYCODE_PAGE_DOWN -> {
                        stepLiveChannel(1)
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!showControls && !showChannelDrawer && !showAudioDialog && !showSubtitleDialog && !showSourceDialog) {
                            showChannelDrawer = true
                            true
                        } else {
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                    AndroidKeyEvent.KEYCODE_DPAD_UP,
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!showControls && !showChannelDrawer && !showAudioDialog && !showSubtitleDialog && !showSourceDialog) {
                            showControls = true
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .testTag("live_player_screen")
            .pointerInput(isInPipMode) {
                if (!isInPipMode) {
                    detectTapGestures(
                        onTap = { showControls = !showControls }
                    )
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                val inflated = runCatching {
                    LayoutInflater.from(ctx).inflate(R.layout.beyond_texture_player_view, null, false) as? PlayerView
                }.getOrNull()
                (inflated ?: PlayerView(ctx)).apply {
                    useController = false
                    keepScreenOn = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setShutterBackgroundColor(AndroidColor.TRANSPARENT)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { pv ->
                if (!isPlayerReleased.get()) {
                    if (pv.player !== exoPlayer) {
                        pv.player = exoPlayer
                    }
                    pv.keepScreenOn = true
                    pv.resizeMode = aspectMode.resizeMode
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering && playerError == null && !isInPipMode) {
            Box(
                modifier = Modifier.align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                BeyondWaveLoader(
                    tint = Color.White,
                    subtitleColor = Color.White.copy(alpha = 0.72f)
                )
            }
        }

        // Error / Reconnecting Overlay
        val currentErr = playerError
        if (currentErr != null && !isInPipMode) {
            com.example.ui.components.BeyondConnectionErrorView(
                detailText = currentErr,
                goBackLabel = "Switch Channel",
                onGoBack = { showChannelDrawer = true },
                onTryAgain = {
                    reconnectAttempt = 0
                    playerError = null
                    retryToken += 1
                },
                modifier = Modifier.displayCutoutPadding()
            )
        }

        // Overlay HUD (hidden during Picture-in-Picture)
        AnimatedVisibility(
            visible = showControls && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xAA000000),
                                Color.Transparent,
                                Color.Transparent,
                                Color(0xBB000000)
                            )
                        )
                    )
                    .displayCutoutPadding()
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusable(shape = CircleShape)
                                .testTag("live_player_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFFE11D48))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "LIVE",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = channel.name,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = channel.category,
                                color = Color(0xFFB4BAC8),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { onToggleFavorite(channel) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusable(shape = CircleShape)
                        ) {
                            Icon(
                                imageVector = if (channel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Toggle Favorite",
                                tint = if (channel.isFavorite) Color(0xFFFF453A) else Color.White
                            )
                        }

                        if (preferences.enablePip && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                            IconButton(
                                onClick = {
                                    runCatching {
                                        val pipParams = PictureInPictureParams.Builder()
                                            .setAspectRatio(Rational(16, 9))
                                            .build()
                                        activity.enterPictureInPictureMode(pipParams)
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusable(shape = CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = "Picture-in-Picture",
                                    tint = Color.White
                                )
                            }
                        }

                        IconButton(
                            onClick = { showChannelDrawer = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusable(shape = CircleShape)
                                .testTag("live_player_channels_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LiveTv,
                                contentDescription = "Channel Switcher",
                                tint = AccentCyan
                            )
                        }
                    }
                }

                // Center Play / Pause button
                IconButton(
                    onClick = {
                        if (!isPlayerReleased.get()) {
                            runCatching {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    exoPlayer.play()
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
                        .tvFocusable(shape = CircleShape)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }

                // Bottom Controls Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerPillButton(
                            icon = Icons.Rounded.Refresh,
                            label = "Reconnect",
                            onClick = {
                                reconnectAttempt = 0
                                playerError = null
                                retryToken += 1
                            }
                        )
                        if (alternateSources.size > 1) {
                            PlayerPillButton(
                                icon = Icons.Rounded.Dns,
                                label = "Sources (${alternateSources.size})",
                                onClick = { showSourceDialog = true }
                            )
                        }
                        if (audioTracks.size > 1) {
                            PlayerPillButton(
                                icon = Icons.Rounded.Audiotrack,
                                label = "Audio",
                                onClick = { showAudioDialog = true }
                            )
                        }
                        if (subtitleTracks.isNotEmpty()) {
                            PlayerPillButton(
                                icon = Icons.Rounded.ClosedCaption,
                                label = "Subtitles",
                                onClick = { showSubtitleDialog = true }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerPillButton(
                            icon = Icons.Rounded.AspectRatio,
                            label = aspectMode.label,
                            onClick = {
                                val values = LiveAspectMode.entries
                                aspectMode = values[(aspectMode.ordinal + 1) % values.size]
                            }
                        )
                        IconButton(
                            onClick = { isLandscape = !isLandscape },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusable(shape = CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = "Toggle Orientation",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Side Channel Switcher Drawer
        if (showChannelDrawer && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { showChannelDrawer = false }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(300.dp)
                        .background(Color(0xF5141418))
                        .clickable(enabled = false) {}
                        .padding(16.dp)
                ) {
                    var drawerQuery by remember { mutableStateOf("") }
                    var searchedDrawerChannels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
                    LaunchedEffect(drawerQuery, onSearchChannels) {
                        val trimmed = drawerQuery.trim()
                        if (trimmed.isNotBlank() && onSearchChannels != null) {
                            kotlinx.coroutines.delay(100)
                            searchedDrawerChannels = runCatching { onSearchChannels(trimmed) }.getOrDefault(emptyList())
                        } else {
                            searchedDrawerChannels = emptyList()
                        }
                    }
                    val drawerChannels = remember(allChannels, drawerQuery, searchedDrawerChannels, onSearchChannels) {
                        val trimmed = drawerQuery.trim()
                        when {
                            trimmed.isBlank() -> allChannels
                            onSearchChannels != null -> searchedDrawerChannels
                            else -> allChannels.filter {
                                it.name.contains(trimmed, ignoreCase = true) ||
                                    it.category.contains(trimmed, ignoreCase = true)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Switch Channel (${drawerChannels.size})",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { showChannelDrawer = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                    OutlinedTextField(
                        value = drawerQuery,
                        onValueChange = { drawerQuery = it },
                        placeholder = { Text("Search live channels...", fontSize = 12.sp, color = Color(0xFF8E8E93)) },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF1F1F25),
                            unfocusedContainerColor = Color(0xFF1F1F25),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(drawerChannels.distinctBy { it.id }, key = { it.id }) { item ->
                            val isSelected = item.id == channel.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) Color(0x3338BDF8) else SurfaceCard)
                                    .tvFocusable(shape = RoundedCornerShape(10.dp))
                                    .clickable {
                                        showChannelDrawer = false
                                        onSelectChannel(item)
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!item.logoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = item.logoUrl,
                                        contentDescription = item.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF101014))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        color = if (isSelected) AccentCyan else Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.category,
                                        color = Color(0xFF8E8E93),
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Audio Track Dialog
        if (showAudioDialog) {
            TrackSelectionOverlay(
                title = "Audio Track",
                tracks = audioTracks,
                onSelect = { opt ->
                    if (!isPlayerReleased.get()) {
                        runCatching {
                            val group = exoPlayer.currentTracks.groups.getOrNull(opt.groupIndex)?.mediaTrackGroup
                            if (group != null) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(group, opt.trackIndex))
                                    .build()
                            }
                        }
                    }
                    showAudioDialog = false
                },
                onDismiss = { showAudioDialog = false }
            )
        }

        // Subtitle Track Dialog
        if (showSubtitleDialog) {
            TrackSelectionOverlay(
                title = "Subtitles",
                tracks = subtitleTracks,
                allowDisable = true,
                onDisable = {
                    if (!isPlayerReleased.get()) {
                        runCatching {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                        }
                    }
                    showSubtitleDialog = false
                },
                onSelect = { opt ->
                    if (!isPlayerReleased.get()) {
                        runCatching {
                            val group = exoPlayer.currentTracks.groups.getOrNull(opt.groupIndex)?.mediaTrackGroup
                            if (group != null) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(group, opt.trackIndex))
                                    .build()
                            }
                        }
                    }
                    showSubtitleDialog = false
                },
                onDismiss = { showSubtitleDialog = false }
            )
        }

        // Source Mirror Switcher Overlay
        if (showSourceDialog) {
            SourceMirrorOverlay(
                sources = alternateSources.filter {
                    it.sourceType != "OFFICIAL_LINK" &&
                        it.sourceType != "UNSUPPORTED" &&
                        it.validationStatus != com.example.live.data.api.StreamValidationService.STATUS_UNSUPPORTED
                },
                activeStreamUrl = activeStreamUrl,
                onSelect = { src ->
                    if (!src.streamUrl.startsWith("official://", ignoreCase = true)) {
                        activeStreamUrl = src.streamUrl
                        activeAudioStreamUrl = if (src.streamUrl == channel.streamUrl) {
                            src.audioStreamUrl ?: channel.audioStreamUrl
                        } else {
                            src.audioStreamUrl
                        }
                        activeUserAgent = src.userAgent ?: channel.userAgent
                        activeReferer = src.referer ?: channel.referer
                        reconnectAttempt = 0
                        playerError = null
                        retryToken += 1
                    }
                    showSourceDialog = false
                },
                onDismiss = { showSourceDialog = false }
            )
        }

    }
}

@Composable
private fun SourceMirrorOverlay(
    sources: List<ChannelSourceEntity>,
    activeStreamUrl: String,
    onSelect: (ChannelSourceEntity) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(340.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF18181D))
                .clickable(enabled = false) {}
                .padding(18.dp)
        ) {
            Text("Stream Mirrors (${sources.size})", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.height(240.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sources, key = { it.sourceId }) { src ->
                    val isCurrent = src.streamUrl == activeStreamUrl
                    val statusColor = when (src.validationStatus) {
                        StreamValidationService.STATUS_WORKING -> Color(0xFF4ADE80)
                        StreamValidationService.STATUS_UNSTABLE -> Color(0xFFFBBF24)
                        StreamValidationService.STATUS_UNAVAILABLE -> Color(0xFFF87171)
                        else -> Color(0xFF9CA3AF)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) Color(0x3338BDF8) else SurfaceCard)
                            .clickable { onSelect(src) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mirror · ${src.sourceType}",
                                color = if (isCurrent) AccentCyan else Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = src.failureReason ?: src.streamUrl,
                                color = Color(0xFF9CA3AF),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        val statusLabel = if (src.validationStatus == StreamValidationService.STATUS_WORKING && src.latencyMs > 0L) {
                            "${src.validationStatus} ${src.latencyMs}ms"
                        } else {
                            src.validationStatus
                        }
                        Text(
                            text = statusLabel,
                            color = statusColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x771E1E22))
            .tvFocusable(shape = RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TrackSelectionOverlay(
    title: String,
    tracks: List<LiveTrackOption>,
    allowDisable: Boolean = false,
    onDisable: () -> Unit = {},
    onSelect: (LiveTrackOption) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF18181D))
                .clickable(enabled = false) {}
                .padding(18.dp)
        ) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
            if (allowDisable) {
                Text(
                    text = "Off",
                    color = Color(0xFFD1D5DB),
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDisable)
                        .padding(10.dp)
                )
            }
            tracks.forEach { opt ->
                Text(
                    text = if (opt.selected) "• ${opt.label}" else opt.label,
                    color = if (opt.selected) AccentCyan else Color.White,
                    fontWeight = if (opt.selected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(opt) }
                        .padding(10.dp)
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun buildLiveDataSourceFactory(
    context: Context,
    userAgent: String,
    referer: String?,
    origin: String?,
    extraHeaders: Map<String, String>
): DefaultDataSource.Factory {
    val props = LinkedHashMap<String, String>()
    extraHeaders.forEach { (k, v) ->
        if (!k.equals("User-Agent", ignoreCase = true) && v.isNotBlank()) {
            props[k] = v
        }
    }
    if (!referer.isNullOrBlank() && props.keys.none { it.equals("Referer", ignoreCase = true) }) {
        props["Referer"] = referer
    }
    if (!origin.isNullOrBlank() && props.keys.none { it.equals("Origin", ignoreCase = true) }) {
        props["Origin"] = origin
    }
    val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(userAgent.ifBlank { LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT })
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(25_000)
        .setAllowCrossProtocolRedirects(true)
    if (props.isNotEmpty()) {
        httpFactory.setDefaultRequestProperties(props)
    }
    return DefaultDataSource.Factory(context, httpFactory)
}

@OptIn(UnstableApi::class)
private fun buildExplicitHlsSource(
    dataSourceFactory: DefaultDataSource.Factory,
    manifestUrl: String
): HlsMediaSource {
    val mediaItem = MediaItem.Builder()
        .setUri(Uri.parse(manifestUrl))
        .setMimeType(MimeTypes.APPLICATION_M3U8)
        .build()
    return HlsMediaSource.Factory(dataSourceFactory)
        .setAllowChunklessPreparation(false)
        .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))
        .createMediaSource(mediaItem)
}

private fun isDeviceHevcSupported(): Boolean {
    return runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { type ->
                type.equals(MimeTypes.VIDEO_H265, ignoreCase = true)
            }
        }
    }.getOrDefault(true)
}

private fun formatPlaybackErrorMessage(
    error: PlaybackException,
    streamUrl: String
): Pair<String, Boolean> {
    val detail = listOfNotNull(error.cause?.localizedMessage, error.localizedMessage).joinToString(" ")
    val lower = "$detail $streamUrl".lowercase()
    return when (error.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FAILED -> {
            val isHevc = lower.contains("hevc") || lower.contains("h265") || lower.contains("h.265")
            val msg = if (isHevc) {
                "HEVC (H.265) video codec is unsupported or failed to initialize on this device."
            } else {
                "Unsupported video or audio codec in this broadcast stream."
            }
            msg to true
        }
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> {
            "Unsupported stream container or playlist format (expected HLS MPEG-TS / fMP4 or DASH)." to true
        }
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> {
            "Stream unavailable or offline (${error.cause?.localizedMessage ?: error.errorCodeName})." to false
        }
        else -> {
            val fallback = error.cause?.localizedMessage ?: error.localizedMessage ?: "Live stream disconnected"
            fallback to false
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
