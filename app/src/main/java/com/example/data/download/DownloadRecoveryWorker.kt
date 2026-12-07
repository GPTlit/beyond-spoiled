package com.example.data.download

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase

class DownloadRecoveryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = AppDatabase.getInstance(applicationContext)
            val mgr = RealDownloadManager.getInstance(applicationContext, db.downloadDao())
            mgr.resumeInterruptedDownloads()
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        private const val RECOVERY_WORK_NAME = "beyond_download_background_recovery"

        fun enqueueIfNeeded(context: Context) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = OneTimeWorkRequestBuilder<DownloadRecoveryWorker>()
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    RECOVERY_WORK_NAME,
                    ExistingWorkPolicy.KEEP,
                    req
                )
            } catch (_: Throwable) {
            }
        }
    }
}
