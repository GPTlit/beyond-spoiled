package com.example.ui.video

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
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
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.live.data.models.MatchHighlightClip
import com.example.live.ui.components.ScoreCenterColors
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.performance.rememberBoundedImageRequest
import com.example.player.BeyondMediaPlaybackService
import com.example.player.PlaybackMediaCommand
import com.example.prefs.LocalAppStrings
import com.example.ui.components.BeyondWaveLoader
import com.example.video.BeyondVideoItem
import com.example.video.BeyondVideoRepository
import com.example.video.BeyondVideoStrings
import com.example.video.SelectedPlayableStream
import com.example.video.VideoCommentItem
import com.example.video.VideoResolutionError
import com.example.video.VideoWatchDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private enum class VideoMenuSheet {
    NONE, QUALITY, AUDIO, SUBTITLES, SPEED
}

@Composable
fun BeyondVideoSearchResultCard(
    video: BeyondVideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false
) {
    val thumbReq = rememberBoundedImageRequest(
        url = video.thumbnailUrl,
        widthPx = 640,
        heightPx = 360
    )
    val avatarReq = rememberBoundedImageRequest(
        url = video.channelAvatarUrl,
        widthPx = 96,
        heightPx = 96,
        crossfadeMs = 0
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isActive) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surface
            )
            .clickable(onClick = onClick)
            .padding(bottom = 12.dp)
            .testTag("beyond_video_card_${video.videoId}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(Color(0xFF10131C)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbReq != null) {
                AsyncImage(
                    model = thumbReq,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (video.durationLabel.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (video.isLive) Color(0xFFDC2626) else Color(0xD9000000)
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = video.durationLabel,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (avatarReq != null) {
                    AsyncImage(
                        model = avatarReq,
                        contentDescription = video.channelName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = video.channelName.take(1).uppercase(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = video.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                val metaLine = listOfNotNull(
                    video.channelName.takeIf { it.isNotBlank() },
                    video.viewCountText.takeIf { it.isNotBlank() },
                    video.publishedText.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun BeyondVideoWatchScreen(
    initialVideo: BeyondVideoItem,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    matchTitle: String? = null,
    matchClips: List<MatchHighlightClip> = emptyList(),
    activeClipId: String? = null,
    onSelectMatchClip: ((MatchHighlightClip) -> Unit)? = null,
    videoRepository: BeyondVideoRepository = BeyondVideoRepository.sharedInstance
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findWatchActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val appStrings = LocalAppStrings.current
    val videoStrings = remember(appStrings.language) {
        BeyondVideoStrings.forLanguage(appStrings.language)
    }
    val coroutineScope = rememberCoroutineScope()

    var currentVideo by remember(initialVideo.videoId) { mutableStateOf(initialVideo) }
    var watchDetails by remember(currentVideo.videoId) { mutableStateOf<VideoWatchDetails?>(null) }
    var isLoadingMetadata by remember(currentVideo.videoId) { mutableStateOf(true) }
    var extractionNonce by remember(currentVideo.videoId) { mutableIntStateOf(0) }
    var forceRefreshExtraction by remember(currentVideo.videoId) { mutableStateOf(false) }

    var preferredQualityHeight by remember(currentVideo.videoId) { mutableStateOf<Int?>(null) }
    var preferredAudioLanguage by remember(currentVideo.videoId) { mutableStateOf<String?>(null) }
    var selectedSubtitleIdx by remember(currentVideo.videoId) { mutableIntStateOf(-1) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isFullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var activeMenu by remember { mutableStateOf(VideoMenuSheet.NONE) }
    var descriptionExpanded by remember { mutableStateOf(false) }
    var selectedFeedTab by remember(matchClips.isNotEmpty()) {
        mutableIntStateOf(0) // 0 = Related / Match Clips, 1 = Comments view or unified scroll
    }

    var isPlaying by remember(currentVideo.videoId) { mutableStateOf(true) }
    var isBuffering by remember(currentVideo.videoId) { mutableStateOf(true) }
    var isRefreshingExpiredStream by remember(currentVideo.videoId) { mutableStateOf(false) }
    var playerErrorText by remember(currentVideo.videoId) { mutableStateOf<String?>(null) }
    var useEmbedFallback by remember(currentVideo.videoId) { mutableStateOf(false) }
    var embedWebViewError by remember(currentVideo.videoId) { mutableStateOf(false) }
    var expiredRefreshAttempts by remember(currentVideo.videoId) { mutableIntStateOf(0) }
    var resumePositionMs by remember(currentVideo.videoId) { mutableLongStateOf(0L) }
    var currentPositionMs by remember(currentVideo.videoId) { mutableLongStateOf(0L) }
    var durationMs by remember(currentVideo.videoId) {
        mutableLongStateOf((currentVideo.durationSeconds * 1000L).coerceAtLeast(0L))
    }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }
    var currentTracks by remember(currentVideo.videoId) { mutableStateOf(Tracks.EMPTY) }

    var doubleTapFeedbackSideRight by remember { mutableStateOf<Boolean?>(null) }
    var doubleTapDeltaSec by remember { mutableIntStateOf(0) }
    var doubleTapNonce by remember { mutableIntStateOf(0) }
    var playerBoxSize by remember { mutableStateOf(IntSize.Zero) }

    // Comments pagination & local fan interaction state
    val extractedComments = remember(currentVideo.videoId) { mutableStateListOf<VideoCommentItem>() }
    val localPostedComments = remember(currentVideo.videoId) { mutableStateListOf<VideoCommentItem>() }
    var commentsContinuation by remember(currentVideo.videoId) { mutableStateOf<String?>(null) }
    var isLoadingComments by remember(currentVideo.videoId) { mutableStateOf(false) }
    var commentsCountText by remember(currentVideo.videoId) { mutableStateOf("") }
    var commentsDisabled by remember(currentVideo.videoId) { mutableStateOf(false) }
    var commentDraft by remember { mutableStateOf("") }
    val reactionCounts = remember(currentVideo.videoId) {
        mutableStateMapOf("⚽" to 0, "🔥" to 0, "👏" to 0, "🤯" to 0)
    }

    val isPlayerReleasedRef = remember { AtomicBoolean(false) }
    var isPlayerReleased by remember { mutableStateOf(false) }

    val exoPlayer = remember {
        val cfg = runtimeConfig
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                cfg.videoWatchMinBufferMs,
                cfg.videoWatchMaxBufferMs,
                400,
                1_200
            )
            .setTargetBufferBytes(cfg.videoWatchTargetBufferBytes)
            .setBackBuffer(10_000, false)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val renderersFactory = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .build()
    }

    val httpDataSourceFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(14_000)
    }

    // Load video streams, metadata, related videos & initial comments token natively
    LaunchedEffect(currentVideo.videoId, extractionNonce) {
        isLoadingMetadata = true
        playerErrorText = null
        useEmbedFallback = false
        embedWebViewError = false
        val force = forceRefreshExtraction
        forceRefreshExtraction = false
        if (!force && !isPlayerReleasedRef.get()) {
            runCatching { exoPlayer.stop() }
        }
        val details = try {
            videoRepository.resolveWatchDetails(currentVideo.videoId, forceRefresh = force)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            VideoWatchDetails(
                videoId = currentVideo.videoId,
                title = currentVideo.title,
                channelName = currentVideo.channelName,
                playabilityError = VideoResolutionError.NetworkError()
            )
        }
        watchDetails = details
        isLoadingMetadata = false
        isRefreshingExpiredStream = false
        if (details.durationSeconds > 0L) {
            durationMs = details.durationSeconds * 1000L
        }
        commentsDisabled = details.commentsDisabled
        if (details.commentsCountText.isNotBlank()) {
            commentsCountText = details.commentsCountText
        }

        val err = details.playabilityError
        if (err != null) {
            if (shouldUseEmbedPlayerFallback(
                    videoId = currentVideo.videoId,
                    playabilityError = err,
                    isLoadingMetadata = false,
                    selectedSource = null,
                    playerErrorText = null
                )
            ) {
                useEmbedFallback = true
                isBuffering = false
                playerErrorText = null
            } else {
                playerErrorText = mapResolutionErrorToMessage(err, videoStrings)
            }
        } else {
            // Preload page 1 of real video comments asynchronously without blocking player start
            val token = details.initialCommentsToken
            if (!token.isNullOrBlank() && extractedComments.isEmpty()) {
                isLoadingComments = true
                val page = try {
                    videoRepository.loadVideoComments(currentVideo.videoId, token)
                } catch (_: Throwable) {
                    null
                }
                if (page != null) {
                    extractedComments.clear()
                    extractedComments.addAll(page.comments)
                    commentsContinuation = page.continuationToken
                    if (page.totalCountText.isNotBlank()) {
                        commentsCountText = page.totalCountText
                    }
                    if (page.commentsDisabled) {
                        commentsDisabled = true
                    }
                }
                isLoadingComments = false
            }
        }
    }

    val selectedSource = remember(
        watchDetails,
        runtimeConfig.maxVideoHeightPx,
        preferredQualityHeight,
        preferredAudioLanguage
    ) {
        val d = watchDetails ?: return@remember null
        if (d.playabilityError != null) return@remember null
        BeyondVideoRepository.selectPlayableSource(
            details = d,
            maxHeightPx = runtimeConfig.maxVideoHeightPx,
            preferredQualityHeight = preferredQualityHeight,
            preferredAudioLanguage = preferredAudioLanguage
        )
    }

    LaunchedEffect(isLoadingMetadata, watchDetails, selectedSource) {
        if (!isLoadingMetadata && watchDetails != null && selectedSource == null && currentVideo.videoId.isNotBlank()) {
            useEmbedFallback = true
            isBuffering = false
            playerErrorText = null
        }
    }

    // Prepare ExoPlayer whenever resolved source or selected subtitle changes
    LaunchedEffect(selectedSource, selectedSubtitleIdx) {
        if (isPlayerReleasedRef.get() || isPlayerReleased) return@LaunchedEffect
        val src = selectedSource ?: return@LaunchedEffect
        val upstreamFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
        val mediaSource = buildNativeMediaSource(
            selected = src,
            details = watchDetails,
            selectedSubtitleIndex = selectedSubtitleIdx,
            dataSourceFactory = upstreamFactory
        )
        if (mediaSource != null) {
            runCatching {
                val targetPos = resumePositionMs.coerceAtLeast(0L)
                if (targetPos > 0L) {
                    exoPlayer.setMediaSource(mediaSource, targetPos)
                } else {
                    exoPlayer.setMediaSource(mediaSource)
                }
                exoPlayer.setPlaybackSpeed(playbackSpeed)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }
        }
    }

    val latestDetails by rememberUpdatedState(watchDetails)
    val latestCurrentPosMs by rememberUpdatedState(currentPositionMs)

    // Lifecycle + Player Listener + clean teardown
    DisposableEffect(lifecycleOwner, exoPlayer) {
        fun releasePlayerSafely() {
            if (isPlayerReleasedRef.compareAndSet(false, true)) {
                isPlayerReleased = true
                runCatching { exoPlayer.stop() }
                runCatching { exoPlayer.release() }
            }
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (!isPlayerReleasedRef.get()) {
                        runCatching { exoPlayer.pause() }
                    }
                }
                Lifecycle.Event.ON_DESTROY -> releasePlayerSafely()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playerErrorText = null
                    isRefreshingExpiredStream = false
                    val dur = runCatching { exoPlayer.duration }.getOrDefault(C.TIME_UNSET)
                    if (dur != C.TIME_UNSET && dur > 0L) {
                        durationMs = dur
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isPlayerReleasedRef.get()) return
                val httpErr = generateSequence<Throwable>(error) { it.cause }
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()
                val isExpiredCode = httpErr?.responseCode in setOf(403, 410)
                if ((isExpiredCode || latestDetails != null) && expiredRefreshAttempts < 2) {
                    expiredRefreshAttempts++
                    isRefreshingExpiredStream = true
                    resumePositionMs = latestCurrentPosMs.coerceAtLeast(0L)
                    forceRefreshExtraction = true
                    extractionNonce++
                } else {
                    isBuffering = false
                    isRefreshingExpiredStream = false
                    if (currentVideo.videoId.isNotBlank()) {
                        useEmbedFallback = true
                        playerErrorText = null
                    } else {
                        playerErrorText = videoStrings.errNetwork
                    }
                }
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            releasePlayerSafely()
            BeyondMediaPlaybackService.stop(context)
        }
    }

    // Fullscreen landscape orientation + immersive bars
    DisposableEffect(isFullscreen, activity, view) {
        val window = activity?.window
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(window, view)
            if (isFullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (isFullscreen) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                activity?.window?.let { w ->
                    WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Position ticker
    LaunchedEffect(exoPlayer, currentVideo.videoId) {
        while (!isPlayerReleased) {
            if (!isScrubbing && !isPlayerReleasedRef.get()) {
                runCatching {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration
                    currentPositionMs = pos
                    resumePositionMs = pos
                    if (dur != C.TIME_UNSET && dur > 0L) {
                        durationMs = dur
                    }
                }
            }
            delay(runtimeConfig.playerPollIntervalMs)
        }
    }

    // Media notification integration
    val displayTitle = watchDetails?.title?.takeIf { it.isNotBlank() } ?: currentVideo.title
    val displayChannel = watchDetails?.channelName?.takeIf { it.isNotBlank() } ?: currentVideo.channelName
    LaunchedEffect(displayTitle, displayChannel, isPlaying, durationMs) {
        BeyondMediaPlaybackService.startOrUpdate(
            context = context,
            title = displayTitle,
            subtitle = displayChannel,
            artworkUrl = currentVideo.thumbnailUrl,
            isPlaying = isPlaying,
            isLive = watchDetails?.isLive ?: currentVideo.isLive,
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
                }
                PlaybackMediaCommand.SEEK_BACK -> {
                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                    runCatching { exoPlayer.seekTo(target) }
                    currentPositionMs = target
                }
                PlaybackMediaCommand.SEEK_FORWARD -> {
                    val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxPos)
                    runCatching { exoPlayer.seekTo(target) }
                    currentPositionMs = target
                }
                PlaybackMediaCommand.STOP -> onBack()
            }
        }
    }

    // Auto-hide controls while actively playing
    LaunchedEffect(controlsVisible, isPlaying, activeMenu) {
        if (controlsVisible && isPlaying && activeMenu == VideoMenuSheet.NONE && playerErrorText == null) {
            delay(3_600L)
            controlsVisible = false
        }
    }

    LaunchedEffect(doubleTapNonce) {
        if (doubleTapNonce > 0) {
            delay(800L)
            doubleTapFeedbackSideRight = null
            doubleTapDeltaSec = 0
        }
    }

    BackHandler {
        when {
            activeMenu != VideoMenuSheet.NONE -> activeMenu = VideoMenuSheet.NONE
            isFullscreen -> isFullscreen = false
            else -> onBack()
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
        }
    }

    val allComments = remember(localPostedComments.size, extractedComments.size) {
        (localPostedComments + extractedComments).distinctBy { it.id }
    }
    val relatedVideos = watchDetails?.relatedVideos.orEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScoreCenterColors.BgBlack)
            .then(if (!isFullscreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
            .testTag("beyond_video_watch_screen")
    ) {
        // Native Video Viewport (16:9 sticky header or Fullscreen)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isFullscreen) Modifier.fillMaxSize()
                    else Modifier.aspectRatio(16f / 9f)
                )
                .background(Color.Black)
                .onSizeChanged { playerBoxSize = it }
                .pointerInput(currentVideo.videoId) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val w = playerBoxSize.width.toFloat().coerceAtLeast(1f)
                            val isRight = offset.x > w * 0.5f
                            seekByDelta(if (isRight) 10_000L else -10_000L)
                            doubleTapDeltaSec = if (doubleTapFeedbackSideRight == isRight) {
                                doubleTapDeltaSec + if (isRight) 10 else -10
                            } else {
                                if (isRight) 10 else -10
                            }
                            doubleTapFeedbackSideRight = isRight
                            doubleTapNonce++
                        }
                    )
                }
        ) {
            if (useEmbedFallback && !embedWebViewError) {
                BeyondEmbedFallbackPlayer(
                    videoId = currentVideo.videoId,
                    isFullscreen = isFullscreen,
                    onBack = onBack,
                    onToggleFullscreen = { isFullscreen = !isFullscreen },
                    onEmbedError = {
                        embedWebViewError = true
                        playerErrorText = videoStrings.errNetwork
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            player = exoPlayer
                        }
                    },
                    update = { pv ->
                        if (pv.player !== exoPlayer) {
                            pv.player = exoPlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Double tap feedback badge
            if (!useEmbedFallback && doubleTapFeedbackSideRight != null) {
                val isRight = doubleTapFeedbackSideRight == true
                Box(
                    modifier = Modifier
                        .align(if (isRight) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 28.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (isRight) "+${doubleTapDeltaSec}s" else "${doubleTapDeltaSec}s",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Buffering / Extracting overlay
            if (!useEmbedFallback && (isLoadingMetadata || isBuffering || isRefreshingExpiredStream) && playerErrorText == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (isLoadingMetadata) 0.72f else 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    BeyondWaveLoader(
                        subtitle = if (isRefreshingExpiredStream) videoStrings.refreshingStreamLabel else videoStrings.loadingStreamLabel,
                        tint = Color.White,
                        subtitleColor = Color.White.copy(alpha = 0.75f)
                    )
                }
            }

            // Playability / Network Error State inside viewport
            if (playerErrorText != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xE60B0D14))
                        .padding(20.dp)
                        .testTag("beyond_video_error_view"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = playerErrorText.orEmpty(),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                forceRefreshExtraction = true
                                expiredRefreshAttempts = 0
                                useEmbedFallback = false
                                embedWebViewError = false
                                extractionNonce++
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            )
                        ) {
                            Text(videoStrings.retryAction, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onBack) {
                            Text(appStrings.closeAction, color = Color.White)
                        }
                    }
                }
            }

            // Transport & Controls Overlay
            androidx.compose.animation.AnimatedVisibility(
                visible = !useEmbedFallback && controlsVisible && playerErrorText == null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f))
                        .then(if (isFullscreen) Modifier.displayCutoutPadding() else Modifier)
                ) {
                    // Top Bar: Back + Beyond Badge + Title + Quality/Speed/Audio/CC
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xCC000000), Color.Transparent)
                                )
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (isFullscreen) isFullscreen = false else onBack()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("beyond_watch_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = appStrings.backLabel,
                                tint = Color.White
                            )
                        }
                        Text(
                            text = displayTitle,
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        // Quality / Audio / CC / Speed compact icon triggers
                        IconButton(
                            onClick = { activeMenu = VideoMenuSheet.SUBTITLES },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("beyond_watch_cc_button")
                        ) {
                            Icon(
                                imageVector = if (selectedSubtitleIdx >= 0) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                                contentDescription = videoStrings.subtitlesLabel,
                                tint = if (selectedSubtitleIdx >= 0) Color.White else Color.White.copy(alpha = 0.72f)
                            )
                        }
                        IconButton(
                            onClick = { activeMenu = VideoMenuSheet.QUALITY },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("beyond_watch_quality_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HighQuality,
                                contentDescription = videoStrings.qualityLabel,
                                tint = Color.White
                            )
                        }
                    }

                    // Center Transport: -10s | Play/Pause | +10s
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { seekByDelta(-10_000L) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.6f))
                                .testTag("beyond_player_rewind_10")
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White)
                        }

                        IconButton(
                            onClick = {
                                if (!isPlayerReleasedRef.get()) {
                                    runCatching {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .testTag("beyond_player_play_pause")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) appStrings.pausedLabel else appStrings.playLabel,
                                tint = Color.Black,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        IconButton(
                            onClick = { seekByDelta(10_000L) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.6f))
                                .testTag("beyond_player_forward_10")
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White)
                        }
                    }

                    // Bottom Scrubber Bar + Speed + Audio + Fullscreen
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color(0xCC000000))
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        val displayPosMs = if (isScrubbing) scrubPositionMs else currentPositionMs
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${formatTimeMs(displayPosMs)} / ${formatTimeMs(durationMs)}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Slider(
                                value = if (durationMs > 0L) (displayPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                                onValueChange = { frac ->
                                    if (durationMs > 0L) {
                                        isScrubbing = true
                                        scrubPositionMs = (frac * durationMs).toLong()
                                    }
                                },
                                onValueChangeFinished = {
                                    if (!isPlayerReleasedRef.get() && durationMs > 0L) {
                                        runCatching { exoPlayer.seekTo(scrubPositionMs) }
                                        currentPositionMs = scrubPositionMs
                                        resumePositionMs = scrubPositionMs
                                    }
                                    isScrubbing = false
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF262A35))
                                    .clickable { activeMenu = VideoMenuSheet.SPEED }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("beyond_player_speed_pill")
                            ) {
                                val spText = if (playbackSpeed % 1f == 0f) "${playbackSpeed.toInt()}x" else "${playbackSpeed}x"
                                Text(spText, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            if ((watchDetails?.audioOnlyStreams?.size ?: 0) > 1 || currentTracks.groups.count { it.type == C.TRACK_TYPE_AUDIO } > 1) {
                                IconButton(
                                    onClick = { activeMenu = VideoMenuSheet.AUDIO },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = videoStrings.audioLabel, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(
                                onClick = { isFullscreen = !isFullscreen },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("beyond_watch_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = if (isFullscreen) videoStrings.exitFullscreenCd else videoStrings.fullscreenCd,
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Full-Page Scrollable Watch Body (Title, Channel, Description, Match Clips / Related Videos, Real Comments)
        if (!isFullscreen) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("beyond_watch_scroll_feed"),
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Metadata, Channel & Expandable Description
                item(key = "watch_header_info", contentType = "header_info") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ScoreCenterColors.CardBg)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = displayTitle,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 22.sp
                        )

                        val statsLine = listOfNotNull(
                            matchTitle?.takeIf { it.isNotBlank() },
                            watchDetails?.viewCountText?.takeIf { it.isNotBlank() },
                            watchDetails?.publishedText?.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (statsLine.isNotBlank()) {
                            Text(
                                text = statsLine,
                                color = ScoreCenterColors.TextMuted,
                                fontSize = 12.sp
                            )
                        }

                        // Channel Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val chAvatar = rememberBoundedImageRequest(
                                url = watchDetails?.channelAvatarUrl ?: currentVideo.channelAvatarUrl,
                                widthPx = 96,
                                heightPx = 96,
                                crossfadeMs = 0
                            )
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF232631)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (chAvatar != null) {
                                    AsyncImage(
                                        model = chAvatar,
                                        contentDescription = displayChannel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = displayChannel.take(1).uppercase(),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayChannel.ifBlank { "Beyond" },
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subCount = watchDetails?.subscriberCountText.orEmpty()
                                if (subCount.isNotBlank()) {
                                    Text(
                                        text = subCount,
                                        color = ScoreCenterColors.TextMuted,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                            val likeText = watchDetails?.likeCountText.orEmpty()
                            if (likeText.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xFF1F2430))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Rounded.ThumbUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Text(likeText, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Reactions Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            reactionCounts.keys.forEach { emoji ->
                                val count = reactionCounts[emoji] ?: 0
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xFF1A1E29))
                                        .border(1.dp, ScoreCenterColors.Divider, RoundedCornerShape(18.dp))
                                        .clickable { reactionCounts[emoji] = count + 1 }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(emoji, fontSize = 14.sp)
                                    if (count > 0) {
                                        Text("$count", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        val desc = watchDetails?.description?.trim().orEmpty()
                        if (desc.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF141822))
                                    .clickable { descriptionExpanded = !descriptionExpanded }
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = videoStrings.descriptionTitle,
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = if (descriptionExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (descriptionExpanded) videoStrings.showLessAction else videoStrings.showMoreAction,
                                        tint = ScoreCenterColors.TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = desc,
                                    color = Color(0xFFD1D5DB),
                                    fontSize = 12.5.sp,
                                    maxLines = if (descriptionExpanded) 25 else 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }

                // 2. Quick Section Switcher Bar (Clips / Related & Comments)
                item(key = "watch_tab_switcher", contentType = "tab_switcher") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ScoreCenterColors.CardBg)
                    ) {
                        val clipsCount = if (matchClips.isNotEmpty()) matchClips.size else relatedVideos.size
                        val tab0Label = if (matchClips.isNotEmpty()) {
                            "${videoStrings.matchClipsHeader} ($clipsCount)"
                        } else {
                            "${videoStrings.relatedVideosHeader} ($clipsCount)"
                        }
                        val tab1Label = if (commentsCountText.isNotBlank()) {
                            "${videoStrings.commentsHeader} ($commentsCountText)"
                        } else {
                            "${videoStrings.commentsHeader} (${allComments.size})"
                        }
                        listOf(0 to tab0Label, 1 to tab1Label).forEach { (idx, label) ->
                            val selected = selectedFeedTab == idx
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clickable { selectedFeedTab = idx }
                                    .padding(top = 10.dp)
                                    .testTag(if (idx == 0) "beyond_player_tab_clips" else "beyond_player_tab_comments"),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.White else ScoreCenterColors.TextMuted,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(if (selected) Color.White else ScoreCenterColors.Divider)
                                )
                            }
                        }
                    }
                }

                // 3. Match Clips (when launched from a football fixture)
                if (selectedFeedTab == 0 && matchClips.isNotEmpty()) {
                    items(
                        items = matchClips,
                        key = { "clip_${it.id}" },
                        contentType = { "match_clip" }
                    ) { itemClip ->
                        val isActive = itemClip.id == activeClipId || itemClip.youtubeVideoId == currentVideo.videoId
                        MatchClipWatchRow(
                            clip = itemClip,
                            isActive = isActive,
                            isPlaying = isPlaying,
                            onClick = {
                                if (onSelectMatchClip != null) {
                                    onSelectMatchClip(itemClip)
                                } else {
                                    val nextId = itemClip.youtubeVideoId ?: BeyondVideoRepository.extractVideoId(itemClip.videoUrl)
                                    if (!nextId.isNullOrBlank()) {
                                        resumePositionMs = 0L
                                        currentVideo = BeyondVideoItem(
                                            videoId = nextId,
                                            title = itemClip.title,
                                            channelName = matchTitle ?: currentVideo.channelName,
                                            thumbnailUrl = itemClip.thumbnailUrl.orEmpty(),
                                            durationLabel = itemClip.durationLabel.orEmpty()
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }

                // 4. Related Videos Section (visible on Clips/Related tab AND below comments or on main scroll!)
                if (selectedFeedTab == 0 && relatedVideos.isNotEmpty()) {
                    if (matchClips.isNotEmpty()) {
                        item(key = "related_videos_subheader", contentType = "section_header") {
                            Text(
                                text = videoStrings.relatedVideosHeader,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                    }
                    items(
                        items = relatedVideos,
                        key = { "related_${it.videoId}" },
                        contentType = { "related_video" }
                    ) { related ->
                        BeyondVideoSearchResultCard(
                            video = related,
                            isActive = related.videoId == currentVideo.videoId,
                            onClick = {
                                resumePositionMs = 0L
                                currentVideo = related
                            },
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }

                // 5. Real Video Comments Section (shown continuously when selectedFeedTab == 1 OR right after clips/related!)
                item(key = "comments_section_header", contentType = "section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("video_comments_section"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (commentsCountText.isNotBlank()) {
                                "${videoStrings.commentsHeader} ($commentsCountText)"
                            } else {
                                "${videoStrings.commentsHeader} (${allComments.size})"
                            },
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isLoadingComments) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }

                // Comment Compose Box
                item(key = "comment_compose_box", contentType = "comment_input") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = commentDraft,
                            onValueChange = { commentDraft = it },
                            placeholder = { Text(videoStrings.writeCommentPlaceholder, fontSize = 13.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = ScoreCenterColors.Divider
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("beyond_player_comment_input")
                        )
                        Button(
                            onClick = {
                                val trimmed = commentDraft.trim()
                                if (trimmed.isNotEmpty()) {
                                    localPostedComments.add(
                                        0,
                                        VideoCommentItem(
                                            id = "local_${System.currentTimeMillis()}",
                                            authorName = appStrings.memberFallbackName,
                                            text = trimmed,
                                            publishedText = formatTimeMs(currentPositionMs),
                                            isLocalComment = true
                                        )
                                    )
                                    commentDraft = ""
                                }
                            },
                            enabled = commentDraft.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("beyond_player_comment_post")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = videoStrings.sendCommentAction,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (commentsDisabled && allComments.isEmpty()) {
                    item(key = "comments_disabled_msg", contentType = "empty_comments") {
                        Text(
                            text = videoStrings.commentsDisabledMsg,
                            color = ScoreCenterColors.TextMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp, horizontal = 16.dp)
                        )
                    }
                } else if (!isLoadingComments && allComments.isEmpty()) {
                    item(key = "comments_empty_msg", contentType = "empty_comments") {
                        Text(
                            text = videoStrings.noCommentsYetMsg,
                            color = ScoreCenterColors.TextMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp, horizontal = 16.dp)
                        )
                    }
                } else {
                    items(
                        items = allComments,
                        key = { "cmt_${it.id}" },
                        contentType = { "video_comment" }
                    ) { comment ->
                        VideoCommentRow(
                            comment = comment,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                    if (!commentsContinuation.isNullOrBlank()) {
                        item(key = "comments_load_more", contentType = "load_more") {
                            OutlinedButton(
                                onClick = {
                                    val token = commentsContinuation ?: return@OutlinedButton
                                    if (!isLoadingComments) {
                                        isLoadingComments = true
                                        coroutineScope.launch {
                                            val page = try {
                                                videoRepository.loadVideoComments(currentVideo.videoId, token)
                                            } catch (_: Throwable) {
                                                null
                                            }
                                            if (page != null) {
                                                val existingIds = extractedComments.map { it.id }.toHashSet()
                                                extractedComments.addAll(page.comments.filter { it.id !in existingIds })
                                                commentsContinuation = page.continuationToken
                                            }
                                            isLoadingComments = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("video_load_more_comments_button")
                            ) {
                                Text(videoStrings.loadMoreCommentsAction, color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // When user tapped Comments tab first, still render Related Videos below comments for uninterrupted scroll!
                if (selectedFeedTab == 1 && relatedVideos.isNotEmpty()) {
                    item(key = "related_after_comments_hdr", contentType = "section_header") {
                        Text(
                            text = videoStrings.relatedVideosHeader,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    items(
                        items = relatedVideos,
                        key = { "rel_btm_${it.videoId}" },
                        contentType = { "related_video" }
                    ) { related ->
                        BeyondVideoSearchResultCard(
                            video = related,
                            isActive = related.videoId == currentVideo.videoId,
                            onClick = {
                                resumePositionMs = 0L
                                currentVideo = related
                            },
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }
            }
        }
    }

    // Track & Speed Option Dialogs
    when (activeMenu) {
        VideoMenuSheet.SPEED -> {
            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
            AlertDialog(
                onDismissRequest = { activeMenu = VideoMenuSheet.NONE },
                containerColor = ScoreCenterColors.CardBg,
                title = { Text(videoStrings.speedLabel, color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        speeds.forEach { spd ->
                            val selected = spd == playbackSpeed
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Color(0xFF262A35) else Color.Transparent)
                                    .clickable {
                                        playbackSpeed = spd
                                        if (!isPlayerReleasedRef.get()) {
                                            runCatching { exoPlayer.setPlaybackSpeed(spd) }
                                        }
                                        activeMenu = VideoMenuSheet.NONE
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (spd % 1f == 0f) "${spd.toInt()}x" else "${spd}x", color = Color.White)
                                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeMenu = VideoMenuSheet.NONE }) {
                        Text(appStrings.closeAction, color = Color.White)
                    }
                }
            )
        }
        VideoMenuSheet.QUALITY -> {
            val heights = remember(watchDetails) {
                val collected = (watchDetails?.videoOnlyStreams.orEmpty() + watchDetails?.muxedStreams.orEmpty())
                    .mapNotNull { it.height.takeIf { h -> h > 0 } }
                    .distinct()
                    .sortedDescending()
                if (collected.isEmpty()) listOf(1080, 720, 480, 360) else collected
            }
            AlertDialog(
                onDismissRequest = { activeMenu = VideoMenuSheet.NONE },
                containerColor = ScoreCenterColors.CardBg,
                title = { Text(videoStrings.qualityLabel, color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val options: List<Int?> = listOf(null) + heights
                        options.forEach { h ->
                            val selected = preferredQualityHeight == h
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Color(0xFF262A35) else Color.Transparent)
                                    .clickable {
                                        resumePositionMs = runCatching { exoPlayer.currentPosition }.getOrDefault(currentPositionMs)
                                        preferredQualityHeight = h
                                        if (h != null && selectedSource is SelectedPlayableStream.Hls && !isPlayerReleasedRef.get()) {
                                            runCatching {
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setMaxVideoSize(Int.MAX_VALUE, h)
                                                    .build()
                                            }
                                        }
                                        activeMenu = VideoMenuSheet.NONE
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (h == null) videoStrings.autoLabel else "${h}p", color = Color.White)
                                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeMenu = VideoMenuSheet.NONE }) {
                        Text(appStrings.closeAction, color = Color.White)
                    }
                }
            )
        }
        VideoMenuSheet.SUBTITLES -> {
            val subs = watchDetails?.subtitles.orEmpty()
            AlertDialog(
                onDismissRequest = { activeMenu = VideoMenuSheet.NONE },
                containerColor = ScoreCenterColors.CardBg,
                title = { Text(videoStrings.subtitlesLabel, color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selectedSubtitleIdx == -1) Color(0xFF262A35) else Color.Transparent)
                                .clickable {
                                    selectedSubtitleIdx = -1
                                    if (!isPlayerReleasedRef.get()) {
                                        runCatching {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                        }
                                    }
                                    activeMenu = VideoMenuSheet.NONE
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(videoStrings.offLabel, color = Color.White)
                            if (selectedSubtitleIdx == -1) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        subs.forEachIndexed { idx, sub ->
                            val selected = selectedSubtitleIdx == idx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Color(0xFF262A35) else Color.Transparent)
                                    .clickable {
                                        resumePositionMs = runCatching { exoPlayer.currentPosition }.getOrDefault(currentPositionMs)
                                        selectedSubtitleIdx = idx
                                        if (!isPlayerReleasedRef.get()) {
                                            runCatching {
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .build()
                                            }
                                        }
                                        activeMenu = VideoMenuSheet.NONE
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(sub.languageName, color = Color.White)
                                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeMenu = VideoMenuSheet.NONE }) {
                        Text(appStrings.closeAction, color = Color.White)
                    }
                }
            )
        }
        VideoMenuSheet.AUDIO -> {
            val languages = remember(watchDetails) {
                watchDetails?.audioOnlyStreams.orEmpty()
                    .mapNotNull { stream ->
                        stream.audioLanguage?.let { code ->
                            code to (stream.audioDisplayName ?: code.uppercase(Locale.US))
                        }
                    }
                    .distinctBy { it.first }
            }
            AlertDialog(
                onDismissRequest = { activeMenu = VideoMenuSheet.NONE },
                containerColor = ScoreCenterColors.CardBg,
                title = { Text(videoStrings.audioLabel, color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val list = listOf(null to videoStrings.defaultAudioLabel) + languages
                        list.forEach { (code, name) ->
                            val selected = preferredAudioLanguage == code
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Color(0xFF262A35) else Color.Transparent)
                                    .clickable {
                                        resumePositionMs = runCatching { exoPlayer.currentPosition }.getOrDefault(currentPositionMs)
                                        preferredAudioLanguage = code
                                        activeMenu = VideoMenuSheet.NONE
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(name, color = Color.White)
                                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeMenu = VideoMenuSheet.NONE }) {
                        Text(appStrings.closeAction, color = Color.White)
                    }
                }
            )
        }
        VideoMenuSheet.NONE -> Unit
    }
}

@Composable
private fun MatchClipWatchRow(
    clip: MatchHighlightClip,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbReq = rememberBoundedImageRequest(
        url = clip.thumbnailUrl,
        widthPx = 320,
        heightPx = 180
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) Color(0xFF232631) else ScoreCenterColors.CardBg)
            .border(
                width = if (isActive) 1.dp else 0.5.dp,
                color = if (isActive) Color.White.copy(alpha = 0.5f) else ScoreCenterColors.Divider,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
            .testTag("beyond_player_clip_item_${clip.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(60.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF10131C)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbReq != null) {
                AsyncImage(
                    model = thumbReq,
                    contentDescription = clip.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isActive && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = clip.title,
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOfNotNull(
                clip.minute?.takeIf { it.isNotBlank() },
                clip.durationLabel?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.5.sp
                )
            }
        }
    }
}

@Composable
private fun VideoCommentRow(
    comment: VideoCommentItem,
    modifier: Modifier = Modifier
) {
    val avatarReq = rememberBoundedImageRequest(
        url = comment.authorAvatarUrl,
        widthPx = 72,
        heightPx = 72,
        crossfadeMs = 0
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ScoreCenterColors.CardBg)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0xFF232631)),
            contentAlignment = Alignment.Center
        ) {
            if (avatarReq != null) {
                AsyncImage(
                    model = avatarReq,
                    contentDescription = comment.authorName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = comment.authorName.take(1).uppercase(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = comment.authorName,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (comment.publishedText.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = comment.publishedText,
                        color = ScoreCenterColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
            Text(
                text = comment.text,
                color = Color(0xFFE5E7EB),
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            if (comment.likeCountText.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ThumbUp,
                        contentDescription = null,
                        tint = ScoreCenterColors.TextMuted,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = comment.likeCountText,
                        color = ScoreCenterColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun buildNativeMediaSource(
    selected: SelectedPlayableStream,
    details: VideoWatchDetails?,
    selectedSubtitleIndex: Int,
    dataSourceFactory: DefaultDataSource.Factory
): MediaSource? {
    val subTrack = details?.subtitles?.getOrNull(selectedSubtitleIndex)
    val subSource: MediaSource? = subTrack?.let { sub ->
        val config = ExoMediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.vttUrl))
            .setMimeType(MimeTypes.TEXT_VTT)
            .setLanguage(sub.languageCode)
            .setLabel(sub.languageName)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        SingleSampleMediaSource.Factory(dataSourceFactory).createMediaSource(config, C.TIME_UNSET)
    }

    val coreSource: MediaSource = when (selected) {
        is SelectedPlayableStream.Hls -> {
            val item = ExoMediaItem.Builder()
                .setUri(Uri.parse(selected.manifestUrl))
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .build()
            HlsMediaSource.Factory(dataSourceFactory).createMediaSource(item)
        }
        is SelectedPlayableStream.Muxed -> {
            ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(ExoMediaItem.fromUri(Uri.parse(selected.stream.url)))
        }
        is SelectedPlayableStream.AdaptiveMerged -> {
            val vSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(ExoMediaItem.fromUri(Uri.parse(selected.video.url)))
            val aSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(ExoMediaItem.fromUri(Uri.parse(selected.audio.url)))
            MergingMediaSource(vSource, aSource)
        }
    }

    return if (subSource != null) {
        MergingMediaSource(coreSource, subSource)
    } else {
        coreSource
    }
}

private fun mapResolutionErrorToMessage(
    err: VideoResolutionError,
    strings: BeyondVideoStrings
): String = when (err) {
    is VideoResolutionError.PrivateVideo -> strings.errPrivate
    is VideoResolutionError.AgeRestricted -> strings.errAgeRestricted
    is VideoResolutionError.RegionRestricted -> strings.errRegionRestricted
    is VideoResolutionError.RateLimited -> strings.errRateLimited
    is VideoResolutionError.NetworkError -> strings.errNetwork
    is VideoResolutionError.Unavailable -> strings.errUnavailable
}

private fun formatTimeMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

private tailrec fun Context.findWatchActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findWatchActivity()
    else -> null
}

internal fun buildEmbedFallbackUrl(videoId: String): String {
    val cleanId = videoId.trim()
    return "https://www.youtube-nocookie.com/embed/$cleanId?autoplay=1&playsinline=1&rel=0&modestbranding=1&iv_load_policy=3"
}

internal fun shouldUseEmbedPlayerFallback(
    videoId: String,
    playabilityError: VideoResolutionError?,
    isLoadingMetadata: Boolean,
    selectedSource: SelectedPlayableStream?,
    playerErrorText: String?
): Boolean {
    if (videoId.isBlank()) return false
    if (playabilityError is VideoResolutionError.PrivateVideo) return false
    if (playabilityError != null) return true
    if (!isLoadingMetadata && selectedSource == null) return true
    if (playerErrorText != null) return true
    return false
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BeyondEmbedFallbackPlayer(
    videoId: String,
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEmbedError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val embedUrl = remember(videoId) { buildEmbedFallbackUrl(videoId) }
    val headers = remember { mapOf("Referer" to "https://www.youtube-nocookie.com/") }
    Box(
        modifier = modifier
            .background(Color.Black)
            .testTag("beyond_video_embed_fallback")
    ) {
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            AndroidView(
                factory = { ctx ->
                    runCatching {
                        WebView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.BLACK)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        onEmbedError()
                                    }
                                }
                            }
                            loadUrl(embedUrl, headers)
                        }
                    }.getOrElse {
                        FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                        }
                    }
                },
                update = { view ->
                    if (view is WebView && view.url != embedUrl) {
                        view.loadUrl(embedUrl, headers)
                    }
                },
                onRelease = { view ->
                    if (view is WebView) {
                        runCatching {
                            view.stopLoading()
                            view.loadUrl("about:blank")
                            view.destroy()
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = "Fullscreen",
                    tint = Color.White
                )
            }
        }
    }
}
