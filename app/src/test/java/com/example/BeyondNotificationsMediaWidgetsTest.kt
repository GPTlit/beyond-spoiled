package com.example

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.beyond.business.BeyondBusinessRepository
import com.example.beyond.business.NotificationPreferences
import com.example.beyond.business.UserEntitlements
import com.example.beyond.business.UserFollowEntry
import com.example.beyond.notifications.BeyondNotificationSyncWorker
import com.example.live.data.database.CachedFixtureEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.repositories.FootballRepository
import com.example.player.BeyondMediaPlaybackService
import com.example.ui.profile.ProfileScreen
import com.example.ui.theme.BeyondSpoiledTheme
import com.example.widget.BeyondAppWidgetProvider
import com.example.widget.BeyondContinueWatchingWidgetProvider
import com.example.widget.BeyondGlassMatchWidgetProvider
import com.example.widget.BeyondGlassSearchWidgetProvider
import com.example.widget.BeyondKickoffTrackerWidgetProvider
import com.example.widget.BeyondLiveScoreH2hWidgetProvider
import com.example.widget.BeyondMovieWidgetProvider
import com.example.widget.BeyondOledMicroWidgetProvider
import com.example.widget.BeyondSquareMembershipWidgetProvider
import com.example.widget.BeyondSquareNowPlayingWidgetProvider
import com.example.widget.BeyondStarredFeedWidgetProvider
import com.example.widget.BeyondWatchStreakWidgetProvider
import com.example.widget.BeyondWidgetHelpers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondNotificationsMediaWidgetsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `default starred leagues include La Liga EPL UCL and Saudi Pro and team stars override unstarred leagues`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = LiveCredentialVault(context)

        val defaults = vault.favoriteCompetitionsFlow.first()
        assertEquals(
            setOf(
                CompetitionCategory.LA_LIGA,
                CompetitionCategory.PREMIER_LEAGUE,
                CompetitionCategory.CHAMPIONS_LEAGUE,
                CompetitionCategory.SAUDI_PRO_LEAGUE
            ),
            defaults
        )

        val serieAMatch = FootballMatch(
            id = "m_seriea_1",
            competitionId = 135,
            competitionName = "Italian Serie A",
            competitionCategory = CompetitionCategory.SERIE_A,
            homeTeam = TeamInfo(489, "AC Milan"),
            awayTeam = TeamInfo(505, "Inter Milan"),
            kickoffEpochSeconds = 1_765_010_000L,
            dateKey = "2026-12-06",
            status = MatchStatus.UPCOMING,
            statusShort = "NS"
        )
        val eredivisieMatch = FootballMatch(
            id = "m_ned_1",
            competitionId = 88,
            competitionName = "Dutch Eredivisie",
            competitionCategory = CompetitionCategory.EREDIVISIE,
            homeTeam = TeamInfo(194, "Ajax"),
            awayTeam = TeamInfo(197, "PSV Eindhoven"),
            kickoffEpochSeconds = 1_765_010_000L,
            dateKey = "2026-12-06",
            status = MatchStatus.UPCOMING,
            statusShort = "NS"
        )

        assertFalse(FootballRepository.isMatchAllowedByStars(serieAMatch, defaults, emptySet()))
        assertFalse(FootballRepository.isMatchAllowedByStars(eredivisieMatch, defaults, emptySet()))
        assertTrue(FootballRepository.isMatchAllowedByStars(serieAMatch, defaults, setOf("Inter Milan")))
        assertTrue(FootballRepository.isMatchAllowedByStars(eredivisieMatch, defaults, setOf("Ajax")))
    }

    @Test
    fun `background notification worker respects quiet hours daily cap and starred or followed matches`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LiveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefsQuiet = NotificationPreferences(
                pushEnabled = true,
                quietHoursEnabled = true,
                quietStartHour = 22,
                quietEndHour = 7
            )
            val lateNightCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 30)
            }
            val afternoonCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 15)
                set(Calendar.MINUTE, 15)
            }
            assertTrue(BeyondNotificationSyncWorker.isInQuietHours(prefsQuiet, lateNightCal.timeInMillis))
            assertFalse(BeyondNotificationSyncWorker.isInQuietHours(prefsQuiet, afternoonCal.timeInMillis))

            val snapshotPrefs = context.getSharedPreferences("beyond_business_snapshot", Context.MODE_PRIVATE)
            BeyondBusinessRepository.persistNotificationSnapshot(
                prefs = snapshotPrefs,
                notifPrefs = NotificationPreferences(
                    pushEnabled = true,
                    liveGoalsCards = true,
                    matchReminders = true,
                    dailyCap = 2
                ),
                follows = listOf(UserFollowEntry(id = "f_psg", followType = "TEAM", entityId = "psg", entityName = "PSG"))
            )
            val loadedPrefs = BeyondBusinessRepository.cachedNotificationPreferences(context)
            assertTrue(loadedPrefs.pushEnabled)
            assertEquals(2, loadedPrefs.dailyCap)
            assertEquals(1, BeyondBusinessRepository.cachedFollows(context).size)

            val livePsG = CachedFixtureEntity(
                id = "m_psg_1",
                dateKey = "2026-12-06",
                competitionId = 61,
                competitionName = "Ligue 1",
                competitionLogoUrl = null,
                competitionCountry = "France",
                competitionCategory = CompetitionCategory.LIGUE_1.name,
                homeTeamId = 85,
                homeTeamName = "PSG",
                homeTeamLogoUrl = null,
                awayTeamId = 81,
                awayTeamName = "Marseille",
                awayTeamLogoUrl = null,
                kickoffEpochSeconds = System.currentTimeMillis() / 1000L - 900L,
                status = MatchStatus.LIVE.name,
                statusShort = "24'",
                elapsedMinutes = 24,
                homeScore = 1,
                awayScore = 0,
                venueName = "Parc des Princes",
                fetchedAtMs = System.currentTimeMillis()
            )
            db.fixtureDao().upsertFixtures(listOf(livePsG))
            assertTrue(
                BeyondNotificationSyncWorker.isFixtureRelevantForAlerts(
                    fixture = livePsG,
                    starredComps = emptySet(),
                    starredTeams = emptySet(),
                    follows = BeyondBusinessRepository.cachedFollows(context)
                )
            )

            // Ensure evaluateAndDispatch executes safely without exceptions
            val sent = BeyondNotificationSyncWorker.evaluateAndDispatch(context)
            assertTrue(sent >= 0)
        } finally {
            db.close()
        }
    }

    @Test
    fun `media playback service builds media style notification channel and handles metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(BeyondMediaPlaybackService::class.java).create()
        val service = controller.get()
        assertNotNull(service)

        BeyondMediaPlaybackService.startOrUpdate(
            context = context,
            title = "Interstellar",
            subtitle = "2014 · Movie",
            artworkUrl = null,
            isPlaying = true,
            isLive = false,
            positionMs = 15_000L,
            durationMs = 120_000L,
            route = "home"
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = nm.getNotificationChannel("beyond_media_playback")
        assertNotNull(channel)
        BeyondMediaPlaybackService.stop(context)
    }

    @Test
    fun `all 12 home screen widget providers are registered and profile renders 12 widget pin cards`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appWidgetManager = AppWidgetManager.getInstance(context)

        val providerClasses = listOf(
            BeyondAppWidgetProvider::class.java,
            BeyondMovieWidgetProvider::class.java,
            BeyondKickoffTrackerWidgetProvider::class.java,
            BeyondLiveScoreH2hWidgetProvider::class.java,
            BeyondGlassMatchWidgetProvider::class.java,
            BeyondWatchStreakWidgetProvider::class.java,
            BeyondContinueWatchingWidgetProvider::class.java,
            BeyondStarredFeedWidgetProvider::class.java,
            BeyondOledMicroWidgetProvider::class.java,
            BeyondSquareNowPlayingWidgetProvider::class.java,
            BeyondSquareMembershipWidgetProvider::class.java,
            BeyondGlassSearchWidgetProvider::class.java
        )
        assertEquals(12, providerClasses.size)

        val pm = context.packageManager
        val receivers = pm.queryBroadcastReceivers(
            android.content.Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE),
            android.content.pm.PackageManager.GET_META_DATA
        )
        val registeredByName = receivers.associateBy { it.activityInfo.name }
        providerClasses.forEach { cls ->
            val info = registeredByName[cls.name]
            assertNotNull("Missing AppWidgetProvider receiver in AndroidManifest for ${cls.name}", info)
            val metaRes = info?.activityInfo?.metaData?.getInt("android.appwidget.provider") ?: 0
            assertTrue("Missing android.appwidget.provider metadata for ${cls.name}", metaRes != 0)
        }

        // Persist entitlement snapshot for membership widget smoke check
        BeyondBusinessRepository.persistEntitlementSnapshot(
            prefs = context.getSharedPreferences("beyond_business_snapshot", Context.MODE_PRIVATE),
            entitlements = UserEntitlements(
                isPremium = true,
                activePlanKey = "1_year",
                expiresAtEpochMs = System.currentTimeMillis() + 30L * 86_400_000L
            ),
            strictPaywallEnabled = true
        )
        val (isPrem, _, strictPaywall) = BeyondBusinessRepository.cachedMembershipSummary(context)
        assertTrue(isPrem)
        assertTrue(strictPaywall)
        BeyondWidgetHelpers.requestAllUpdates(context)

        composeRule.setContent {
            BeyondSpoiledTheme {
                ProfileScreen(
                    onBack = {},
                    onOpenAddons = {}
                )
            }
        }

        composeRule.onNodeWithTag("profile_list")
            .performScrollToNode(hasTestTag("widgets_gallery_section"))
        composeRule.onNodeWithTag("widgets_gallery_section").assertExists()
        composeRule.onNodeWithTag("widgets_gallery_row").assertExists()

        listOf(
            "beyond_home",
            "featured_movie",
            "kickoff_tracker",
            "live_score_h2h",
            "glass_match",
            "watch_streak",
            "continue_watching",
            "starred_feed",
            "oled_micro",
            "square_now_playing",
            "square_membership",
            "glass_search"
        ).forEach { id ->
            composeRule.onNodeWithTag("widgets_gallery_row")
                .performScrollToNode(hasTestTag("pin_widget_$id"))
            composeRule.onNodeWithTag("pin_widget_$id").assertExists()
        }
    }
}
