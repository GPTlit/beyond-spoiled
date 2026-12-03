package com.example.live.data.api

sealed class FootballApiResult<out T> {
    data class Success<T>(val data: T) : FootballApiResult<T>()
    data object MissingApiKey : FootballApiResult<Nothing>()
    data class Error(
        val message: String,
        val isRateLimited: Boolean = false,
        val retryAfterSeconds: Long? = null
    ) : FootballApiResult<Nothing>()
}

data class FootballRateLimitStatus(
    val limit: Int? = null,
    val remaining: Int? = null,
    val resetEpochSeconds: Long? = null,
    val retryAfterSeconds: Long? = null,
    val cacheControlMaxAgeSeconds: Long? = null
)

data class LivescoreApiPayload<T>(
    val data: T,
    val rawJson: String,
    val lastSyncedAt: String? = null,
    val rateLimit: FootballRateLimitStatus = FootballRateLimitStatus()
)
