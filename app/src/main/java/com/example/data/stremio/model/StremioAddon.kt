package com.example.data.stremio.model

data class StremioAddon(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val manifestUrl: String,
    val iconUrl: String? = null,
    val types: List<String> = listOf("movie", "series"),
    val providesCatalog: Boolean = true,
    val providesMeta: Boolean = true,
    val providesStreams: Boolean = false,
    val providesSubtitles: Boolean = false,
    val isEnabled: Boolean = true,
    val isBuiltin: Boolean = false,
    val orderIndex: Int = 0,
    val category: String = "Community",
    val manifest: StremioManifest? = null,
    val lastError: String? = null,
    val lastSyncedAt: Long = System.currentTimeMillis()
)
