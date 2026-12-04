package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.download.DownloadForegroundService
import com.example.data.local.AppDatabase
import com.example.live.data.database.LiveDatabase
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BeyondAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val views = buildRemoteViews(context)
                appWidgetIds.forEach { widgetId ->
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_REFRESH) {
            val pendingResult = goAsync()
            widgetScope.launch {
                try {
                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(
                        ComponentName(context, BeyondAppWidgetProvider::class.java)
                    )
                    if (ids.isNotEmpty()) {
                        val views = buildRemoteViews(context)
                        ids.forEach { manager.updateAppWidget(it, views) }
                    }
                } finally {
                    runCatching { pendingResult.finish() }
                }
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.example.widget.ACTION_WIDGET_REFRESH"
        private val widgetScope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
        )

        fun requestUpdate(context: Context) {
            try {
                val appCtx = context.applicationContext
                val manager = AppWidgetManager.getInstance(appCtx)
                val ids = manager.getAppWidgetIds(
                    ComponentName(appCtx, BeyondAppWidgetProvider::class.java)
                )
                if (ids.isEmpty()) return
                widgetScope.launch {
                    runCatching {
                        val views = buildRemoteViews(appCtx)
                        ids.forEach { manager.updateAppWidget(it, views) }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        internal suspend fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_beyond)

            val liveDb = LiveDatabase.getInstance(context)
            val appDb = AppDatabase.getInstance(context)

            val liveFixtures = runCatching { liveDb.fixtureDao().observeLiveFixtures().first() }
                .getOrDefault(emptyList())
            val progressList = runCatching { appDb.watchProgressDao().getAllProgress().first() }
                .getOrDefault(emptyList())
            val downloads = runCatching { appDb.downloadDao().getAllDownloads().first() }
                .getOrDefault(emptyList())

            val topLive = liveFixtures.firstOrNull()
            val liveCount = liveFixtures.size
            val completedCount = downloads.count { it.status == "COMPLETED" }
            val activeDl = downloads.firstOrNull { it.status == "DOWNLOADING" }
            val latestWatch = progressList.firstOrNull()

            views.setTextViewText(
                R.id.widget_live_badge,
                if (liveCount > 0) "LIVE · $liveCount" else "BEYOND"
            )

            val primaryText = when {
                topLive != null -> {
                    val score = if (topLive.homeScore != null && topLive.awayScore != null) {
                        "${topLive.homeScore}-${topLive.awayScore}"
                    } else {
                        "LIVE"
                    }
                    "${topLive.homeTeamName} $score ${topLive.awayTeamName}"
                }
                latestWatch != null -> "Continue: ${latestWatch.title}"
                else -> "Live Football, Movies & Channels"
            }

            val secondaryText = when {
                activeDl != null -> "Downloading ${activeDl.title} (${(activeDl.downloadProgress * 100).toInt()}%)"
                topLive != null && latestWatch != null -> "${topLive.competitionName} · Continue ${latestWatch.title}"
                completedCount > 0 -> "$completedCount offline movie${if (completedCount == 1) "" else "s"} cached on device"
                else -> "Tap Home, Live, or Downloads to launch"
            }

            views.setTextViewText(R.id.widget_primary_line, primaryText)
            views.setTextViewText(R.id.widget_secondary_line, secondaryText)

            views.setOnClickPendingIntent(R.id.widget_root, routePendingIntent(context, "home", 500))
            views.setOnClickPendingIntent(R.id.widget_btn_home, routePendingIntent(context, "home", 501))
            views.setOnClickPendingIntent(R.id.widget_btn_live, routePendingIntent(context, "live", 502))
            views.setOnClickPendingIntent(R.id.widget_btn_downloads, routePendingIntent(context, "downloads", 503))

            val refreshIntent = Intent(context, BeyondAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                504,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_button, refreshPi)

            return views
        }

        private fun routePendingIntent(context: Context, route: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(DownloadForegroundService.EXTRA_START_ROUTE, route)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
