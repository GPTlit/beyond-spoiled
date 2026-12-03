package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watch_progress")
data class WatchProgressEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val lastPositionMs: Long,
    val totalDurationMs: Long,
    val progressFraction: Float,
    val posterUrl: String? = null,
    val landscapeUrl: String? = null,
    val year: String = "",
    val category: String = "",
    val provider: String = "",
    val type: String = "movie",
    val episodeInfo: String? = null,
    val streamUrl: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
