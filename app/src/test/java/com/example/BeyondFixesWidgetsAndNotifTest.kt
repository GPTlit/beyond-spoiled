package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.beyond.business.AdminAccessState
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.BeyondBusinessRepository
import com.example.beyond.business.NotificationHistoryEntry
import com.example.beyond.notifications.BeyondRemoteNotificationDispatcher
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedMediaEntity
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.theme.BeyondSpoiledTheme
import com.example.ui.video.buildEmbedFallbackUrl
import com.example.ui.video.shouldUseEmbedPlayerFallback
import com.example.video.VideoResolutionError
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
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BeyondFixesWidgetsAndNotifTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var appDb: AppDatabase
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        appDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        appDb.close()
        tempFiles.forEach { runCatching { it.delete() } }
    }

    @Test
    fun `downloads screen uses crisp stop pause play controls with zero refresh icon and wake lock declared`() = runBlocking {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        assertTrue(
            "WAKE_LOCK permission must be declared for screen-off download persistence",
            pkgInfo.requestedPermissions?.contains(android.Manifest.permission.WAKE_LOCK) == true
        )

        val partFile = File(context.cacheDir, "dl_part_controls.mp4").apply {
            writeBytes(ByteArray(96 * 1024))
            tempFiles.add(this)
        }
        val pausedItem = DownloadedMediaEntity(
            id = "dl_paused_1",
            mediaId = "m_paused_1",
            title = "Paused Movie",
            filePath = partFile.absolutePath,
            fileSizeBytes = 96 * 1024L,
            totalBytes = 1_000_000L,
            streamUrl = "https://example.org/paused.mp4",
            status = "PAUSED",
            downloadProgress = 0.1f
        )
        val downloadingItem = DownloadedMediaEntity(
            id = "dl_active_1",
            mediaId = "m_active_1",
            title = "Active Movie",
            filePath = partFile.absolutePath,
            fileSizeBytes = 96 * 1024L,
            totalBytes = 1_000_000L,
            streamUrl = "https://example.org/active.mp4",
            status = "DOWNLOADING",
            downloadProgress = 0.1f
        )
        val completedItem = DownloadedMediaEntity(
            id = "dl_done_1",
            mediaId = "m_done_1",
            title = "Done Movie",
            filePath = partFile.absolutePath,
            fileSizeBytes = 1_000_000L,
            totalBytes = 1_000_000L,
            streamUrl = "https://example.org/done.mp4",
            status = "COMPLETED",
            downloadProgress = 1.0f
        )

        appDb.downloadDao().insertOrUpdate(pausedItem)
        appDb.downloadDao().insertOrUpdate(downloadingItem)
        appDb.downloadDao().insertOrUpdate(completedItem)

        val interrupted = appDb.downloadDao().getInterruptedDownloads()
        assertEquals(listOf("dl_active_1"), interrupted.map { it.id })

        composeRule.setContent {
            BeyondSpoiledTheme {
                DownloadsScreen(
                    downloadItems = listOf(completedItem, downloadingItem, pausedItem),
                    onPlayDownload = {},
                    onDeleteDownload = {},
                    onPauseDownload = {},
                    onResumeDownload = {}
                )
            }
        }

        composeRule.onNodeWithTag("pause_download_dl_active_1").assertIsDisplayed()
        composeRule.onNodeWithTag("resume_download_dl_paused_1").assertIsDisplayed()
        composeRule.onNodeWithTag("play_partial_download_dl_active_1").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop Download").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Pause or Resume Download").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Play Offline").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Refresh", substring = true, ignoreCase = true)
            .assertDoesNotExist()
    }

    @Test
    fun `remote notification dispatcher handles admin self pop offline catchup dedupe and delivery summary`() {
        val sp = context.getSharedPreferences("beyond_remote_notif_seen_v1", Context.MODE_PRIVATE)
        sp.edit().clear().commit()

        Shadows.shadowOf(context.applicationContext as Application)
            .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()
        val shadowNm = Shadows.shadowOf(nm)

        val nowMs = System.currentTimeMillis()
        val recentIso = Instant.ofEpochMilli(nowMs - 60_000L).toString()
        val staleIso = Instant.ofEpochMilli(nowMs - TimeUnit.DAYS.toMillis(10)).toString()

        // Admin self-broadcast pops immediately
        BeyondRemoteNotificationDispatcher.dispatchAdminSelfBroadcast(
            context = context,
            title = "UCL Final Live",
            body = "Kickoff in 10 minutes on Beyond.",
            deepLinkType = "LIVE",
            deepLinkId = "match_1",
            nowMs = nowMs
        )
        assertEquals(1, shadowNm.allNotifications.size)

        // Subsequent bootstrap/sync containing the exact same broadcast plus a queued offline message and a stale one
        val entries = listOf(
            NotificationHistoryEntry(
                id = "hist_self_dup",
                categoryKey = "admin_campaign",
                title = "UCL Final Live",
                body = "Kickoff in 10 minutes on Beyond.",
                deepLinkType = "LIVE",
                deepLinkId = "match_1",
                status = "IN_APP_QUEUED",
                sentAt = recentIso
            ),
            NotificationHistoryEntry(
                id = "hist_offline_catchup",
                categoryKey = "admin_campaign",
                title = "Maintenance Complete",
                body = "All channels are back at 4K bitrate.",
                deepLinkType = "HOME",
                status = "IN_APP_QUEUED",
                sentAt = recentIso
            ),
            NotificationHistoryEntry(
                id = "hist_too_old",
                categoryKey = "admin_campaign",
                title = "Old Alert",
                body = "Should be ignored because >7 days old.",
                deepLinkType = "HOME",
                status = "IN_APP_QUEUED",
                sentAt = staleIso
            )
        )

        val dispatchedFirst = BeyondRemoteNotificationDispatcher.dispatchUnseenRemoteNotifications(
            context = context,
            entries = entries,
            nowMs = nowMs
        )
        assertEquals(1, dispatchedFirst)
        assertEquals(2, shadowNm.allNotifications.size)

        // Second sync sees all IDs already processed
        val dispatchedSecond = BeyondRemoteNotificationDispatcher.dispatchUnseenRemoteNotifications(
            context = context,
            entries = entries,
            nowMs = nowMs
        )
        assertEquals(0, dispatchedSecond)

        val summary = BeyondBusinessRepository.formatCampaignDeliverySummary(
            sendNow = true,
            stats = JSONObject().put("sent", 1).put("queued", 4).put("deliveredTotal", 5).put("skipped", 0)
        )
        assertTrue(summary.contains("5 account(s)"))
        assertFalse(summary.contains("Sent to 0 device"))
    }

    @Test
    fun `embed player fallback activates for non private video failures and never asks for api key`() {
        val url = buildEmbedFallbackUrl("ReAlBaRcA01")
        assertTrue(url.startsWith("https://www.youtube-nocookie.com/embed/ReAlBaRcA01"))

        assertFalse(
            shouldUseEmbedPlayerFallback(
                videoId = "ReAlBaRcA01",
                playabilityError = VideoResolutionError.PrivateVideo,
                isLoadingMetadata = false,
                selectedSource = null,
                playerErrorText = null
            )
        )
        assertTrue(
            shouldUseEmbedPlayerFallback(
                videoId = "ReAlBaRcA01",
                playabilityError = VideoResolutionError.RegionRestricted,
                isLoadingMetadata = false,
                selectedSource = null,
                playerErrorText = null
            )
        )
        assertTrue(
            shouldUseEmbedPlayerFallback(
                videoId = "ReAlBaRcA01",
                playabilityError = null,
                isLoadingMetadata = false,
                selectedSource = null,
                playerErrorText = null
            )
        )
    }

    @Test
    fun `profile screen renders prominent admin control centre card only for owner or admin`() {
        composeRule.setContent {
            BeyondSpoiledTheme {
                ProfileScreen(
                    onBack = {},
                    onOpenAddons = {},
                    businessState = BeyondBootstrapState(
                        userEmail = "salemmoustapha15@gmail.com",
                        adminAccess = AdminAccessState(isAdmin = true, roleName = "OWNER")
                    ),
                    onOpenAdminPanel = {}
                )
            }
        }

        composeRule.onNodeWithTag("profile_list")
            .performScrollToNode(hasTestTag("profile_admin_panel_button"))
        composeRule.onNodeWithTag("profile_admin_panel_button").assertIsDisplayed()
    }

    @Test
    fun `all 12 upgraded home screen widgets build and inflate cleanly without missing drawables or views`() = runBlocking {
        val allRemoteViews: List<Pair<String, RemoteViews>> = listOf(
            "beyond_home" to BeyondAppWidgetProvider.buildRemoteViews(context),
            "featured_movie" to BeyondMovieWidgetProvider.buildRemoteViews(context),
            "kickoff_tracker" to BeyondKickoffTrackerWidgetProvider().renderRemoteViewsForTest(context),
            "live_score_h2h" to BeyondLiveScoreH2hWidgetProvider().renderRemoteViewsForTest(context),
            "glass_match" to BeyondGlassMatchWidgetProvider().renderRemoteViewsForTest(context),
            "watch_streak" to BeyondWatchStreakWidgetProvider().renderRemoteViewsForTest(context),
            "continue_watching" to BeyondContinueWatchingWidgetProvider().renderRemoteViewsForTest(context),
            "starred_feed" to BeyondStarredFeedWidgetProvider().renderRemoteViewsForTest(context),
            "oled_micro" to BeyondOledMicroWidgetProvider().renderRemoteViewsForTest(context),
            "square_now_playing" to BeyondSquareNowPlayingWidgetProvider().renderRemoteViewsForTest(context),
            "square_membership" to BeyondSquareMembershipWidgetProvider().renderRemoteViewsForTest(context),
            "glass_search" to BeyondGlassSearchWidgetProvider().renderRemoteViewsForTest(context)
        )

        val host = FrameLayout(context)
        allRemoteViews.forEach { (name, rv) ->
            val inflated = rv.apply(context, host)
            assertNotNull("Failed inflating RemoteViews for widget '$name'", inflated)
        }
    }
}
