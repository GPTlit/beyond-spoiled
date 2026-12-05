package com.example.live.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LiveProviderEntity::class,
        LiveChannelEntity::class,
        ChannelMappingEntity::class,
        CachedFixtureEntity::class,
        PlayerPortraitEntity::class,
        UnifiedChannelEntity::class,
        ChannelSourceEntity::class,
        EpgProgrammeEntity::class,
        RepoSyncDiagnosticEntity::class,
        CachedFootballPayloadEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class LiveDatabase : RoomDatabase() {
    abstract fun providerDao(): LiveProviderDao
    abstract fun channelDao(): LiveChannelDao
    abstract fun mappingDao(): ChannelMappingDao
    abstract fun fixtureDao(): CachedFixtureDao
    abstract fun playerPortraitDao(): PlayerPortraitDao
    abstract fun unifiedChannelDao(): UnifiedChannelDao
    abstract fun channelSourceDao(): ChannelSourceDao
    abstract fun epgProgrammeDao(): EpgProgrammeDao
    abstract fun repoSyncDiagnosticDao(): RepoSyncDiagnosticDao
    abstract fun footballCacheDao(): FootballCacheDao

    companion object {
        @Volatile
        private var INSTANCE: LiveDatabase? = null

        fun getInstance(context: Context): LiveDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    LiveDatabase::class.java,
                    "beyond_live_module.db"
                ).fallbackToDestructiveMigration(true).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
