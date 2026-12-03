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
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.runtime.rememberCoroutineScope
import coil.compose.AsyncImage
import com.example.live.data.api.StreamValidationService
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.repositories.NowNextEpg
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.SurfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    nowNextEpg: NowNextEpg? = null,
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
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var activeStreamUrl by remember(channel.id, channel.streamUrl) { mutableStateOf(channel.streamUrl) }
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
    var showScheduleDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<LiveTrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<LiveTrackOption>>(emptyList()) }

    LaunchedEffect(activeStreamUrl) {
        val (_, status) = com.example.live.data.api.ArabicSportsCatalog.classifyStreamUrl(activeStreamUrl)
        if (activeStreamUrl.startsWith("official://", ignoreCase = true) ||
            status == com.example.live.data.api.ArabicSportsCatalog.STATUS_UNSUPPORTED
        ) {
            isBuffering = false
            playerError = "This source does not provide a direct in-app video stream (HTML/redirect URLs are blocked to keep playback inside Beyond)."
        }
    }

    BackHandler {
        when {
            showChannelDrawer -> showChannelDrawer = false
            showAudioDialog -> showAudioDialog = false
            showSubtitleDialog -> showSubtitleDialog = false
            showSourceDialog -> showSourceDialog = false
            showScheduleDialog -> showScheduleDialog = false
            else -> onBack()
        }
    }

    // Immersive landscape fullscreen & keep screen on while Live TV player is open
    DisposableEffect(activity, isLandscape) {
        val window = activity?.window
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        if (activity != null) {
            activity.requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Build ExoPlayer per active channel / mirror / retry
    val exoPlayer = remember(channel.id, activeStreamUrl, retryToken) {
        val mergedHeaders = buildMap {
            putAll(channel.headers)
            if (!activeReferer.isNullOrBlank()) {
                put("Referer", activeReferer!!)
            }
        }
        val effectiveUa = activeUserAgent?.takeIf { it.isNotBlank() }
            ?: preferences.defaultUserAgent.ifBlank { LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(effectiveUa)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(25_000)
            .setAllowCrossProtocolRedirects(true)
        if (mergedHeaders.isNotEmpty()) {
            httpFactory.setDefaultRequestProperties(mergedHeaders)
        }

        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000, // minBufferMs
                45_000, // maxBufferMs
                1_500,  // bufferForPlaybackMs (fast channel zap)
                3_000   // bufferForPlaybackAfterRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                val (_, st) = com.example.live.data.api.ArabicSportsCatalog.classifyStreamUrl(activeStreamUrl)
                if (!activeStreamUrl.startsWith("official://", ignoreCase = true) &&
                    st != com.example.live.data.api.ArabicSportsCatalog.STATUS_UNSUPPORTED
                ) {
                    val uri = Uri.parse(activeStreamUrl)
                    val mimeType = inferLiveMimeType(activeStreamUrl)
                    val mediaItemBuilder = MediaItem.Builder().setUri(uri)
                    if (mimeType != null) {
                        mediaItemBuilder.setMimeType(mimeType)
                    }
                    setMediaItem(mediaItemBuilder.build())
                    playWhenReady = true
                    prepare()
                }
            }
    }

    DisposableEffect(exoPlayer, activeStreamUrl) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playerError = null
                    reconnectAttempt = 0
                    onReportSourceSuccess(activeStreamUrl)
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
                val msg = error.cause?.localizedMessage ?: error.localizedMessage ?: "Live stream disconnected"
                val failedUrl = activeStreamUrl
                failedUrlsInSession = failedUrlsInSession + failedUrl
                coroutineScope.launch {
                    val failover = onReportSourceFailure?.invoke(channel, failedUrl, msg)
                    if (failover != null &&
                        failover.streamUrl != failedUrl &&
                        !failedUrlsInSession.contains(failover.streamUrl)
                    ) {
                        activeStreamUrl = failover.streamUrl
                        activeUserAgent = failover.userAgent ?: channel.userAgent
                        activeReferer = failover.referer ?: channel.referer
                        reconnectAttempt = 0
                        playerError = null
                        retryToken += 1
                    } else if (preferences.autoReconnect && reconnectAttempt < 3) {
                        reconnectAttempt += 1
                        playerError = "Reconnecting ($reconnectAttempt/3)..."
                    } else {
                        playerError = msg
                        isBuffering = false
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Automatic backoff reconnect when playerError begins with "Reconnecting"
    LaunchedEffect(reconnectAttempt, playerError) {
        if (reconnectAttempt in 1..3 && playerError?.startsWith("Reconnecting") == true) {
            delay(1800L * reconnectAttempt)
            retryToken += 1
        }
    }

    // Pause when backgrounded unless in PiP mode
    DisposableEffect(lifecycleOwner, exoPlayer, isInPipMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !isInPipMode) {
                exoPlayer.playWhenReady = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Auto-hide controls after inactivity
    LaunchedEffect(showControls, showChannelDrawer, isPlaying) {
        if (showControls && !showChannelDrawer && isPlaying) {
            delay(4200)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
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
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { pv ->
                if (pv.player !== exoPlayer) {
                    pv.player = exoPlayer
                }
                pv.resizeMode = aspectMode.resizeMode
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
                            if (nowNextEpg?.nowPlaying != null) {
                                Text(
                                    text = buildString {
                                        append("Now: ${nowNextEpg.nowPlaying.title}")
                                        if (nowNextEpg.nextUp != null) {
                                            append(" · Next: ${nowNextEpg.nextUp.title}")
                                        }
                                    },
                                    color = AccentCyan,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { onToggleFavorite(channel) },
                            modifier = Modifier.minimumInteractiveComponentSize()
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
                                modifier = Modifier.minimumInteractiveComponentSize()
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
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            exoPlayer.play()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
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
                        if (nowNextEpg != null && (nowNextEpg.nowPlaying != null || nowNextEpg.upcomingSchedule.isNotEmpty())) {
                            PlayerPillButton(
                                icon = Icons.Rounded.LiveTv,
                                label = "EPG Guide",
                                onClick = { showScheduleDialog = true }
                            )
                        }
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
                        items(drawerChannels, key = { it.id }) { item ->
                            val isSelected = item.id == channel.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) Color(0x3338BDF8) else SurfaceCard)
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
                    val group = exoPlayer.currentTracks.groups.getOrNull(opt.groupIndex)?.mediaTrackGroup
                    if (group != null) {
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setOverrideForType(TrackSelectionOverride(group, opt.trackIndex))
                            .build()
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
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    showSubtitleDialog = false
                },
                onSelect = { opt ->
                    val group = exoPlayer.currentTracks.groups.getOrNull(opt.groupIndex)?.mediaTrackGroup
                    if (group != null) {
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(group, opt.trackIndex))
                            .build()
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

        // EPG Schedule Overlay
        if (showScheduleDialog && nowNextEpg != null) {
            PlayerEpgScheduleOverlay(
                channelName = channel.name,
                nowNextEpg = nowNextEpg,
                onDismiss = { showScheduleDialog = false }
            )
        }
    }
}

@Composable
private fun PlayerEpgScheduleOverlay(
    channelName: String,
    nowNextEpg: NowNextEpg,
    onDismiss: () -> Unit
) {
    val entries = remember(nowNextEpg) {
        buildList {
            nowNextEpg.nowPlaying?.let { add("NOW" to it) }
            nowNextEpg.upcomingSchedule.forEach { prog ->
                if (prog.id != nowNextEpg.nowPlaying?.id) {
                    add("NEXT" to prog)
                }
            }
        }
    }
    val timeFmt = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF18181D))
                .clickable(enabled = false) {}
                .padding(18.dp)
        ) {
            Text(
                text = "$channelName · Programme Guide",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!nowNextEpg.verifiedCompetitions.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "EPG Competitions: ${nowNextEpg.verifiedCompetitions}",
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.height(250.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.second.id }) { (badge, prog) ->
                    val startStr = timeFmt.format(java.util.Date(prog.startEpochMs))
                    val stopStr = timeFmt.format(java.util.Date(prog.endEpochMs))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceCard)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$startStr – $stopStr",
                                color = Color(0xFF9CA3AF),
                                fontSize = 11.sp
                            )
                            Text(
                                text = badge,
                                color = if (badge == "NOW") AccentCyan else Color(0xFFD1D5DB),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = prog.title,
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (!prog.description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = prog.description,
                                color = Color(0xFF9CA3AF),
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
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
                                text = "${src.sourceRepo} · ${src.sourceType}",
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

private fun inferLiveMimeType(url: String): String? {
    val clean = url.substringBefore("?").lowercase()
    return when {
        clean.endsWith(".m3u8") || clean.contains("/hls/") -> MimeTypes.APPLICATION_M3U8
        clean.endsWith(".mpd") || clean.contains("/dash/") -> MimeTypes.APPLICATION_MPD
        else -> null
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
