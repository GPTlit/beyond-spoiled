package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Beyond", appName)
    }

    @Test
    fun `main activity launches without crashing and shows Beyond`() {
        composeTestRule.onNodeWithText("Beyond").assertIsDisplayed()
    }

    @Test
    fun `profile button opens full-page profile screen and back arrow returns to home`() {
        composeTestRule.onNodeWithTag("header_sign_in_button").performClick()
        composeTestRule.onNodeWithTag("profile_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("profile_back_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("profile_back_button").performClick()
        composeTestRule.onNodeWithTag("beyond_home_screen").assertIsDisplayed()
    }

    @Test
    fun `homepage shows top shelf search bar and opens search screen when tapped`() {
        composeTestRule.onNodeWithTag("home_search_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_search_bar").performClick()
        composeTestRule.onNodeWithTag("search_screen").assertIsDisplayed()
    }

    @Test
    fun `bottom navigation places LIVE dead center between movies and anime with downloads on far right`() {
        val homeBounds = composeTestRule.onNodeWithTag("nav_home").getUnclippedBoundsInRoot()
        val moviesBounds = composeTestRule.onNodeWithTag("nav_movies").getUnclippedBoundsInRoot()
        val liveBounds = composeTestRule.onNodeWithTag("nav_live").getUnclippedBoundsInRoot()
        val animeBounds = composeTestRule.onNodeWithTag("nav_anime").getUnclippedBoundsInRoot()
        val downloadsBounds = composeTestRule.onNodeWithTag("nav_downloads").getUnclippedBoundsInRoot()

        assertTrue(homeBounds.left < moviesBounds.left)
        assertTrue(moviesBounds.left < liveBounds.left)
        assertTrue(liveBounds.left < animeBounds.left)
        assertTrue(animeBounds.left < downloadsBounds.left)

        val navMidpoint = (homeBounds.left.value + downloadsBounds.right.value) / 2f
        val liveCenter = (liveBounds.left.value + liveBounds.right.value) / 2f
        assertTrue("LIVE button should be centered (mid=$navMidpoint, live=$liveCenter)", kotlin.math.abs(navMidpoint - liveCenter) < 2.0f)
    }

    @Test
    fun `quality preset picker finds lower resolution streams from hidden pool`() {
        val candidates = listOf(
            com.example.data.stremio.model.StremioStream(
                name = "Torrentio",
                title = "Movie.2024.1080p.BluRay.Arabic.x264",
                infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
            ),
            com.example.data.stremio.model.StremioStream(
                name = "Torrentio",
                title = "Movie.2024.720p.WEB-DL.x264",
                infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            ),
            com.example.data.stremio.model.StremioStream(
                name = "Torrentio",
                title = "Movie.2024.480p.HDRip",
                infoHash = "cccccccccccccccccccccccccccccccccccccccc"
            )
        )
        assertEquals(0, com.example.ui.player.findCandidateIndexForQuality(candidates, com.example.ui.player.StreamQualityTier.AUTO))
        assertEquals(0, com.example.ui.player.findCandidateIndexForQuality(candidates, com.example.ui.player.StreamQualityTier.Q_1080P))
        assertEquals(1, com.example.ui.player.findCandidateIndexForQuality(candidates, com.example.ui.player.StreamQualityTier.Q_720P))
        assertEquals(2, com.example.ui.player.findCandidateIndexForQuality(candidates, com.example.ui.player.StreamQualityTier.Q_480P))
    }

    @Test
    fun `subtitle appearance preferences persist stroke background color and size`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = com.example.ui.player.SubtitleAppearanceConfig(
            strokeEnabled = false,
            backgroundMode = com.example.ui.player.SubtitleBackgroundMode.SOLID,
            textColorArgb = 0xFF38BDF8.toInt(),
            textSizeSp = 24f
        )
        com.example.ui.player.saveSubtitleStyle(context, config)
        val loaded = com.example.ui.player.loadSubtitleStyle(context)
        assertEquals(config, loaded)
    }
}
