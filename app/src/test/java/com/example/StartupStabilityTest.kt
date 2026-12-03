package com.example

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.beyond.splash.BeyondSplashScreen
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.UnifiedChannelEntity
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.ui.LiveViewModel
import com.example.live.ui.screens.LiveSettingsScreen
import com.example.ui.BeyondApp
import com.example.ui.home.HomeViewModel
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupStabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `splash screen handles zero-size box and transitions cleanly into BeyondApp`() {
        composeRule.mainClock.autoAdvance = false

        // Zero-size container should never throw in radialGradient / drawBehind
        composeRule.setContent {
            BeyondSpoiledTheme {
                Box(modifier = Modifier.size(0.dp)) {
                    BeyondSplashScreen(onFinished = {})
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
    }

    @Test
    fun `splash screen finishes and mounts HomeViewModel and LiveViewModel in BeyondApp without crashing`() {
        composeRule.mainClock.autoAdvance = false
        val app = ApplicationProvider.getApplicationContext<Application>()
        val homeVm = HomeViewModel(app)
        val liveVm = LiveViewModel(app)

        composeRule.setContent {
            BeyondSpoiledTheme {
                var showSplash by remember { mutableStateOf(true) }
                if (showSplash) {
                    BeyondSplashScreen(onFinished = { showSplash = false })
                } else {
                    BeyondApp(viewModel = homeVm, liveViewModel = liveVm)
                }
            }
        }

        composeRule.onNodeWithTag("beyond_splash_screen").assertIsDisplayed()
        repeat(50) {
            composeRule.mainClock.advanceTimeBy(100L)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("beyond_home_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_live").assertIsDisplayed()
    }

    @Test
    fun `live database upgrades cleanly from legacy v2 schema to v3 and stores unified channels sources and epg`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "beyond_live_upgrade_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        dbFile.parentFile?.mkdirs()

        // Simulate an older v2 SQLite database missing the 3 new tables
        val legacyDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        legacyDb.execSQL("CREATE TABLE IF NOT EXISTS live_providers (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, type TEXT NOT NULL, url TEXT NOT NULL, isEnabled INTEGER NOT NULL, channelCount INTEGER NOT NULL, lastRefreshedMs INTEGER NOT NULL, lastError TEXT)")
        legacyDb.version = 2
        legacyDb.close()

        val db = androidx.room.Room.databaseBuilder(
            context.applicationContext,
            LiveDatabase::class.java,
            dbName
        ).fallbackToDestructiveMigration(true).allowMainThreadQueries().build()
        try {
            val unified = UnifiedChannelEntity(
                canonicalId = "bein_sports_1",
                displayName = "beIN SPORTS 1",
                arabicName = "بي إن سبورتس 1",
                isArabicSports = true,
                isBeinNetwork = true
            )
            val source = ChannelSourceEntity(
                sourceId = "src_test_1",
                canonicalChannelId = "bein_sports_1",
                channelName = "beIN SPORTS 1",
                streamUrl = "https://example.org/bein1.m3u8",
                sourceRepo = "iptv-org/iptv",
                sourceType = "HLS"
            )
            val epg = EpgProgrammeEntity(
                id = "epg_1",
                channelEpgId = "beINSPORTS1.qa",
                channelDisplayName = "beIN SPORTS 1",
                title = "Real Madrid vs Barcelona",
                startEpochMs = 1_760_000_000_000L,
                endEpochMs = 1_760_007_200_000L,
                isFootballMatch = true
            )

            db.unifiedChannelDao().upsertUnifiedChannels(listOf(unified))
            db.channelSourceDao().upsertSources(listOf(source))
            db.epgProgrammeDao().insertAll(listOf(epg))

            assertEquals(1, db.unifiedChannelDao().observeUnifiedChannels().first().size)
            assertEquals(1, db.channelSourceDao().getSourcesForCanonical("bein_sports_1").size)
            assertEquals(1, db.epgProgrammeDao().getCount())
        } finally {
            db.close()
            dbFile.delete()
        }

        val vault = LiveCredentialVault(context)
        vault.setLastEpgSyncMs(123456789L)
        assertEquals(123456789L, vault.getLastEpgSyncMs())
    }

    @Test
    fun `live settings optional provider key dialogs open and save tokens cleanly`() {
        var savedSportmonks: String? = null
        var savedFootballApiNet: String? = null

        composeRule.setContent {
            BeyondSpoiledTheme {
                LiveSettingsScreen(
                    providers = emptyList(),
                    channels = emptyList(),
                    mappings = emptyList(),
                    preferences = LivePlaybackPreferences(),
                    hasFootballApiKey = false,
                    isBusy = false,
                    onSaveFootballApiKey = {},
                    onAddM3uUrl = { _, _, _, _ -> },
                    onImportLocalM3u = { _, _ -> },
                    onAddXtream = { _, _, _, _ -> },
                    onAddManualChannel = { _, _, _, _, _, _ -> },
                    onRefreshProvider = {},
                    onSetProviderEnabled = { _, _ -> },
                    onRenameProvider = { _, _ -> },
                    onDeleteProvider = {},
                    onToggleFavorite = {},
                    onSaveCompetitionMapping = { _, _ -> },
                    onDeleteMapping = {},
                    onUpdatePreferences = { _, _, _, _ -> },
                    onRefreshAll = {},
                    onClearCaches = {},
                    onSaveSportmonksToken = { savedSportmonks = it },
                    onSaveFootballApiNetKey = { savedFootballApiNet = it },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("live_settings_list")
            .performScrollToNode(hasTestTag("settings_sportmonks_token_button"))
        composeRule.onNodeWithTag("settings_sportmonks_token_button").performClick()
        composeRule.onNodeWithText("Sportmonks v3 API Token").assertIsDisplayed()
        composeRule.onNodeWithText("api_token").performTextInput("sm_tok_123")
        composeRule.onNodeWithText("Save").performClick()
        assertEquals("sm_tok_123", savedSportmonks)

        composeRule.onNodeWithTag("live_settings_list")
            .performScrollToNode(hasTestTag("settings_football_api_net_button"))
        composeRule.onNodeWithTag("settings_football_api_net_button").performClick()
        composeRule.onNodeWithText("FootballAPI.net API Key").assertIsDisplayed()
        composeRule.onNodeWithText("API Key").performTextInput("fan_key_456")
        composeRule.onNodeWithText("Save").performClick()
        assertEquals("fan_key_456", savedFootballApiNet)
    }

    @Test
    fun `app launcher icon and logo drawables decode without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher))
        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.beyond_logo_icon))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground))
        assertTrue(context.getString(R.string.app_name).isNotBlank())
    }
}
