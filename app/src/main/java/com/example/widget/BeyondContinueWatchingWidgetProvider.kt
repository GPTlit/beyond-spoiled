package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.data.local.AppDatabase
import kotlinx.coroutines.flow.first

class BeyondContinueWatchingWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_continue_watching)
        val db = AppDatabase.getInstance(context)
        val latest = runCatching { db.watchProgressDao().getAllProgress().first().firstOrNull() }.getOrNull()

        if (latest != null) {
            views.setTextViewText(R.id.widget_cw_title, latest.title)
            val pct = (latest.progressFraction * 100f).toInt().coerceIn(2, 99)
            val sub = listOfNotNull(
                latest.episodeInfo?.takeIf { it.isNotBlank() },
                "$pct% watched"
            ).joinToString(" · ")
            views.setTextViewText(R.id.widget_cw_sub, sub)
            views.setProgressBar(R.id.widget_cw_progress, 100, pct, false)

            val bmp = BeyondWidgetHelpers.loadBitmap(context, latest.posterUrl, 200, 300)
            if (bmp != null) {
                views.setImageViewBitmap(R.id.widget_cw_poster, bmp)
            } else {
                views.setImageViewResource(R.id.widget_cw_poster, R.drawable.beyond_logo_icon)
            }

            val pi = BeyondWidgetHelpers.watchMoviePendingIntent(
                context = context,
                id = latest.mediaId,
                title = latest.title,
                posterUrl = latest.posterUrl,
                year = latest.year,
                overview = latest.category,
                requestCode = 708
            )
            views.setOnClickPendingIntent(R.id.widget_cw_root, pi)
            views.setOnClickPendingIntent(R.id.widget_cw_resume_btn, pi)
        } else {
            val fallback = BeyondMovieWidgetProvider.loadMovieCatalog(context).first()
            views.setTextViewText(R.id.widget_cw_title, fallback.title)
            views.setTextViewText(R.id.widget_cw_sub, "${fallback.year} · Tap to watch")
            views.setProgressBar(R.id.widget_cw_progress, 100, 0, false)
            val bmp = BeyondWidgetHelpers.loadBitmap(context, fallback.posterUrl, 200, 300)
            if (bmp != null) {
                views.setImageViewBitmap(R.id.widget_cw_poster, bmp)
            } else {
                views.setImageViewResource(R.id.widget_cw_poster, R.drawable.beyond_logo_icon)
            }
            val pi = BeyondWidgetHelpers.watchMoviePendingIntent(
                context = context,
                id = fallback.id,
                title = fallback.title,
                posterUrl = fallback.posterUrl,
                year = fallback.year,
                overview = fallback.overview,
                requestCode = 709
            )
            views.setOnClickPendingIntent(R.id.widget_cw_root, pi)
            views.setOnClickPendingIntent(R.id.widget_cw_resume_btn, pi)
        }
        return views
    }
}
