package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.data.local.AppDatabase
import kotlinx.coroutines.flow.first

class BeyondSquareNowPlayingWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_square_now_playing)
        val db = AppDatabase.getInstance(context)
        val latest = runCatching { db.watchProgressDao().getAllProgress().first().firstOrNull() }.getOrNull()

        if (latest != null) {
            views.setTextViewText(R.id.widget_sq_play_label, "RESUME")
            views.setTextViewText(R.id.widget_sq_play_title, latest.title)
            val bmp = BeyondWidgetHelpers.loadBitmap(context, latest.posterUrl, 240, 240)
            if (bmp != null) {
                views.setImageViewBitmap(R.id.widget_sq_play_img, bmp)
            } else {
                views.setImageViewResource(R.id.widget_sq_play_img, R.drawable.widget_oled_bg)
            }
            views.setOnClickPendingIntent(
                R.id.widget_sq_play_root,
                BeyondWidgetHelpers.watchMoviePendingIntent(
                    context = context,
                    id = latest.mediaId,
                    title = latest.title,
                    posterUrl = latest.posterUrl,
                    year = latest.year,
                    overview = latest.category,
                    requestCode = 714
                )
            )
        } else {
            val movie = BeyondMovieWidgetProvider.loadMovieCatalog(context).first()
            views.setTextViewText(R.id.widget_sq_play_label, "FEATURED")
            views.setTextViewText(R.id.widget_sq_play_title, movie.title)
            val bmp = BeyondWidgetHelpers.loadBitmap(context, movie.posterUrl, 240, 240)
            if (bmp != null) {
                views.setImageViewBitmap(R.id.widget_sq_play_img, bmp)
            } else {
                views.setImageViewResource(R.id.widget_sq_play_img, R.drawable.widget_oled_bg)
            }
            views.setOnClickPendingIntent(
                R.id.widget_sq_play_root,
                BeyondWidgetHelpers.watchMoviePendingIntent(
                    context = context,
                    id = movie.id,
                    title = movie.title,
                    posterUrl = movie.posterUrl,
                    year = movie.year,
                    overview = movie.overview,
                    requestCode = 715
                )
            )
        }
        return views
    }
}
