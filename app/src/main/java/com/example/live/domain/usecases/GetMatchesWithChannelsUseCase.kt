package com.example.live.domain.usecases

import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.repositories.MatchChannelMatcher
import com.example.live.domain.models.MatchWithChannels

class GetMatchesWithChannelsUseCase {
    operator fun invoke(
        matches: List<FootballMatch>,
        channels: List<LiveChannel>,
        mappings: List<ChannelMapping>
    ): List<MatchWithChannels> {
        if (matches.isEmpty()) return emptyList()
        val index = MatchChannelMatcher.prepareIndex(channels, mappings)
        return matches.map { match ->
            MatchWithChannels(
                match = match,
                matchedChannels = MatchChannelMatcher.matchChannelsForFixture(
                    match = match,
                    index = index
                )
            )
        }
    }
}
