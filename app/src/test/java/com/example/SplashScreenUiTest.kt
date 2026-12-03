package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.beyond.splash.BeyondSplashScreen
import com.example.ui.theme.BeyondSpoiledTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SplashScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `beyond splash screen renders animated logo and invokes onFinished after timeline`() {
        var finished = false
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            BeyondSpoiledTheme {
                BeyondSplashScreen(onFinished = { finished = true })
            }
        }

        composeRule.onNodeWithTag("beyond_splash_screen").assertIsDisplayed()

        // Step clock forward past entrance (1500ms) + shimmer (1200ms) + pause (250ms) + exit fade (450ms)
        repeat(45) {
            composeRule.mainClock.advanceTimeBy(100L)
        }
        composeRule.waitForIdle()

        assertTrue("Expected BeyondSplashScreen to invoke onFinished after completing animation", finished)
    }
}
