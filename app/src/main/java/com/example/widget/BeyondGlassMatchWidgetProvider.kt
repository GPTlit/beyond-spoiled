package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.live.data.models.MatchStatus

class BeyondGlassMatchWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_glass_match)
        val fixtures = BeyondWidgetHelpers.loadStarredFixturesWindow(context)
        val ordered = fixtures.sortedWith(
            compareBy<com.example.live.data.database.CachedFixtureEntity> {
                if (it.status == MatchStatus.LIVE.name) 0 else 1
            }.thenBy { it.kickoffEpochSeconds }
        )

        views.setTextViewText(
            R.id.widget_glass_match_count,
            if (ordered.isEmpty()) "BEYOND" else "${ordered.size} MATCHES"
        )

        val f1 = ordered.getOrNull(0)
        val f2 = ordered.getOrNull(1)
        if (f1 != null) {
            val tag1 = if (f1.status == MatchStatus.LIVE.name) {
                "${f1.homeScore ?: 0}-${f1.awayScore ?: 0} LIVE"
            } else {
                BeyondWidgetHelpers.formatKickoffTime(f1.kickoffEpochSeconds)
            }
            views.setTextViewText(
                R.id.widget_glass_row1,
                "${f1.homeTeamName} vs ${f1.awayTeamName} · $tag1"
            )
        } else {
            views.setTextViewText(R.id.widget_glass_row1, "Open Beyond Live to sync fixtures")
        }

        if (f2 != null) {
            val tag2 = if (f2.status == MatchStatus.LIVE.name) {
                "${f2.homeScore ?: 0}-${f2.awayScore ?: 0} LIVE"
            } else {
                BeyondWidgetHelpers.formatKickoffTime(f2.kickoffEpochSeconds)
            }
            views.setTextViewText(
                R.id.widget_glass_row2,
                "${f2.homeTeamName} vs ${f2.awayTeamName} · $tag2"
            )
        } else {
            views.setTextViewText(R.id.widget_glass_row2, "Filtered to your starred leagues & clubs")
        }

        views.setOnClickPendingIntent(
            R.id.widget_glass_match_root,
            BeyondWidgetHelpers.routePendingIntent(context, "live", 705)
        )
        return views
    }
}
