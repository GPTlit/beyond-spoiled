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
    val logoUrl: String? = null,
    val streamUrl: String,
    val category: String = "General",
    val tvgId: String? = null,
    val isSports: Boolean = false,
    val isFootball: Boolean = false,
    val isFavorite: Boolean = false,
    val userAgent: String? = null,
    val referer: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val lastWatchedAtMs: Long = 0L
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
