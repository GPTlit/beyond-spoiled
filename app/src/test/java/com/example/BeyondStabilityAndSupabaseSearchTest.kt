package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.torrent.LocalTorrentStreamEngine
import com.example.data.torrent.TorrentStreamStatus
import com.example.live.data.api.FotMobLiveApiProvider
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.SupabaseConfig
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.repositories.FootballRepository
import com.example.live.portraits.PlayerSearchResult
import com.example.ui.search.UniversalSearchScreen
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondStabilityAndSupabaseSearchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: LiveDatabase
    private lateinit var vault: LiveCredentialVault
    private lateinit var httpClient: OkHttpClient

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, LiveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = LiveCredentialVault(context)
        httpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `localTorrentStreamEngine stop completes immediately and resets status to Idle`() {
        val engine = LocalTorrentStreamEngine()
        val startNs = System.nanoTime()
        engine.stop()
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

        assertTrue("stop() must never block caller thread, took ${elapsedMs}ms", elapsedMs < 200L)
        assertEquals(TorrentStreamStatus.Idle, engine.status.value)
        assertTrue(engine.cachedSegments.value.isEmpty())
    }

    @Test
    fun `supabaseRestClient 404 table fallback parses Content-Range 31000 and keeps sourceName clean`() = runBlocking {
        val requestedPaths = Collections.synchronizedList(mutableListOf<String>())
        val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val baseUrl = "http://127.0.0.1:$port"

        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                Thread {
                    sock.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val reqLine = reader.readLine() ?: return@use
                        var contentLength = 0
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                            }
                        }
                        if (contentLength > 0) {
                            val buf = CharArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val r = reader.read(buf, read, contentLength - read)
                                if (r <= 0) break
                                read += r
                            }
                        }

                        val pathAndQuery = reqLine.split(" ").getOrNull(1).orEmpty()
                        val path = pathAndQuery.substringBefore('?')
                        requestedPaths.add(pathAndQuery)

                        val out = s.getOutputStream()
                        when (path) {
                            "/rest/v1/rpc/search_iptv_channels",
                            "/rest/v1/rpc/get_iptv_directory_stats" -> {
                                val err = """{"message":"Could not find the function"}""".toByteArray(Charsets.UTF_8)
                                out.write(
                                    (
                                        "HTTP/1.1 404 Not Found\r\n" +
                                            "Content-Type: application/json\r\n" +
                                            "Content-Length: ${err.size}\r\n" +
                                            "Connection: close\r\n\r\n"
                                        ).toByteArray(Charsets.UTF_8)
                                )
                                out.write(err)
                            }
                            "/rest/v1/public_iptv_channels" -> {
                                val body = if (pathAndQuery.contains("select=id")) {
                                    """[{"id":"ch_1"}]"""
                                } else {
                                    """
                                    [
                                      {
                                        "id": "sb_31000_1",
                                        "name": "beIN SPORTS 1 HD",
                                        "stream_url": "https://cdn.example.com/bein1/live.m3u8",
                                        "category": "Football",
                                        "country_code": "QA",
                                        "country_name": "Qatar",
                                        "language_code": "ara",
                                        "language_name": "Arabic",
                                        "stream_format": "HLS",
                                        "playback_status": "WORKING",
                                        "is_arabic": true,
                                        "is_sports": true,
                                        "is_football": true
                                      },
                                      {
                                        "id": "sb_31000_2",
                                        "name": "Sky Sports Main Event",
                                        "stream_url": "https://cdn.example.com/sky/live.m3u8",
                                        "category": "Sports",
                                        "country_code": "GB",
                                        "country_name": "United Kingdom",
                                        "language_code": "eng",
                                        "language_name": "English",
                                        "stream_format": "HLS",
                                        "playback_status": "WORKING",
                                        "is_arabic": false,
                                        "is_sports": true,
                                        "is_football": true
                                      }
                                    ]
                                    """.trimIndent()
                                }.toByteArray(Charsets.UTF_8)
                                out.write(
                                    (
                                        "HTTP/1.1 200 OK\r\n" +
                                            "Content-Type: application/json\r\n" +
                                            "Content-Range: 0-1/31000\r\n" +
                                            "Content-Length: ${body.size}\r\n" +
                                            "Connection: close\r\n\r\n"
                                        ).toByteArray(Charsets.UTF_8)
                                )
                                out.write(body)
                            }
                            "/rest/v1/football_sync_meta" -> {
                                val body = """
                                    [{"id":"soccer","source_name":"livescoreFootball","last_successful_sync_at":"2026-12-04T08:00:00Z","competitions_count":12,"active_club_competitions":10,"active_international_competitions":2,"matches_count":64}]
                                """.trimIndent().toByteArray(Charsets.UTF_8)
                                out.write(
                                    (
                                        "HTTP/1.1 200 OK\r\n" +
                                            "Content-Type: application/json\r\n" +
                                            "Content-Length: ${body.size}\r\n" +
                                            "Connection: close\r\n\r\n"
                                        ).toByteArray(Charsets.UTF_8)
                                )
                                out.write(body)
                            }
                            else -> {
                                val body = "[]".toByteArray(Charsets.UTF_8)
                                out.write(
                                    (
                                        "HTTP/1.1 200 OK\r\n" +
                                            "Content-Type: application/json\r\n" +
                                            "Content-Length: ${body.size}\r\n" +
                                            "Connection: close\r\n\r\n"
                                        ).toByteArray(Charsets.UTF_8)
                                )
                                out.write(body)
                            }
                        }
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val client = SupabaseRestClient(
                configProvider = { SupabaseConfig(url = baseUrl, anonKey = "test-anon-key") },
                client = httpClient
            )

            val searchRes = client.searchRemoteChannels(
                query = "sports",
                excludePriority = false,
                limit = 60,
                offset = 0
            ).getOrThrow()
            assertEquals(31000, searchRes.totalCount)
            assertEquals(2, searchRes.channels.size)
            assertTrue(requestedPaths.any { it.startsWith("/rest/v1/public_iptv_channels") })

            val stats = client.fetchDirectoryStats().getOrThrow()
            assertEquals(31000, stats.totalActive)

            val meta = client.fetchFootballMeta().getOrThrow()
            assertEquals("Live Schedule", meta.sourceName)
            assertFalse(meta.sourceName.contains("Supabase", ignoreCase = true))
            assertFalse(meta.sourceName.contains("livescoreFootball", ignoreCase = true))
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `fetchMatchDetailsProgressive emits primary bundle immediately before slow secondary enrichment completes`() = runBlocking {
        // Warm up in-memory Room database before starting the concurrent race
        db.footballCacheDao().getPayload("warmup")

        val secondaryFinished = AtomicInteger(0)
        val primaryEmittedLatch = CountDownLatch(1)
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val baseUrl = "http://127.0.0.1:$port"

        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                Thread {
                    sock.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val reqLine = reader.readLine() ?: return@use
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val path = reqLine.split(" ").getOrNull(1).orEmpty()
                        val bodyStr = when {
                            path.startsWith("/get/soccer/eng.1/summary") -> """
                                {
                                  "gameInfo": { "venue": { "fullName": "Anfield" }, "attendance": 61000 },
                                  "rosters": [
                                    {
                                      "homeAway": "home",
                                      "formation": "4-2-3-1",
                                      "team": { "id": "8650", "displayName": "Liverpool" },
                                      "roster": [
                                        { "starter": true, "formationPlace": 1, "jersey": "1", "position": { "abbreviation": "GK" }, "athlete": { "id": "10", "displayName": "Alisson Becker" } }
                                      ]
                                    }
                                  ]
                                }
                            """.trimIndent()
                            path.startsWith("/get/soccer/eng.1/events/") -> """{"plays":[]}"""
                            path.startsWith("/api/matches") -> {
                                primaryEmittedLatch.await(1_800L, TimeUnit.MILLISECONDS)
                                """
                                {
                                  "leagues": [
                                    {
                                      "name": "Premier League",
                                      "matches": [
                                        {
                                          "id": "445566",
                                          "home": {"name": "Liverpool"},
                                          "away": {"name": "Arsenal"},
                                          "status": {"utcTime": "2026-12-04T19:45:00Z"}
                                        }
                                      ]
                                    }
                                  ]
                                }
                                """.trimIndent()
                            }
                            path.startsWith("/api/match/445566") -> {
                                Thread.sleep(150L)
                                secondaryFinished.incrementAndGet()
                                """
                                {
                                  "content": {
                                    "matchFacts": {
                                      "infoBox": {
                                        "Stadium": {"name": "Anfield"},
                                        "Referee": {"text": "Michael Oliver"},
                                        "Attendance": 61276
                                      }
                                    },
                                    "lineup": {
                                      "homeTeam": {
                                        "name": "Liverpool",
                                        "formation": "4-2-3-1",
                                        "coach": {"name": "Arne Slot"},
                                        "starters": [
                                          {"id": 11, "name": "Mohamed Salah", "shirtNumber": 11, "role": "FWD", "rating": {"num": 8.9}, "stats": [{"title": "Goals", "value": 1}]}
                                        ],
                                        "subs": []
                                      }
                                    },
                                    "stats": {
                                      "Periods": {
                                        "All": {
                                          "stats": [
                                            {"stats": [{"title": "Ball possession", "stats": ["58%", "42%"]}]}
                                          ]
                                        }
                                      }
                                    }
                                  }
                                }
                                """.trimIndent()
                            }
                            else -> "{}"
                        }
                        val bytes = bodyStr.toByteArray(Charsets.UTF_8)
                        val out = s.getOutputStream()
                        out.write(
                            (
                                "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: application/json\r\n" +
                                    "Content-Length: ${bytes.size}\r\n" +
                                    "Connection: close\r\n\r\n"
                                ).toByteArray(Charsets.UTF_8)
                        )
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
                provider = LivescoreFootballProvider(httpClient, baseUrl = baseUrl),
                supabaseClient = SupabaseRestClient({ SupabaseConfig("", "") }),
                fotMobProvider = FotMobLiveApiProvider(baseUrl = baseUrl, client = httpClient)
            )
            val match = FootballMatch(
                id = "lsf_eng.1_778899",
                competitionId = 39,
                competitionName = "English Premier League",
                competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
                homeTeam = TeamInfo(8650, "Liverpool"),
                awayTeam = TeamInfo(359, "Arsenal"),
                kickoffEpochSeconds = 1_796_413_500L,
                dateKey = "2026-12-04",
                status = MatchStatus.LIVE,
                statusShort = "68'",
                leagueSlug = "eng.1"
            )

            val partialUpdates = Collections.synchronizedList(mutableListOf<MatchDetailBundle>())
            var secondaryDoneWhenPartialArrived = -1

            val finalBundle = repo.fetchMatchDetailsProgressive(
                match = match,
                forceRefresh = true
            ) { partial ->
                secondaryDoneWhenPartialArrived = secondaryFinished.get()
                partialUpdates.add(partial)
                primaryEmittedLatch.countDown()
            }.getOrThrow()

            assertEquals("Expected partial primary update to emit once", 1, partialUpdates.size)
            assertEquals("Primary bundle must emit BEFORE slow secondary enrichment completes", 0, secondaryDoneWhenPartialArrived)
            assertEquals("Anfield", partialUpdates.first().venue)

            assertEquals("Michael Oliver", finalBundle.referee)
            assertEquals("Arne Slot", finalBundle.homeLineup?.coachName)
            assertTrue(finalBundle.stats.any { it.label.contains("Possession", ignoreCase = true) })
            assertNull(finalBundle.homeLineup?.sourceProvider)
            assertNull(finalBundle.availabilityNote)
        } finally {
            primaryEmittedLatch.countDown()
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `universalSearchScreen deduplicates duplicate player internalPlayerId keys cleanly`() {
        val dupPlayers = listOf(
            PlayerSearchResult(
                internalPlayerId = "dup_player_10",
                displayName = "Lionel Messi",
                position = "RW",
                clubName = "Inter Miami",
                jerseyNumber = "10"
            ),
            PlayerSearchResult(
                internalPlayerId = "dup_player_10",
                displayName = "Lionel Andres Messi",
                position = "RW",
                clubName = "Argentina",
                jerseyNumber = "10"
            ),
            PlayerSearchResult(
                internalPlayerId = "player_7",
                displayName = "Kylian Mbappe",
                position = "ST",
                clubName = "Real Madrid",
                jerseyNumber = "9"
            )
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                UniversalSearchScreen(
                    allItems = emptyList(),
                    onItemClick = {},
                    initialQuery = "Messi",
                    onSearchPlayers = { dupPlayers },
                    onPlayerClick = {}
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Lionel Messi").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("search_players_section").assertIsDisplayed()
        composeRule.onNodeWithText("Lionel Messi").assertIsDisplayed()
        composeRule.onNodeWithText("Kylian Mbappe").assertIsDisplayed()
        assertNotNull(composeRule.onNodeWithTag("search_player_dup_player_10"))
    }

    @Test
    fun `supabaseConfig normalizes urls and anon keys and filters placeholders`() {
        val bareHost = SupabaseConfig(url = " \"myproj.supabase.co/rest/v1/\" ", anonKey = " 'eyJhbGciOiJIUzI1NiJ9.payload.sig' ")
        assertTrue(bareHost.isConfigured)
        assertTrue(bareHost.isJwtKey)
        assertEquals("https://myproj.supabase.co", bareHost.baseUrl)
        assertEquals("eyJhbGciOiJIUzI1NiJ9.payload.sig", bareHost.cleanAnonKey)

        val prefixedEnv = SupabaseConfig(url = "SUPABASE_URL=https://rhmjiiinlsspwkyfwftb.supabase.co/functions/v1 ", anonKey = "SUPABASE_ANON_KEY=sb_publishable_abc")
        assertTrue(prefixedEnv.isConfigured)
        assertEquals("https://rhmjiiinlsspwkyfwftb.supabase.co", prefixedEnv.baseUrl)
        assertEquals("sb_publishable_abc", prefixedEnv.cleanAnonKey)

        val dashboardUrl = SupabaseConfig(url = "https://supabase.com/dashboard/project/rhmjiiinlsspwkyfwftb/functions", anonKey = "sb_publishable_abc")
        assertEquals("https://rhmjiiinlsspwkyfwftb.supabase.co", dashboardUrl.baseUrl)

        val bareRef = SupabaseConfig(url = "rhmjiiinlsspwkyfwftb", anonKey = "sb_publishable_abc")
        assertEquals("https://rhmjiiinlsspwkyfwftb.supabase.co", bareRef.baseUrl)

        val publishable = SupabaseConfig(url = "https://myproj.supabase.co", anonKey = "sb_publishable_test_opaque_key")
        assertTrue(publishable.isConfigured)
        assertFalse(publishable.isJwtKey)

        assertEquals("", LiveCredentialVault.sanitizeSecretValue("SUPABASE_URL_DEFAULT_VALUE"))
        assertEquals("", LiveCredentialVault.sanitizeSecretValue("YOUR_SUPABASE_ANON_KEY"))
        assertEquals("https://rhmjiiinlsspwkyfwftb.supabase.co", LiveCredentialVault.sanitizeSecretValue("SUPABASE_URL=https://rhmjiiinlsspwkyfwftb.supabase.co"))
        assertFalse(SupabaseConfig("", "key").isConfigured)
    }

    @Test
    fun `supabaseRestClient omits Bearer header for sb_publishable keys and combines multi-filter PostgREST or clauses`() = runBlocking {
        val capturedRequests = Collections.synchronizedList(mutableListOf<Pair<String, Map<String, String>>>())
        val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val baseUrl = "http://127.0.0.1:$port"

        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                Thread {
                    sock.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val reqLine = reader.readLine() ?: return@use
                        val headers = linkedMapOf<String, String>()
                        var contentLength = 0
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                            val colon = line.indexOf(':')
                            if (colon > 0) {
                                val k = line.substring(0, colon).trim().lowercase()
                                val v = line.substring(colon + 1).trim()
                                headers[k] = v
                                if (k == "content-length") contentLength = v.toIntOrNull() ?: 0
                            }
                        }
                        if (contentLength > 0) {
                            val buf = CharArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val r = reader.read(buf, read, contentLength - read)
                                if (r <= 0) break
                                read += r
                            }
                        }
                        val pathAndQuery = reqLine.split(" ").getOrNull(1).orEmpty()
                        capturedRequests.add(pathAndQuery to headers)
                        val path = pathAndQuery.substringBefore('?')
                        val out = s.getOutputStream()
                        if (path == "/rest/v1/rpc/search_iptv_channels") {
                            val err = """{"message":"Not found"}""".toByteArray(Charsets.UTF_8)
                            out.write("HTTP/1.1 404 Not Found\r\nContent-Type: application/json\r\nContent-Length: ${err.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(err)
                        } else {
                            val ok = """[{"id":"sb_1","name":"beIN SPORTS 1","stream_url":"https://cdn.example/b1.m3u8"}]""".toByteArray(Charsets.UTF_8)
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Range: 0-0/1\r\nContent-Length: ${ok.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(ok)
                        }
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val publishableClient = SupabaseRestClient(
                configProvider = { SupabaseConfig(url = baseUrl, anonKey = "sb_publishable_demo_opaque_key") },
                client = httpClient
            )
            publishableClient.searchRemoteChannels(
                query = "bein",
                category = "Arabic Sports",
                region = "Middle East",
                language = "Arabic",
                excludePriority = false
            ).getOrThrow()

            val pubReq = capturedRequests.last()
            assertEquals("sb_publishable_demo_opaque_key", pubReq.second["apikey"])
            assertFalse("sb_publishable keys must NOT send Authorization Bearer header", pubReq.second.containsKey("authorization"))
            val decodedUrl = java.net.URLDecoder.decode(pubReq.first, "UTF-8")
            assertTrue("Multi-filter fallback should combine or-clauses inside and=(...)", decodedUrl.contains("and=(or("))

            val jwtClient = SupabaseRestClient(
                configProvider = { SupabaseConfig(url = baseUrl, anonKey = "eyJhbGciOiJIUzI1NiJ9.payload.sig") },
                client = httpClient
            )
            jwtClient.searchRemoteChannels(query = "bein", excludePriority = false).getOrThrow()
            val jwtReq = capturedRequests.last()
            assertEquals("Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig", jwtReq.second["authorization"])
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }
}
