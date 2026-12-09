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
        private val dohHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .writeTimeout(3, TimeUnit.SECONDS)
                .build()
        }

        private val resilientDns: okhttp3.Dns by lazy {
            val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<java.net.InetAddress>>>()
            val ipv4Regex = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")
            val endpoints = listOf(
                "https://1.1.1.1/dns-query",
                "https://8.8.8.8/resolve"
            )
            object : okhttp3.Dns {
                override fun lookup(hostname: String): List<java.net.InetAddress> {
                    val cleanHost = hostname.trim()
                    try {
                        return okhttp3.Dns.SYSTEM.lookup(cleanHost)
                    } catch (sysErr: java.net.UnknownHostException) {
                        if (cleanHost.equals("localhost", ignoreCase = true) ||
                            ipv4Regex.matches(cleanHost) ||
                            cleanHost.contains(':')
                        ) {
                            throw sysErr
                        }
                        val now = System.currentTimeMillis()
                        val cached = cache[cleanHost]
                        if (cached != null && now - cached.first < 5 * 60_000L && cached.second.isNotEmpty()) {
                            return cached.second
                        }
                        val resolved = resolveViaDoh(cleanHost)
                        if (resolved.isNotEmpty()) {
                            cache[cleanHost] = now to resolved
                            return resolved
                        }
                        throw sysErr
                    }
                }

                private fun resolveViaDoh(host: String): List<java.net.InetAddress> {
                    val encoded = java.net.URLEncoder.encode(host, "UTF-8")
                    for (base in endpoints) {
                        val list = runCatching {
                            val req = okhttp3.Request.Builder()
                                .url("$base?name=$encoded&type=A")
                                .header("Accept", "application/dns-json")
                                .build()
                            dohHttpClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) return@use emptyList()
                                val body = resp.body?.string().orEmpty()
                                val json = org.json.JSONObject(body)
                                val answers = json.optJSONArray("Answer") ?: return@use emptyList()
                                buildList {
                                    for (i in 0 until answers.length()) {
                                        val ans = answers.optJSONObject(i) ?: continue
                                        if (ans.optInt("type", -1) == 1) {
                                            val ip = ans.optString("data").trim()
                                            if (ipv4Regex.matches(ip)) {
                                                add(java.net.InetAddress.getByName(ip))
                                            }
                                        }
                                    }
                                }
                            }
                        }.getOrDefault(emptyList())
                        if (list.isNotEmpty()) return list
                    }
                    return emptyList()
                }
            }
        }

        val sharedHttpClient: OkHttpClient by lazy {
            val cfg = DevicePerformanceMonitor.currentConfig()
            val dispatcher = Dispatcher().apply {
                maxRequests = cfg.maxConcurrentHttpRequests
                maxRequestsPerHost = cfg.maxHttpRequestsPerHost
            }
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .dns(resilientDns)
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
