package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.imageLoader
import coil.memory.MemoryCache
import com.example.performance.DevicePerformanceMonitor
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class BeyondApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        DevicePerformanceMonitor.init(this)
        com.example.beyond.notifications.BeyondNotificationSyncWorker.schedulePeriodic(this)
        com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueWhenConnected(this)
    }

    override fun newImageLoader(): ImageLoader {
        DevicePerformanceMonitor.init(this)
        val cfg = DevicePerformanceMonitor.currentConfig()
        val imageHttpClient = httpClient(connectTimeoutSec = 10L, readTimeoutSec = 15L)

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(cfg.coilMemoryPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("beyond_image_cache"))
                    .maxSizeBytes(cfg.coilDiskCacheMb * 1024L * 1024L)
                    .build()
            }
            .bitmapConfig(if (cfg.useRgb565Images) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .allowHardware(!cfg.useRgb565Images)
            .respectCacheHeaders(false)
            .crossfade(cfg.imageCrossfadeMs)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        DevicePerformanceMonitor.onMemoryPressure(level)
        @Suppress("DEPRECATION")
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            runCatching { imageLoader.memoryCache?.clear() }
        }
    }

    companion object {
        val sharedHttpClient: OkHttpClient by lazy {
            val cfg = DevicePerformanceMonitor.currentConfig()
            val dispatcher = Dispatcher().apply {
                maxRequests = cfg.maxConcurrentHttpRequests
                maxRequestsPerHost = cfg.maxHttpRequestsPerHost
            }
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(
                    ConnectionPool(
                        if (cfg.coolDownMode) 4 else 8,
                        if (cfg.coolDownMode) 1 else 2,
                        TimeUnit.MINUTES
                    )
                )
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        fun httpClient(
            connectTimeoutSec: Long = 10L,
            readTimeoutSec: Long = 20L,
            followRedirects: Boolean = true
        ): OkHttpClient {
            return sharedHttpClient.newBuilder()
                .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
                .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .build()
        }
    }
}
