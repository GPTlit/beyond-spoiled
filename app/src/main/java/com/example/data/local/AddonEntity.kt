package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "stremio_addons")
data class AddonEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String?,
    val logo: String?,
    val transportUrl: String,
    val manifestJson: String,
    val isEnabled: Boolean = true,
    val orderIndex: Int = 0,
    val installedAt: Long = System.currentTimeMillis(),
    val lastSyncedAt: Long = System.currentTimeMillis(),
    val lastError: String? = null
)
