package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloaded_media ORDER BY downloadedAt DESC")
    fun getAllDownloads(): Flow<List<DownloadedMediaEntity>>

    @Query("SELECT * FROM downloaded_media WHERE id = :id LIMIT 1")
    suspend fun getDownload(id: String): DownloadedMediaEntity?

    @Query("SELECT * FROM downloaded_media WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getDownloadByMediaId(mediaId: String): DownloadedMediaEntity?

    @Query("SELECT * FROM downloaded_media WHERE status = 'DOWNLOADING'")
    suspend fun getInterruptedDownloads(): List<DownloadedMediaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(download: DownloadedMediaEntity)

    @Query("UPDATE downloaded_media SET downloadProgress = :progress, fileSizeBytes = :fileSize, status = :status WHERE id = :id")
    suspend fun updateProgress(id: String, progress: Float, fileSize: Long, status: String)

    @Query("UPDATE downloaded_media SET downloadProgress = :progress, fileSizeBytes = :fileSize, totalBytes = :totalBytes, downloadSpeedBps = :speedBps, status = :status WHERE id = :id")
    suspend fun updateProgressWithStats(
        id: String,
        progress: Float,
        fileSize: Long,
        totalBytes: Long,
        speedBps: Long,
        status: String
    )

    @Query("UPDATE downloaded_media SET status = 'PAUSED', downloadSpeedBps = 0 WHERE id = :id")
    suspend fun pauseDownload(id: String)

    @Query("UPDATE downloaded_media SET subtitleLanguage = :language, subtitleLocalPath = :localPath WHERE id = :id")
    suspend fun updateSubtitle(id: String, language: String?, localPath: String?)

    @Query("DELETE FROM downloaded_media WHERE id = :id")
    suspend fun deleteDownload(id: String)

    @Query("DELETE FROM downloaded_media WHERE id IN (:ids)")
    suspend fun deleteDownloads(ids: List<String>)

    @Query("SELECT COUNT(*) FROM downloaded_media")
    suspend fun count(): Int
}
