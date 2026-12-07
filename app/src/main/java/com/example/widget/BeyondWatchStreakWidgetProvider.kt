package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

class BeyondWatchStreakWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_watch_streak)
        val db = AppDatabase.getInstance(context)
        val progressList = runCatching { db.watchProgressDao().getAllProgress().first() }
            .getOrDefault(emptyList())
        val downloads = runCatching { db.downloadDao().getAllDownloads().first() }
            .getOrDefault(emptyList())

        val nowMs = System.currentTimeMillis()
        val weekCutoff = nowMs - TimeUnit.DAYS.toMillis(7)
        val recentItems = progressList.filter { it.updatedAt >= weekCutoff }
        val completedDownloads = downloads.count { it.status == "COMPLETED" }

        // Compute Mon(0)..Sun(6) weekday activity dots
        val activeWeekdays = mutableSetOf<Int>()
        val cal = Calendar.getInstance()
        recentItems.forEach { entry ->
            cal.timeInMillis = entry.updatedAt
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val monBased = when (dow) {
                Calendar.MONDAY -> 0
                Calendar.TUESDAY -> 1
                Calendar.WEDNESDAY -> 2
                Calendar.THURSDAY -> 3
                Calendar.FRIDAY -> 4
                Calendar.SATURDAY -> 5
                else -> 6
            }
            activeWeekdays.add(monBased)
        }

        val dayIds = listOf(
            R.id.widget_streak_day_0,
            R.id.widget_streak_day_1,
            R.id.widget_streak_day_2,
            R.id.widget_streak_day_3,
            R.id.widget_streak_day_4,
            R.id.widget_streak_day_5,
            R.id.widget_streak_day_6
        )
        dayIds.forEachIndexed { idx, viewId ->
            val active = activeWeekdays.contains(idx)
            views.setInt(
                viewId,
                "setBackgroundResource",
                if (active) R.drawable.widget_streak_active_dot else R.drawable.widget_streak_dim_dot
            )
            views.setTextViewText(viewId, if (active) "✓" else "")
        }

        val activeDayCount = activeWeekdays.size
        views.setTextViewText(
            R.id.widget_streak_badge,
            if (activeDayCount > 0) "ACTIVE" else "READY"
        )
        views.setTextViewText(
            R.id.widget_streak_days_number,
            "$activeDayCount day${if (activeDayCount == 1) "" else "s"}"
        )
        views.setTextViewText(
            R.id.widget_streak_count,
            "${progressList.size} Title${if (progressList.size == 1) "" else "s"}"
        )
        views.setTextViewText(
            R.id.widget_streak_sub,
            "$completedDownloads offline · ${recentItems.size} this week"
        )
        views.setProgressBar(R.id.widget_streak_progress, 7, activeDayCount.coerceIn(0, 7), false)

        val dlPi = BeyondWidgetHelpers.routePendingIntent(context, "downloads", 706)
        val homePi = BeyondWidgetHelpers.routePendingIntent(context, "home", 707)
        views.setOnClickPendingIntent(R.id.widget_streak_root, homePi)
        views.setOnClickPendingIntent(R.id.widget_streak_action_btn, dlPi)
        return views
    }
}
