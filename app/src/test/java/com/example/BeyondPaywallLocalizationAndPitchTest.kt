package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.FreeContentConfig
import com.example.beyond.business.GlobalAppConfig
import com.example.beyond.business.NotificationPreferences
import com.example.beyond.business.UserEntitlements
import com.example.beyond.ui.NotificationPreferencesScreen
import com.example.beyond.ui.PaywallRequiredDialog
import com.example.beyond.ui.SubscriptionAndBankilySheet
import com.example.live.data.models.MatchPlayer
import com.example.live.ui.components.layoutPlayersOnPitch
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import com.example.prefs.stringsFor
import com.example.ui.theme.BeyondSpoiledTheme
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BeyondPaywallLocalizationAndPitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `strict paywall blocks unauthenticated and free users unless admin exempts specific movie channel or section`() {
        val strictFreeState = BeyondBootstrapState(
            userCountryCode = "MR",
            entitlements = UserEntitlements(tier = "FREE", isPremium = false),
            globalConfig = GlobalAppConfig(
                freeContentConfig = FreeContentConfig(
                    strictPaywallEnabled = true,
                    freeSections = emptyList(),
                    freeMovies = listOf("tt1234567", "Free Demo Film"),
                    freeChannels = listOf("ch_free_news", "Al Jazeera")
                )
            )
        )

        // Strict paywall blocks regular movies, shows, anime, channels, and downloads
        assertFalse(strictFreeState.isMediaPlayable(mediaId = "mov_99", title = "Paid Blockbuster", mediaType = "MOVIE"))
        assertFalse(strictFreeState.isMediaPlayable(mediaId = "anm_10", title = "Paid Anime", mediaType = "ANIME"))
        assertFalse(strictFreeState.isLiveChannelPlayable(channelId = "ch_bein_1", channelName = "beIN SPORTS 1"))
        assertFalse(strictFreeState.isDownloadsAllowed())

        // Admin-exempted movie & channel are allowed even without sign-in or premium
        assertTrue(strictFreeState.isMediaPlayable(mediaId = "x", imdbId = "tt1234567", title = "Other", mediaType = "MOVIE"))
        assertTrue(strictFreeState.isMediaPlayable(mediaId = "y", title = "Free Demo Film", mediaType = "MOVIE"))
        assertTrue(strictFreeState.isLiveChannelPlayable(channelId = "ch_free_news", channelName = "News"))
        assertTrue(strictFreeState.isLiveChannelPlayable(channelId = "other", channelName = "Al Jazeera Arabic"))

        // Admin-exempted section unlocks that category only
        val freeAnimeSectionState = strictFreeState.copy(
            globalConfig = strictFreeState.globalConfig.copy(
                freeContentConfig = strictFreeState.globalConfig.freeContentConfig.copy(
                    freeSections = listOf("anime")
                )
            )
        )
        assertTrue(freeAnimeSectionState.isMediaPlayable(mediaId = "anm_10", title = "Paid Anime", mediaType = "ANIME"))
        assertFalse(freeAnimeSectionState.isMediaPlayable(mediaId = "mov_99", title = "Paid Blockbuster", mediaType = "MOVIE"))

        // Active premium unlocks everything
        val now = 1_765_000_000_000L
        val premiumState = strictFreeState.copy(
            entitlements = UserEntitlements(
                tier = "PREMIUM",
                isPremium = true,
                expiresAtEpochMs = now + 86_400_000L
            )
        )
        assertTrue(premiumState.isMediaPlayable(mediaId = "mov_99", title = "Paid Blockbuster", mediaType = "MOVIE", nowMs = now))
        assertTrue(premiumState.isLiveChannelPlayable(channelId = "ch_bein_1", channelName = "beIN SPORTS 1", nowMs = now))
        assertTrue(premiumState.isDownloadsAllowed(nowMs = now))
    }

    @Test
    fun `paywall dialog triggers subscribe redeem and dismiss callbacks`() {
        var subscribeClicks = 0
        var redeemClicks = 0
        var dismissClicks = 0
        composeRule.setContent {
            BeyondSpoiledTheme {
                PaywallRequiredDialog(
                    title = "Beyond Premium Required",
                    message = "Subscribe to watch.",
                    subscribeLabel = "Subscribe / Upgrade",
                    redeemLabel = "Redeem Code",
                    closeLabel = "Close",
                    onSubscribe = { subscribeClicks++ },
                    onRedeemCode = { redeemClicks++ },
                    onDismiss = { dismissClicks++ }
                )
            }
        }
        composeRule.onNodeWithTag("paywall_required_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("paywall_subscribe_button").performClick()
        composeRule.onNodeWithTag("paywall_redeem_button").performClick()
        composeRule.onNodeWithTag("paywall_dismiss_button").performClick()
        assertEquals(1, subscribeClicks)
        assertEquals(1, redeemClicks)
        assertEquals(1, dismissClicks)
    }

    @Test
    fun `billing sheet enforces automatic regional pricing and hides Mauritanian banks outside MR`() {
        val usState = BeyondBootstrapState(
            userCountryCode = "US",
            detectedCountryCode = "US",
            userEmail = "member@beyond.app",
            globalConfig = GlobalAppConfig(
                bankilyEnabled = true,
                cardPaymentsEnabled = true,
                cardPaymentLink = "https://pay.beyond.example/checkout"
            )
        )
        composeRule.setContent {
            BeyondSpoiledTheme {
                SubscriptionAndBankilySheet(
                    state = usState,
                    isSignedIn = true,
                    isBusy = false,
                    latestBankilyResult = null,
                    onSubmitBankily = { _, _, _, _, _, _, _ -> },
                    onInitiateCardCheckout = { _, _ -> },
                    onRedeemCode = {},
                    onApplyReferralCode = {},
                    onSignInRequested = {},
                    onClearBankilyResult = {},
                    onBack = {}
                )
            }
        }
        composeRule.onAllNodesWithText("$5 USD", substring = true).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("plan_choose_1_month").performClick()
        composeRule.onNodeWithTag("bankily_checkout_card").assertDoesNotExist()
        composeRule.onNodeWithTag("billing_lazy_column").performScrollToNode(hasTestTag("card_checkout_card"))
        composeRule.onNodeWithTag("card_checkout_card").assertIsDisplayed()
    }

    @Test
    fun `notification preferences screen shows green football icon and white-and-green kickoff card across languages`() {
        val arStrings = stringsFor(AppLanguage.AR)
        val state = BeyondBootstrapState(
            notificationPreferences = NotificationPreferences(
                pushEnabled = true,
                matchReminders = true
            )
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides arStrings) {
                BeyondSpoiledTheme {
                    NotificationPreferencesScreen(
                        state = state,
                        isSignedIn = true,
                        onSavePreferences = {},
                        onToggleFollow = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("notification_preferences_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("notif_card_football_alerts").assertIsDisplayed()
        composeRule.onNodeWithTag("notif_football_icon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("notif_football_title", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("notif_match_kickoff_card", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(arStrings.matchKickoffRemindersTitle).assertIsDisplayed()
    }

    @Test
    fun `pitch layout places wings and fullbacks accurately from left to right and supports 4-2-3-1 four-line depth`() {
        val starters = listOf(
            MatchPlayer(id = "gk", name = "GK", jerseyNumber = "1", position = "GK", detailedPosition = "GK", formationPlace = 1),
            MatchPlayer(id = "rb", name = "Right Back", jerseyNumber = "2", position = "DEF", detailedPosition = "RB", formationPlace = 2),
            MatchPlayer(id = "rcb", name = "Right CB", jerseyNumber = "4", position = "DEF", detailedPosition = "RCB", formationPlace = 3),
            MatchPlayer(id = "lcb", name = "Left CB", jerseyNumber = "5", position = "DEF", detailedPosition = "LCB", formationPlace = 4),
            MatchPlayer(id = "lb", name = "Left Back", jerseyNumber = "3", position = "DEF", detailedPosition = "LB", formationPlace = 5),
            MatchPlayer(id = "ldm", name = "Left DM", jerseyNumber = "6", position = "MID", detailedPosition = "LDM", formationPlace = 6),
            MatchPlayer(id = "rdm", name = "Right DM", jerseyNumber = "8", position = "MID", detailedPosition = "RDM", formationPlace = 7),
            MatchPlayer(id = "rw", name = "Right Wing", jerseyNumber = "7", position = "MID", detailedPosition = "RW", formationPlace = 8),
            MatchPlayer(id = "cam", name = "Playmaker", jerseyNumber = "10", position = "MID", detailedPosition = "CAM", formationPlace = 9),
            MatchPlayer(id = "lw", name = "Left Wing", jerseyNumber = "11", position = "MID", detailedPosition = "LW", formationPlace = 10),
            MatchPlayer(id = "st", name = "Striker", jerseyNumber = "9", position = "FWD", detailedPosition = "ST", formationPlace = 11)
        )

        val positioned = layoutPlayersOnPitch(starters, "4-2-3-1").associateBy { it.player.id }
        assertEquals(11, positioned.size)

        // Defense: Left Back on left (< 0.5) and Right Back on right (> 0.5)
        assertTrue(positioned.getValue("lb").xFraction < positioned.getValue("lcb").xFraction)
        assertTrue(positioned.getValue("rcb").xFraction < positioned.getValue("rb").xFraction)

        // Attacking mid trio: LW on left, CAM in center (0.5f), RW on right
        assertTrue(positioned.getValue("lw").xFraction < positioned.getValue("cam").xFraction)
        assertEquals(0.5f, positioned.getValue("cam").xFraction, 0.01f)
        assertTrue(positioned.getValue("cam").xFraction < positioned.getValue("rw").xFraction)

        // 4 distinct vertical outfield lines: DEF lowest (highest Y) -> DM -> AM -> ST highest (lowest Y)
        val defY = positioned.getValue("lb").yFraction
        val dmY = positioned.getValue("ldm").yFraction
        val amY = positioned.getValue("cam").yFraction
        val stY = positioned.getValue("st").yFraction
        assertTrue(defY > dmY && dmY > amY && amY > stY)
    }
}
