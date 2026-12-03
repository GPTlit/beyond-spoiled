package com.example.live.domain.models

import com.example.live.data.models.FootballMatch
import com.example.live.data.repositories.MatchedChannel

enum class LiveSectionTab(val label: String) {
    LIVE_MATCHES("Fixtures"),
    ALL_CHANNELS("Live Channels")
}

data class MatchWithChannels(
    val match: FootballMatch,
    val matchedChannels: List<MatchedChannel>
) {
    val hasPlayableBroadcast: Boolean
        get() = matchedChannels.isNotEmpty()
}
