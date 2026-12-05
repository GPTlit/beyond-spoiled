package com.example

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.performance.AdaptiveRuntimeConfig
import com.example.performance.DevicePerformanceTier
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.performance.ThermalSeverity
import com.example.performance.classifyPerformanceTier
import com.example.performance.computeAdaptiveRuntimeConfig
import com.example.performance.mapAndroidThermalStatus
import com.example.ui.BeyondApp
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.player.BeyondCircularLoader
import com.example.ui.theme.BeyondSpoiledTheme
import com.example.ui.tv.isTvOrWideRailLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DevicePerformanceAndTvAdaptationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `classifyPerformanceTier detects low budget, balanced, flagship, and Android TV tiers accurately`() {
        assertEquals(
            DevicePerformanceTier.LOW_BUDGET,
            classifyPerformanceTier(totalRamMb = 3072, isLowRamDevice = false, cpuCores = 8)
        )
        assertEquals(
            DevicePerformanceTier.LOW_BUDGET,
            classifyPerformanceTier(totalRamMb = 4096, isLowRamDevice = true, cpuCores = 8)
        )
        assertEquals(
            DevicePerformanceTier.LOW_BUDGET,
            classifyPerformanceTier(totalRamMb = 4096, isLowRamDevice = false, cpuCores = 4)
        )
        assertEquals(
            DevicePerformanceTier.BALANCED,
            classifyPerformanceTier(totalRamMb = 4096, isLowRamDevice = false, cpuCores = 8)
        )
        assertEquals(
            DevicePerformanceTier.FLAGSHIP,
            classifyPerformanceTier(totalRamMb = 8192, isLowRamDevice = false, cpuCores = 8)
        )
        assertEquals(
            DevicePerformanceTier.BALANCED,
            classifyPerformanceTier(
                totalRamMb = 2048,
                isLowRamDevice = false,
                cpuCores = 4,
                isAndroidTv = true
            )
        )
    }

    @Test
    fun `computeAdaptiveRuntimeConfig scales aggressively down on low budget and overheating, and scales up on cool flagship`() {
        val lowBudget = computeAdaptiveRuntimeConfig(
            tier = DevicePerformanceTier.LOW_BUDGET,
            thermalSeverity = ThermalSeverity.COOL
        )
        val coolFlagship = computeAdaptiveRuntimeConfig(
            tier = DevicePerformanceTier.FLAGSHIP,
            thermalSeverity = ThermalSeverity.COOL
        )
        val hotFlagship = computeAdaptiveRuntimeConfig(
            tier = DevicePerformanceTier.FLAGSHIP,
            thermalSeverity = ThermalSeverity.HIGH
        )
        val moderateBalanced = computeAdaptiveRuntimeConfig(
            tier = DevicePerformanceTier.BALANCED,
            thermalSeverity = ThermalSeverity.MODERATE
        )

        assertTrue(lowBudget.coolDownMode)
        assertTrue(lowBudget.useRgb565Images)
        assertFalse(lowBudget.enableInfiniteAnimations)
        assertFalse(lowBudget.enableRichMotion)
        assertFalse(lowBudget.enableAutoHeroRotation)
        assertEquals(0, lowBudget.startupProbeLimit)
        assertFalse(lowBudget.torrentEnableLsd)
        assertTrue(lowBudget.coilMemoryPercent < coolFlagship.coilMemoryPercent)
        assertTrue(lowBudget.maxConcurrentHttpRequests < coolFlagship.maxConcurrentHttpRequests)
        assertTrue(lowBudget.vodTargetBufferBytes < coolFlagship.vodTargetBufferBytes)
        assertTrue(lowBudget.torrentConnectionsLimit < coolFlagship.torrentConnectionsLimit)

        assertFalse(coolFlagship.coolDownMode)
        assertFalse(coolFlagship.useRgb565Images)
        assertTrue(coolFlagship.enableInfiniteAnimations)
        assertTrue(coolFlagship.enableRichMotion)
        assertTrue(coolFlagship.enableAutoHeroRotation)
        assertEquals(Int.MAX_VALUE, coolFlagship.maxVideoHeightPx)
        assertTrue(coolFlagship.torrentEnableLsd)

        assertTrue(hotFlagship.coolDownMode)
        assertFalse(hotFlagship.enableInfiniteAnimations)
        assertFalse(hotFlagship.enableAutoHeroRotation)
        assertTrue(hotFlagship.maxVideoHeightPx <= 720)
        assertFalse(hotFlagship.torrentEnableLsd)

        assertTrue(moderateBalanced.coolDownMode)
        assertEquals(1080, moderateBalanced.maxVideoHeightPx)
    }

    @Test
    fun `mapAndroidThermalStatus and wide TV rail threshold behave as expected`() {
        assertEquals(ThermalSeverity.COOL, mapAndroidThermalStatus(PowerManager.THERMAL_STATUS_NONE))
        assertEquals(ThermalSeverity.MODERATE, mapAndroidThermalStatus(PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals(ThermalSeverity.HIGH, mapAndroidThermalStatus(PowerManager.THERMAL_STATUS_SEVERE))
        assertEquals(ThermalSeverity.CRITICAL, mapAndroidThermalStatus(PowerManager.THERMAL_STATUS_CRITICAL))

        assertTrue(isTvOrWideRailLayout(isAndroidTv = true, availableWidthDp = 500f))
        assertTrue(isTvOrWideRailLayout(isAndroidTv = false, availableWidthDp = 960f))
        assertFalse(isTvOrWideRailLayout(isAndroidTv = false, availableWidthDp = 411f))
    }

    @Test
    fun `beyondApp shows left TV navigation rail when running on Android TV`() {
        val tvConfig = computeAdaptiveRuntimeConfig(
            tier = DevicePerformanceTier.BALANCED,
            thermalSeverity = ThermalSeverity.COOL,
            isAndroidTv = true
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                CompositionLocalProvider(LocalAdaptiveRuntimeConfig provides tvConfig) {
                    BeyondApp()
                }
            }
        }

        composeRule.onNodeWithTag("beyond_tv_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_live").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_search").assertIsDisplayed()
    }

    @Test
    fun `beyondLoaders degrade cleanly without infinite animations in cooldown or low budget mode`() {
        val lowBudget = AdaptiveRuntimeConfig(
            tier = DevicePerformanceTier.LOW_BUDGET,
            coolDownMode = true,
            enableInfiniteAnimations = false,
            enableRichMotion = false
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                CompositionLocalProvider(LocalAdaptiveRuntimeConfig provides lowBudget) {
                    androidx.compose.foundation.layout.Column {
                        BeyondWaveLoader()
                        BeyondCircularLoader()
                    }
                }
            }
        }

        composeRule.onNodeWithTag("beyond_infinity_loader").assertIsDisplayed()
        composeRule.onNodeWithTag("beyond_circular_loader").assertIsDisplayed()
        composeRule.onNodeWithTag("player_loader_beyond_text").assertIsDisplayed()
    }
}
