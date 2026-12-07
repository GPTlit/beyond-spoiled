package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.models.MatchStatus
import kotlinx.coroutines.flow.first

class BeyondStarredFeedWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_starred_feed)
        val vault = LiveCredentialVault(context.applicationContext)
        val comps = runCatching { vault.favoriteCompetitionsFlow.first() }.getOrDefault(emptySet())
        val teams = runCatching { vault.favoriteTeamsFlow.first() }.getOrDefault(emptySet())

        val summary = buildString {
            if (comps.isNotEmpty()) append(comps.joinToString(" · ") { it.shortName })
            if (teams.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append("Teams: ").append(teams.joinToString(", "))
            }
            if (isEmpty()) append("Tap Starred Clubs to customize")
        }
        views.setTextViewText(R.id.widget_starred_summary, summary)

        val fixtures = BeyondWidgetHelpers.loadStarredFixturesWindow(context)
            .sortedWith(
                compareBy<com.example.live.data.database.CachedFixtureEntity> {
                    when (it.status) {
                        MatchStatus.LIVE.name -> 0
                        MatchStatus.UPCOMING.name -> 1
                        else -> 2
                    }
                }.thenBy { it.kickoffEpochSeconds }
            )

        val itemIds = listOf(R.id.widget_starred_item1, R.id.widget_starred_item2, R.id.widget_starred_item3)
        val defaultRows = listOf(
            "Open Live Fixtures to sync starred matches",
            "Star leagues & clubs inside Beyond Profile",
            "Highlights & broadcast channels ready"
        )
        itemIds.forEachIndexed { idx, viewId ->
            val f = fixtures.getOrNull(idx)
            if (f != null) {
                val badge = when (f.status) {
                    MatchStatus.LIVE.name -> "${f.homeScore ?: 0}-${f.awayScore ?: 0} LIVE"
                    MatchStatus.FINISHED.name -> "${f.homeScore ?: 0}-${f.awayScore ?: 0} FT"
                    else -> BeyondWidgetHelpers.formatKickoffTime(f.kickoffEpochSeconds)
                }
                views.setTextViewText(viewId, "${f.homeTeamName} vs ${f.awayTeamName} · $badge")
            } else {
                views.setTextViewText(viewId, defaultRows[idx])
            }
        }

        val livePi = BeyondWidgetHelpers.routePendingIntent(context, "live", 710)
        val profilePi = BeyondWidgetHelpers.routePendingIntent(context, "profile", 711)
        views.setOnClickPendingIntent(R.id.widget_starred_root, livePi)
        views.setOnClickPendingIntent(R.id.widget_starred_live_btn, livePi)
        views.setOnClickPendingIntent(R.id.widget_starred_profile_btn, profilePi)
        views.setOnClickPendingIntent(
            R.id.widget_starred_sync_btn,
            BeyondWidgetHelpers.refreshPendingIntent(context, BeyondStarredFeedWidgetProvider::class.java, 712)
        )
        return views
    }
}
