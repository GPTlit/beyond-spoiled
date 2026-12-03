package com.example.live.data.api

import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle

sealed class FootballApiResult<out T> {
    data class Success<T>(val data: T) : FootballApiResult<T>()
    data object MissingApiKey : FootballApiResult<Nothing>()
    data class Error(val message: String, val isRateLimited: Boolean = false) : FootballApiResult<Nothing>()
}

interface FootballDataProvider {
    suspend fun fetchFixturesByDate(dateIso: String, timezoneId: String, apiKey: String): FootballApiResult<List<FootballMatch>>
    suspend fun fetchFixturesInRange(
        startDateIso: String,
        endDateIso: String,
        timezoneId: String,
        apiKey: String
    ): FootballApiResult<List<FootballMatch>> = fetchFixturesByDate(startDateIso, timezoneId, apiKey)
    suspend fun fetchLiveFixtures(timezoneId: String, apiKey: String): FootballApiResult<List<FootballMatch>>
    suspend fun fetchMatchDetails(match: FootballMatch, apiKey: String): FootballApiResult<MatchDetailBundle>
}
