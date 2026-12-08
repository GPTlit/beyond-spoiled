package com.example

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.BeyondBusinessRepository
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.business.FreeContentConfig
import com.example.beyond.business.GlobalAppConfig
import com.example.beyond.business.UserEntitlements
import com.example.beyond.ui.SubscriptionAndBankilySheet
import com.example.beyond.ui.admin.AdminNotificationsSection
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import com.example.prefs.MediaTextLocalizer
import com.example.prefs.stringsFor
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BeyondSignInLockReferralAndLocalizerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `unique referral code resolver assigns distinct codes per account and blanks shared BEYOND`() {
        assertEquals("", BeyondBusinessRepository.resolveUniqueUserReferralCode(null, "BEYOND"))
        assertEquals("", BeyondBusinessRepository.resolveUniqueUserReferralCode("   ", "ABC12345"))

        val codeA = BeyondBusinessRepository.resolveUniqueUserReferralCode("uid_alpha_1", "BEYOND")
        val codeB = BeyondBusinessRepository.resolveUniqueUserReferralCode("uid_beta_2", "BEYOND")
        val codeNull = BeyondBusinessRepository.resolveUniqueUserReferralCode("uid_gamma_3", "null")

        assertTrue(codeA.startsWith("BYD") && codeA.length == 10)
        assertTrue(codeB.startsWith("BYD") && codeB.length == 10)
        assertTrue(codeNull.startsWith("BYD") && codeNull.length == 10)
        assertNotEquals(codeA, codeB)
        assertNotEquals(codeA, codeNull)

        // Idempotent for same UID
        assertEquals(codeA, BeyondBusinessRepository.resolveUniqueUserReferralCode("uid_alpha_1", ""))

        // Preserves valid server-assigned unique code
        assertEquals("BYD778899", BeyondBusinessRepository.resolveUniqueUserReferralCode("uid_alpha_1", "byd778899"))
    }

    @Test
    fun `master app lock switch off persists across repository reload and unlocks media`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("beyond_business_snapshot", Context.MODE_PRIVATE).edit().clear().commit()

        val repo1 = BeyondBusinessRepository(app)
        // Default state starts with strictPaywallEnabled = true
        assertTrue(repo1.state.value.globalConfig.freeContentConfig.strictPaywallEnabled)
        assertFalse(repo1.isMediaPlayable(mediaId = "m1", title = "Paid Movie", mediaType = "MOVIE"))

        // Admin disables Master App Lock
        val unlockedCfg = FreeContentConfig(
            strictPaywallEnabled = false,
            freeMovies = emptyList(),
            freeChannels = emptyList(),
            freeSections = emptyList()
        )
        repo1.adminUpdateFreeContentAndAddons(unlockedCfg, addonsConfig = null)
        assertFalse(repo1.state.value.globalConfig.freeContentConfig.strictPaywallEnabled)
        assertTrue(repo1.isMediaPlayable(mediaId = "m1", title = "Paid Movie", mediaType = "MOVIE"))

        // Recreate repository (simulates cold relaunch): unlock state must persist immediately
        val repo2 = BeyondBusinessRepository(app)
        assertFalse(repo2.state.value.globalConfig.freeContentConfig.strictPaywallEnabled)
        assertTrue(repo2.isMediaPlayable(mediaId = "m1", title = "Paid Movie", mediaType = "MOVIE"))
    }

    @Test
    fun `signed out user sees masked invite code and is prompted to sign in before subscribing or redeeming`() {
        var signInRequests = 0
        var redeemCalls = 0
        val signedOutPremiumViewState = BeyondBootstrapState(
            userCountryCode = "MR",
            userId = null,
            myReferralCode = "BEYOND",
            entitlements = UserEntitlements(tier = "PREMIUM", isPremium = true, expiresAtEpochMs = System.currentTimeMillis() + 86_400_000L),
            globalConfig = GlobalAppConfig(
                referralsEnabled = true,
                bankilyEnabled = true
            )
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.EN)) {
                BeyondSpoiledTheme {
                    SubscriptionAndBankilySheet(
                        state = signedOutPremiumViewState,
                        isSignedIn = false,
                        isBusy = false,
                        latestBankilyResult = null,
                        initialTab = 2,
                        onSubmitBankily = { _, _, _, _, _, _, _ -> },
                        onInitiateCardCheckout = { _, _ -> },
                        onRedeemCode = { redeemCalls++ },
                        onApplyReferralCode = {},
                        onSignInRequested = { signInRequests++ },
                        onClearBankilyResult = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // Shared fallback code is hidden while signed out
        composeRule.onNodeWithText("—").assertIsDisplayed()

        // Switch to REDEEM tab and tap Submit while signed out -> prompts sign-in instead of redeeming
        composeRule.onNodeWithTag("billing_tab_redeem").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redeem_code_submit").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redeem_code_submit").performClick()
        assertEquals(1, signInRequests)
        assertEquals(0, redeemCalls)

        // Switch to PLANS tab and tap Choose Plan while signed out -> prompts sign-in
        composeRule.onNodeWithTag("billing_tab_plans_and_pay").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("billing_lazy_column").performScrollToNode(androidx.compose.ui.test.hasTestTag("plans_horizontal_pager"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("plan_choose_1_month").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("plan_choose_1_month").assertIsDisplayed()
        composeRule.onNodeWithTag("plan_choose_1_month").performClick()
        assertEquals(2, signInRequests)
    }

    @Test
    fun `scheduled notification presets enable schedule button and populate timestamp`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = BeyondBusinessViewModel(app)
        composeRule.setContent {
            BeyondSpoiledTheme {
                AdminNotificationsSection(businessViewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_schedule_notification_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("admin_notif_title_input").performTextInput("Match Tonight")
        composeRule.onNodeWithTag("admin_notif_body_input").performTextInput("Kickoff in 15 minutes")
        composeRule.onNodeWithTag("admin_schedule_preset_15m").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_schedule_preset_15m").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_schedule_clear_button").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_schedule_notification_button").assertIsEnabled()

        // Tapping Clear disables schedule button again
        composeRule.onNodeWithTag("admin_schedule_clear_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_schedule_notification_button").assertIsNotEnabled()
    }

    @Test
    fun `media text localizer detects arabic text parses translate json and reads cache`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(MediaTextLocalizer.isMostlyArabic("فيلم أكشن ومغامرة مشوق"))
        assertFalse(MediaTextLocalizer.isMostlyArabic("An epic sci-fi adventure across galaxies"))

        val samplePayload = """[[["مغامرة خيال علمي ملحمي","An epic sci-fi adventure",null,null,1]],null,"en"]"""
        val parsed = MediaTextLocalizer.parseTranslatePayload(samplePayload)
        assertEquals("مغامرة خيال علمي ملحمي", parsed)

        // Already-Arabic string short-circuits cleanly without network call
        val arInput = "قصة بطل يدافع عن مدينته"
        assertEquals(arInput, MediaTextLocalizer.getCachedOrNull(app, arInput, AppLanguage.AR))
        assertEquals(arInput, MediaTextLocalizer.localizeDescription(app, arInput, AppLanguage.AR))
    }
}
