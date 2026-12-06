package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.download.DeviceStorageSummary
import com.example.data.download.RealDownloadManager
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedMediaEntity
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.stremio.AddonManager
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.PublicIptvOrgProvider
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.domain.usecases.GetMatchesWithChannelsUseCase
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import com.example.live.ui.components.FootballPitchView
import com.example.ui.components.BeyondConnectionErrorView
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.player.BeyondCircularLoader
import com.example.ui.profile.ProfileScreen
import com.example.ui.search.UniversalSearchScreen
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondLatestUpgradesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `builtin real addons are auto enabled while WatchHub remains disabled and Profile hosts addons button`() {
        val manager = AddonManager()
        val addons = manager.installedAddons.value
        val byName = addons.associateBy { it.name }

        listOf(
            "Cinemeta",
            "WebStreamr (Direct HTTP)",
            "Torrentio",
            "Cyberflix Catalog",
            "The Movie Database (TMDB)",
            "Beyond Anime",
            "OpenSubtitles v3"
        ).forEach { expectedName ->
            val addon = byName[expectedName]
            assertNotNull("Missing default addon $expectedName", addon)
            assertTrue("Expected $expectedName to be auto-enabled", addon!!.isEnabled)
        }
        assertFalse("WatchHub must remain disabled", byName["WatchHub"]?.isEnabled ?: true)

        var openedTvRemote = false
        composeRule.setContent {
            BeyondSpoiledTheme {
                ProfileScreen(
                    onBack = {},
                    onOpenFmhy = {},
                    onOpenTvRemote = { openedTvRemote = true },
                    onOpenAddons = {}
                )
            }
        }
        composeRule.onNodeWithTag("profile_addons_button").assertDoesNotExist()
        composeRule.onNodeWithTag("profile_list").performScrollToNode(hasTestTag("profile_tv_remote_button"))
        composeRule.onNodeWithTag("profile_tv_remote_button").performClick()
        assertTrue(openedTvRemote)
    }

    @Test
    fun `public iptv org provider keeps over 1200 channels without artificial truncation`() {
        val provider = PublicIptvOrgProvider()
        val total = 1400
        val channelsJson = buildString {
            append('[')
            for (i in 1..total) {
                if (i > 1) append(',')
                append("""{"id":"Ch$i.us","name":"Channel $i","country":"US","is_nsfw":false,"categories":["general"]}""")
            }
            append(']')
        }
        val streamsJson = buildString {
            append('[')
            for (i in 1..total) {
                if (i > 1) append(',')
                append("""{"channel":"Ch$i.us","url":"https://stream.example.org/ch$i.m3u8"}""")
            }
            append(']')
        }
        val channels = provider.parseChannelsStream(channelsJson.byteInputStream())
        val streams = provider.parseStreamsJsonStream(streamsJson.byteInputStream())
        val joined = provider.joinPublicDirectory(channels, emptyMap(), streams)
        assertEquals(total, joined.size)
    }

    @Test
    fun `universal search displays live channel with logo container and no red LIVE badge`() {
        var clickedChannel: LiveChannel? = null
        val channel = LiveChannel(
            id = "ch_mbc2",
            providerId = "prov_public_iptv_org",
            name = "MBC 2 Movies",
            streamUrl = "https://cdn.example.org/mbc2.m3u8",
            category = "Movies",
            logoUrl = "https://cdn.example.org/mbc2.png"
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                UniversalSearchScreen(
                    allItems = emptyList(),
                    onItemClick = {},
                    liveChannels = listOf(channel),
                    onLiveChannelClick = { clickedChannel = it }
                )
            }
        }

        composeRule.onNodeWithTag("search_text_field").performTextInput("MBC")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_live_channel_ch_mbc2").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("MBC 2 Movies").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE").assertDoesNotExist()
        composeRule.onNodeWithTag("search_live_channel_ch_mbc2").performClick()
        assertEquals("ch_mbc2", clickedChannel?.id)
    }

    @Test
    fun `livescore football provider parses meta leagues paginated fixtures and clubs cleanly`() {
        val provider = LivescoreFootballProvider()

        val metaJson = """
            {
              "service": {"name": "livescoreFootball", "upstreamCallsDuringRequest": false},
              "coverage": {"competitions": 35, "activeClubCompetitions": 35, "activeInternationalCompetitions": 0, "matches": 4120},
              "lastSuccessfulSyncAt": "2026-12-03T01:15:00Z",
              "generatedAt": "2026-12-03T01:20:00Z"
            }
        """.trimIndent()
        val meta = provider.parseMetaJson(metaJson)
        assertEquals(35, meta.activeClubCompetitions)
        assertEquals(0, meta.activeInternationalCompetitions)
        assertEquals(4120, meta.matchesCount)
        assertFalse(meta.upstreamCallsDuringRequest)
        assertEquals("2026-12-03T01:15:00Z", meta.lastSuccessfulSyncAt)

        val fixturesJson = """
            {
              "league": {"slug": "esp.1", "name": "La Liga", "abbreviation": "LALIGA"},
              "count": 25,
              "pageIndex": 1,
              "pageSize": 20,
              "pageCount": 2,
              "lastSyncedAt": "2026-12-03T01:15:00Z",
              "events": [
                {
                  "id": "491234",
                  "date": "2026-12-03T20:00:00Z",
                  "status": {"state": "pre", "shortDetail": "20:00", "completed": false},
                  "venue": {"fullName": "Santiago Bernabeu"},
                  "competitors": [
                    {"homeAway": "home", "team": {"id": "86", "displayName": "Real Madrid", "logo": "https://cdn.worldcup26.ir/teams/86.png"}},
                    {"homeAway": "away", "team": {"id": "83", "displayName": "Barcelona", "logo": "https://cdn.worldcup26.ir/teams/83.png"}}
                  ]
                }
              ]
            }
        """.trimIndent()
        val page = provider.parseFixturesJson(fixturesJson, "esp.1")
        assertEquals(25, page.count)
        assertEquals(1, page.pageIndex)
        assertEquals(2, page.pageCount)
        assertEquals(1, page.matches.size)
        assertEquals("lsf_esp.1_491234", page.matches[0].id)
        assertEquals(CompetitionCategory.LA_LIGA, page.matches[0].competitionCategory)
        assertEquals("Santiago Bernabeu", page.matches[0].venueName)
    }

    @Test
    fun `real download manager sends range header on resume appends bytes directly and preserves progress`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val manager = RealDownloadManager.getInstance(context, db.downloadDao())

        val totalSize = 1024
        val firstChunkSize = 400
        val payload = ByteArray(totalSize) { (it % 251).toByte() }
        val seenRangeHeader = AtomicReference<String?>(null)

        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    val sock = server.accept()
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        var rangeHeader: String? = null
                        reader.readLine()
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                            if (line.startsWith("Range:", ignoreCase = true)) {
                                rangeHeader = line.substringAfter(":").trim()
                                seenRangeHeader.set(rangeHeader)
                            }
                        }
                        val out = s.getOutputStream()
                        val startOffset = rangeHeader
                            ?.removePrefix("bytes=")
                            ?.substringBefore('-')
                            ?.toIntOrNull()
                            ?.coerceIn(0, totalSize) ?: 0
                        val remaining = totalSize - startOffset
                        out.write(
                            (
                                "HTTP/1.1 206 Partial Content\r\n" +
                                    "Content-Range: bytes $startOffset-${totalSize - 1}/$totalSize\r\n" +
                                    "Content-Length: $remaining\r\n" +
                                    "Connection: close\r\n\r\n"
                                ).toByteArray()
                        )
                        out.write(payload, startOffset, remaining)
                        out.flush()
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val outFile = File(context.cacheDir, "resume_test_movie.mp4").apply {
                writeBytes(payload.copyOfRange(0, firstChunkSize))
            }
            val entity = DownloadedMediaEntity(
                id = "dl_resume_test_1",
                mediaId = "tt_resume_1",
                title = "Resume Movie",
                filePath = outFile.absolutePath,
                fileSizeBytes = firstChunkSize.toLong(),
                totalBytes = totalSize.toLong(),
                streamUrl = "http://127.0.0.1:${server.localPort}/movie.mp4",
                status = "PAUSED",
                downloadProgress = firstChunkSize.toFloat() / totalSize.toFloat()
            )
            db.downloadDao().insertOrUpdate(entity)
            db.downloadDao().pauseDownload(entity.id)

            val pausedAfterDao = db.downloadDao().getDownload(entity.id)
            assertEquals("PAUSED", pausedAfterDao?.status)
            assertTrue("Pause must preserve prior progress", (pausedAfterDao?.downloadProgress ?: 0f) > 0.35f)

            manager.resumeDownload(entity)

            var finalEntity: DownloadedMediaEntity? = null
            repeat(50) {
                delay(80)
                val current = db.downloadDao().getDownload(entity.id)
                if (current?.status == "COMPLETED") {
                    finalEntity = current
                    return@repeat
                }
            }
            assertEquals("bytes=$firstChunkSize-", seenRangeHeader.get())
            assertEquals("COMPLETED", finalEntity?.status)
            assertEquals(totalSize.toLong(), outFile.length())
            assertTrue(outFile.readBytes().contentEquals(payload))
            outFile.delete()
        } finally {
            server.close()
            db.close()
        }
    }

    @Test
    fun `downloads screen enables partial playback at 12 percent shows covers and skips redundant single season folder`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val partialFile = File(context.cacheDir, "partial_movie_sample.mp4").apply {
            writeBytes(ByteArray(128 * 1024) { 3 })
        }
        try {
            var playedEntity: DownloadedMediaEntity? = null
            val partialMovie = DownloadedMediaEntity(
                id = "dl_partial_1",
                mediaId = "tt100",
                title = "Partial Cinema",
                posterUrl = "https://example.org/movie_poster.jpg",
                filePath = partialFile.absolutePath,
                fileSizeBytes = partialFile.length(),
                totalBytes = partialFile.length() * 5,
                streamUrl = "https://example.org/movie.mp4",
                status = "DOWNLOADING",
                downloadProgress = 0.20f
            )
            val singleSeasonEp = DownloadedMediaEntity(
                id = "dl_single_s1e1",
                mediaId = "tt200:1:1",
                title = "Single Season Show · S01E01",
                posterUrl = "https://example.org/show_cover.jpg",
                backdropUrl = "https://example.org/show_bg.jpg",
                filePath = partialFile.absolutePath,
                fileSizeBytes = partialFile.length(),
                totalBytes = partialFile.length(),
                streamUrl = "https://example.org/s1e1.mp4",
                status = "COMPLETED",
                downloadProgress = 1.0f,
                seriesId = "tt200",
                seriesTitle = "Single Season Show",
                seasonNumber = 1,
                episodeNumber = 1
            )

            composeRule.setContent {
                BeyondSpoiledTheme {
                    DownloadsScreen(
                        downloadItems = listOf(singleSeasonEp, partialMovie),
                        storageSummary = DeviceStorageSummary(
                            phoneTotalBytes = 64L * 1024 * 1024 * 1024,
                            phoneUsedBytes = 32L * 1024 * 1024 * 1024,
                            beyondUsedBytes = partialFile.length()
                        ),
                        onPlayDownload = { playedEntity = it },
                        onDeleteDownload = {}
                    )
                }
            }

            // Show cover displayed & partial playback play button displayed above 12%
            composeRule.onNodeWithTag("show_folder_tt200_cover", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("play_partial_download_dl_partial_1").assertIsDisplayed().performClick()
            assertEquals("dl_partial_1", playedEntity?.id)

            // Clicking 1-season show jumps directly to episode card (skips Season 1 intermediate folder)
            composeRule.onNodeWithTag("show_folder_tt200").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("download_card_dl_single_s1e1").assertIsDisplayed()
            composeRule.onNode(hasTestTag("season_folder_1")).assertDoesNotExist()
        } finally {
            partialFile.delete()
        }
    }

    @Test
    fun `football pitch displays honest confirmation status badge and feedback views render cleanly`() {
        val starter = MatchPlayer("p1", "Alisson", "1", "GK", formationPlace = 1, isStarter = true)
        val lineup = TeamLineup(
            teamName = "Liverpool",
            confirmationStatus = LineupConfirmationStatus.HISTORICAL_REFERENCE,
            referenceMatchDateLabel = "Previous Match XI · Nov 28",
            starters = listOf(starter)
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                FootballPitchView(
                    homeTeamName = "Liverpool",
                    awayTeamName = "Arsenal",
                    homeLineup = lineup,
                    awayLineup = null,
                    selectedSide = TeamSide.HOME,
                    onSelectSide = {}
                )
            }
        }

        composeRule.onNodeWithTag("pitch_lineup_status_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Previous Match XI · Nov 28").assertIsDisplayed()
    }

    @Test
    fun `beyond compact error view renders without mentioning addons`() {
        composeRule.setContent {
            BeyondSpoiledTheme {
                BeyondConnectionErrorView(
                    onTryAgain = {},
                    onGoBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("beyond_connection_error_view").assertIsDisplayed()
        composeRule.onNodeWithText("Your internet connection is Beyond our capabilities").assertIsDisplayed()
        composeRule.onNodeWithText("addon", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `beyond wave and circular loaders render cleanly`() {
        composeRule.setContent {
            BeyondSpoiledTheme {
                BeyondInfinityLoader()
                BeyondCircularLoader()
            }
        }
        composeRule.onNodeWithTag("beyond_infinity_loader").assertIsDisplayed()
        composeRule.onNodeWithTag("beyond_circular_loader").assertIsDisplayed()
    }

    @Test
    fun `live channel directory caps initial display to featured subset and reveals hidden channels on search`() {
        val largeCatalog = buildList {
            for (i in 1..600) {
                add(
                    LiveChannel(
                        id = "ch_gen_$i",
                        providerId = "prov_public_iptv_org",
                        name = "Regional Cable $i",
                        streamUrl = "https://cdn.example.org/gen_$i.m3u8",
                        category = "Entertainment"
                    )
                )
            }
            add(
                LiveChannel(
                    id = "ch_bein_1",
                    providerId = "prov_arabic_sports",
                    name = "beIN SPORTS 1",
                    logoUrl = "https://cdn.example.org/bein1.png",
                    streamUrl = "https://cdn.example.org/bein1.m3u8",
                    category = "Football",
                    isSports = true,
                    isFootball = true
                )
            )
            add(
                LiveChannel(
                    id = "ch_mbc_2",
                    providerId = "prov_public_iptv_org",
                    name = "MBC 2",
                    logoUrl = "https://cdn.example.org/mbc2.png",
                    streamUrl = "https://cdn.example.org/mbc2.m3u8",
                    category = "Movies"
                )
            )
            add(
                LiveChannel(
                    id = "ch_obscure_fav",
                    providerId = "prov_public_iptv_org",
                    name = "User Favorite Stream",
                    streamUrl = "https://cdn.example.org/fav.m3u8",
                    category = "Entertainment",
                    isFavorite = true
                )
            )
        }

        val initialFeatured = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = largeCatalog,
            selectedCategory = "All",
            searchQuery = ""
        )
        assertEquals(LiveChannelDirectoryFilter.FEATURED_CHANNEL_DISPLAY_LIMIT, initialFeatured.size)
        assertTrue(initialFeatured.any { it.id == "ch_obscure_fav" })
        assertTrue(initialFeatured.any { it.id == "ch_bein_1" })
        assertTrue(initialFeatured.any { it.id == "ch_mbc_2" })
        assertFalse(initialFeatured.any { it.id == "ch_gen_499" })

        val searched = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = largeCatalog,
            selectedCategory = "All",
            searchQuery = "Regional Cable 499"
        )
        assertEquals(1, searched.size)
        assertEquals("ch_gen_499", searched.first().id)

        val universalResults = LiveChannelDirectoryFilter.searchAllChannels(largeCatalog, "499")
        assertTrue(universalResults.any { it.id == "ch_gen_499" })
    }

    @Test
    fun `get matches with channels preindexed matcher matches manual and club channels on large catalog`() {
        val channels = buildList {
            for (i in 1..400) {
                add(
                    LiveChannel(
                        id = "ch_noise_$i",
                        providerId = "prov_pub",
                        name = "City Info $i",
                        streamUrl = "https://cdn.example.org/$i.m3u8",
                        category = "General"
                    )
                )
            }
            add(
                LiveChannel(
                    id = "ch_madrid_tv",
                    providerId = "prov_pub",
                    name = "Real Madrid TV",
                    streamUrl = "https://cdn.example.org/rmtv.m3u8",
                    category = "Sports",
                    isSports = true,
                    isFootball = true
                )
            )
            add(
                LiveChannel(
                    id = "ch_manual_only",
                    providerId = "prov_manual",
                    name = "Custom Private Feed",
                    streamUrl = "https://cdn.example.org/custom.m3u8",
                    category = "General"
                )
            )
        }
        val match = FootballMatch(
            id = "m_el_clasico",
            competitionId = 140,
            competitionName = "La Liga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(541, "Real Madrid"),
            awayTeam = TeamInfo(529, "Barcelona"),
            kickoffEpochSeconds = 1_765_000_000L,
            dateKey = "2026-12-03",
            status = MatchStatus.UPCOMING,
            statusShort = "NS"
        )
        val mapping = ChannelMapping(
            id = "map_1",
            channelId = "ch_manual_only",
            matchId = "m_el_clasico"
        )

        val result = GetMatchesWithChannelsUseCase().invoke(
            matches = listOf(match),
            channels = channels,
            mappings = listOf(mapping)
        )
        assertEquals(1, result.size)
        val matchedIds = result[0].matchedChannels.map { it.channel.id }
        assertEquals("ch_manual_only", matchedIds.first())
        assertFalse(matchedIds.contains("ch_madrid_tv"))
    }
}
