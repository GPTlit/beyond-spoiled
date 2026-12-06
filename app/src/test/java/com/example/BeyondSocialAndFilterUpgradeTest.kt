package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.models.LiveChannel
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import com.example.prefs.AppLanguage
import com.example.prefs.ThemeMode
import com.example.prefs.UserPreferencesStore
import com.example.prefs.stringsFor
import com.example.reminders.ReleaseReminderManager
import com.example.reminders.ReleaseReminderStore
import com.example.ui.player.BeyondCircularLoader
import com.example.ui.profile.ProfileScreen
import com.example.ui.theme.BeyondSpoiledTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondSocialAndFilterUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `player BeyondCircularLoader renders moving beyond wordmark and Low Capacity label`() {
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                BeyondCircularLoader()
            }
        }
        composeRule.onNodeWithTag("beyond_circular_loader").assertIsDisplayed()
        composeRule.onNodeWithTag("player_loader_beyond_text").assertIsDisplayed()
        composeRule.onNodeWithTag("player_loader_low_capacity_text").assertIsDisplayed()
        composeRule.onNodeWithText("beyond").assertIsDisplayed()
        composeRule.onNodeWithText("Low Capacity").assertIsDisplayed()
    }

    @Test
    fun `profile screen renders Spoiled Team footer, contact details, theme and language selectors, and omits external redirects`() {
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.LIGHT) {
                ProfileScreen(
                    themeMode = ThemeMode.LIGHT,
                    appLanguage = AppLanguage.EN,
                    onBack = {},
                    onOpenTvRemote = {},
                    onOpenAddons = {}
                )
            }
        }
        composeRule.onNodeWithTag("profile_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_addons_button").assertDoesNotExist()
        composeRule.onNodeWithTag("profile_list").performScrollToNode(hasTestTag("profile_tv_remote_button"))
        composeRule.onNodeWithTag("profile_tv_remote_button").assertIsDisplayed()

        // External redirects and hidden toggles must not appear in UI
        composeRule.onNodeWithText("Mangayomi", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("NewPipe", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("FMHY", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("StreamRIP", substring = true, ignoreCase = true).assertDoesNotExist()

        // Scroll to contact & footer
        composeRule.onNodeWithTag("profile_list").performScrollToNode(hasTestTag("profile_footer_credit"))
        composeRule.onNodeWithText("+222 26749039", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("myself15_10", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("ahmedsalem_cam10", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Beyond: A Native Android App Built by Spoiled Team").assertIsDisplayed()
    }

    @Test
    fun `user preferences store persists EN, AR RTL, FR and theme modes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = UserPreferencesStore(context)

        store.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, store.themeMode.value)

        store.setAppLanguage(AppLanguage.AR)
        assertEquals(AppLanguage.AR, store.appLanguage.value)
        assertTrue(AppLanguage.AR.isRtl)
        assertEquals("الملف الشخصي", stringsFor(AppLanguage.AR).profileTitle)

        store.setAppLanguage(AppLanguage.FR)
        assertEquals(AppLanguage.FR, store.appLanguage.value)
        assertFalse(AppLanguage.FR.isRtl)
        assertEquals("Profil", stringsFor(AppLanguage.FR).profileTitle)

        store.setThemeMode(ThemeMode.DARK)
        store.setAppLanguage(AppLanguage.EN)
    }

    @Test
    fun `release reminder auto-clears from store after dispatchNotificationAndConsume`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mediaId = "test_movie_reminder_99"
        ReleaseReminderManager.cancelReminder(context, mediaId)
        assertFalse(ReleaseReminderStore.isReminderArmed(context, mediaId))

        ReleaseReminderManager.scheduleReminder(
            context = context,
            mediaId = mediaId,
            title = "Beyond Test Film",
            mediaType = "MOVIE"
        )
        assertTrue(ReleaseReminderStore.isReminderArmed(context, mediaId))

        ReleaseReminderManager.dispatchNotificationAndConsume(
            context = context,
            mediaId = mediaId,
            title = "Beyond Test Film",
            message = "Now released"
        )
        assertFalse(ReleaseReminderStore.isReminderArmed(context, mediaId))
    }

    @Test
    fun `live channel directory filter supports YouTube filter categories, target regions, and ISO languages`() {
        val channels = listOf(
            LiveChannel(
                id = "ch_tn_ar",
                providerId = "p1",
                name = "Watania Sport",
                streamUrl = "https://cdn.example.org/tn.m3u8",
                category = "Sports",
                countryCode = "TN",
                languageCode = "ara",
                isSports = true,
                isFootball = true,
                isArabic = true
            ),
            LiveChannel(
                id = "ch_ma_fr",
                providerId = "p1",
                name = "Arryadia Live",
                streamUrl = "https://cdn.example.org/ma.m3u8",
                category = "Sports",
                countryCode = "MA",
                languageCode = "fr",
                isSports = true,
                isFootball = true,
                isArabic = false
            ),
            LiveChannel(
                id = "ch_intl_es",
                providerId = "p1",
                name = "LaLiga TV",
                streamUrl = "https://cdn.example.org/es.m3u8",
                category = "Sports",
                countryCode = "ES",
                languageCode = "spa",
                isSports = true,
                isFootball = true,
                isArabic = false
            ),
            LiveChannel(
                id = "ch_mr_en",
                providerId = "p1",
                name = "Nouakchott English",
                streamUrl = "https://cdn.example.org/mr.m3u8",
                category = "News",
                countryCode = "MR",
                languageCode = "en",
                isSports = false,
                isFootball = false,
                isArabic = false
            )
        )

        val arabicSportsTunisia = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = channels,
            selectedCategory = "Arabic Sports",
            searchQuery = "",
            selectedRegion = "Tunisia",
            selectedLanguage = "Arabic"
        )
        assertEquals(listOf("ch_tn_ar"), arabicSportsTunisia.map { it.id })

        val frenchMorocco = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = channels,
            selectedCategory = "International Sports",
            searchQuery = "",
            selectedRegion = "Morocco",
            selectedLanguage = "French"
        )
        assertEquals(listOf("ch_ma_fr"), frenchMorocco.map { it.id })

        val spanishOnly = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = channels,
            selectedCategory = "All",
            searchQuery = "",
            selectedRegion = "All Regions",
            selectedLanguage = "Spanish"
        )
        assertEquals(listOf("ch_intl_es"), spanishOnly.map { it.id })

        val mauritaniaEnglish = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = channels,
            selectedCategory = "All",
            searchQuery = "",
            selectedRegion = "Mauritania",
            selectedLanguage = "English"
        )
        assertEquals(listOf("ch_mr_en"), mauritaniaEnglish.map { it.id })
    }
}
