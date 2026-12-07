package com.example.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.MainActivity
import com.example.R
import com.example.data.download.DownloadForegroundService
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class PlaybackMediaCommand {
    PLAY_PAUSE,
    SEEK_BACK,
    SEEK_FORWARD,
    STOP
}

data class ActivePlaybackMetadata(
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val isPlaying: Boolean,
    val isLive: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val route: String
)

class BeyondMediaPlaybackService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)

    private var mediaSession: MediaSession? = null
    private var artworkJob: Job? = null
    private var currentArtworkUrl: String? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var lastMetadata: ActivePlaybackMetadata? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        mediaSession = runCatching {
            MediaSession(this, "BeyondMediaSession").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        val meta = lastMetadata
                        if (meta != null && !meta.isPlaying) {
                            _commands.tryEmit(PlaybackMediaCommand.PLAY_PAUSE)
                        }
                    }

                    override fun onPause() {
                        val meta = lastMetadata
                        if (meta != null && meta.isPlaying) {
                            _commands.tryEmit(PlaybackMediaCommand.PLAY_PAUSE)
                        }
                    }

                    override fun onFastForward() {
                        _commands.tryEmit(PlaybackMediaCommand.SEEK_FORWARD)
                    }

                    override fun onRewind() {
                        _commands.tryEmit(PlaybackMediaCommand.SEEK_BACK)
                    }

                    override fun onStop() {
                        _commands.tryEmit(PlaybackMediaCommand.STOP)
                        stopForegroundCleanly()
                    }
                })
                isActive = true
            }
        }.getOrNull()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                _commands.tryEmit(PlaybackMediaCommand.PLAY_PAUSE)
                return START_NOT_STICKY
            }
            ACTION_SEEK_BACK -> {
                _commands.tryEmit(PlaybackMediaCommand.SEEK_BACK)
                return START_NOT_STICKY
            }
            ACTION_SEEK_FORWARD -> {
                _commands.tryEmit(PlaybackMediaCommand.SEEK_FORWARD)
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                _commands.tryEmit(PlaybackMediaCommand.STOP)
                stopForegroundCleanly()
                return START_NOT_STICKY
            }
        }

        val meta = ActivePlaybackMetadata(
            title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "Beyond",
            subtitle = intent?.getStringExtra(EXTRA_SUBTITLE).orEmpty(),
            artworkUrl = intent?.getStringExtra(EXTRA_ARTWORK_URL)?.takeIf { it.isNotBlank() },
            isPlaying = intent?.getBooleanExtra(EXTRA_IS_PLAYING, true) ?: true,
            isLive = intent?.getBooleanExtra(EXTRA_IS_LIVE, false) ?: false,
            positionMs = intent?.getLongExtra(EXTRA_POSITION_MS, 0L) ?: 0L,
            durationMs = intent?.getLongExtra(EXTRA_DURATION_MS, 0L) ?: 0L,
            route = intent?.getStringExtra(EXTRA_ROUTE) ?: "home"
        )
        lastMetadata = meta
        syncMediaSession(meta, cachedArtworkBitmap)

        val notification = buildMediaNotification(meta, cachedArtworkBitmap)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrDefault(false)

        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }

        val artUrl = meta.artworkUrl
        if (!artUrl.isNullOrBlank() && artUrl != currentArtworkUrl) {
            currentArtworkUrl = artUrl
            artworkJob?.cancel()
            artworkJob = serviceScope.launch(Dispatchers.IO) {
                val bmp = loadArtworkBitmap(applicationContext, artUrl)
                if (bmp != null && lastMetadata?.artworkUrl == artUrl) {
                    cachedArtworkBitmap = bmp
                    lastMetadata?.let { latest ->
                        syncMediaSession(latest, bmp)
                        val updatedNotif = buildMediaNotification(latest, bmp)
                        runCatching {
                            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                            nm?.notify(NOTIFICATION_ID, updatedNotif)
                        }
                    }
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun syncMediaSession(meta: ActivePlaybackMetadata, artwork: Bitmap?) {
        val session = mediaSession ?: return
        runCatching {
            val mdBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, meta.title)
                .putString(
                    MediaMetadata.METADATA_KEY_ARTIST,
                    meta.subtitle.ifBlank { if (meta.isLive) "Live TV" else "Beyond" }
                )
            if (!meta.isLive && meta.durationMs > 0L) {
                mdBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, meta.durationMs)
            }
            val artToUse = artwork ?: fallbackArtworkBitmap()
            if (artToUse != null) {
                mdBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artToUse)
            }
            session.setMetadata(mdBuilder.build())

            val actions = PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_STOP or
                if (!meta.isLive) {
                    PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
                } else {
                    0L
                }
            val pbState = PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    if (meta.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    if (meta.isLive) PlaybackState.PLAYBACK_POSITION_UNKNOWN else meta.positionMs,
                    if (meta.isPlaying) 1.0f else 0f
                )
                .build()
            session.setPlaybackState(pbState)
            session.isActive = true
        }
    }

    private fun fallbackArtworkBitmap(): Bitmap? {
        return runCatching {
            BitmapFactory.decodeResource(resources, R.drawable.beyond_logo_icon)
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun buildMediaNotification(
        meta: ActivePlaybackMetadata,
        artwork: Bitmap?
    ): Notification {
        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DownloadForegroundService.EXTRA_START_ROUTE, meta.route)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            710,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseAction = Notification.Action.Builder(
            if (meta.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (meta.isPlaying) "Pause" else "Play",
            servicePendingIntent(this, ACTION_PLAY_PAUSE, 711)
        ).build()

        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            servicePendingIntent(this, ACTION_STOP, 712)
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        builder.setSmallIcon(R.drawable.beyond_logo_icon)
            .setContentTitle(meta.title)
            .setContentText(meta.subtitle.ifBlank { if (meta.isLive) "Live Stream" else "Now Playing" })
            .setOngoing(meta.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentPi)
            .setLargeIcon(artwork ?: fallbackArtworkBitmap())

        if (!meta.isLive) {
            val rewindAction = Notification.Action.Builder(
                android.R.drawable.ic_media_rew,
                "-10s",
                servicePendingIntent(this, ACTION_SEEK_BACK, 713)
            ).build()
            val forwardAction = Notification.Action.Builder(
                android.R.drawable.ic_media_ff,
                "+10s",
                servicePendingIntent(this, ACTION_SEEK_FORWARD, 714)
            ).build()
            builder.addAction(rewindAction)
            builder.addAction(playPauseAction)
            builder.addAction(forwardAction)
            builder.addAction(stopAction)
        } else {
            builder.addAction(playPauseAction)
            builder.addAction(stopAction)
        }

        val mediaStyle = Notification.MediaStyle()
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }
        if (!meta.isLive) {
            mediaStyle.setShowActionsInCompactView(0, 1, 2)
        } else {
            mediaStyle.setShowActionsInCompactView(0, 1)
        }
        builder.setStyle(mediaStyle)

        return builder.build()
    }

    private fun stopForegroundCleanly() {
        artworkJob?.cancel()
        runCatching { mediaSession?.isActive = false }
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        lastMetadata = null
        stopSelf()
    }

    override fun onDestroy() {
        artworkJob?.cancel()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "beyond_media_playback"
        const val NOTIFICATION_ID = 4201

        const val ACTION_START_OR_UPDATE = "com.example.player.ACTION_START_OR_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.player.ACTION_PLAY_PAUSE"
        const val ACTION_SEEK_BACK = "com.example.player.ACTION_SEEK_BACK"
        const val ACTION_SEEK_FORWARD = "com.example.player.ACTION_SEEK_FORWARD"
        const val ACTION_STOP = "com.example.player.ACTION_STOP"

        private const val EXTRA_TITLE = "extra_media_title"
        private const val EXTRA_SUBTITLE = "extra_media_subtitle"
        private const val EXTRA_ARTWORK_URL = "extra_media_artwork_url"
        private const val EXTRA_IS_PLAYING = "extra_media_is_playing"
        private const val EXTRA_IS_LIVE = "extra_media_is_live"
        private const val EXTRA_POSITION_MS = "extra_media_pos_ms"
        private const val EXTRA_DURATION_MS = "extra_media_dur_ms"
        private const val EXTRA_ROUTE = "extra_media_route"

        private val _commands = MutableSharedFlow<PlaybackMediaCommand>(extraBufferCapacity = 16)
        val commands: SharedFlow<PlaybackMediaCommand> = _commands.asSharedFlow()

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Media Playback Controls",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows playback controls while watching movies, shows, anime, or live TV"
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun startOrUpdate(
            context: Context,
            title: String,
            subtitle: String = "",
            artworkUrl: String? = null,
            isPlaying: Boolean = true,
            isLive: Boolean = false,
            positionMs: Long = 0L,
            durationMs: Long = 0L,
            route: String = if (isLive) "live" else "home"
        ) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            runCatching {
                val appCtx = context.applicationContext
                ensureChannel(appCtx)
                val intent = Intent(appCtx, BeyondMediaPlaybackService::class.java).apply {
                    action = ACTION_START_OR_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                    putExtra(EXTRA_ARTWORK_URL, artworkUrl.orEmpty())
                    putExtra(EXTRA_IS_PLAYING, isPlaying)
                    putExtra(EXTRA_IS_LIVE, isLive)
                    putExtra(EXTRA_POSITION_MS, positionMs)
                    putExtra(EXTRA_DURATION_MS, durationMs)
                    putExtra(EXTRA_ROUTE, route)
                }
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }

        fun stop(context: Context) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            runCatching {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, BeyondMediaPlaybackService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.stopService(Intent(appCtx, BeyondMediaPlaybackService::class.java))
                runCatching {
                    val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.cancel(NOTIFICATION_ID)
                }
            }
        }

        private fun servicePendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, BeyondMediaPlaybackService::class.java).apply {
                this.action = action
            }
            return PendingIntent.getService(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private suspend fun loadArtworkBitmap(context: Context, url: String): Bitmap? {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return null
            return withTimeoutOrNull(2500L) {
                runCatching {
                    val loader = Coil.imageLoader(context.applicationContext)
                    val req = ImageRequest.Builder(context)
                        .data(url)
                        .size(256, 256)
                        .allowHardware(false)
                        .build()
                    val res = loader.execute(req)
                    if (res is SuccessResult) (res.drawable as? BitmapDrawable)?.bitmap else null
                }.getOrNull()
            }
        }
    }
}
