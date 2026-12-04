package com.example.live.data.models

enum class ProviderType(val label: String) {
    PUBLIC_API("Public GitHub IPTV API"),
    M3U_URL("Remote M3U URL"),
    M3U_LOCAL("Local M3U File"),
    XTREAM("Xtream Codes"),
    MANUAL("Manual Channel")
}

data class LiveProvider(
    val id: String,
    val name: String,
    val type: ProviderType,
    val url: String = "",
    val isEnabled: Boolean = true,
    val channelCount: Int = 0,
    val lastRefreshedMs: Long = 0L,
    val lastError: String? = null
)

data class LiveChannel(
    val id: String,
    val providerId: String,
    val name: String,
    val originalName: String? = null,
    val logoUrl: String? = null,
    val streamUrl: String,
    val audioStreamUrl: String? = null,
    val category: String = "General",
    val countryCode: String? = null,
    val countryName: String? = null,
    val languageCode: String? = null,
    val languageName: String? = null,
    val streamFormat: String = "HLS",
    val sourceRepo: String = "Manual",
    val verifiedCompetitions: String? = null,
    val playbackStatus: String = "UNVERIFIED", // WORKING, UNVERIFIED, UNAVAILABLE, UNSUPPORTED
    val lastHealthCheckMs: Long = 0L,
    val latencyMs: Long = 0L,
    val isArabic: Boolean = false,
    val tvgId: String? = null,
    val isSports: Boolean = false,
    val isFootball: Boolean = false,
    val isFavorite: Boolean = false,
    val userAgent: String? = null,
    val referer: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val lastWatchedAtMs: Long = 0L
) {
    val isPlayableInApp: Boolean
        get() = playbackStatus != "UNSUPPORTED" &&
            !streamUrl.startsWith("official://", ignoreCase = true) &&
            (streamUrl.startsWith("http://", ignoreCase = true) || streamUrl.startsWith("https://", ignoreCase = true))
}

data class RepoSyncDiagnostic(
    val repoId: String,
    val repoLabel: String,
    val endpointsUsed: List<String>,
    val status: String, // OK, PARTIAL, OFFLINE, ERROR
    val discoveredCount: Int = 0,
    val arabicCount: Int = 0,
    val sportsCount: Int = 0,
    val workingCount: Int = 0,
    val unavailableCount: Int = 0,
    val unsupportedCount: Int = 0,
    val errorMessage: String? = null,
    val lastSyncedMs: Long = System.currentTimeMillis()
)

data class ChannelMapping(
    val id: String,
    val channelId: String,
    val matchId: String? = null,
    val competitionName: String? = null,
    val competitionCategory: CompetitionCategory? = null,
    val notes: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class LivePlaybackPreferences(
    val defaultUserAgent: String = DEFAULT_LIVE_USER_AGENT,
    val autoReconnect: Boolean = true,
    val enablePip: Boolean = true,
    val xtreamStreamFormat: String = "m3u8",
    val lastSelectedChannelId: String? = null
) {
    companion object {
        const val DEFAULT_LIVE_USER_AGENT = "BeyondLive/1.0 (Android; Media3)"
    }
}
