package com.example

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.FotMobLiveApiProvider
import com.example.live.data.api.GitHubIptvDiscoveryService
import com.example.live.data.api.HighlightlyFootballProvider
import com.example.live.data.api.IptvNexusProvider
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.OneXApiStreamingProvider
import com.example.live.data.api.PublicIptvOrgProvider
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.api.TimonFootballApiProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.SupabaseConfig
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchLiveStreamSource
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.repositories.FootballMatchEnricher
import com.example.live.data.repositories.FootballRepository
import com.example.live.data.repositories.IptvRepository
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.screens.MatchDetailScreen
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.flow.first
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class HighlightlyOneXApiAndFullDirectoryTest {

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
    fun `oneXApiStreamingProvider parses headers clearkey drm and strips provider branding`() {
        val provider = OneXApiStreamingProvider(baseUrl = "http://127.0.0.1:8080", client = httpClient)
        val raw = """
            {
              "matches": [
                {
                  "id": "ox_9001",
                  "home_team_name": "Real Madrid",
                  "away_team_name": "Barcelona",
                  "league_name": "La Liga",
                  "utc_time": "2026-12-05T20:00:00Z",
                  "servers": [
                    {
                      "name": "1xAPI RapidAPI HD Server",
                      "url": "https://cdn.stream.example/live/rm_fcb/index.m3u8",
                      "type": "direct",
                      "header": {
                        "user-agent": "BeyondUA/2.0",
                        "referer": "https://player.example.com/",
                        "origin": "https://player.example.com"
                      }
                    },
                    {
                      "name": "UHD Mirror",
                      "url": "https://cdn.stream.example/dash/manifest.mpd|drmScheme=clearkey&drmLicense=https://lic.example.com/key",
                      "type": "drm"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = provider.parseMatchesWithStreams(raw)
        assertEquals(1, parsed.size)
        val (candidate, streams) = parsed.first()
        assertEquals("Real Madrid", candidate.homeName)
        assertEquals("Barcelona", candidate.awayName)
        assertEquals(2, streams.size)

        val hls = streams[0]
        assertEquals("HLS", hls.streamType)
        assertEquals("BeyondUA/2.0", hls.userAgent)
        assertEquals("https://player.example.com/", hls.referer)
        assertEquals("https://player.example.com", hls.origin)
        assertFalse(hls.label.contains("1xAPI", ignoreCase = true))
        assertFalse(hls.label.contains("RapidAPI", ignoreCase = true))

        val dash = streams[1]
        assertEquals("DASH", dash.streamType)
        assertEquals("https://cdn.stream.example/dash/manifest.mpd", dash.streamUrl)
        assertEquals("clearkey", dash.drmScheme)
        assertEquals("https://lic.example.com/key", dash.drmLicenseUrl)
    }

    @Test
    fun `highlightlyFootballProvider parses lineups events stats and highlights cleanly`() {
        val targetMatch = FootballMatch(
            id = "lsf_esp.1_500",
            competitionId = 140,
            competitionName = "La Liga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(83, "Barcelona"),
            kickoffEpochSeconds = 1_796_500_800L,
            dateKey = "2026-12-05",
            status = MatchStatus.LIVE,
            statusShort = "65'",
            leagueSlug = "esp.1"
        )

        val matchRaw = """
            {
              "data": {
                "id": 771122,
                "round": "Matchday 16",
                "venue": { "name": "Santiago Bernabeu" },
                "referee": "Gil Manzano",
                "homeTeam": { "id": 100, "name": "Real Madrid" },
                "awayTeam": { "id": 200, "name": "Barcelona" },
                "lineups": {
                  "homeTeam": {
                    "name": "Real Madrid",
                    "formation": "4-3-3",
                    "coach": { "name": "Carlo Ancelotti" },
                    "initialLineup": [
                      [
                        { "id": 1, "name": "Thibaut Courtois", "shirtNumber": 1, "position": "GK", "rating": "7.8" }
                      ],
                      [
                        { "id": 7, "name": "Vinicius Junior", "shirtNumber": 7, "position": "FWD", "rating": "8.9", "goals": 1 }
                      ]
                    ],
                    "subs": []
                  }
                },
                "events": [
                  { "time": 24, "type": "Goal", "team": { "id": 100, "name": "Real Madrid" }, "player": "Vinicius Junior", "assist": "Jude Bellingham" }
                ],
                "statistics": [
                  {
                    "team": { "id": 100, "name": "Real Madrid" },
                    "statistics": [
                      { "displayName": "Ball Possession", "value": "54%" },
                      { "displayName": "Shots on Goal", "value": "7" }
                    ]
                  },
                  {
                    "team": { "id": 200, "name": "Barcelona" },
                    "statistics": [
                      { "displayName": "Ball Possession", "value": "46%" },
                      { "displayName": "Shots on Goal", "value": "4" }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val highlightsRaw = """
            {
              "data": [
                {
                  "id": "hl_1",
                  "type": "goal",
                  "minute": "24",
                  "title": "Highlightly Goal Replay - Vinicius Junior 24'",
                  "url": "https://cdn.video.example/goals/vini_24.mp4",
                  "imgUrl": "https://cdn.video.example/thumbs/vini_24.jpg"
                },
                {
                  "id": "hl_2",
                  "title": "Full Match Replay",
                  "embedUrl": "https://embed.example.com/watch/rm_fcb"
                }
              ]
            }
        """.trimIndent()

        val provider = HighlightlyFootballProvider(baseUrl = "http://127.0.0.1:8080", client = httpClient)
        val bundle = provider.parseMatchAndHighlights(matchRaw, highlightsRaw, targetMatch)
        assertNotNull(bundle)
        assertEquals("Santiago Bernabeu", bundle!!.venue)
        assertEquals("4-3-3", bundle.homeLineup?.formation)
        assertEquals("Carlo Ancelotti", bundle.homeLineup?.coachName)
        assertEquals(2, bundle.homeLineup?.starters?.size)
        assertEquals("8.9", bundle.homeLineup?.starters?.get(1)?.rating)
        assertEquals(1, bundle.events.size)
        assertEquals(2, bundle.stats.size)
        assertEquals(2, bundle.highlights.size)

        val clip1 = bundle.highlights[0]
        assertFalse(clip1.isEmbedOnly)
        assertFalse(clip1.title.contains("Highlightly", ignoreCase = true))
        assertTrue(clip1.title.contains("Vinicius Junior"))

        val clip2 = bundle.highlights[1]
        assertTrue(clip2.isEmbedOnly)
    }

    @Test
    fun `footballRepository merges highlightly highlights and 1xapi streams across differing ids invisibly`() = runBlocking {
        db.footballCacheDao().getPayload("warmup")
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
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val pathAndQuery = reqLine.split(" ").getOrNull(1).orEmpty()
                        val bodyStr = when {
                            pathAndQuery.startsWith("/get/soccer/esp.1/summary") -> """
                                {
                                  "gameInfo": { "venue": { "fullName": "Santiago Bernabeu" }, "attendance": 81044 },
                                  "rosters": []
                                }
                            """.trimIndent()
                            pathAndQuery.startsWith("/get/soccer/esp.1/events/") -> """{"plays":[]}"""
                            pathAndQuery.startsWith("/matches?status=live") || pathAndQuery.startsWith("/matches?date=05122026") -> """
                                {
                                  "matches": [
                                    {
                                      "id": "ox_rm_fcb",
                                      "home_team_name": "Real Madrid",
                                      "away_team_name": "Barcelona",
                                      "utc_time": "2026-12-05T20:00:00Z",
                                      "servers": [
                                        {
                                          "name": "1xAPI Primary HD",
                                          "url": "https://stream.example.org/rm_fcb/master.m3u8",
                                          "header": { "referer": "https://stream.example.org/" }
                                        }
                                      ]
                                    }
                                  ]
                                }
                            """.trimIndent()
                            pathAndQuery.startsWith("/matches?date=2026-12-05") -> """
                                {
                                  "data": [
                                    {
                                      "id": "hl_rm_fcb",
                                      "homeTeam": { "name": "Real Madrid" },
                                      "awayTeam": { "name": "Barcelona" },
                                      "date": "2026-12-05T20:00:00Z"
                                    }
                                  ]
                                }
                            """.trimIndent()
                            pathAndQuery.startsWith("/matches/hl_rm_fcb") -> """
                                {
                                  "data": {
                                    "id": "hl_rm_fcb",
                                    "referee": "Sanchez Martinez",
                                    "homeTeam": { "id": 10, "name": "Real Madrid" },
                                    "awayTeam": { "id": 20, "name": "Barcelona" },
                                    "statistics": [
                                      { "label": "Possession", "home": "52%", "away": "48%" }
                                    ]
                                  }
                                }
                            """.trimIndent()
                            pathAndQuery.startsWith("/highlights?matchId=hl_rm_fcb") -> """
                                {
                                  "data": [
                                    {
                                      "id": "goal_77",
                                      "type": "goal",
                                      "minute": "77",
                                      "title": "Mbappe Volley 77'",
                                      "url": "https://cdn.example.org/mbappe_77.mp4"
                                    }
                                  ]
                                }
                            """.trimIndent()
                            else -> "{}"
                        }
                        val bytes = bodyStr.toByteArray(Charsets.UTF_8)
                        val out = s.getOutputStream()
                        out.write(
                            ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
                                .toByteArray(Charsets.UTF_8)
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
                fotMobProvider = FotMobLiveApiProvider(baseUrl = "", client = httpClient),
                timonProvider = TimonFootballApiProvider(baseUrlProvider = { "" }, client = httpClient),
                highlightlyProvider = HighlightlyFootballProvider(baseUrl = baseUrl, client = httpClient),
                oneXApiProvider = OneXApiStreamingProvider(baseUrl = baseUrl, client = httpClient)
            )

            val match = FootballMatch(
                id = "lsf_esp.1_501",
                competitionId = 140,
                competitionName = "La Liga",
                competitionCategory = CompetitionCategory.LA_LIGA,
                homeTeam = TeamInfo(86, "Real Madrid"),
                awayTeam = TeamInfo(83, "Barcelona"),
                kickoffEpochSeconds = 1_796_500_800L,
                dateKey = "2026-12-05",
                status = MatchStatus.LIVE,
                statusShort = "78'",
                leagueSlug = "esp.1"
            )

            val merged = repo.fetchMatchDetailsProgressive(match, forceRefresh = true) {}.getOrThrow()
            assertEquals("Santiago Bernabeu", merged.venue)
            assertEquals("Sanchez Martinez", merged.referee)
            assertTrue(merged.stats.any { it.label == "Possession" })
            assertEquals(1, merged.highlights.size)
            assertEquals("Mbappe Volley 77'", merged.highlights.first().title)
            assertEquals(1, merged.liveStreams.size)
            assertEquals("https://stream.example.org/rm_fcb/master.m3u8", merged.liveStreams.first().streamUrl)
            assertTrue(merged.dataProviders.isEmpty())
            assertNull(merged.availabilityNote)

            val sanitized = FootballMatchEnricher.mergeMatchDetailBundles(match, merged, emptyList())!!
            assertTrue(sanitized.dataProviders.isEmpty())
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `matchDetailScreen displays highlights and live streams cleanly with zero api branding`() {
        val match = FootballMatch(
            id = "m_502",
            competitionId = 39,
            competitionName = "Premier League",
            competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
            homeTeam = TeamInfo(1, "Arsenal"),
            awayTeam = TeamInfo(2, "Chelsea"),
            kickoffEpochSeconds = 1_796_500_800L,
            dateKey = "2026-12-05",
            status = MatchStatus.LIVE,
            statusShort = "52'"
        )
        val watchedChannels = mutableListOf<LiveChannel>()
        val bundle = MatchDetailBundle(
            matchId = match.id,
            venue = "Emirates Stadium",
            highlights = listOf(
                MatchHighlightClip(
                    id = "clip_saka",
                    title = "Bukayo Saka Strike 31'",
                    videoUrl = "https://cdn.example.org/saka_31.mp4",
                    minute = "31'",
                    isEmbedOnly = false
                )
            ),
            liveStreams = listOf(
                MatchLiveStreamSource(
                    id = "stream_hd_1",
                    label = "Match Stream 1 · HLS",
                    streamUrl = "https://live.example.org/ars_che.m3u8",
                    streamType = "HLS"
                )
            ),
            dataProviders = listOf("Highlightly", "1xAPI", "world-cup-tracker")
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                MatchDetailScreen(
                    matchWithChannels = MatchWithChannels(match, emptyList()),
                    allChannels = emptyList(),
                    detailBundle = bundle,
                    onWatchChannel = { watchedChannels.add(it) },
                    onAssignChannelToMatch = {},
                    onOpenLiveSettings = {},
                    onBack = {}
                )
            }
        }

        val listNode = composeRule.onNodeWithTag("match_detail_list")
        listNode.performScrollToNode(hasTestTag("match_highlights_card"))
        composeRule.onNodeWithTag("match_highlights_card").assertIsDisplayed()
        composeRule.onNodeWithTag("match_highlight_item_clip_saka").performClick()
        assertEquals(1, watchedChannels.size)
        assertEquals("https://cdn.example.org/saka_31.mp4", watchedChannels.first().streamUrl)

        // Switch to Watch & Notes tab and tap Live Match Stream
        listNode.performScrollToIndex(0)
        composeRule.onNodeWithTag("primary_tab_broadcasts").performClick()
        composeRule.waitForIdle()
        listNode.performScrollToNode(hasTestTag("watch_match_stream_stream_hd_1"))
        composeRule.onNodeWithTag("watch_match_stream_stream_hd_1").performClick()
        assertEquals(2, watchedChannels.size)
        assertEquals("https://live.example.org/ars_che.m3u8", watchedChannels.last().streamUrl)

        // Assert ALL provider/repo names stay completely invisible in rendered UI text
        val allVisibleText = collectSemanticsText(composeRule.onRoot().fetchSemanticsNode())
        listOf(
            "1xapi",
            "highlightly",
            "world-cup-tracker",
            "football-live-streaming-api",
            "rapidapi",
            "github"
        ).forEach { forbidden ->
            assertFalse("Forbidden API branding leaked into UI: $forbidden", allVisibleText.contains(forbidden, ignoreCase = true))
        }
    }

    @Test
    fun `empty supabase falls back to full local directory and sql pagination serves 2000+ channels smoothly`() = runBlocking {
        val m3uPayload = buildString {
            appendLine("#EXTM3U")
            for (i in 1..2_500) {
                appendLine("""#EXTINF:-1 tvg-id="Global$i" tvg-country="GB" tvg-language="eng" group-title="Sports",Global Sport $i""")
                appendLine("https://cdn.global.example/ch/$i/index.m3u8")
            }
        }.toByteArray(Charsets.UTF_8)

        val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val base = "http://127.0.0.1:${server.localPort}"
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
                        var contentLen = 0
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                            }
                        }
                        if (contentLen > 0) {
                            val buf = CharArray(contentLen)
                            var r = 0
                            while (r < contentLen) {
                                val n = reader.read(buf, r, contentLen - r)
                                if (n <= 0) break
                                r += n
                            }
                        }
                        val path = reqLine.split(" ").getOrNull(1).orEmpty().substringBefore('?')
                        val out = s.getOutputStream()
                        when (path) {
                            "/iptv/index.m3u" -> {
                                out.write(
                                    ("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${m3uPayload.size}\r\nConnection: close\r\n\r\n")
                                        .toByteArray(Charsets.UTF_8)
                                )
                                out.write(m3uPayload)
                            }
                            "/rest/v1/rpc/search_iptv_channels",
                            "/rest/v1/rpc/get_iptv_directory_stats" -> {
                                val err = """{"message":"Not found"}""".toByteArray(Charsets.UTF_8)
                                out.write(
                                    ("HTTP/1.1 404 Not Found\r\nContent-Type: application/json\r\nContent-Length: ${err.size}\r\nConnection: close\r\n\r\n")
                                        .toByteArray(Charsets.UTF_8)
                                )
                                out.write(err)
                            }
                            "/rest/v1/public_iptv_channels" -> {
                                val emptyArr = "[]".toByteArray(Charsets.UTF_8)
                                out.write(
                                    ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Range: */0\r\nContent-Length: ${emptyArr.size}\r\nConnection: close\r\n\r\n")
                                        .toByteArray(Charsets.UTF_8)
                                )
                                out.write(emptyArr)
                            }
                            else -> {
                                val emptyArr = "[]".toByteArray(Charsets.UTF_8)
                                out.write(
                                    ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${emptyArr.size}\r\nConnection: close\r\n\r\n")
                                        .toByteArray(Charsets.UTF_8)
                                )
                                out.write(emptyArr)
                            }
                        }
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            // Re-point PublicIptvOrgProvider HTTP client via interceptor or test endpoint using a tiny local redirect client
            val redirectClient = httpClient.newBuilder()
                .addInterceptor { chain ->
                    val orig = chain.request()
                    val urlStr = orig.url.toString()
                    val mappedUrl = if (urlStr.contains("iptv-org.github.io/iptv/index.m3u")) {
                        "$base/iptv/index.m3u"
                    } else if (urlStr.contains("iptv-org.github.io")) {
                        "$base/empty.json"
                    } else {
                        urlStr
                    }
                    chain.proceed(orig.newBuilder().url(mappedUrl).build())
                }
                .build()

            val emptyDiscovery = GitHubIptvDiscoveryService(
                nexusProvider = IptvNexusProvider(baseUrl = base, client = httpClient),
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
                publicIptvOrgProvider = PublicIptvOrgProvider(client = redirectClient),
                githubDiscoveryService = emptyDiscovery,
                supabaseClient = SupabaseRestClient({ SupabaseConfig(base, "sb_publishable_empty_key") }, client = httpClient),
                epgDao = db.epgProgrammeDao(),
                httpClient = httpClient
            )

            // Even though Supabase keys are set (and remote table has 0 rows), sync falls back cleanly to local directory!
            repo.ensurePublicIptvSourceIfNeeded(forceRestore = false)

            val totalCount = repo.activeChannelCountFlow.first()
            assertTrue("Expected > 2500 channels saved locally, got $totalCount", totalCount >= 2_525)

            // Page 1 puts imported & extended priority channels first cleanly
            val page1 = repo.queryLocalDirectoryPage(limit = 60, offset = 0)
            assertEquals(60, page1.channels.size)
            assertTrue(page1.hasMore)
            assertTrue(page1.totalCount >= 2_525)
            assertEquals("beIN SPORTS 1 HD", page1.channels.first().name)
            assertTrue(page1.channels.any { it.name == "beIN SPORTS EXTRA 1" })
            assertTrue(page1.channels.any { it.name == "MBC 3 USA" })

            // Page 2 paginates smoothly without duplicating Page 1
            val page2 = repo.queryLocalDirectoryPage(limit = 60, offset = 60)
            assertEquals(60, page2.channels.size)
            assertTrue(page2.hasMore)
            assertTrue(page2.channels.none { ch -> page1.channels.any { it.id == ch.id } })

            // Search reaches channels deep in the SQLite directory without loading everything into RAM
            val searchHit = repo.queryLocalDirectoryPage(query = "Global Sport 2499", limit = 40, offset = 0)
            assertEquals(1, searchHit.channels.size)
            assertEquals("Global Sport 2499", searchHit.channels.first().name)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    private fun collectSemanticsText(node: androidx.compose.ui.semantics.SemanticsNode): String {
        val sb = StringBuilder()
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { sb.append(it.text).append(' ') }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { sb.append(it).append(' ') }
        node.children.forEach { sb.append(collectSemanticsText(it)) }
        return sb.toString()
    }
}
