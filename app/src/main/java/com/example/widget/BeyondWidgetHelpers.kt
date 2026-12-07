package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.widget.RemoteViews
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.MainActivity
import com.example.data.download.DownloadForegroundService
import com.example.live.data.database.CachedFixtureEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.repositories.FootballRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

abstract class BaseBeyondWidgetProvider : AppWidgetProvider() {

    protected abstract suspend fun buildRemoteViews(context: Context): RemoteViews

    internal suspend fun renderRemoteViewsForTest(context: Context): RemoteViews = buildRemoteViews(context)

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        BeyondWidgetHelpers.widgetScope.launch {
            try {
                val views = buildRemoteViews(context.applicationContext)
                appWidgetIds.forEach { widgetId ->
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == BeyondAppWidgetProvider.ACTION_WIDGET_REFRESH) {
            val pendingResult = goAsync()
            BeyondWidgetHelpers.widgetScope.launch {
                try {
                    val appCtx = context.applicationContext
                    val manager = AppWidgetManager.getInstance(appCtx)
                    val ids = manager.getAppWidgetIds(ComponentName(appCtx, this@BaseBeyondWidgetProvider::class.java))
                    if (ids.isNotEmpty()) {
                        val views = buildRemoteViews(appCtx)
                        ids.forEach { manager.updateAppWidget(it, views) }
                    }
                } finally {
                    runCatching { pendingResult.finish() }
                }
            }
        }
    }
}

object BeyondWidgetHelpers {
    val widgetScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    fun routePendingIntent(context: Context, route: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DownloadForegroundService.EXTRA_START_ROUTE, route)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun watchMoviePendingIntent(
        context: Context,
        id: String,
        title: String,
        posterUrl: String?,
        year: String,
        overview: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_ID, id)
            putExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_TITLE, title)
            putExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_POSTER, posterUrl ?: "")
            putExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_YEAR, year)
            putExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_OVERVIEW, overview)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun refreshPendingIntent(
        context: Context,
        providerClass: Class<out AppWidgetProvider>,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, providerClass).apply {
            action = BeyondAppWidgetProvider.ACTION_WIDGET_REFRESH
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    suspend fun loadBitmap(
        context: Context,
        url: String?,
        widthPx: Int = 256,
        heightPx: Int = 256
    ): Bitmap? {
        if (url.isNullOrBlank()) return null
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return null
        return withTimeoutOrNull(3500L) {
            runCatching {
                val loader = Coil.imageLoader(context.applicationContext)
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .size(widthPx, heightPx)
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req)
                if (res is SuccessResult) (res.drawable as? BitmapDrawable)?.bitmap else null
            }.getOrNull()
        }
    }

    suspend fun loadStarredFixturesWindow(context: Context): List<CachedFixtureEntity> {
        val appCtx = context.applicationContext
        val vault = LiveCredentialVault(appCtx)
        val comps = runCatching { vault.favoriteCompetitionsFlow.first() }.getOrDefault(emptySet())
        val teams = runCatching { vault.favoriteTeamsFlow.first() }.getOrDefault(emptySet())
        val db = LiveDatabase.getInstance(appCtx)
        val now = System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val startKey = fmt.format(Date(now - TimeUnit.DAYS.toMillis(3)))
        val endKey = fmt.format(Date(now + TimeUnit.DAYS.toMillis(7)))
        val all = runCatching { db.fixtureDao().getFixturesInDateRange(startKey, endKey) }
            .getOrDefault(emptyList())
        return all.filter { entity ->
            val cat = runCatching { CompetitionCategory.valueOf(entity.competitionCategory) }
                .getOrDefault(CompetitionCategory.OTHER)
            val model = FootballMatch(
                id = entity.id,
                competitionId = entity.competitionId,
                competitionName = entity.competitionName,
                competitionLogoUrl = entity.competitionLogoUrl,
                competitionCountry = entity.competitionCountry,
                competitionCategory = cat,
                dateKey = entity.dateKey,
                homeTeam = TeamInfo(entity.homeTeamId, entity.homeTeamName, entity.homeTeamLogoUrl),
                awayTeam = TeamInfo(entity.awayTeamId, entity.awayTeamName, entity.awayTeamLogoUrl),
                kickoffEpochSeconds = entity.kickoffEpochSeconds,
                status = runCatching { MatchStatus.valueOf(entity.status) }.getOrDefault(MatchStatus.UPCOMING),
                statusShort = entity.statusShort,
                elapsedMinutes = entity.elapsedMinutes,
                homeScore = entity.homeScore,
                awayScore = entity.awayScore,
                venueName = entity.venueName
            )
            FootballRepository.isMatchAllowedByStars(model, comps, teams)
        }
    }

    fun formatKickoffTime(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return "TBD"
        return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochSeconds * 1000L))
    }

    fun formatCountdown(kickoffEpochSec: Long, nowSec: Long = System.currentTimeMillis() / 1000L): String {
        val diff = kickoffEpochSec - nowSec
        return when {
            diff <= 0L -> "Starting now"
            diff < 3600L -> "In ${(diff / 60L).coerceAtLeast(1)}m"
            diff < 86_400L -> "In ${diff / 3600L}h ${(diff % 3600L) / 60L}m"
            else -> "In ${diff / 86_400L}d · ${formatKickoffTime(kickoffEpochSec)}"
        }
    }

    fun requestAllUpdates(context: Context) {
        val appCtx = context.applicationContext
        BeyondAppWidgetProvider.requestUpdate(appCtx)
        BeyondMovieWidgetProvider.requestUpdate(appCtx)
        val classes = listOf(
            BeyondKickoffTrackerWidgetProvider::class.java,
            BeyondLiveScoreH2hWidgetProvider::class.java,
            BeyondGlassMatchWidgetProvider::class.java,
            BeyondWatchStreakWidgetProvider::class.java,
            BeyondContinueWatchingWidgetProvider::class.java,
            BeyondStarredFeedWidgetProvider::class.java,
            BeyondOledMicroWidgetProvider::class.java,
            BeyondSquareNowPlayingWidgetProvider::class.java,
            BeyondSquareMembershipWidgetProvider::class.java,
            BeyondGlassSearchWidgetProvider::class.java
        )
        val manager = runCatching { AppWidgetManager.getInstance(appCtx) }.getOrNull() ?: return
        classes.forEach { cls ->
            runCatching {
                val ids = manager.getAppWidgetIds(ComponentName(appCtx, cls))
                if (ids.isNotEmpty()) {
                    val intent = Intent(appCtx, cls).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    appCtx.sendBroadcast(intent)
                }
            }
        }
    }
}
