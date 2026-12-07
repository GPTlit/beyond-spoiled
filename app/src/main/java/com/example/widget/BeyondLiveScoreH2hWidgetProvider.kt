package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.live.data.models.MatchStatus

class BeyondLiveScoreH2hWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_live_score_h2h)
        val fixtures = BeyondWidgetHelpers.loadStarredFixturesWindow(context)
        val match = fixtures.firstOrNull { it.status == MatchStatus.LIVE.name }
            ?: fixtures.firstOrNull { it.status == MatchStatus.UPCOMING.name }
            ?: fixtures.firstOrNull()

        if (match != null) {
            views.setTextViewText(R.id.widget_h2h_league, match.competitionName)
            views.setTextViewText(R.id.widget_h2h_home_name, match.homeTeamName)
            views.setTextViewText(R.id.widget_h2h_away_name, match.awayTeamName)

            val pillText = when (match.status) {
                MatchStatus.LIVE.name -> match.elapsedMinutes?.let { "LIVE $it'" } ?: "LIVE"
                MatchStatus.FINISHED.name -> "FT"
                else -> BeyondWidgetHelpers.formatKickoffTime(match.kickoffEpochSeconds)
            }
            views.setTextViewText(R.id.widget_h2h_status_pill, pillText)

            val scoreText = if (match.homeScore != null && match.awayScore != null) {
                "${match.homeScore} : ${match.awayScore}"
            } else {
                "VS"
            }
            views.setTextViewText(R.id.widget_h2h_score, scoreText)

            val homeBmp = BeyondWidgetHelpers.loadBitmap(context, match.homeTeamLogoUrl, 96, 96)
            if (homeBmp != null) {
                views.setImageViewBitmap(R.id.widget_h2h_home_logo, homeBmp)
            } else {
                views.setImageViewResource(R.id.widget_h2h_home_logo, R.drawable.beyond_logo_icon)
            }
            val awayBmp = BeyondWidgetHelpers.loadBitmap(context, match.awayTeamLogoUrl, 96, 96)
            if (awayBmp != null) {
                views.setImageViewBitmap(R.id.widget_h2h_away_logo, awayBmp)
            } else {
                views.setImageViewResource(R.id.widget_h2h_away_logo, R.drawable.beyond_logo_icon)
            }
        } else {
            views.setTextViewText(R.id.widget_h2h_league, "Live Score H2H")
            views.setTextViewText(R.id.widget_h2h_status_pill, "BEYOND")
            views.setTextViewText(R.id.widget_h2h_home_name, "Home")
            views.setTextViewText(R.id.widget_h2h_away_name, "Away")
            views.setTextViewText(R.id.widget_h2h_score, "- : -")
        }

        val livePi = BeyondWidgetHelpers.routePendingIntent(context, "live", 703)
        views.setOnClickPendingIntent(R.id.widget_h2h_root, livePi)
        views.setOnClickPendingIntent(R.id.widget_h2h_watch_btn, livePi)
        views.setOnClickPendingIntent(
            R.id.widget_h2h_refresh_btn,
            BeyondWidgetHelpers.refreshPendingIntent(context, BeyondLiveScoreH2hWidgetProvider::class.java, 704)
        )
        return views
    }
}
