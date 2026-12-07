package com.example.performance

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.app.UiModeManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

enum class DevicePerformanceTier {
    LOW_BUDGET,
    BALANCED,
    FLAGSHIP
}

enum class ThermalSeverity(val level: Int) {
    COOL(0),
    MODERATE(1),
    HIGH(2),
    CRITICAL(3)
}

data class AdaptiveRuntimeConfig(
    val tier: DevicePerformanceTier = DevicePerformanceTier.BALANCED,
    val thermalSeverity: ThermalSeverity = ThermalSeverity.COOL,
    val isPowerSaveMode: Boolean = false,
    val underMemoryPressure: Boolean = false,
    val coolDownMode: Boolean = false,
    val isAndroidTv: Boolean = false,
    val totalRamMb: Int = 4096,
    val cpuCores: Int = 8,
    // Coil & bitmap memory budgets
    val coilMemoryPercent: Double = 0.18,
    val coilDiskCacheMb: Long = 96L,
    val useRgb565Images: Boolean = false,
    val imageCrossfadeMs: Int = 100,
    val posterDecodeWidth: Int = 280,
    val posterDecodeHeight: Int = 420,
    val heroDecodeWidth: Int = 960,
    val heroDecodeHeight: Int = 600,
    val continueCardWidth: Int = 520,
    val continueCardHeight: Int = 340,
    // Compose motion & background rotation budgets
    val enableInfiniteAnimations: Boolean = true,
    val enableRichMotion: Boolean = true,
    val enableAutoHeroRotation: Boolean = true,
    val heroRotationIntervalMs: Long = 6500L,
    // Network & startup staggering budgets
    val maxConcurrentHttpRequests: Int = 32,
    val maxHttpRequestsPerHost: Int = 8,
    val startupProbeLimit: Int = 12,
    val staggerStartupDelayMs: Long = 1200L,
    val startupCatalogPerAddonLimit: Int = 3,
    // ExoPlayer VOD & Live playback budgets
    val liveMinBufferMs: Int = 12_000,
    val liveMaxBufferMs: Int = 28_000,
    val liveTargetBufferBytes: Int = 20 * 1024 * 1024,
    val vodMinBufferMs: Int = 15_000,
    val vodMaxBufferMs: Int = 45_000,
    val vodBackBufferMs: Int = 20_000,
    val vodTargetBufferBytes: Int = 32 * 1024 * 1024,
    val videoWatchMinBufferMs: Int = 5_000,
    val videoWatchMaxBufferMs: Int = 20_000,
    val videoWatchTargetBufferBytes: Int = 14 * 1024 * 1024,
    val maxVideoHeightPx: Int = 1440,
    val playerPollIntervalMs: Long = 500L,
    // Torrent engine thermal & radio budgets
    val torrentConnectionsLimit: Int = 110,
    val torrentActiveDownloads: Int = 5,
    val torrentEnableLsd: Boolean = true,
    val torrentPollIntervalMs: Long = 550L
)

val LocalAdaptiveRuntimeConfig = staticCompositionLocalOf { AdaptiveRuntimeConfig() }

fun classifyPerformanceTier(
    totalRamMb: Int,
    isLowRamDevice: Boolean,
    cpuCores: Int,
    mediaPerformanceClass: Int = 0,
    isAndroidTv: Boolean = false
): DevicePerformanceTier {
    if (isLowRamDevice || totalRamMb in 1..3584 || cpuCores <= 4) {
        // Android TVs often report 2–3GB RAM with dedicated hardware decoders, keep them at least BALANCED
        // unless strictly low-ram <= 2GB.
        if (isAndroidTv && !isLowRamDevice && totalRamMb >= 2048) {
            return DevicePerformanceTier.BALANCED
        }
        return DevicePerformanceTier.LOW_BUDGET
    }
    if (mediaPerformanceClass >= Build.VERSION_CODES.TIRAMISU || (totalRamMb >= 6500 && cpuCores >= 6)) {
        return DevicePerformanceTier.FLAGSHIP
    }
    return DevicePerformanceTier.BALANCED
}

fun mapAndroidThermalStatus(status: Int): ThermalSeverity {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        when (status) {
            PowerManager.THERMAL_STATUS_NONE,
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalSeverity.COOL
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalSeverity.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalSeverity.HIGH
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalSeverity.CRITICAL
            else -> ThermalSeverity.COOL
        }
    } else {
        ThermalSeverity.COOL
    }
}

fun computeAdaptiveRuntimeConfig(
    tier: DevicePerformanceTier,
    thermalSeverity: ThermalSeverity = ThermalSeverity.COOL,
    isPowerSaveMode: Boolean = false,
    isAndroidTv: Boolean = false,
    totalRamMb: Int = 4096,
    cpuCores: Int = 8,
    underMemoryPressure: Boolean = false
): AdaptiveRuntimeConfig {
    val thermalHot = thermalSeverity.level >= ThermalSeverity.MODERATE.level
    val thermalSevere = thermalSeverity.level >= ThermalSeverity.HIGH.level
    val coolDownMode = tier == DevicePerformanceTier.LOW_BUDGET ||
        isPowerSaveMode ||
        thermalHot ||
        underMemoryPressure

    return when {
        coolDownMode && (tier == DevicePerformanceTier.LOW_BUDGET || thermalSevere || underMemoryPressure) -> {
            AdaptiveRuntimeConfig(
                tier = tier,
                thermalSeverity = thermalSeverity,
                isPowerSaveMode = isPowerSaveMode,
                underMemoryPressure = underMemoryPressure,
                coolDownMode = true,
                isAndroidTv = isAndroidTv,
                totalRamMb = totalRamMb,
                cpuCores = cpuCores,
                coilMemoryPercent = 0.10,
                coilDiskCacheMb = 48L,
                useRgb565Images = true,
                imageCrossfadeMs = 0,
                posterDecodeWidth = 196,
                posterDecodeHeight = 294,
                heroDecodeWidth = 640,
                heroDecodeHeight = 400,
                continueCardWidth = 380,
                continueCardHeight = 248,
                enableInfiniteAnimations = false,
                enableRichMotion = false,
                enableAutoHeroRotation = false,
                heroRotationIntervalMs = 10_000L,
                maxConcurrentHttpRequests = 16,
                maxHttpRequestsPerHost = 4,
                startupProbeLimit = 0,
                staggerStartupDelayMs = 2600L,
                startupCatalogPerAddonLimit = 2,
                liveMinBufferMs = 8_000,
                liveMaxBufferMs = 18_000,
                liveTargetBufferBytes = 10 * 1024 * 1024,
                vodMinBufferMs = 10_000,
                vodMaxBufferMs = 24_000,
                vodBackBufferMs = 8_000,
                vodTargetBufferBytes = 14 * 1024 * 1024,
                videoWatchMinBufferMs = 3_500,
                videoWatchMaxBufferMs = 14_000,
                videoWatchTargetBufferBytes = 9 * 1024 * 1024,
                maxVideoHeightPx = if (thermalSevere) 720 else 1080,
                playerPollIntervalMs = 900L,
                torrentConnectionsLimit = 50,
                torrentActiveDownloads = 3,
                torrentEnableLsd = false,
                torrentPollIntervalMs = 950L
            )
        }
        coolDownMode -> {
            // Balanced/Flagship temporarily warming up or in Battery Saver: stay smooth, shed thermal load.
            AdaptiveRuntimeConfig(
                tier = tier,
                thermalSeverity = thermalSeverity,
                isPowerSaveMode = isPowerSaveMode,
                underMemoryPressure = underMemoryPressure,
                coolDownMode = true,
                isAndroidTv = isAndroidTv,
                totalRamMb = totalRamMb,
                cpuCores = cpuCores,
                coilMemoryPercent = 0.14,
                coilDiskCacheMb = 64L,
                useRgb565Images = false,
                imageCrossfadeMs = 0,
                posterDecodeWidth = 240,
                posterDecodeHeight = 360,
                heroDecodeWidth = 800,
                heroDecodeHeight = 500,
                continueCardWidth = 440,
                continueCardHeight = 286,
                enableInfiniteAnimations = false,
                enableRichMotion = false,
                enableAutoHeroRotation = false,
                heroRotationIntervalMs = 9000L,
                maxConcurrentHttpRequests = 22,
                maxHttpRequestsPerHost = 6,
                startupProbeLimit = 6,
                staggerStartupDelayMs = 1800L,
                startupCatalogPerAddonLimit = 2,
                liveMinBufferMs = 10_000,
                liveMaxBufferMs = 22_000,
                liveTargetBufferBytes = 14 * 1024 * 1024,
                vodMinBufferMs = 12_000,
                vodMaxBufferMs = 30_000,
                vodBackBufferMs = 12_000,
                vodTargetBufferBytes = 20 * 1024 * 1024,
                videoWatchMinBufferMs = 4_500,
                videoWatchMaxBufferMs = 18_000,
                videoWatchTargetBufferBytes = 12 * 1024 * 1024,
                maxVideoHeightPx = 1080,
                playerPollIntervalMs = 750L,
                torrentConnectionsLimit = 75,
                torrentActiveDownloads = 4,
                torrentEnableLsd = false,
                torrentPollIntervalMs = 750L
            )
        }
        tier == DevicePerformanceTier.FLAGSHIP -> {
            AdaptiveRuntimeConfig(
                tier = tier,
                thermalSeverity = thermalSeverity,
                isPowerSaveMode = isPowerSaveMode,
                underMemoryPressure = underMemoryPressure,
                coolDownMode = false,
                isAndroidTv = isAndroidTv,
                totalRamMb = totalRamMb,
                cpuCores = cpuCores,
                coilMemoryPercent = 0.26,
                coilDiskCacheMb = 192L,
                useRgb565Images = false,
                imageCrossfadeMs = 180,
                posterDecodeWidth = 360,
                posterDecodeHeight = 540,
                heroDecodeWidth = 1280,
                heroDecodeHeight = 720,
                continueCardWidth = 640,
                continueCardHeight = 416,
                enableInfiniteAnimations = true,
                enableRichMotion = true,
                enableAutoHeroRotation = true,
                heroRotationIntervalMs = 5500L,
                maxConcurrentHttpRequests = 64,
                maxHttpRequestsPerHost = 12,
                startupProbeLimit = 24,
                staggerStartupDelayMs = 450L,
                startupCatalogPerAddonLimit = 4,
                liveMinBufferMs = 15_000,
                liveMaxBufferMs = 40_000,
                liveTargetBufferBytes = 32 * 1024 * 1024,
                vodMinBufferMs = 18_000,
                vodMaxBufferMs = 60_000,
                vodBackBufferMs = 35_000,
                vodTargetBufferBytes = 56 * 1024 * 1024,
                videoWatchMinBufferMs = 6_000,
                videoWatchMaxBufferMs = 28_000,
                videoWatchTargetBufferBytes = 22 * 1024 * 1024,
                maxVideoHeightPx = Int.MAX_VALUE,
                playerPollIntervalMs = 350L,
                torrentConnectionsLimit = 180,
                torrentActiveDownloads = 8,
                torrentEnableLsd = true,
                torrentPollIntervalMs = 400L
            )
        }
        else -> {
            AdaptiveRuntimeConfig(
                tier = DevicePerformanceTier.BALANCED,
                thermalSeverity = thermalSeverity,
                isPowerSaveMode = isPowerSaveMode,
                underMemoryPressure = underMemoryPressure,
                coolDownMode = false,
                isAndroidTv = isAndroidTv,
                totalRamMb = totalRamMb,
                cpuCores = cpuCores,
                coilMemoryPercent = if (isAndroidTv) 0.22 else 0.18,
                coilDiskCacheMb = 96L,
                useRgb565Images = false,
                imageCrossfadeMs = 100,
                posterDecodeWidth = if (isAndroidTv) 340 else 280,
                posterDecodeHeight = if (isAndroidTv) 510 else 420,
                heroDecodeWidth = if (isAndroidTv) 1280 else 960,
                heroDecodeHeight = if (isAndroidTv) 720 else 600,
                continueCardWidth = 520,
                continueCardHeight = 340,
                enableInfiniteAnimations = true,
                enableRichMotion = true,
                enableAutoHeroRotation = true,
                heroRotationIntervalMs = 6500L,
                maxConcurrentHttpRequests = 32,
                maxHttpRequestsPerHost = 8,
                startupProbeLimit = 12,
                staggerStartupDelayMs = 1200L,
                startupCatalogPerAddonLimit = 3,
                liveMinBufferMs = 12_000,
                liveMaxBufferMs = 28_000,
                liveTargetBufferBytes = 20 * 1024 * 1024,
                vodMinBufferMs = 15_000,
                vodMaxBufferMs = 45_000,
                vodBackBufferMs = 20_000,
                vodTargetBufferBytes = 32 * 1024 * 1024,
                videoWatchMinBufferMs = 5_000,
                videoWatchMaxBufferMs = 20_000,
                videoWatchTargetBufferBytes = 14 * 1024 * 1024,
                maxVideoHeightPx = if (isAndroidTv) Int.MAX_VALUE else 1440,
                playerPollIntervalMs = 500L,
                torrentConnectionsLimit = 110,
                torrentActiveDownloads = 5,
                torrentEnableLsd = true,
                torrentPollIntervalMs = 550L
            )
        }
    }
}

object DevicePerformanceMonitor {
    private val initialized = AtomicBoolean(false)
    private val _config = MutableStateFlow(AdaptiveRuntimeConfig())
    val config: StateFlow<AdaptiveRuntimeConfig> = _config.asStateFlow()

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var cachedTier: DevicePerformanceTier = DevicePerformanceTier.BALANCED
    @Volatile
    private var cachedTotalRamMb: Int = 4096
    @Volatile
    private var cachedCpuCores: Int = 8
    @Volatile
    private var cachedIsTv: Boolean = false
    @Volatile
    private var currentThermalSeverity: ThermalSeverity = ThermalSeverity.COOL
    @Volatile
    private var powerSaveActive: Boolean = false
    @Volatile
    private var memoryPressureActive: Boolean = false

    fun currentConfig(): AdaptiveRuntimeConfig = _config.value

    fun init(context: Context) {
        val appCtx = context.applicationContext ?: context
        appContext = appCtx
        if (!initialized.compareAndSet(false, true)) {
            refreshDynamicSignals(appCtx)
            return
        }

        val am = runCatching { appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager }.getOrNull()
        val memInfo = ActivityManager.MemoryInfo()
        val totalRamMb = runCatching {
            am?.getMemoryInfo(memInfo)
            (memInfo.totalMem / (1024L * 1024L)).toInt()
        }.getOrDefault(4096).coerceAtLeast(512)
        val isLowRam = runCatching { am?.isLowRamDevice == true }.getOrDefault(false)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val perfClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { Build.VERSION.MEDIA_PERFORMANCE_CLASS }.getOrDefault(0)
        } else {
            0
        }
        val isTv = detectIsAndroidTv(appCtx)

        cachedTotalRamMb = totalRamMb
        cachedCpuCores = cores
        cachedIsTv = isTv
        cachedTier = classifyPerformanceTier(
            totalRamMb = totalRamMb,
            isLowRamDevice = isLowRam,
            cpuCores = cores,
            mediaPerformanceClass = perfClass,
            isAndroidTv = isTv
        )

        val pm = runCatching { appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
        if (pm != null) {
            powerSaveActive = runCatching { pm.isPowerSaveMode }.getOrDefault(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                currentThermalSeverity = runCatching { mapAndroidThermalStatus(pm.currentThermalStatus) }
                    .getOrDefault(ThermalSeverity.COOL)
                runCatching {
                    pm.addThermalStatusListener { status ->
                        currentThermalSeverity = mapAndroidThermalStatus(status)
                        recompute()
                    }
                }
            }
        }

        runCatching {
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    refreshDynamicSignals(appCtx)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
        }

        recompute()
    }

    fun refreshDynamicSignals(context: Context? = appContext) {
        val ctx = context ?: return
        val pm = runCatching { ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
        if (pm != null) {
            powerSaveActive = runCatching { pm.isPowerSaveMode }.getOrDefault(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                currentThermalSeverity = runCatching { mapAndroidThermalStatus(pm.currentThermalStatus) }
                    .getOrDefault(ThermalSeverity.COOL)
            }
        }
        cachedIsTv = detectIsAndroidTv(ctx)
        recompute()
    }

    @Suppress("DEPRECATION")
    fun onMemoryPressure(trimLevel: Int) {
        memoryPressureActive = trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW &&
            trimLevel != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        recompute()
    }

    fun clearMemoryPressure() {
        if (memoryPressureActive) {
            memoryPressureActive = false
            recompute()
        }
    }

    private fun recompute() {
        _config.value = computeAdaptiveRuntimeConfig(
            tier = cachedTier,
            thermalSeverity = currentThermalSeverity,
            isPowerSaveMode = powerSaveActive,
            isAndroidTv = cachedIsTv,
            totalRamMb = cachedTotalRamMb,
            cpuCores = cachedCpuCores,
            underMemoryPressure = memoryPressureActive
        )
    }

    fun detectIsAndroidTv(context: Context): Boolean {
        val uiModeManager = runCatching {
            context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        }.getOrNull()
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val configUiMode = context.resources?.configuration?.uiMode ?: 0
        if ((configUiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val pm = context.packageManager
        return runCatching { pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }.getOrDefault(false)
    }
}
