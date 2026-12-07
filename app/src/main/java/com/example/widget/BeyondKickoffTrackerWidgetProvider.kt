package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.live.data.models.MatchStatus

class BeyondKickoffTrackerWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_kickoff_tracker)
        val fixtures = BeyondWidgetHelpers.loadStarredFixturesWindow(context)
        val nowSec = System.currentTimeMillis() / 1000L
        val target = fixtures.firstOrNull { it.status == MatchStatus.LIVE.name }
            ?: fixtures.filter { it.status == MatchStatus.UPCOMING.name && it.kickoffEpochSeconds >= nowSec }
                .minByOrNull { it.kickoffEpochSeconds }
            ?: fixtures.firstOrNull()

        if (target != null) {
            views.setTextViewText(R.id.widget_kickoff_comp, target.competitionName)
            views.setTextViewText(
                R.id.widget_kickoff_match,
                "${target.homeTeamName} vs ${target.awayTeamName}"
            )
            when (target.status) {
                MatchStatus.LIVE.name -> {
                    val min = target.elapsedMinutes?.let { "$it'" } ?: "LIVE"
                    val score = "${target.homeScore ?: 0}-${target.awayScore ?: 0}"
                    views.setTextViewText(R.id.widget_kickoff_badge, min)
                    views.setTextViewText(R.id.widget_kickoff_countdown, "Live Score $score · Kickoff complete")
                    views.setProgressBar(R.id.widget_kickoff_progress, 100, 90, false)
                }
                MatchStatus.UPCOMING.name -> {
                    views.setTextViewText(R.id.widget_kickoff_badge, "NEXT")
                    val countdown = BeyondWidgetHelpers.formatCountdown(target.kickoffEpochSeconds, nowSec)
                    val timeLabel = BeyondWidgetHelpers.formatKickoffTime(target.kickoffEpochSeconds)
                    views.setTextViewText(R.id.widget_kickoff_countdown, "$countdown · $timeLabel")
                    val hrsLeft = ((target.kickoffEpochSeconds - nowSec) / 3600f).coerceIn(0f, 72f)
                    val pct = (100f - (hrsLeft / 72f) * 100f).toInt().coerceIn(8, 95)
                    views.setProgressBar(R.id.widget_kickoff_progress, 100, pct, false)
                }
                else -> {
                    val score = "${target.homeScore ?: 0}-${target.awayScore ?: 0}"
                    views.setTextViewText(R.id.widget_kickoff_badge, "FT")
                    views.setTextViewText(R.id.widget_kickoff_countdown, "Full Time · $score")
                    views.setProgressBar(R.id.widget_kickoff_progress, 100, 100, false)
                }
            }
        } else {
            views.setTextViewText(R.id.widget_kickoff_comp, "Kickoff Telemetry")
            views.setTextViewText(R.id.widget_kickoff_badge, "SYNC")
            views.setTextViewText(R.id.widget_kickoff_match, "No upcoming starred fixtures")
            views.setTextViewText(R.id.widget_kickoff_countdown, "Star teams or leagues in Beyond Profile")
            views.setProgressBar(R.id.widget_kickoff_progress, 100, 15, false)
        }

        val livePi = BeyondWidgetHelpers.routePendingIntent(context, "live", 701)
        views.setOnClickPendingIntent(R.id.widget_kickoff_root, livePi)
        views.setOnClickPendingIntent(R.id.widget_kickoff_open_btn, livePi)
        views.setOnClickPendingIntent(
            R.id.widget_kickoff_refresh_btn,
            BeyondWidgetHelpers.refreshPendingIntent(context, BeyondKickoffTrackerWidgetProvider::class.java, 702)
        )
        return views
    }
}
