package com.example.data.download

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)

        val isCancelAction = intent?.action == ACTION_CANCEL_ALL
        val initialTitle = when {
            isCancelAction -> "Canceling downloads..."
            else -> intent?.getStringExtra(EXTRA_TITLE) ?: "Preparing download..."
        }
        val initialPercent = if (isCancelAction) 0 else (intent?.getIntExtra(EXTRA_PERCENT, 0) ?: 0)
        val initialSubtitle = when {
            isCancelAction -> "Stopping active transfers..."
            else -> intent?.getStringExtra(EXTRA_SUBTITLE) ?: "Downloading in background..."
        }

        val initialNotification = buildProgressNotification(
            context = this,
            title = initialTitle,
            subtitle = initialSubtitle,
            percent = initialPercent,
            indeterminate = initialPercent <= 0
        )

        val startedForeground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    initialNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotification)
            }
            true
        }.getOrDefault(false)

        if (!startedForeground) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (isCancelAction) {
            runCatching {
                val db = AppDatabase.getInstance(applicationContext)
                val mgr = RealDownloadManager.getInstance(applicationContext, db.downloadDao())
                mgr.cancelAllActiveDownloads()
            }
            stopForegroundCleanly()
            return START_NOT_STICKY
        }

        if (intent == null) {
            acquireTransferLocks()
            serviceScope.launch {
                val resumed = runCatching {
                    val db = AppDatabase.getInstance(applicationContext)
                    val mgr = RealDownloadManager.getInstance(applicationContext, db.downloadDao())
                    mgr.resumeInterruptedDownloads()
                }.getOrDefault(0)
                if (resumed <= 0) {
                    stopForegroundCleanly()
                } else {
                    observeDownloads()
                }
            }
            return START_REDELIVER_INTENT
        }

        acquireTransferLocks()
        observeDownloads()
        return START_REDELIVER_INTENT
    }

    private fun acquireTransferLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Beyond:DownloadWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4L * 60L * 60L * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "Beyond:DownloadWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseTransferLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun observeDownloads() {
        if (observerJob?.isActive == true) return
        val db = AppDatabase.getInstance(applicationContext)
        val mgr = RealDownloadManager.getInstance(applicationContext, db.downloadDao())
        observerJob = serviceScope.launch {
            mgr.activeNotificationsState.collect { state ->
                if (state.activeCount == 0) {
                    if (state.lastCompletedTitle != null) {
                        postCompletedNotification(applicationContext, state.lastCompletedTitle)
                    }
                    stopForegroundCleanly()
                } else {
                    val notif = buildProgressNotification(
                        context = applicationContext,
                        title = if (state.activeCount == 1) {
                            "Downloading ${state.primaryTitle}"
                        } else {
                            "Downloading ${state.activeCount} items · ${state.primaryTitle}"
                        },
                        subtitle = state.subtitle,
                        percent = state.overallPercent,
                        indeterminate = state.overallPercent <= 0
                    )
                    safeNotify(applicationContext, NOTIFICATION_ID, notif)
                }
            }
        }
    }

    private fun stopForegroundCleanly() {
        observerJob?.cancel()
        observerJob = null
        releaseTransferLocks()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        releaseTransferLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "beyond_downloads_channel"
        const val NOTIFICATION_ID = 4101
        private const val COMPLETED_NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.action.START_DOWNLOAD_SERVICE"
        const val ACTION_CANCEL_ALL = "com.example.action.CANCEL_ALL_DOWNLOADS"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_PERCENT = "extra_percent"
        const val EXTRA_START_ROUTE = "extra_start_route"

        fun startOrUpdate(
            context: Context,
            title: String,
            subtitle: String = "Downloading in background...",
            percent: Int = 0
        ) {
            try {
                val appCtx = context.applicationContext
                ensureChannel(appCtx)
                val intent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                    putExtra(EXTRA_PERCENT, percent)
                }
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (_: Throwable) {
                // Safe fallback in environments restricting background FGS starts (e.g., Robolectric)
            }
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Beyond Downloads",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows background movie & episode download progress"
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun buildProgressNotification(
            context: Context,
            title: String,
            subtitle: String,
            percent: Int,
            indeterminate: Boolean
        ): Notification {
            val openDownloadsIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_START_ROUTE, "downloads")
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                401,
                openDownloadsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val cancelIntent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_CANCEL_ALL
            }
            val cancelPendingIntent = PendingIntent.getService(
                context,
                402,
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_nav_downloads)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setSubText(if (percent > 0) "$percent%" else null)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setProgress(100, percent.coerceIn(0, 100), indeterminate)
                .setContentIntent(openPendingIntent)
                .addAction(0, "Cancel", cancelPendingIntent)
                .build()
        }

        fun postCompletedNotification(context: Context, title: String) {
            ensureChannel(context)
            val openDownloadsIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_START_ROUTE, "downloads")
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                403,
                openDownloadsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_nav_downloads)
                .setContentTitle("Download complete")
                .setContentText("$title is cached & ready offline")
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(openPendingIntent)
                .build()
            safeNotify(context, COMPLETED_NOTIFICATION_ID, notif)
        }

        private fun safeNotify(context: Context, id: Int, notification: Notification) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) return
                }
                NotificationManagerCompat.from(context).notify(id, notification)
            } catch (_: Throwable) {
            }
        }
    }
}
