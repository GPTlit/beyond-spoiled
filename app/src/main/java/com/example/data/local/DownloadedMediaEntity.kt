package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloaded_media")
data class DownloadedMediaEntity(
    @PrimaryKey val id: String,
    val mediaId: String,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: String = "2024",
    val category: String = "Movie",
    val filePath: String,
    val fileSizeBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadSpeedBps: Long = 0L,
    val streamUrl: String,
    val status: String = "COMPLETED", // "DOWNLOADING", "PAUSED", "COMPLETED", "FAILED"
    val downloadProgress: Float = 1.0f,
    val downloadedAt: Long = System.currentTimeMillis(),
    val seriesId: String? = null,
    val seriesTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val subtitleLocalPath: String? = null
)
