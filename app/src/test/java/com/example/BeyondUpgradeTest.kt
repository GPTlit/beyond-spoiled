package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.download.DownloadForegroundService
import com.example.data.download.RealDownloadManager
import com.example.data.local.AppDatabase
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.PublicIptvOrgProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.MatchDateFilter
import com.example.live.data.repositories.FootballRepository
import com.example.widget.BeyondAppWidgetProvider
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondUpgradeTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `public iptv org provider keeps famous non sports channels alongside football channels`() {
        val provider = PublicIptvOrgProvider()
        val channelsJson = """
            [
              {"id": "SSC1.sa", "name": "SSC Sports 1", "country": "SA", "is_nsfw": false, "categories": ["sports"]},
              {"id": "MBC2.ae", "name": "MBC 2", "country": "AE", "is_nsfw": false, "categories": ["movies"]},
              {"id": "MBC3.ae", "name": "MBC 3", "country": "AE", "is_nsfw": false, "categories": ["kids"]},
              {"id": "Spacetoon.ae", "name": "Spacetoon", "country": "AE", "is_nsfw": false, "categories": ["kids"]},
              {"id": "NBC.us", "name": "NBC News", "country": "US", "is_nsfw": false, "categories": ["news"]},
              {"id": "AlJazeera.qa", "name": "Al Jazeera", "country": "QA", "is_nsfw": false, "categories": ["news"]}
            ]
        """.trimIndent()
        val logosJson = """
            [
              {"channel": "MBC2.ae", "url": "https://example.org/mbc2.png", "in_use": true},
              {"channel": "NBC.us", "url": "https://example.org/nbc.png", "in_use": true}
            ]
        """.trimIndent()
        val streamsJson = """
            [
              {"channel": "SSC1.sa", "url": "https://cdn.example.org/ssc1.m3u8"},
              {"channel": "MBC2.ae", "url": "https://cdn.example.org/mbc2.m3u8"},
              {"channel": "MBC3.ae", "url": "https://cdn.example.org/mbc3.m3u8"},
              {"channel": "Spacetoon.ae", "url": "https://cdn.example.org/spacetoon.m3u8"},
              {"channel": "NBC.us", "url": "https://cdn.example.org/nbc.m3u8"},
              {"channel": "AlJazeera.qa", "url": "https://cdn.example.org/aljazeera.m3u8"}
            ]
        """.trimIndent()

        val channelsMap = provider.parseChannelsStream(channelsJson.byteInputStream())
        val logosMap = provider.parseLogosStream(logosJson.byteInputStream())
        val streams = provider.parseStreamsJsonStream(streamsJson.byteInputStream())

        val joined = provider.joinPublicDirectory(channelsMap, logosMap, streams)
        assertEquals(6, joined.size)

        val mbc2 = joined.first { it.name == "MBC 2" }
        val mbc3 = joined.first { it.name == "MBC 3" }
        val spacetoon = joined.first { it.name == "Spacetoon" }
        val nbc = joined.first { it.name == "NBC News" }

        assertTrue(ArabicSportsCatalog.isFamousNonSportsChannel(mbc2.name, mbc2.tvgId, mbc2.category))
        assertEquals("Movies", mbc2.category)
        assertEquals("Kids", mbc3.category)
        assertEquals("Kids", spacetoon.category)
        assertEquals("News", nbc.category)
        assertEquals("https://example.org/mbc2.png", mbc2.logoUrl)
    }

    @Test
    fun `bottom navigation switches across primary tabs smoothly and downloads exposes compact storage bar without cache card`() {
        composeTestRule.onNodeWithTag("nav_movies").performClick()
        composeTestRule.onNodeWithTag("movies_screen").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_anime").performClick()
        composeTestRule.onNodeWithTag("anime_screen").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_downloads").performClick()
        composeTestRule.onNodeWithTag("downloads_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_storage_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_cache_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("clear_download_cache_button").assertDoesNotExist()
    }

    @Test
    fun `download dao supports series season episode folders pause speed and subtitle paths`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val dao = db.downloadDao()

        val ep = com.example.data.local.DownloadedMediaEntity(
            id = "dl_aot_s1e1",
            mediaId = "tt2560140:1:1",
            title = "Attack on Titan · S01E01",
            filePath = "/tmp/aot_s1e1.mp4",
            streamUrl = "https://example.org/aot1.mp4",
            status = "DOWNLOADING",
            downloadProgress = 0.25f,
            seriesId = "tt2560140",
            seriesTitle = "Attack on Titan",
            seasonNumber = 1,
            episodeNumber = 1,
            audioLanguage = "Japanese (Original)"
        )
        dao.insertOrUpdate(ep)
        dao.updateProgressWithStats("dl_aot_s1e1", 0.5f, 50_000_000L, 100_000_000L, 2_500_000L, "DOWNLOADING")
        val updated = dao.getDownload("dl_aot_s1e1")
        assertNotNull(updated)
        assertEquals(2_500_000L, updated?.downloadSpeedBps)
        assertEquals(100_000_000L, updated?.totalBytes)

        dao.pauseDownload("dl_aot_s1e1")
        val paused = dao.getDownload("dl_aot_s1e1")
        assertEquals("PAUSED", paused?.status)
        assertEquals(0L, paused?.downloadSpeedBps)

        dao.updateSubtitle("dl_aot_s1e1", "ara", "/tmp/aot_s1e1_ara.srt")
        val withSub = dao.getDownload("dl_aot_s1e1")
        assertEquals("/tmp/aot_s1e1_ara.srt", withSub?.subtitleLocalPath)

        dao.deleteDownloads(listOf("dl_aot_s1e1"))
        assertEquals(null, dao.getDownload("dl_aot_s1e1"))
    }

    @Test
    fun `download foreground notification and download cache manager work cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val manager = RealDownloadManager.getInstance(context, db.downloadDao())

        val tempCacheFile = File(manager.downloadCacheDir, "test_movie_part.cache")
        tempCacheFile.writeBytes(ByteArray(2048) { 7 })
        assertTrue(tempCacheFile.exists())

        DownloadForegroundService.ensureChannel(context)
        val notification = DownloadForegroundService.buildProgressNotification(
            context = context,
            title = "Downloading Dune Part Two",
            subtitle = "120 MB / 240 MB",
            percent = 50,
            indeterminate = false
        )
        assertNotNull(notification)

        manager.clearDownloadCache()
        assertTrue(!tempCacheFile.exists())
        assertEquals(0L, manager.cacheSizeBytes.value)
    }

    @Test
    fun `beyond app widgets build valid remote views for dashboard and rotating movie spotlight`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val remoteViews = BeyondAppWidgetProvider.buildRemoteViews(context)
        assertNotNull(remoteViews)
        assertEquals(R.layout.widget_beyond, remoteViews.layoutId)

        val movieViews = com.example.widget.BeyondMovieWidgetProvider.buildRemoteViews(context)
        assertNotNull(movieViews)
        assertEquals(R.layout.widget_beyond_movie, movieViews.layoutId)
    }

    @Test
    fun `episode download helper defaults to original show language`() {
        val anime = com.example.data.model.MediaItem(
            id = "kitsu_1",
            title = "Attack on Titan",
            type = com.example.data.model.MediaType.ANIME,
            category = "Anime, Action"
        )
        assertEquals(
            "Japanese (Original)",
            com.example.ui.details.inferOriginalAudioLanguage(anime, null)
        )
    }

    @Test
    fun `live hub shows simplified search live channels placeholder`() {
        composeTestRule.onNodeWithTag("nav_live").performClick()
        composeTestRule.onNodeWithTag("live_search_field").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search live channels").assertIsDisplayed()
    }

    @Test
    fun `football repository fetches live and today fixtures cleanly when db is empty`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LiveDatabase.getInstance(context)
        val vault = LiveCredentialVault(context)

        val server = java.net.ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val todayIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date())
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
                        val reqLine = reader.readLine() ?: return@use
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val path = reqLine.split(" ").getOrNull(1).orEmpty().substringBefore('?')
                        val json = when {
                            path == "/get/soccer/meta" -> """
                                {"service":{"name":"livescoreFootball","upstreamCallsDuringRequest":false},"coverage":{"competitions":1,"activeClubCompetitions":1,"activeInternationalCompetitions":0,"matches":1}}
                            """.trimIndent()
                            path == "/get/soccer/leagues" -> """
                                {"leagues":[{"slug":"eng.1","id":"39","name":"Premier League","country":"England","kind":"club","active":true}]}
                            """.trimIndent()
                            path == "/get/soccer/eng.1/scoreboard" || path == "/get/soccer/eng.1/fixtures" -> """
                                {
                                  "league":{"id":"39","name":"Premier League","slug":"eng.1"},
                                  "events":[{
                                    "id":"9001",
                                    "date":"$todayIso",
                                    "status":{"state":"in","shortDetail":"54'","clock":3240,"completed":false},
                                    "competitors":[
                                      {"homeAway":"home","score":"1","team":{"id":"1","displayName":"Arsenal"}},
                                      {"homeAway":"away","score":"1","team":{"id":"2","displayName":"Liverpool"}}
                                    ]
                                  }]
                                }
                            """.trimIndent()
                            else -> """{"events":[]}"""
                        }
                        val bytes = json.toByteArray(Charsets.UTF_8)
                        val out = s.getOutputStream()
                        out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(bytes)
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val repo = FootballRepository(
                fixtureDao = db.fixtureDao(),
                footballCacheDao = db.footballCacheDao(),
                credentialVault = vault,
                provider = LivescoreFootballProvider(baseUrl = "http://127.0.0.1:$port")
            )
            repo.clearCachedFixtures()
            repo.refreshFixturesForDate(MatchDateFilter.TODAY, forceRefresh = true)
            repo.refreshLiveFixtures(forceRefresh = true)

            val liveList = repo.observeLiveFixtures().first()
            assertEquals(1, liveList.size)
            assertEquals("Arsenal", liveList.first().homeTeam.name)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }
}
