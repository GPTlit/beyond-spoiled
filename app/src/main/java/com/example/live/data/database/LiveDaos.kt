package com.example.live.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface LiveProviderDao {
    @Query("SELECT * FROM live_providers ORDER BY name ASC")
    fun observeProviders(): Flow<List<LiveProviderEntity>>

    @Query("SELECT * FROM live_providers WHERE isEnabled = 1 ORDER BY name ASC")
    suspend fun getEnabledProviders(): List<LiveProviderEntity>

    @Query("SELECT * FROM live_providers WHERE id = :id LIMIT 1")
    suspend fun getProvider(id: String): LiveProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProvider(provider: LiveProviderEntity)

    @Query("UPDATE live_providers SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM live_providers WHERE id = :id")
    suspend fun deleteProvider(id: String)
}

@Dao
interface LiveChannelDao {
    @Query("""
        SELECT c.* FROM live_channels c
        INNER JOIN live_providers p ON c.providerId = p.id
        WHERE p.isEnabled = 1
        ORDER BY c.isFavorite DESC, c.isFootball DESC, c.isSports DESC, c.name ASC
    """)
    fun observeActiveChannels(): Flow<List<LiveChannelEntity>>

    @Query("""
        SELECT COUNT(*) FROM live_channels c
        INNER JOIN live_providers p ON c.providerId = p.id
        WHERE p.isEnabled = 1
    """)
    fun observeActiveChannelCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM live_channels WHERE providerId = :providerId")
    suspend fun getProviderChannelCount(providerId: String): Int

    @Query("""
        SELECT DISTINCT c.category FROM live_channels c
        INNER JOIN live_providers p ON c.providerId = p.id
        WHERE p.isEnabled = 1 AND c.category IS NOT NULL AND c.category != ''
    """)
    fun observeDistinctCategories(): Flow<List<String>>

    @Query("""
        SELECT DISTINCT c.languageName FROM live_channels c
        INNER JOIN live_providers p ON c.providerId = p.id
        WHERE p.isEnabled = 1 AND c.languageName IS NOT NULL AND c.languageName != ''
    """)
    fun observeDistinctLanguages(): Flow<List<String>>

    @Query("""
        SELECT c.* FROM live_channels c
        INNER JOIN live_providers p ON c.providerId = p.id
        WHERE p.isEnabled = 1
        ORDER BY
            CASE c.providerId
                WHEN 'prov_beyond_cms' THEN 0
                WHEN 'prov_beyond_priority_imported' THEN 1
                WHEN 'prov_beyond_live_sports_pack' THEN 2
                WHEN 'prov_supabase_priority_iptv' THEN 3
                ELSE 4
            END ASC,
            c.isFavorite DESC,
            CASE WHEN c.lastWatchedAtMs > 0 THEN 0 ELSE 1 END ASC,
            c.isFootball DESC,
            c.isSports DESC,
            c.isArabic DESC,
            CASE c.playbackStatus
                WHEN 'WORKING' THEN 0
                WHEN 'UNVERIFIED' THEN 1
                WHEN 'UNAVAILABLE' THEN 2
                ELSE 3
            END ASC,
            c.name ASC
        LIMIT :limit
    """)
    fun observePriorityAndBroadcastChannels(limit: Int = 800): Flow<List<LiveChannelEntity>>

    @RawQuery(observedEntities = [LiveChannelEntity::class, LiveProviderEntity::class])
    suspend fun queryChannelsRaw(query: SupportSQLiteQuery): List<LiveChannelEntity>

    @RawQuery(observedEntities = [LiveChannelEntity::class, LiveProviderEntity::class])
    suspend fun countChannelsRaw(query: SupportSQLiteQuery): Int

    @Query("SELECT * FROM live_channels WHERE providerId = :providerId")
    suspend fun getChannelsForProvider(providerId: String): List<LiveChannelEntity>

    @Query("SELECT * FROM live_channels WHERE isFavorite = 1")
    suspend fun getFavoriteChannelsSnapshot(): List<LiveChannelEntity>

    @Query("SELECT * FROM live_channels WHERE lastWatchedAtMs > 0")
    suspend fun getWatchedHistorySnapshot(): List<LiveChannelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<LiveChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannel(channel: LiveChannelEntity)

    @Transaction
    suspend fun replaceProviderChannels(providerId: String, channels: List<LiveChannelEntity>) {
        deleteChannelsForProvider(providerId)
        if (channels.isNotEmpty()) {
            channels.chunked(1_000).forEach { chunk ->
                insertChannels(chunk)
            }
        }
    }

    @Query("UPDATE live_channels SET isFavorite = :favorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: String, favorite: Boolean)

    @Query("UPDATE live_channels SET lastWatchedAtMs = :timestampMs WHERE id = :channelId")
    suspend fun updateLastWatched(channelId: String, timestampMs: Long)

    @Query("""
        UPDATE live_channels
        SET playbackStatus = :status, lastHealthCheckMs = :checkedAtMs, latencyMs = :latencyMs
        WHERE streamUrl = :streamUrl
    """)
    suspend fun updateChannelHealthByUrl(
        streamUrl: String,
        status: String,
        checkedAtMs: Long,
        latencyMs: Long
    )

    @Query("DELETE FROM live_channels WHERE providerId = :providerId")
    suspend fun deleteChannelsForProvider(providerId: String)

    @Query("DELETE FROM live_channels WHERE id = :channelId")
    suspend fun deleteChannel(channelId: String)

    @Query("DELETE FROM live_channels")
    suspend fun clearAllChannels()
}

@Dao
interface RepoSyncDiagnosticDao {
    @Query("SELECT * FROM repo_sync_diagnostics ORDER BY repoLabel ASC")
    fun observeDiagnostics(): Flow<List<RepoSyncDiagnosticEntity>>

    @Query("SELECT * FROM repo_sync_diagnostics ORDER BY repoLabel ASC")
    suspend fun getDiagnosticsSnapshot(): List<RepoSyncDiagnosticEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDiagnostics(items: List<RepoSyncDiagnosticEntity>)

    @Query("DELETE FROM repo_sync_diagnostics")
    suspend fun clearAll()
}

@Dao
interface ChannelMappingDao {
    @Query("SELECT * FROM channel_mappings ORDER BY createdAtMs DESC")
    fun observeMappings(): Flow<List<ChannelMappingEntity>>

    @Query("SELECT * FROM channel_mappings")
    suspend fun getAllMappings(): List<ChannelMappingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMapping(mapping: ChannelMappingEntity)

    @Query("DELETE FROM channel_mappings WHERE id = :mappingId")
    suspend fun deleteMapping(mappingId: String)
}

@Dao
interface CachedFixtureDao {
    @Query("SELECT * FROM cached_fixtures WHERE dateKey = :dateKey ORDER BY kickoffEpochSeconds ASC")
    fun observeFixturesForDate(dateKey: String): Flow<List<CachedFixtureEntity>>

    @Query("SELECT * FROM cached_fixtures WHERE dateKey >= :startDateKey AND dateKey <= :endDateKey ORDER BY kickoffEpochSeconds ASC")
    fun observeFixturesInDateRange(startDateKey: String, endDateKey: String): Flow<List<CachedFixtureEntity>>

    @Query("SELECT * FROM cached_fixtures WHERE dateKey >= :startDateKey AND dateKey <= :endDateKey ORDER BY kickoffEpochSeconds ASC")
    suspend fun getFixturesInDateRange(startDateKey: String, endDateKey: String): List<CachedFixtureEntity>

    @Query("SELECT * FROM cached_fixtures WHERE status = 'LIVE' ORDER BY kickoffEpochSeconds ASC")
    fun observeLiveFixtures(): Flow<List<CachedFixtureEntity>>

    @Query("SELECT COUNT(*) FROM cached_fixtures WHERE dateKey = :dateKey")
    suspend fun countFixturesForDate(dateKey: String): Int

    @Query("UPDATE cached_fixtures SET status = 'FINISHED', statusShort = 'FT' WHERE status = 'LIVE' AND kickoffEpochSeconds > 0 AND kickoffEpochSeconds < :staleCutoffEpochSec")
    suspend fun markStaleLiveAsFinished(staleCutoffEpochSec: Long)

    @Query("SELECT * FROM cached_fixtures ORDER BY kickoffEpochSeconds ASC")
    fun observeAllFixtures(): Flow<List<CachedFixtureEntity>>

    @Query("SELECT MAX(fetchedAtMs) FROM cached_fixtures WHERE dateKey = :dateKey")
    suspend fun getLastFetchTimestampForDate(dateKey: String): Long?

    @Query("SELECT MIN(fetchedAtMs) FROM cached_fixtures WHERE dateKey >= :startDateKey AND dateKey <= :endDateKey")
    suspend fun getOldestFetchTimestampInRange(startDateKey: String, endDateKey: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFixtures(fixtures: List<CachedFixtureEntity>)

    @Query("DELETE FROM cached_fixtures WHERE dateKey = :dateKey")
    suspend fun clearFixturesForDate(dateKey: String)

    @Query("DELETE FROM cached_fixtures")
    suspend fun clearAllFixtures()
}

@Dao
interface FootballCacheDao {
    @Query("SELECT * FROM football_api_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getPayload(cacheKey: String): CachedFootballPayloadEntity?

    @Query("SELECT * FROM football_api_cache WHERE cacheKey = :cacheKey LIMIT 1")
    fun observePayload(cacheKey: String): Flow<CachedFootballPayloadEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayload(entity: CachedFootballPayloadEntity)

    @Query("DELETE FROM football_api_cache WHERE expiresAtMs < :nowMs")
    suspend fun deleteExpired(nowMs: Long)

    @Query("DELETE FROM football_api_cache")
    suspend fun clearAll()
}

@Dao
interface PlayerPortraitDao {
    @Query("SELECT * FROM player_portraits WHERE internalPlayerId = :internalPlayerId LIMIT 1")
    suspend fun findByInternalId(internalPlayerId: String): PlayerPortraitEntity?

    @Query("SELECT * FROM player_portraits WHERE normalizedName = :normalizedName ORDER BY fetchedAtMs DESC LIMIT 5")
    suspend fun findByNormalizedName(normalizedName: String): List<PlayerPortraitEntity>

    @Query("SELECT * FROM player_portraits WHERE espnId = :espnId LIMIT 1")
    suspend fun findByEspnId(espnId: String): PlayerPortraitEntity?

    @Query("SELECT * FROM player_portraits WHERE apiFootballId = :apiFootballId LIMIT 1")
    suspend fun findByApiFootballId(apiFootballId: String): PlayerPortraitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPortrait(entity: PlayerPortraitEntity)

    @Query("DELETE FROM player_portraits WHERE expiresAtMs < :nowMs")
    suspend fun deleteExpired(nowMs: Long)

    @Query("DELETE FROM player_portraits")
    suspend fun clearAll()
}

@Dao
interface UnifiedChannelDao {
    @Query("SELECT * FROM unified_channels ORDER BY priorityRank ASC, displayName ASC")
    fun observeUnifiedChannels(): Flow<List<UnifiedChannelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUnifiedChannels(channels: List<UnifiedChannelEntity>)
}

@Dao
interface ChannelSourceDao {
    @Query("SELECT * FROM channel_sources ORDER BY latencyMs ASC")
    fun observeAllSources(): Flow<List<ChannelSourceEntity>>

    @Query("SELECT * FROM channel_sources")
    suspend fun getAllSourcesSnapshot(): List<ChannelSourceEntity>

    @Query(
        """
        SELECT * FROM channel_sources
        WHERE canonicalChannelId = :canonicalId
        ORDER BY CASE validationStatus
            WHEN 'WORKING' THEN 0
            WHEN 'UNSTABLE' THEN 1
            WHEN 'UNVERIFIED' THEN 2
            ELSE 3
        END ASC, latencyMs ASC
        """
    )
    suspend fun getSourcesForCanonical(canonicalId: String): List<ChannelSourceEntity>

    @Query("SELECT * FROM channel_sources WHERE streamUrl = :streamUrl LIMIT 1")
    suspend fun getByUrl(streamUrl: String): ChannelSourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSource(source: ChannelSourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSources(sources: List<ChannelSourceEntity>)

    @Query("DELETE FROM channel_sources WHERE sourceRepo = :repo")
    suspend fun deleteSourcesByRepo(repo: String)
}

@Dao
interface EpgProgrammeDao {
    @Query("SELECT * FROM epg_programmes WHERE endEpochMs >= :cutoffMs ORDER BY startEpochMs ASC")
    fun observeUpcomingAndCurrent(cutoffMs: Long): Flow<List<EpgProgrammeEntity>>

    @Query("SELECT * FROM epg_programmes WHERE endEpochMs >= :cutoffMs ORDER BY startEpochMs ASC")
    fun observeAllForMatching(cutoffMs: Long): Flow<List<EpgProgrammeEntity>>

    @Query("SELECT COUNT(*) FROM epg_programmes")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(programmes: List<EpgProgrammeEntity>)

    @Query("DELETE FROM epg_programmes")
    suspend fun clearAll()
}

