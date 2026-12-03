package com.example.ui.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

@OptIn(UnstableApi::class)
object PlayerMediaCache {
    private const val MAX_CACHE_BYTES = 512L * 1024L * 1024L // 512 MB LRU disk cache for HTTP streams

    @Volatile
    private var simpleCache: SimpleCache? = null
    private val cacheLock = Any()

    fun getOrCreateCache(context: Context): SimpleCache {
        simpleCache?.let { return it }
        synchronized(cacheLock) {
            simpleCache?.let { return it }
            val appCtx = context.applicationContext
            val cacheDir = File(appCtx.cacheDir, "beyond_http_media_cache").apply { mkdirs() }
            val dbProvider = StandaloneDatabaseProvider(appCtx)
            return SimpleCache(cacheDir, LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES), dbProvider).also {
                simpleCache = it
            }
        }
    }

    fun buildDataSourceFactory(
        context: Context,
        upstreamFactory: DataSource.Factory,
        bypassDiskCache: Boolean
    ): DataSource.Factory {
        if (bypassDiskCache) return upstreamFactory
        return try {
            CacheDataSource.Factory()
                .setCache(getOrCreateCache(context))
                .setUpstreamDataSourceFactory(upstreamFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } catch (_: Throwable) {
            upstreamFactory
        }
    }
}
