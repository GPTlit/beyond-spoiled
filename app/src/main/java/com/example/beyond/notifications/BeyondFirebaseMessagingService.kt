package com.example.beyond.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.beyond.business.BeyondBusinessRepository
import com.example.live.data.database.LiveCredentialVault
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class BeyondNotificationDeepLink(
    val type: String,
    val targetId: String,
    val category: String = "",
    val nonce: Int = 0
)

class BeyondFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM token refreshed")
        serviceScope.launch {
            syncTokenToBackend(applicationContext, token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val title = remoteMessage.notification?.title
            ?: data["title"]
            ?: "Beyond"
        val body = remoteMessage.notification?.body
            ?: data["body"]
            ?: "New update available"
        val type = data[EXTRA_NOTIF_TYPE] ?: "HOME"
        val targetId = data[EXTRA_NOTIF_TARGET_ID] ?: ""
        val category = data[EXTRA_NOTIF_CATEGORY] ?: "general"

        showNotification(
            context = applicationContext,
            title = title,
            body = body,
            deepLinkType = type,
            deepLinkTargetId = targetId,
            category = category
        )
    }

    companion object {
        private const val TAG = "BeyondFCM"
        const val CHANNEL_ID_GENERAL = "beyond_general_alerts"
        const val CHANNEL_ID_FOOTBALL = "beyond_football_alerts"
        const val CHANNEL_ID_MEDIA = "beyond_media_alerts"

        const val EXTRA_NOTIF_TYPE = "beyond_notif_type"
        const val EXTRA_NOTIF_TARGET_ID = "beyond_notif_target_id"
        const val EXTRA_NOTIF_CATEGORY = "beyond_notif_category"

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channels = listOf(
                NotificationChannel(
                    CHANNEL_ID_GENERAL,
                    "Beyond Account & Announcements",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "Subscriptions, Bankily approvals, and announcements" },
                NotificationChannel(
                    CHANNEL_ID_FOOTBALL,
                    "Live Matches, Lineups & Highlights",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "Match kickoff reminders, morning schedule, lineups, live alerts, and highlights" },
                NotificationChannel(
                    CHANNEL_ID_MEDIA,
                    "Movies & TV Shows",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "New movie releases, new episodes, and tailored picks" }
            )
            mgr.createNotificationChannels(channels)
        }

        suspend fun syncCurrentFcmToken(context: Context) {
            runCatching {
                if (FirebaseApp.getApps(context).isEmpty()) return
                if (Firebase.auth.currentUser == null) return
                val vault = LiveCredentialVault(context)
                if (!vault.getSupabaseConfig().isConfigured) return
                val token = FirebaseMessaging.getInstance().token.await()
                if (!token.isNullOrBlank()) {
                    syncTokenToBackend(context, token)
                }
            }
        }

        suspend fun syncTokenToBackend(context: Context, token: String) {
            runCatching {
                if (FirebaseApp.getApps(context).isEmpty()) return
                if (Firebase.auth.currentUser == null) return
                val repo = BeyondBusinessRepository(context)
                repo.registerDeviceToken(token)
            }
        }

        fun showNotification(
            context: Context,
            title: String,
            body: String,
            deepLinkType: String,
            deepLinkTargetId: String,
            category: String = "general",
            notificationKey: String? = null
        ) {
            ensureNotificationChannels(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            val channelId = when {
                category in setOf("match_reminders", "morning_schedule", "lineups", "highlights", "live_events") ||
                    deepLinkType.startsWith("MATCH") || deepLinkType == "LIVE_MATCHES" -> CHANNEL_ID_FOOTBALL
                category in setOf("new_movies", "new_tv_shows", "recommendations") ||
                    deepLinkType in setOf("MOVIE", "TV_SHOW") -> CHANNEL_ID_MEDIA
                else -> CHANNEL_ID_GENERAL
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_NOTIF_TYPE, deepLinkType)
                putExtra(EXTRA_NOTIF_TARGET_ID, deepLinkTargetId)
                putExtra(EXTRA_NOTIF_CATEGORY, category)
            }

            val reqCode = (notificationKey ?: "$deepLinkType:$deepLinkTargetId:$title").hashCode()
            val pendingIntent = PendingIntent.getActivity(
                context,
                reqCode,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            runCatching {
                NotificationManagerCompat.from(context).notify(reqCode, notification)
            }
        }
    }
}
