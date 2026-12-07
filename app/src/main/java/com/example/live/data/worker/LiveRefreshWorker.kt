package com.example.live.data.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.MatchDateFilter
import com.example.live.data.repositories.FootballRepository
import com.example.live.data.repositories.IptvRepository
import java.util.concurrent.TimeUnit

class LiveRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = LiveDatabase.getInstance(applicationContext)
            val vault = LiveCredentialVault(applicationContext)
            val supabaseClient = com.example.live.data.api.SupabaseRestClient(vault)
            val footballRepo = FootballRepository(
                fixtureDao = db.fixtureDao(),
                footballCacheDao = db.footballCacheDao(),
                credentialVault = vault,
                provider = LivescoreFootballProvider(),
                supabaseClient = supabaseClient
            )
            val iptvRepo = IptvRepository(
                context = applicationContext,
                providerDao = db.providerDao(),
                channelDao = db.channelDao(),
                mappingDao = db.mappingDao(),
                credentialVault = vault,
                unifiedChannelDao = db.unifiedChannelDao(),
                channelSourceDao = db.channelSourceDao(),
                supabaseClient = supabaseClient,
                epgDao = db.epgProgrammeDao()
            )
            val epgRepo = com.example.live.data.repositories.BeinEpgRepository(
                epgDao = db.epgProgrammeDao(),
                credentialVault = vault
            )

            footballRepo.refreshFixturesForDate(MatchDateFilter.TODAY, forceRefresh = false)
            footballRepo.refreshLiveFixtures(forceRefresh = false)
            footballRepo.retryMissingHighlightsForRecentFinished(maxMatches = 6)
            iptvRepo.syncImportedPriorityChannels(validateStreams = false)
            iptvRepo.syncExtendedLiveChannels(validateStreams = false)
            if (supabaseClient.isConfigured()) {
                iptvRepo.syncSupabasePriorityChannels(forceRefresh = false)
            } else {
                iptvRepo.syncCuratedArabicAndSportsRepos(forceRefresh = false)
            }
            epgRepo.refreshForBackgroundMatching()
            com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueImmediate(applicationContext)
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "beyond_live_periodic_refresh"

        fun schedulePeriodicRefresh(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<LiveRefreshWorker>(30, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (_: Throwable) {
                // Safe no-op in host unit test environments without WorkManager init
            }
        }
    }
}
