package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class BeyondWatchStreakWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_watch_streak)
        val db = AppDatabase.getInstance(context)
        val progressList = runCatching { db.watchProgressDao().getAllProgress().first() }
            .getOrDefault(emptyList())
        val downloads = runCatching { db.downloadDao().getAllDownloads().first() }
            .getOrDefault(emptyList())

        val weekCutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
        val recentCount = progressList.count { it.updatedAt >= weekCutoff }
        val completedDownloads = downloads.count { it.status == "COMPLETED" }

        views.setTextViewText(
            R.id.widget_streak_badge,
            if (recentCount > 0) "${recentCount}D STREAK" else "READY"
        )
        views.setTextViewText(
            R.id.widget_streak_count,
            "${progressList.size} Watched Title${if (progressList.size == 1) "" else "s"}"
        )
        views.setTextViewText(
            R.id.widget_streak_sub,
            "$completedDownloads offline cached · $recentCount played this week"
        )

        val dlPi = BeyondWidgetHelpers.routePendingIntent(context, "downloads", 706)
        val homePi = BeyondWidgetHelpers.routePendingIntent(context, "home", 707)
        views.setOnClickPendingIntent(R.id.widget_streak_root, homePi)
        views.setOnClickPendingIntent(R.id.widget_streak_action_btn, dlPi)
        return views
    }
}
