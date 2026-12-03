package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val category: String,
    val type: String,
    val posterUrl: String? = null,
    val year: String = "",
    val rating: String = "",
    val provider: String = "",
    val overview: String = "",
    val savedAt: Long = System.currentTimeMillis()
)
