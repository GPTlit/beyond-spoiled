package com.example.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ReleaseReminderItem(
    val mediaId: String,
    val title: String,
    val message: String,
    val scheduledAtMs: Long,
    val mediaType: String
)

object ReleaseReminderStore {
    private const val PREFS_NAME = "beyond_release_reminders"
    private const val KEY_REMINDERS_JSON = "reminders_json"

    private val _reminders = MutableStateFlow<List<ReleaseReminderItem>>(emptyList())
    val reminders: StateFlow<List<ReleaseReminderItem>> = _reminders.asStateFlow()

    @Volatile
    private var loaded = false

    fun loadIfNeeded(context: Context): List<ReleaseReminderItem> {
        if (loaded) return _reminders.value
        synchronized(this) {
            if (!loaded) {
                _reminders.value = readFromPrefs(context)
                loaded = true
            }
        }
        return _reminders.value
    }

    fun upsertReminder(context: Context, item: ReleaseReminderItem) {
        loadIfNeeded(context)
        val updated = (_reminders.value.filterNot { it.mediaId == item.mediaId } + item)
            .sortedBy { it.scheduledAtMs }
        persist(context, updated)
    }

    fun removeReminder(context: Context, mediaId: String) {
        loadIfNeeded(context)
        val updated = _reminders.value.filterNot { it.mediaId == mediaId }
        persist(context, updated)
    }

    fun isReminderArmed(context: Context, mediaId: String): Boolean {
        return loadIfNeeded(context).any { it.mediaId == mediaId }
    }

    private fun readFromPrefs(context: Context): List<ReleaseReminderItem> {
        return try {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_REMINDERS_JSON, null) ?: return emptyList()
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("mediaId")
                    val title = obj.optString("title")
                    if (id.isNotBlank() && title.isNotBlank()) {
                        add(
                            ReleaseReminderItem(
                                mediaId = id,
                                title = title,
                                message = obj.optString("message"),
                                scheduledAtMs = obj.optLong("scheduledAtMs"),
                                mediaType = obj.optString("mediaType", "TV_SHOW")
                            )
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist(context: Context, list: List<ReleaseReminderItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("mediaId", item.mediaId)
                    put("title", item.title)
                    put("message", item.message)
                    put("scheduledAtMs", item.scheduledAtMs)
                    put("mediaType", item.mediaType)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REMINDERS_JSON, arr.toString())
            .apply()
        _reminders.value = list
        loaded = true
    }
}

object ReleaseReminderManager {
    const val CHANNEL_ID = "beyond_release_reminders"
    private const val WORK_PREFIX = "release_reminder_"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Release & Episode Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts for upcoming movies, next episodes, and returning seasons."
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun scheduleReminder(
        context: Context,
        mediaId: String,
        title: String,
        mediaType: String,
        releaseMessage: String = defaultReleaseMessage(title, mediaType),
        delayMillis: Long = TimeUnit.HOURS.toMillis(12)
    ): ReleaseReminderItem {
        val appCtx = context.applicationContext
        val scheduledAtMs = System.currentTimeMillis() + delayMillis
        val item = ReleaseReminderItem(
            mediaId = mediaId,
            title = title,
            message = releaseMessage,
            scheduledAtMs = scheduledAtMs,
            mediaType = mediaType
        )
        ReleaseReminderStore.upsertReminder(appCtx, item)

        runCatching {
            val data = Data.Builder()
                .putString("mediaId", mediaId)
                .putString("title", title)
                .putString("message", releaseMessage)
                .build()

            val request = OneTimeWorkRequestBuilder<ReleaseReminderWorker>()
                .setInitialDelay(delayMillis.coerceAtLeast(5_000L), TimeUnit.MILLISECONDS)
                .setInputData(data)
                .build()

            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                "$WORK_PREFIX$mediaId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
        return item
    }

    fun cancelReminder(context: Context, mediaId: String) {
        val appCtx = context.applicationContext
        ReleaseReminderStore.removeReminder(appCtx, mediaId)
        runCatching {
            WorkManager.getInstance(appCtx).cancelUniqueWork("$WORK_PREFIX$mediaId")
        }
    }

    fun dispatchNotificationAndConsume(
        context: Context,
        mediaId: String,
        title: String,
        message: String
    ): Boolean {
        val appCtx = context.applicationContext
        ensureChannel(appCtx)

        val canPost = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        if (canPost) {
            val intent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("reminder_media_id", mediaId)
            }
            val pendingIntent = PendingIntent.getActivity(
                appCtx,
                mediaId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(appCtx, CHANNEL_ID)
                .setSmallIcon(R.drawable.beyond_logo_icon)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            runCatching {
                NotificationManagerCompat.from(appCtx).notify(mediaId.hashCode(), notification)
            }
        }

        // Automatically remove/consume the reminder once sent so it disappears from active alerts
        ReleaseReminderStore.removeReminder(appCtx, mediaId)
        return canPost
    }

    fun defaultReleaseMessage(title: String, mediaType: String): String {
        return when (mediaType.uppercase()) {
            "TV_SHOW", "ANIME" -> "$title · Next episode or new season update is ready to watch."
            else -> "$title · Upcoming movie release reminder."
        }
    }
}

class ReleaseReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val mediaId = inputData.getString("mediaId")?.takeIf { it.isNotBlank() } ?: return Result.success()
        val title = inputData.getString("title")?.takeIf { it.isNotBlank() } ?: "Beyond Reminder"
        val message = inputData.getString("message")?.takeIf { it.isNotBlank() }
            ?: "$title · New release update"

        ReleaseReminderManager.dispatchNotificationAndConsume(
            context = applicationContext,
            mediaId = mediaId,
            title = title,
            message = message
        )
        return Result.success()
    }
}
