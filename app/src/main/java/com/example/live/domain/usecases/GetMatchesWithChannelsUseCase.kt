package com.example.live.domain.usecases

import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.repositories.MatchChannelMatcher
import com.example.live.domain.models.MatchWithChannels

class GetMatchesWithChannelsUseCase {
    operator fun invoke(
        matches: List<FootballMatch>,
        channels: List<LiveChannel>,
        mappings: List<ChannelMapping>,
        epgProgrammes: List<EpgProgrammeEntity> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): List<MatchWithChannels> {
        if (matches.isEmpty()) return emptyList()
        val index = MatchChannelMatcher.prepareIndex(channels, mappings, epgProgrammes)
        return matches.map { match ->
            MatchWithChannels(
                match = match,
                matchedChannels = MatchChannelMatcher.matchChannelsForFixture(
                    match = match,
                    index = index,
                    nowMs = nowMs
                )
            )
        }
    }
}
