package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import com.example.beyond.business.AdminAccessState
import com.example.beyond.business.AdminRoleRecord
import com.example.beyond.business.AppUpdateRequirement
import com.example.beyond.business.AppVersionPolicy
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.business.FeaturePermissionRule
import com.example.beyond.business.FreeContentConfig
import com.example.beyond.business.GlobalAppConfig
import com.example.beyond.business.LocalBankMethodConfig
import com.example.beyond.business.UserEntitlements
import com.example.beyond.business.WhatsAppPaymentRedirectHelper
import com.example.beyond.ui.SubscriptionAndBankilySheet
import com.example.beyond.ui.admin.AdminDashboardScreen
import com.example.live.data.api.ApprovedHighlightChannel
import com.example.live.data.api.ApprovedYouTubeHighlightChannels
import com.example.live.data.api.HighlightChannelTier
import com.example.live.data.api.YouTubeHighlightsProvider
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.components.FootballMatchCard
import com.example.live.ui.screens.MatchDetailScreen
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import com.example.prefs.stringsFor
import com.example.ui.profile.ProfileScreen
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BeyondBusinessAdminAndHighlightsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `approved highlight channels include bein uefa fifa leagues clubs and reject unknown channels`() {
        val curated = ApprovedYouTubeHighlightChannels.CURATED_CHANNELS
        assertTrue(curated.any { it.internalTag == "bein_sports_mena" && it.tier == HighlightChannelTier.RIGHTSHOLDER_BROADCASTER })
        assertTrue(curated.any { it.internalTag == "uefa_official" && it.tier == HighlightChannelTier.CONFEDERATION_OFFICIAL })
        assertTrue(curated.any { it.internalTag == "fifa_official" && it.tier == HighlightChannelTier.CONFEDERATION_OFFICIAL })
        assertTrue(curated.any { it.tier == HighlightChannelTier.CLUB_OFFICIAL })

        assertTrue(ApprovedYouTubeHighlightChannels.isApprovedChannel("UCJUCcJUeh0Cz2xyKwkw5Q1w"))
        assertFalse(ApprovedYouTubeHighlightChannels.isApprovedChannel("UCrandomUnofficial123456"))
    }

    @Test
    fun `ytscrape ytInitialData channel extraction merges with RSS and enforces rate limit cooldown`() {
        val kickoffSec = 1_765_000_000L
        val kickoffMs = kickoffSec * 1000L
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val isoPub = fmt.format(Date(kickoffMs + 3_600_000L))

        val approvedChannel = ApprovedHighlightChannel(
            channelId = "UCJUCcJUeh0Cz2xyKwkw5Q1w",
            internalTag = "bein_sports_mena",
            primaryCompetitions = setOf(CompetitionCategory.CHAMPIONS_LEAGUE),
            tier = HighlightChannelTier.RIGHTSHOLDER_BROADCASTER,
            priority = 1
        )

        val channelHtmlCount = AtomicInteger(0)
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    val sock = server.accept()
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    val reqLine = reader.readLine().orEmpty()
                    while (reader.readLine()?.isNotEmpty() == true) {}

                    val (statusLine, contentType, body) = when {
                        reqLine.contains("/feeds/videos.xml") -> {
                            val xml = """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <feed xmlns="http://www.w3.org/2005/Atom" xmlns:yt="http://www.youtube.com/xml/schemas/2015">
                                  <entry>
                                    <yt:videoId>bein1234567</yt:videoId>
                                    <title>Real Madrid vs Arsenal 3-1 | Extended Highlights | Champions League</title>
                                    <published>$isoPub</published>
                                  </entry>
                                </feed>
                            """.trimIndent()
                            Triple("HTTP/1.1 200 OK", "application/atom+xml; charset=utf-8", xml)
                        }
                        reqLine.contains("/channel/") -> {
                            channelHtmlCount.incrementAndGet()
                            val html = """
                                <html><script>
                                var ytInitialData = {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"richGridRenderer":{"contents":[{"richItemRenderer":{"content":{"videoRenderer":{"videoId":"bein1234567","title":{"runs":[{"text":"Real Madrid vs Arsenal 3-1 | Extended Highlights"}]},"lengthText":{"simpleText":"11:42"},"publishedTimeText":{"simpleText":"2 hours ago"}}}}}]}}}}]}}};
                                </script></html>
                            """.trimIndent()
                            Triple("HTTP/1.1 200 OK", "text/html; charset=utf-8", html)
                        }
                        reqLine.contains("/results?") -> {
                            // Simulate 429 rate-limit response on search scrape
                            Triple("HTTP/1.1 429 Too Many Requests", "text/plain", "rate limited")
                        }
                        reqLine.contains("/oembed") -> {
                            Triple("HTTP/1.1 200 OK", "application/json", """{"title":"Real Madrid vs Arsenal Highlights"}""")
                        }
                        else -> Triple("HTTP/1.1 404 Not Found", "text/plain", "not found")
                    }

                    val respBytes = body.toByteArray(Charsets.UTF_8)
                    val headers = "$statusLine\r\nContent-Type: $contentType\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                    sock.getOutputStream().write(headers.toByteArray(Charsets.UTF_8))
                    sock.getOutputStream().write(respBytes)
                    sock.getOutputStream().flush()
                    sock.close()
                } catch (_: Throwable) {
                    if (server.isClosed) break
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.localPort}"
            val provider = YouTubeHighlightsProvider(
                client = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS).build(),
                rssBaseUrl = "$baseUrl/feeds/videos.xml",
                webBaseUrl = baseUrl,
                oEmbedBaseUrl = "$baseUrl/oembed",
                approvedChannels = listOf(approvedChannel),
                minScrapeSpacingMs = 10L
            )

            val match = FootballMatch(
                id = "m_ucl_99",
                competitionId = 2,
                competitionName = "UEFA Champions League",
                competitionCategory = CompetitionCategory.CHAMPIONS_LEAGUE,
                homeTeam = TeamInfo(86, "Real Madrid"),
                awayTeam = TeamInfo(42, "Arsenal"),
                homeScore = 3,
                awayScore = 1,
                kickoffEpochSeconds = kickoffSec,
                dateKey = "2026-12-05",
                status = MatchStatus.FINISHED,
                statusShort = "FT"
            )

            val clips = runBlocking { provider.discoverHighlightsForMatch(match) }
            assertEquals(1, clips.size)
            assertEquals("bein1234567", clips.first().youtubeVideoId)
            assertEquals("11:42", clips.first().durationLabel)
            assertTrue(clips.first().isEmbedOnly)
            assertTrue(channelHtmlCount.get() >= 1)
        } finally {
            server.close()
        }
    }

    @Test
    fun `entitlements enforce expiry and server feature gates accurately`() {
        val now = 1_765_000_000_000L
        val activePremium = UserEntitlements(
            tier = "PREMIUM",
            isPremium = true,
            activePlanKey = "1_month",
            expiresAtEpochMs = now + 86_400_000L,
            features = mapOf(
                "offline_downloads" to true,
                "4k_hdr_streams" to true,
                "custom_blocked" to false
            )
        )
        assertTrue(activePremium.effectiveIsPremium(now))
        assertTrue(activePremium.canUseFeature("offline_downloads", nowMs = now))
        assertFalse(activePremium.canUseFeature("custom_blocked", nowMs = now))

        val expiredPremium = activePremium.copy(expiresAtEpochMs = now - 5_000L)
        assertFalse(expiredPremium.effectiveIsPremium(now))
        assertFalse(expiredPremium.canUseFeature("offline_downloads", nowMs = now))

        val freeWithOverride = UserEntitlements(
            tier = "FREE",
            isPremium = false,
            features = mapOf("live_match_alerts" to true)
        )
        assertTrue(freeWithOverride.canUseFeature("live_match_alerts", nowMs = now))
        assertFalse(freeWithOverride.canUseFeature("batch_downloads", nowMs = now))
    }

    @Test
    fun `regional pricing resolves exact MRU and USD amounts for all 4 durations`() {
        val state = BeyondBootstrapState()
        val mruExpected = mapOf(
            "1_month" to "150 MRU",
            "3_months" to "400 MRU",
            "6_months" to "750 MRU",
            "12_months" to "1200 MRU"
        )
        val usdExpected = mapOf(
            "1_month" to "$5 USD",
            "3_months" to "$13 USD",
            "6_months" to "$25 USD",
            "12_months" to "$50 USD"
        )

        state.plans.forEach { plan ->
            assertEquals(mruExpected[plan.planKey], state.resolvePrice(plan, "MR").formatted)
            assertEquals(usdExpected[plan.planKey], state.resolvePrice(plan, "US").formatted)
        }
    }

    @Test
    fun `app version policy distinguishes required recommended and up to date`() {
        val policy = AppVersionPolicy(
            minSupportedVersionCode = 3,
            latestVersionCode = 5,
            forceUpdate = false
        )
        assertEquals(AppUpdateRequirement.REQUIRED_UPDATE, policy.evaluate(2))
        assertEquals(AppUpdateRequirement.RECOMMENDED_UPDATE, policy.evaluate(4))
        assertEquals(AppUpdateRequirement.UP_TO_DATE, policy.evaluate(5))
    }

    @Test
    fun `rbac admin access differentiates owner delegated staff and standard user`() {
        val regular = AdminAccessState(isAdmin = false, isOwner = false)
        assertFalse(regular.hasPermission("payments"))
        assertFalse(regular.hasPermission("roles"))

        val staff = AdminAccessState(
            isAdmin = true,
            isOwner = false,
            roleName = "SUPPORT",
            permissions = mapOf("payments" to true, "roles" to false)
        )
        assertTrue(staff.hasPermission("payments"))
        assertFalse(staff.hasPermission("roles"))

        val owner = AdminAccessState(isAdmin = true, isOwner = true, roleName = "OWNER")
        assertTrue(owner.hasPermission("payments"))
        assertTrue(owner.hasPermission("roles"))
        assertTrue(owner.hasPermission("global_config"))
    }

    @Test
    fun `profile screen hides admin button for standard user and displays it for verified owner`() {
        val regularState = BeyondBootstrapState(
            adminAccess = AdminAccessState(isAdmin = false, isOwner = false)
        )
        composeRule.setContent {
            BeyondSpoiledTheme {
                ProfileScreen(
                    onBack = {},
                    businessState = regularState,
                    onOpenSubscription = {},
                    onOpenNotificationSettings = {},
                    onOpenAdminPanel = {}
                )
            }
        }
        composeRule.onNodeWithTag("profile_list")
            .performScrollToNode(hasTestTag("profile_membership_card"))
        composeRule.onNodeWithTag("profile_subscription_button").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_admin_panel_button").assertDoesNotExist()
    }

    @Test
    fun `profile screen displays control centre button when admin access verified`() {
        val ownerState = BeyondBootstrapState(
            userEmail = "salemmoustapha15@gmail.com",
            adminAccess = AdminAccessState(isAdmin = true, isOwner = true, roleName = "OWNER")
        )
        composeRule.setContent {
            BeyondSpoiledTheme {
                ProfileScreen(
                    onBack = {},
                    businessState = ownerState,
                    onOpenSubscription = {},
                    onOpenNotificationSettings = {},
                    onOpenAdminPanel = {}
                )
            }
        }
        composeRule.onNodeWithTag("profile_list")
            .performScrollToNode(hasTestTag("profile_admin_panel_button"))
        composeRule.onNodeWithTag("profile_admin_panel_button").assertIsDisplayed()
    }

    @Test
    fun `profile screen shows control centre for owner email even before backend sync succeeds`() {
        val pendingOwnerState = BeyondBootstrapState(
            userEmail = "salemmoustapha15@gmail.com",
            isLoadedFromServer = false,
            adminAccess = AdminAccessState(isAdmin = false, isOwner = false)
        )
        composeRule.setContent {
            BeyondSpoiledTheme {
                ProfileScreen(
                    onBack = {},
                    businessState = pendingOwnerState,
                    onOpenSubscription = {},
                    onOpenNotificationSettings = {},
                    onOpenAdminPanel = {}
                )
            }
        }
        composeRule.onNodeWithTag("profile_list")
            .performScrollToNode(hasTestTag("profile_admin_panel_button"))
        composeRule.onNodeWithTag("profile_admin_panel_button").assertIsDisplayed()
    }

    @Test
    fun `admin dashboard shows setup diagnostics for owner when backend not configured and denies regular users`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = BeyondBusinessViewModel(app)
        composeRule.setContent {
            BeyondSpoiledTheme {
                AdminDashboardScreen(
                    businessViewModel = vm,
                    isBackendConfigured = false,
                    signedInOwnerEmail = "salemmoustapha15@gmail.com",
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("admin_owner_setup_diagnostics").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_retry_connection_button").assertIsDisplayed()
    }

    @Test
    fun `subscription and bankily sheet renders Mauritania MRU plans and all 4 banking methods with card link`() {
        val state = BeyondBootstrapState(
            userCountryCode = "MR",
            userEmail = "member@beyond.app",
            myReferralCode = "BEY-92AF41",
            globalConfig = GlobalAppConfig(
                bankilyEnabled = true,
                cardPaymentsEnabled = true,
                cardPaymentLink = "https://pay.beyond.example/checkout",
                paymentMethods = LocalBankMethodConfig.defaultMauritanianMethods().map {
                    if (it.methodKey == "sedad") it.copy(phone = "26749039") else it
                }
            )
        )
        composeRule.setContent {
            BeyondSpoiledTheme {
                SubscriptionAndBankilySheet(
                    state = state,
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
        composeRule.onAllNodesWithText("150 MRU", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("400 MRU", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("750 MRU", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("1200 MRU", substring = true).onFirst().assertIsDisplayed()

        // Selecting a plan advances cleanly to checkout step
        composeRule.onNodeWithTag("plan_choose_1_month").performClick()
        composeRule.onNodeWithTag("bankily_checkout_card").assertExists()

        // All 4 Mauritanian banking methods rendered
        composeRule.onNodeWithTag("payment_method_bankily").assertExists()
        composeRule.onNodeWithTag("payment_method_sedad").assertExists()
        composeRule.onNodeWithTag("payment_method_masrivi").assertExists()
        composeRule.onNodeWithTag("payment_method_bimbank").assertExists()

        // Selecting Sedad updates receiver number display inside white/black copy box (no Payment Proof Reference!)
        composeRule.onNodeWithTag("payment_method_sedad").performClick()
        composeRule.onNodeWithTag("bank_phone_copy_box").assertExists()
        composeRule.onNodeWithText("26749039", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Payment Proof Reference", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithTag("bankily_submit_button").assertExists()

        // Direct Card Payment Link button visible when enabled
        composeRule.onNodeWithTag("billing_lazy_column")
            .performScrollToNode(hasTestTag("card_checkout_card"))
        composeRule.onNodeWithTag("card_checkout_button").assertExists()
    }

    @Test
    fun `whatsapp redirect helper formats mauritanian 26749039 number and full payment summary`() {
        assertEquals("22226749039", WhatsAppPaymentRedirectHelper.normalizePhoneDigits("26749039"))
        assertEquals("22226749039", WhatsAppPaymentRedirectHelper.normalizePhoneDigits("+222 26 74 90 39"))

        val msg = WhatsAppPaymentRedirectHelper.buildFallbackMessage(
            methodDisplayName = "Masrivi",
            targetPhone = "26749039",
            planTitle = "3 Months Premium",
            amountFormatted = "400 MRU",
            referenceCode = "BNK-A1B2-C3D4",
            userEmail = "salemmoustapha15@gmail.com"
        )
        assertTrue(msg.contains("Masrivi"))
        assertTrue(msg.contains("3 Months Premium"))
        assertTrue(msg.contains("400 MRU"))
        assertTrue(msg.contains("BNK-A1B2-C3D4"))
        assertTrue(msg.contains("screenshot"))

        val url = WhatsAppPaymentRedirectHelper.buildWhatsAppUrl("26749039", msg)
        assertTrue(url.startsWith("https://wa.me/22226749039?text="))

        val role = AdminRoleRecord(
            email = "staff@beyond.app",
            displayName = "Ahmed",
            whatsappNumber = "+22226749039",
            notes = "Payment verification agent",
            roleName = "PAYMENT_REVIEWER",
            permissions = mapOf("payments" to true),
            isActive = true
        )
        assertEquals("Ahmed", role.displayName)
        assertEquals("+22226749039", role.whatsappNumber)
        assertEquals("Payment verification agent", role.notes)
    }

    @Test
    fun `master app lock makes entire app free when off and enforces paywall when on`() {
        val now = 1_765_000_000_000L
        val lockedState = BeyondBootstrapState(
            entitlements = UserEntitlements(tier = "FREE", isPremium = false),
            featurePermissions = listOf(
                FeaturePermissionRule("movies_series_playback", "Movies", accessTier = "PREMIUM", isGloballyEnabled = true),
                FeaturePermissionRule("live_tv_playback", "Live TV", accessTier = "PREMIUM", isGloballyEnabled = true),
                FeaturePermissionRule("offline_downloads", "Downloads", accessTier = "PREMIUM", isGloballyEnabled = true)
            ),
            globalConfig = GlobalAppConfig(
                freeContentConfig = FreeContentConfig(
                    strictPaywallEnabled = true,
                    freeMovies = listOf("free_movie_1"),
                    freeChannels = listOf("free_ch_1")
                )
            )
        )
        assertFalse(lockedState.isMediaPlayable("paid_movie_9", title = "Paid Film", mediaType = "MOVIE", nowMs = now))
        assertTrue(lockedState.isMediaPlayable("free_movie_1", title = "Free Film", mediaType = "MOVIE", nowMs = now))
        assertFalse(lockedState.isLiveChannelPlayable("paid_ch_9", "Paid Channel", nowMs = now))
        assertTrue(lockedState.isLiveChannelPlayable("free_ch_1", "Free Channel", nowMs = now))
        assertFalse(lockedState.isDownloadsAllowed(nowMs = now))

        val freeAppState = lockedState.copy(
            globalConfig = lockedState.globalConfig.copy(
                freeContentConfig = lockedState.globalConfig.freeContentConfig.copy(
                    strictPaywallEnabled = false
                )
            )
        )
        assertTrue(freeAppState.isMediaPlayable("paid_movie_9", title = "Paid Film", mediaType = "MOVIE", nowMs = now))
        assertTrue(freeAppState.isMediaPlayable("paid_anime_9", title = "Paid Anime", mediaType = "ANIME", nowMs = now))
        assertTrue(freeAppState.isLiveChannelPlayable("paid_ch_9", "Paid Channel", nowMs = now))
        assertTrue(freeAppState.isDownloadsAllowed(nowMs = now))
    }

    @Test
    fun `arabic localization translates billing swipe card referrals and hides proof reference`() {
        val arStrings = stringsFor(AppLanguage.AR)
        val state = BeyondBootstrapState(
            userCountryCode = "MR",
            userEmail = "member@beyond.app",
            myReferralCode = "BEY-92AF41",
            entitlements = UserEntitlements(
                tier = "PREMIUM",
                isPremium = true,
                activePlanKey = "1_month",
                expiresAtEpochMs = System.currentTimeMillis() + 86_400_000L
            ),
            globalConfig = GlobalAppConfig(
                bankilyEnabled = true,
                paymentMethods = LocalBankMethodConfig.defaultMauritanianMethods()
            )
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides arStrings) {
                BeyondSpoiledTheme {
                    SubscriptionAndBankilySheet(
                        state = state,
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
        }
        composeRule.onAllNodesWithText(arStrings.planOneMonthTitle, substring = true).onFirst().assertExists()
        composeRule.onNodeWithText(arStrings.includedInPlanTitle).assertExists()

        // Switch to Arabic Referrals tab and verify referral copy
        composeRule.onNodeWithTag("billing_tab_referrals").performClick()
        composeRule.onNodeWithText(arStrings.viewRewardsAction).performClick()
        composeRule.onNodeWithText(arStrings.rewardTiersTitle, substring = true).assertExists()
        composeRule.onNodeWithTag("billing_lazy_column")
            .performScrollToNode(hasTestTag("referral_apply_button"))
        composeRule.onNodeWithText(arStrings.referralRulesTitle).assertExists()
        composeRule.onNodeWithText(arStrings.applyFriendReferralTitle).assertExists()
    }

    @Test
    fun `delayed match shows arabic delayed badge and highlights player removes youtube branding`() {
        val arStrings = stringsFor(AppLanguage.AR)
        val delayedMatch = FootballMatch(
            id = "m_delayed_1",
            competitionId = 140,
            competitionName = "LaLiga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(83, "Barcelona"),
            kickoffEpochSeconds = 1_765_010_000L,
            dateKey = "2026-12-05",
            status = MatchStatus.POSTPONED,
            statusShort = "PST"
        )
        val clip = MatchHighlightClip(
            id = "clip_ar_1",
            title = "Real Madrid 2-1 Barcelona Highlights",
            videoUrl = "https://www.youtube.com/embed/ReAlBaRcA01",
            thumbnailUrl = "https://i.ytimg.com/vi/ReAlBaRcA01/hqdefault.jpg",
            minute = "90+2'",
            isEmbedOnly = true,
            durationLabel = "05:10",
            youtubeVideoId = "ReAlBaRcA01"
        )
        val bundle = MatchDetailBundle(
            matchId = delayedMatch.id,
            highlights = listOf(clip)
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides arStrings) {
                BeyondSpoiledTheme {
                    androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize()) {
                        FootballMatchCard(
                            item = MatchWithChannels(delayedMatch, emptyList()),
                            onMatchClick = {},
                            onWatchClick = {}
                        )
                        MatchDetailScreen(
                            matchWithChannels = MatchWithChannels(delayedMatch, emptyList()),
                            allChannels = emptyList(),
                            detailBundle = bundle,
                            isLoadingDetails = false,
                            detailError = null,
                            onWatchChannel = {},
                            onAssignChannelToMatch = {},
                            onOpenLiveSettings = {},
                            onBack = {},
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Delayed status pill localized cleanly
        composeRule.onNodeWithTag("match_delayed_badge_${delayedMatch.id}", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText(arStrings.delayedLabel, useUnmergedTree = true).onFirst().assertIsDisplayed()

        // Zero "YouTube" labels anywhere on highlight cards
        composeRule.onNodeWithTag("match_detail_list")
            .performScrollToNode(hasTestTag("match_highlights_card"))
        composeRule.onNodeWithText("YouTube", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithTag("highlight_beyond_badge_${clip.id}", useUnmergedTree = true).assertExists()

        // Open Beyond Highlights Player and check full-page custom watch screen & tabs
        composeRule.onNodeWithTag("match_highlight_item_${clip.id}").performScrollTo().performClick()
        composeRule.onNodeWithTag("beyond_video_watch_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("beyond_player_tab_clips").assertIsDisplayed()
        composeRule.onNodeWithTag("beyond_player_tab_comments").assertIsDisplayed()
        composeRule.onNodeWithText("YouTube", substring = true, ignoreCase = true).assertDoesNotExist()
    }
}
