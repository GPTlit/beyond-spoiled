package com.example.beyond.notifications

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.beyond.business.BeyondBusinessRepository
import com.example.beyond.business.NotificationPreferences
import com.example.beyond.business.UserFollowEntry
import com.example.live.data.database.CachedFixtureEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.MatchStatus
import com.example.live.data.repositories.FootballRepository
import com.example.reminders.ReleaseReminderManager
import com.example.reminders.ReleaseReminderStore
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class BeyondNotificationSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            evaluateAndDispatch(applicationContext)
            Result.success()
        } catch (_: Throwable) {
            Result.success()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "beyond_heads_up_notif_sync_periodic"
        private const val IMMEDIATE_WORK_NAME = "beyond_heads_up_notif_sync_now"
        private const val CONNECTED_WORK_NAME = "beyond_heads_up_notif_sync_connected"
        private const val PREFS_NAME = "beyond_notification_dispatch_state"
        private const val KEY_DAY_DATE = "dispatch_day_key"
        private const val KEY_DAY_COUNT = "dispatch_day_count"
        private const val KEY_SENT_KEYS = "sent_notification_keys"

        fun schedulePeriodic(context: Context) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = PeriodicWorkRequestBuilder<BeyondNotificationSyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            } catch (_: Throwable) {
            }
        }

        fun enqueueWhenConnected(context: Context) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = OneTimeWorkRequestBuilder<BeyondNotificationSyncWorker>()
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    CONNECTED_WORK_NAME,
                    ExistingWorkPolicy.KEEP,
                    req
                )
            } catch (_: Throwable) {
            }
        }

        fun enqueueImmediate(context: Context) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            try {
                val req = OneTimeWorkRequestBuilder<BeyondNotificationSyncWorker>().build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    req
                )
            } catch (_: Throwable) {
            }
        }

        suspend fun evaluateAndDispatch(
            context: Context,
            nowMs: Long = System.currentTimeMillis()
        ): Int {
            val appCtx = context.applicationContext
            BeyondFirebaseMessagingService.ensureNotificationChannels(appCtx)

            val remoteDispatched = runCatching {
                BeyondBusinessRepository(appCtx).syncPendingRemoteNotifications()
            }.getOrDefault(0)

            val prefs = BeyondBusinessRepository.cachedNotificationPreferences(appCtx)
            if (!prefs.pushEnabled) return remoteDispatched
            if (isInQuietHours(prefs, nowMs)) return remoteDispatched

            val dispatchPrefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val todayKey = formatDayKey(nowMs)
            val storedDay = dispatchPrefs.getString(KEY_DAY_DATE, null)
            var sentToday = if (storedDay == todayKey) dispatchPrefs.getInt(KEY_DAY_COUNT, 0) else 0
            val sentKeys = (dispatchPrefs.getStringSet(KEY_SENT_KEYS, emptySet()) ?: emptySet()).toMutableSet()
            var dispatched = remoteDispatched
            val dailyCap = prefs.dailyCap.coerceAtLeast(1)

            fun canSend(eventKey: String): Boolean {
                return sentToday < dailyCap && !sentKeys.contains(eventKey)
            }

            fun recordSent(eventKey: String) {
                sentKeys.add(eventKey)
                sentToday += 1
                dispatched += 1
            }

            // 1. Due Release Reminders (Movies / TV Shows / Anime)
            val dueReminders = ReleaseReminderStore.loadIfNeeded(appCtx)
                .filter { it.scheduledAtMs <= nowMs }
            dueReminders.forEach { reminder ->
                val isTvOrAnime = reminder.mediaType.equals("TV_SHOW", ignoreCase = true) ||
                    reminder.mediaType.equals("ANIME", ignoreCase = true)
                val categoryAllowed = if (isTvOrAnime) prefs.newTvShows else prefs.newMovies
                val key = "release:${reminder.mediaId}"
                if (categoryAllowed && canSend(key)) {
                    ReleaseReminderManager.dispatchNotificationAndConsume(
                        context = appCtx,
                        mediaId = reminder.mediaId,
                        title = reminder.title,
                        message = reminder.message
                    )
                    recordSent(key)
                }
            }

            // 2. Starred & Followed Football Alerts
            val vault = LiveCredentialVault(appCtx)
            val starredComps = runCatching { vault.favoriteCompetitionsFlow.first() }.getOrDefault(emptySet())
            val starredTeams = runCatching { vault.favoriteTeamsFlow.first() }.getOrDefault(emptySet())
            val follows = BeyondBusinessRepository.cachedFollows(appCtx)

            val db = LiveDatabase.getInstance(appCtx)
            val yesterdayKey = formatDayKey(nowMs - TimeUnit.DAYS.toMillis(1))
            val tomorrowKey = formatDayKey(nowMs + TimeUnit.DAYS.toMillis(1))
            val fixtures = runCatching {
                db.fixtureDao().getFixturesInDateRange(yesterdayKey, tomorrowKey)
            }.getOrDefault(emptyList())

            val relevantFixtures = fixtures.filter { f ->
                isFixtureRelevantForAlerts(f, starredComps, starredTeams, follows)
            }

            val nowSec = nowMs / 1000L
            val leadWindowSec = prefs.reminderMinutesBefore.coerceIn(10, 180) * 60L

            // Morning schedule briefing for today's relevant matches
            if (prefs.morningSchedule) {
                val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
                val curHour = cal.get(Calendar.HOUR_OF_DAY)
                val todayFixtures = relevantFixtures.filter {
                    it.dateKey == todayKey && it.status == MatchStatus.UPCOMING.name
                }
                val morningKey = "morning:$todayKey"
                if (todayFixtures.isNotEmpty() &&
                    curHour in prefs.morningHourLocal..(prefs.morningHourLocal + 2).coerceAtMost(23) &&
                    canSend(morningKey)
                ) {
                    val preview = todayFixtures.take(2).joinToString(" · ") {
                        "${it.homeTeamName} vs ${it.awayTeamName}"
                    }
                    val extra = if (todayFixtures.size > 2) " (+${todayFixtures.size - 2})" else ""
                    BeyondFirebaseMessagingService.showNotification(
                        context = appCtx,
                        title = "Today's Matchday Schedule (${todayFixtures.size})",
                        body = "$preview$extra",
                        deepLinkType = "LIVE_MATCHES",
                        deepLinkTargetId = todayKey,
                        category = "morning_schedule"
                    )
                    recordSent(morningKey)
                }
            }

            // Per-match kickoff, live status & full-time alerts
            for (fixture in relevantFixtures) {
                if (sentToday >= dailyCap) break
                val kickoffSec = fixture.kickoffEpochSeconds
                val diffSec = kickoffSec - nowSec

                when (fixture.status) {
                    MatchStatus.UPCOMING.name -> {
                        if (prefs.matchReminders && kickoffSec > 0L && diffSec in 0L..leadWindowSec) {
                            val key = "kickoff:${fixture.id}"
                            if (canSend(key)) {
                                val mins = ((diffSec + 59L) / 60L).coerceAtLeast(1L)
                                BeyondFirebaseMessagingService.showNotification(
                                    context = appCtx,
                                    title = "${fixture.homeTeamName} vs ${fixture.awayTeamName}",
                                    body = "${fixture.competitionName} kicks off in $mins min.",
                                    deepLinkType = "MATCH",
                                    deepLinkTargetId = fixture.id,
                                    category = "match_reminders"
                                )
                                recordSent(key)
                            }
                        }
                    }
                    MatchStatus.LIVE.name -> {
                        if (prefs.liveHalftimeFulltime || prefs.matchReminders) {
                            val liveKey = "live_start:${fixture.id}"
                            if (canSend(liveKey)) {
                                val minLabel = fixture.elapsedMinutes?.let { " ($it')" }.orEmpty()
                                BeyondFirebaseMessagingService.showNotification(
                                    context = appCtx,
                                    title = "LIVE$minLabel: ${fixture.homeTeamName} vs ${fixture.awayTeamName}",
                                    body = "${fixture.competitionName} is underway now.",
                                    deepLinkType = "MATCH",
                                    deepLinkTargetId = fixture.id,
                                    category = "live_events"
                                )
                                recordSent(liveKey)
                            }
                        }
                        if (prefs.liveGoalsCards && fixture.homeScore != null && fixture.awayScore != null) {
                            val scoreKey = "live_score:${fixture.id}:${fixture.homeScore}-${fixture.awayScore}"
                            if (canSend(scoreKey)) {
                                val minLabel = fixture.elapsedMinutes?.let { "$it' · " }.orEmpty()
                                BeyondFirebaseMessagingService.showNotification(
                                    context = appCtx,
                                    title = "${fixture.homeTeamName} ${fixture.homeScore} - ${fixture.awayScore} ${fixture.awayTeamName}",
                                    body = "$minLabel${fixture.competitionName}",
                                    deepLinkType = "MATCH",
                                    deepLinkTargetId = fixture.id,
                                    category = "live_events"
                                )
                                recordSent(scoreKey)
                            }
                        }
                    }
                    MatchStatus.FINISHED.name -> {
                        val isRecentFinish = kickoffSec > 0L && (nowSec - kickoffSec) in 0L..TimeUnit.HOURS.toSeconds(6)
                        if (isRecentFinish && (prefs.liveHalftimeFulltime || prefs.highlightsAlerts)) {
                            val ftKey = "ft:${fixture.id}"
                            if (canSend(ftKey)) {
                                val scoreLine = if (fixture.homeScore != null && fixture.awayScore != null) {
                                    "${fixture.homeScore} - ${fixture.awayScore}"
                                } else {
                                    "FT"
                                }
                                BeyondFirebaseMessagingService.showNotification(
                                    context = appCtx,
                                    title = "Full Time: ${fixture.homeTeamName} $scoreLine ${fixture.awayTeamName}",
                                    body = "${fixture.competitionName} · Match summary & highlights ready.",
                                    deepLinkType = "MATCH",
                                    deepLinkTargetId = fixture.id,
                                    category = "highlights"
                                )
                                recordSent(ftKey)
                            }
                        }
                    }
                }
            }

            // Cap stored keys to prevent unbounded growth
            val trimmedKeys = if (sentKeys.size > 250) {
                sentKeys.toList().takeLast(200).toSet()
            } else {
                sentKeys
            }

            dispatchPrefs.edit()
                .putString(KEY_DAY_DATE, todayKey)
                .putInt(KEY_DAY_COUNT, sentToday)
                .putStringSet(KEY_SENT_KEYS, trimmedKeys)
                .apply()

            return dispatched
        }

        internal fun isFixtureRelevantForAlerts(
            fixture: CachedFixtureEntity,
            starredComps: Set<CompetitionCategory>,
            starredTeams: Set<String>,
            follows: List<UserFollowEntry>
        ): Boolean {
            val followedMatch = follows.any {
                it.followType.equals("MATCH", ignoreCase = true) && it.entityId == fixture.id
            }
            if (followedMatch) return true

            val followedTeam = follows.any { f ->
                f.followType.equals("TEAM", ignoreCase = true) &&
                    (FootballRepository.teamMatchesStar(fixture.homeTeamName, f.entityName) ||
                        FootballRepository.teamMatchesStar(fixture.awayTeamName, f.entityName))
            }
            if (followedTeam) return true

            val starredTeam = starredTeams.any { star ->
                FootballRepository.teamMatchesStar(fixture.homeTeamName, star) ||
                    FootballRepository.teamMatchesStar(fixture.awayTeamName, star)
            }
            if (starredTeam) return true

            val cat = runCatching { CompetitionCategory.valueOf(fixture.competitionCategory) }
                .getOrNull() ?: CompetitionCategory.fromLeague(
                    fixture.competitionId,
                    fixture.competitionName,
                    fixture.competitionCountry
                )
            if (starredComps.contains(cat)) return true

            return follows.any { f ->
                f.followType.equals("COMPETITION", ignoreCase = true) &&
                    (f.entityId.equals(cat.name, ignoreCase = true) ||
                        fixture.competitionName.contains(f.entityName, ignoreCase = true))
            }
        }

        internal fun isInQuietHours(prefs: NotificationPreferences, nowMs: Long): Boolean {
            if (!prefs.quietHoursEnabled) return false
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val start = prefs.quietStartHour.coerceIn(0, 23)
            val end = prefs.quietEndHour.coerceIn(0, 23)
            return if (start <= end) {
                hour in start..end
            } else {
                hour >= start || hour <= end
            }
        }

        private fun formatDayKey(epochMs: Long): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
        }
    }
}
