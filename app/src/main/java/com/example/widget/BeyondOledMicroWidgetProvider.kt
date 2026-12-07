package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.live.data.models.MatchStatus

class BeyondOledMicroWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_oled_micro)
        val fixtures = BeyondWidgetHelpers.loadStarredFixturesWindow(context)
        val liveMatch = fixtures.firstOrNull { it.status == MatchStatus.LIVE.name }
        val nextMatch = liveMatch ?: fixtures.firstOrNull { it.status == MatchStatus.UPCOMING.name }

        if (liveMatch != null) {
            views.setTextViewText(
                R.id.widget_oled_badge,
                liveMatch.elapsedMinutes?.let { "$it'" } ?: "LIVE"
            )
            views.setTextViewText(
                R.id.widget_oled_text,
                "${liveMatch.homeTeamName} ${liveMatch.homeScore ?: 0}-${liveMatch.awayScore ?: 0} ${liveMatch.awayTeamName}"
            )
        } else if (nextMatch != null) {
            views.setTextViewText(R.id.widget_oled_badge, "NEXT")
            views.setTextViewText(
                R.id.widget_oled_text,
                "${nextMatch.homeTeamName} vs ${nextMatch.awayTeamName}"
            )
        } else {
            views.setTextViewText(R.id.widget_oled_badge, "LIVE")
            views.setTextViewText(R.id.widget_oled_text, "Beyond TV")
        }

        views.setOnClickPendingIntent(
            R.id.widget_oled_root,
            BeyondWidgetHelpers.routePendingIntent(context, "live", 713)
        )
        return views
    }
}
