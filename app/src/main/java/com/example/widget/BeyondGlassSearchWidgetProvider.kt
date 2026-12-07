package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R

class BeyondGlassSearchWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_glass_search)
        views.setTextViewText(R.id.widget_search_prompt, "Search movies, anime, live TV…")
        views.setOnClickPendingIntent(
            R.id.widget_search_root,
            BeyondWidgetHelpers.routePendingIntent(context, "search", 717)
        )
        views.setOnClickPendingIntent(
            R.id.widget_search_live_chip,
            BeyondWidgetHelpers.routePendingIntent(context, "live", 718)
        )
        views.setOnClickPendingIntent(
            R.id.widget_search_movies_chip,
            BeyondWidgetHelpers.routePendingIntent(context, "movies", 719)
        )
        return views
    }
}
