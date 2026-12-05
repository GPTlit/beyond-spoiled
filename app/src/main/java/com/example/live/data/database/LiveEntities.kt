package com.example.live.data.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "live_providers")
data class LiveProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // M3U_URL, M3U_LOCAL, XTREAM, MANUAL, PUBLIC_API
    val url: String = "",
    val isEnabled: Boolean = true,
    val channelCount: Int = 0,
    val lastRefreshedMs: Long = 0L,
    val lastError: String? = null
)

@Entity(
    tableName = "live_channels",
    indices = [
        Index(value = ["providerId"]),
        Index(value = ["countryCode"]),
        Index(value = ["languageCode"]),
        Index(value = ["playbackStatus"]),
        Index(value = ["isArabic"]),
        Index(value = ["category"]),
        Index(value = ["isSports"]),
        Index(value = ["isFootball"]),
        Index(value = ["isFavorite"]),
        Index(value = ["lastWatchedAtMs"]),
        Index(value = ["name"])
    ]
)
data class LiveChannelEntity(
    @PrimaryKey val id: String,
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
    val playbackStatus: String = "UNVERIFIED",
    val lastHealthCheckMs: Long = 0L,
    val latencyMs: Long = 0L,
    val isArabic: Boolean = false,
    val tvgId: String? = null,
    val isSports: Boolean = false,
    val isFootball: Boolean = false,
    val isFavorite: Boolean = false,
    val userAgent: String? = null,
    val referer: String? = null,
    val headersJson: String? = null,
    val lastWatchedAtMs: Long = 0L
)

@Entity(tableName = "repo_sync_diagnostics")
data class RepoSyncDiagnosticEntity(
    @PrimaryKey val repoId: String,
    val repoLabel: String,
    val endpointsCsv: String = "",
    val status: String = "OK",
    val discoveredCount: Int = 0,
    val arabicCount: Int = 0,
    val sportsCount: Int = 0,
    val workingCount: Int = 0,
    val unavailableCount: Int = 0,
    val unsupportedCount: Int = 0,
    val errorMessage: String? = null,
    val lastSyncedMs: Long = 0L
)

@Entity(tableName = "channel_mappings")
data class ChannelMappingEntity(
    @PrimaryKey val id: String,
    val channelId: String,
    val matchId: String? = null,
    val competitionName: String? = null,
    val competitionCategory: String? = null,
    val notes: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cached_fixtures",
    indices = [
        Index(value = ["dateKey"]),
        Index(value = ["status"])
    ]
)
data class CachedFixtureEntity(
    @PrimaryKey val id: String,
    val dateKey: String, // YYYY-MM-DD
    val competitionId: Int,
    val competitionName: String,
    val competitionLogoUrl: String?,
    val competitionCountry: String,
    val competitionCategory: String,
    val homeTeamId: Int,
    val homeTeamName: String,
    val homeTeamLogoUrl: String?,
    val awayTeamId: Int,
    val awayTeamName: String,
    val awayTeamLogoUrl: String?,
    val kickoffEpochSeconds: Long,
    val status: String, // LIVE, UPCOMING, FINISHED, POSTPONED
    val statusShort: String,
    val elapsedMinutes: Int?,
    val homeScore: Int?,
    val awayScore: Int?,
    val venueName: String?,
    val fetchedAtMs: Long,
    val leagueSlug: String? = null
)

@Entity(
    tableName = "football_api_cache",
    indices = [
        Index(value = ["payloadType"]),
        Index(value = ["expiresAtMs"])
    ]
)
data class CachedFootballPayloadEntity(
    @PrimaryKey val cacheKey: String,
    val payloadType: String,
    val jsonPayload: String,
    val lastSyncedAt: String? = null,
    val fetchedAtMs: Long,
    val expiresAtMs: Long
)

@Entity(
    tableName = "player_portraits",
    indices = [
        Index(value = ["normalizedName"]),
        Index(value = ["espnId"]),
        Index(value = ["apiFootballId"]),
        Index(value = ["sportmonksId"]),
        Index(value = ["theSportsDbId"]),
        Index(value = ["footballApiNetId"]),
        Index(value = ["wikidataId"])
    ]
)
data class PlayerPortraitEntity(
    @PrimaryKey val internalPlayerId: String,
    val normalizedName: String,
    val displayName: String,
    val dateOfBirth: String? = null,
    val nationality: String? = null,
    val clubName: String? = null,
    val espnId: String? = null,
    val apiFootballId: String? = null,
    val sportmonksId: String? = null,
    val theSportsDbId: String? = null,
    val footballApiNetId: String? = null,
    val wikidataId: String? = null,
    val status: String, // VERIFIED, MISSING
    val sourceProvider: String? = null,
    val remoteUrl: String? = null,
    val localThumbPath: String? = null,
    val localFullPath: String? = null,
    val attribution: String? = null,
    val licenseName: String? = null,
    val fetchedAtMs: Long = 0L,
    val expiresAtMs: Long = 0L
)

@Entity(tableName = "unified_channels")
data class UnifiedChannelEntity(
    @PrimaryKey val canonicalId: String,
    val displayName: String,
    val arabicName: String? = null,
    val category: String = "Football",
    val countryCode: String? = null,
    val languageCode: String? = null,
    val logoUrl: String? = null,
    val epgChannelId: String? = null,
    val officialWatchUrl: String? = null,
    val isArabicSports: Boolean = false,
    val isBeinNetwork: Boolean = false,
    val isOfficialFreeToAir: Boolean = true,
    val isSubscriptionGated: Boolean = false,
    val priorityRank: Int = 100
)

@Entity(
    tableName = "channel_sources",
    indices = [
        Index(value = ["canonicalChannelId"]),
        Index(value = ["streamUrl"])
    ]
)
data class ChannelSourceEntity(
    @PrimaryKey val sourceId: String,
    val canonicalChannelId: String,
    val channelName: String,
    val streamUrl: String,
    val audioStreamUrl: String? = null,
    val sourceRepo: String,
    val sourceType: String, // HLS, DASH, TS, OFFICIAL_LINK, UNSUPPORTED
    val userAgent: String? = null,
    val referer: String? = null,
    val validationStatus: String = "UNVERIFIED",
    val latencyMs: Long = 0L,
    val failureReason: String? = null,
    val lastValidatedMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val nextRetryAtMs: Long = 0L
)

@Entity(
    tableName = "epg_programmes",
    indices = [
        Index(value = ["channelEpgId"]),
        Index(value = ["startEpochMs"]),
        Index(value = ["endEpochMs"])
    ]
)
data class EpgProgrammeEntity(
    @PrimaryKey val id: String,
    val channelEpgId: String,
    val channelDisplayName: String,
    val title: String,
    val description: String? = null,
    val category: String? = null,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val isFootballMatch: Boolean = false,
    val iconUrl: String? = null
)
