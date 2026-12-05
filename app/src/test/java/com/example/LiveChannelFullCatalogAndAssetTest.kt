package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.GitHubIptvDiscoveryService
import com.example.live.data.api.ImportedPriorityChannelsProvider
import com.example.live.data.api.IptvNexusProvider
import com.example.live.data.api.RepoPlaylistSpec
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.repositories.IptvRepository
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import com.example.live.ui.screens.LiveSettingsScreen
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class LiveChannelFullCatalogAndAssetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: LiveDatabase
    private lateinit var vault: LiveCredentialVault

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, LiveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = LiveCredentialVault(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `custom additions in beyond-discovered-channels m3u are parsed after core 12 specs and tiered right below them`() {
        val core12 = ImportedPriorityChannelsProvider.loadChannels(context)
        assertEquals(12, core12.size)
        assertTrue(core12.none { ImportedPriorityChannelsProvider.isExtraAssetChannel(it) })

        val sampleM3u = buildString {
            appendLine("#EXTM3U")
            appendLine("""#EXTINF:-1 tvg-id="beINSPORTS1.qa" group-title="Sports",beIN SPORTS 1 HD""")
            appendLine(ImportedPriorityChannelsProvider.prioritySpecs.first().streamUrl)
            appendLine("""#EXTINF:-1 tvg-id="UserCustom.qa" tvg-country="QA" tvg-language="ara" group-title="Sports",Custom User Channel HD""")
            appendLine("https://custom.example.org/live/user1.m3u8")
            appendLine("""#EXTINF:-1 tvg-country="FR" tvg-language="fra" group-title="General",France Custom TV""")
            appendLine("https://custom.example.org/live/france.m3u8")
        }

        val withCustom = ImportedPriorityChannelsProvider.loadChannelsFromStream(
            ByteArrayInputStream(sampleM3u.toByteArray(Charsets.UTF_8))
        )
        assertEquals(14, withCustom.size)
        val extraChannels = withCustom.drop(12)
        assertEquals(listOf("Custom User Channel HD", "France Custom TV"), extraChannels.map { it.name })
        assertTrue(extraChannels.all { ImportedPriorityChannelsProvider.isExtraAssetChannel(it) })
        assertTrue(extraChannels.all { it.id.startsWith("ch_asset_") })

        val normalOther = LiveChannel(
            id = "ch_regular_other",
            providerId = "prov_other",
            name = "Regular Other TV",
            streamUrl = "https://other.example.org/stream.m3u8",
            category = "General",
            playbackStatus = ArabicSportsCatalog.STATUS_WORKING
        )
        val ranked = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = listOf(normalOther) + withCustom,
            selectedCategory = "All",
            searchQuery = ""
        )
        // Core 1..12 first, then extra asset channels right below, then regular channels
        assertEquals(core12.map { it.id }, ranked.take(12).map { it.id })
        assertEquals(extraChannels.map { it.id }, ranked.subList(12, 14).map { it.id })
        assertEquals("ch_regular_other", ranked[14].id)
    }

    @Test
    fun `non-supabase sync retains all 600+ discovered channels without 350 truncation and paginates beyond 120`() = runBlocking {
        val m3uPayload = buildString {
            appendLine("#EXTM3U")
            for (i in 1..600) {
                appendLine("""#EXTINF:-1 tvg-id="WorldTV$i" tvg-country="US" tvg-language="eng" group-title="Entertainment",World Channel $i""")
                appendLine("https://stream.example.org/world/$i/index.m3u8")
            }
        }.toByteArray(Charsets.UTF_8)

        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                Thread {
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        val reqLine = reader.readLine().orEmpty()
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val path = reqLine.split(" ").getOrNull(1).orEmpty()
                        val out = s.getOutputStream()
                        if (path == "/bulk.m3u") {
                            out.write(
                                ("HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: text/plain; charset=utf-8\r\n" +
                                    "Content-Length: ${m3uPayload.size}\r\n" +
                                    "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8)
                            )
                            out.write(m3uPayload)
                        } else {
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n[]".toByteArray(Charsets.UTF_8))
                        }
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val base = "http://127.0.0.1:${server.localPort}"
            val discovery = GitHubIptvDiscoveryService(
                nexusProvider = IptvNexusProvider(baseUrl = base),
                extraPlaylistSpecs = listOf(
                    RepoPlaylistSpec(
                        id = "test_bulk_600",
                        repoId = "iptv_org",
                        repoLabel = GitHubIptvDiscoveryService.REPO_IPTV_ORG,
                        url = "$base/bulk.m3u"
                    )
                ),
                disableNetworkDefaults = true
            )
            val repo = IptvRepository(
                context = context,
                providerDao = db.providerDao(),
                channelDao = db.channelDao(),
                mappingDao = db.mappingDao(),
                credentialVault = vault,
                unifiedChannelDao = db.unifiedChannelDao(),
                channelSourceDao = db.channelSourceDao(),
                diagnosticDao = db.repoSyncDiagnosticDao(),
                githubDiscoveryService = discovery,
                epgDao = db.epgProgrammeDao()
            )
            assertFalse(repo.isSupabaseHybridActive())

            val savedCount = repo.syncCuratedArabicAndSportsRepos(forceRefresh = true).getOrThrow()
            assertEquals(600, savedCount)
            assertEquals(2, vault.getLocalCatalogVersion())

            val allActive = repo.activeChannels.first()
            assertEquals(600, allActive.size)

            val totalMatching = LiveChannelDirectoryFilter.countMatchingChannels(
                allChannels = allActive,
                selectedCategory = "All",
                searchQuery = ""
            )
            assertEquals(600, totalMatching)

            val page1 = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = allActive,
                selectedCategory = "All",
                searchQuery = "",
                featuredLimit = 120
            )
            val page2 = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = allActive,
                selectedCategory = "All",
                searchQuery = "",
                featuredLimit = 240
            )
            assertEquals(120, page1.size)
            assertEquals(240, page2.size)

            // Search reaches channels beyond page 1
            val searched = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = allActive,
                selectedCategory = "All",
                searchQuery = "World Channel 588",
                featuredLimit = 120
            )
            assertEquals(1, searched.size)
            assertEquals("World Channel 588", searched.first().name)
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun `live settings screen displays supabase status card for not set and connected states`() {
        var connected = false
        val state = androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            BeyondSpoiledTheme {
                LiveSettingsScreen(
                    providers = emptyList(),
                    channels = emptyList(),
                    mappings = emptyList(),
                    preferences = LivePlaybackPreferences(),
                    isBusy = false,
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
                    isSupabaseConnected = state.value,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("live_settings_list").performScrollToNode(hasTestTag("settings_supabase_status_card"))
        composeRule.onNodeWithTag("settings_supabase_status_card").assertIsDisplayed()
        composeRule.onNodeWithText("NOT SET").assertIsDisplayed()

        composeRule.runOnIdle {
            connected = true
            state.value = connected
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("CONNECTED").assertIsDisplayed()
    }
}
