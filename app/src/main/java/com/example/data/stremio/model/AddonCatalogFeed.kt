package com.example.data.stremio.model

import com.example.data.model.MediaItem

data class AddonCatalogFeed(
    val addonId: String,
    val addonName: String,
    val addonIcon: String? = null,
    val catalogId: String,
    val catalogName: String,
    val type: String,
    val items: List<MediaItem>,
    val orderIndex: Int = 0
)
