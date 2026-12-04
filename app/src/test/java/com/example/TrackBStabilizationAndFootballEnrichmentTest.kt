package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.download.DownloadForegroundService
import com.example.data.download.RealDownloadManager
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedMediaEntity
import com.example.live.data.api.ExternalFixtureCandidate
import com.example.live.data.api.FotMobLiveApiProvider
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.api.TimonFootballApiProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.SupabaseConfig
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballFreshnessInfo
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.models.LiveProvider
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.ProviderType
import com.example.live.data.models.RepoSyncDiagnostic
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.repositories.FootballMatchEnricher
import com.example.live.data.repositories.FootballRepository
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.screens.LiveSettingsScreen
import com.example.live.ui.screens.MatchDetailScreen
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackBStabilizationAndFootballEnrichmentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var liveDb: LiveDatabase
    private lateinit var appDb: AppDatabase
    private lateinit var vault: LiveCredentialVault
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        liveDb = Room.inMemoryDatabaseBuilder(context, LiveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        appDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = LiveCredentialVault(context)
    }

    @After
    fun tearDown() {
        RealDownloadManager.resetForTests()
        liveDb.close()
        appDb.close()
        tempFiles.forEach { runCatching { it.delete() } }
    }

    private fun sampleMatch(
        id: String = "lsf_eng.1_551100",
        leagueSlug: String? = "eng.1",
        homeName: String = "Manchester United",
        awayName: String = "Paris Saint-Germain"
    ) = FootballMatch(
        id = id,
        competitionId = 2,
        competitionName = "UEFA Champions League",
        competitionCategory = CompetitionCategory.CHAMPIONS_LEAGUE,
        homeTeam = TeamInfo(10, homeName),
        awayTeam = TeamInfo(20, awayName),
        kickoffEpochSeconds = 1_796_328_000L,
        dateKey = "2026-12-03",
        status = MatchStatus.FINISHED,
        statusShort = "FT",
        homeScore = 2,
        awayScore = 1,
        leagueSlug = leagueSlug
    )

    @Test
    fun `fotMobLiveApiProvider parses starters positions shirt numbers ratings bench stats events and metadata`() {
        val sampleJson = """
            {
              "general": {
                "matchRound": "Matchweek 14",
                "leagueName": "Premier League"
              },
              "header": {
                "teams": [
                  {"id": 10260, "name": "Manchester United"},
                  {"id": 9847, "name": "Paris Saint-Germain"}
                ]
              },
              "content": {
                "matchFacts": {
                  "infoBox": {
                    "Stadium": {"name": "Old Trafford"},
                    "Referee": {"text": "Anthony Taylor"},
                    "Attendance": 73450
                  },
                  "events": {
                    "events": [
                      {
                        "type": "Goal",
                        "time": 24,
                        "isHome": true,
                        "nameStr": "Bruno Fernandes",
                        "assistInput": "Kobbie Mainoo"
                      },
                      {
                        "type": "Card",
                        "card": "Yellow",
                        "time": 41,
                        "isHome": false,
                        "nameStr": "Achraf Hakimi"
                      },
                      {
                        "type": "Substitution",
                        "time": 67,
                        "isHome": true,
                        "swap": [
                          {"name": "Amad Diallo"},
                          {"name": "Antony"}
                        ]
                      }
                    ]
                  }
                },
                "lineup": {
                  "homeTeam": {
                    "id": 10260,
                    "name": "Manchester United",
                    "formation": "3-4-2-1",
                    "coach": {"name": "Ruben Amorim"},
                    "starters": [
                      {
                        "id": 1001,
                        "name": "Andre Onana",
                        "shirtNumber": 24,
                        "usualPlayingPositionId": 0,
                        "rating": {"num": 7.6},
                        "stats": [{"title": "Goals", "value": 0}, {"title": "Minutes played", "value": 90}]
                      },
                      {
                        "id": 1002,
                        "name": "Bruno Fernandes",
                        "shirtNumber": 8,
                        "role": "MID",
                        "rating": {"num": 8.7},
                        "stats": [{"title": "Goals", "value": 1}, {"title": "Assists", "value": 1}, {"title": "Minutes played", "value": 90}]
                      }
                    ],
                    "subs": [
                      {
                        "id": 1003,
                        "name": "Amad Diallo",
                        "shirtNumber": 16,
                        "role": "FWD",
                        "timeSubbedOn": 67,
                        "rating": {"num": 7.4}
                      },
                      {
                        "id": 1004,
                        "name": "Altay Bayindir",
                        "shirtNumber": 1,
                        "role": "GK"
                      }
                    ]
                  },
                  "awayTeam": {
                    "id": 9847,
                    "name": "Paris Saint-Germain",
                    "formation": "4-3-3",
                    "coach": {"name": "Luis Enrique"},
                    "starters": [
                      {
                        "id": 2001,
                        "name": "Gianluigi Donnarumma",
                        "shirtNumber": 99,
                        "role": "GK",
                        "rating": {"num": 6.9}
                      }
                    ],
                    "subs": []
                  }
                },
                "stats": {
                  "Periods": {
                    "All": {
                      "stats": [
                        {
                          "stats": [
                            {"title": "Ball possession", "stats": ["52%", "48%"]},
                            {"title": "Expected goals (xG)", "stats": ["2.14", "1.08"]},
                            {"title": "Total shots", "stats": ["15", "9"]}
                          ]
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val provider = FotMobLiveApiProvider()
        val match = sampleMatch()
        val parsed = provider.parseMatchDetailJson(sampleJson, match)!!

        assertEquals("Old Trafford", parsed.venue)
        assertEquals("Anthony Taylor", parsed.referee)
        assertEquals("73,450", parsed.attendance)
        assertEquals("3-4-2-1", parsed.homeLineup?.formation)
        assertEquals("Ruben Amorim", parsed.homeLineup?.coachName)
        assertNull(parsed.homeLineup?.sourceProvider)

        val bruno = parsed.homeLineup?.starters?.firstOrNull { it.name == "Bruno Fernandes" }
        assertNotNull(bruno)
        assertEquals("8", bruno?.jerseyNumber)
        assertEquals("MID", bruno?.position)
        assertEquals("8.7", bruno?.rating)
        assertEquals(1, bruno?.goals)
        assertEquals(1, bruno?.assists)
        assertEquals(90, bruno?.minutesPlayed)

        val amad = parsed.homeLineup?.subbedInPlayers?.firstOrNull { it.name == "Amad Diallo" }
        assertNotNull(amad)
        assertEquals("67'", amad?.subMinute)
        assertTrue(parsed.homeLineup?.benchPlayers?.any { it.name == "Altay Bayindir" } == true)

        assertTrue(parsed.stats.any { it.label.contains("Possession", ignoreCase = true) && it.homeValue == "52%" })
        assertTrue(parsed.stats.any { it.label.contains("xG", ignoreCase = true) || it.label.contains("Expected", ignoreCase = true) })
        assertTrue(parsed.events.any { it.type == MatchEventType.GOAL && it.assistPlayerName == "Kobbie Mainoo" })
        assertTrue(parsed.events.any { it.type == MatchEventType.YELLOW_CARD && it.playerName == "Achraf Hakimi" })
        assertTrue(parsed.events.any { it.type == MatchEventType.SUBSTITUTION && it.playerName?.contains("Amad Diallo") == true })
    }

    @Test
    fun `timonFootballApiProvider silently disables when URL empty and parses full details when configured`() = runBlocking {
        val disabledProvider = TimonFootballApiProvider(baseUrlProvider = { "" })
        assertEquals(false, disabledProvider.isConfigured())
        assertTrue(disabledProvider.fetchCandidateFixtures("Arsenal", false).isEmpty())

        val detailJson = """
            {
              "venue": "Emirates Stadium",
              "referee": "Michael Oliver",
              "attendance": "60210",
              "home_lineup": {
                "formation": "4-3-3",
                "coach": "Mikel Arteta",
                "starters": [
                  {"name": "Bukayo Saka", "number": 7, "position": "RW", "rating": 8.4, "goals": 1}
                ],
                "bench": [
                  {"name": "Leandro Trossard", "number": 19, "position": "LW", "subbed_in_minute": "72"}
                ]
              },
              "statistics": [
                {"name": "Corners", "home": "8", "away": "3"}
              ],
              "events": [
                {"minute": "18'", "type": "goal", "team": "home", "player": "Bukayo Saka", "assist": "Martin Odegaard"}
              ]
            }
        """.trimIndent()

        val timon = TimonFootballApiProvider(baseUrlProvider = { "https://127.0.0.1:9999" })
        assertTrue(timon.isConfigured())
        val parsed = timon.parseMatchDetailJson(
            detailJson,
            sampleMatch(homeName = "Arsenal", awayName = "Chelsea")
        )!!
        assertEquals("Emirates Stadium", parsed.venue)
        assertEquals("Michael Oliver", parsed.referee)
        assertEquals("4-3-3", parsed.homeLineup?.formation)
        assertEquals("8.4", parsed.homeLineup?.starters?.first()?.rating)
        assertTrue(parsed.events.any { it.type == MatchEventType.GOAL && it.assistPlayerName == "Martin Odegaard" })
    }

    @Test
    fun `footballRepository invisibly pairs cross-ID matches and merges multi-source details without exposing sources`() = runBlocking {
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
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
                        val (code, bodyStr) = when {
                            path.startsWith("/api/matches/live") || path.startsWith("/api/matches") -> {
                                200 to """
                                    {
                                      "leagues": [
                                        {
                                          "name": "UEFA Champions League",
                                          "matches": [
                                            {
                                              "id": "99887766",
                                              "home": {"name": "Man Utd"},
                                              "away": {"name": "PSG"},
                                              "status": {"utcTime": "2026-12-03T20:00:00Z"}
                                            }
                                          ]
                                        }
                                      ]
                                    }
                                """.trimIndent()
                            }
                            path.startsWith("/api/match/99887766") -> {
                                200 to """
                                    {
                                      "content": {
                                        "matchFacts": {
                                          "infoBox": {
                                            "Stadium": {"name": "Old Trafford"},
                                            "Referee": {"text": "Szymon Marciniak"},
                                            "Attendance": 74000
                                          },
                                          "events": {
                                            "events": [
                                              {"type": "Goal", "time": 12, "isHome": true, "nameStr": "Rasmus Hojlund", "assistInput": "Bruno Fernandes"}
                                            ]
                                          }
                                        },
                                        "lineup": {
                                          "homeTeam": {
                                            "name": "Manchester United",
                                            "formation": "3-4-2-1",
                                            "coach": {"name": "Ruben Amorim"},
                                            "starters": [
                                              {"id": 1, "name": "Rasmus Hojlund", "shirtNumber": 9, "role": "FWD", "rating": {"num": 8.1}}
                                            ],
                                            "subs": []
                                          }
                                        },
                                        "stats": {
                                          "Periods": {
                                            "All": {
                                              "stats": [
                                                {"stats": [{"title": "Ball possession", "stats": ["55%", "45%"]}]}
                                              ]
                                            }
                                          }
                                        }
                                      }
                                    }
                                """.trimIndent()
                            }
                            else -> 404 to "{}"
                        }
                        val bytes = bodyStr.toByteArray(Charsets.UTF_8)
                        val out = s.getOutputStream()
                        out.write(
                            (
                                "HTTP/1.1 $code OK\r\n" +
                                    "Content-Type: application/json\r\n" +
                                    "Content-Length: ${bytes.size}\r\n" +
                                    "Connection: close\r\n\r\n"
                                ).toByteArray()
                        )
                        out.write(bytes)
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val baseUrl = "http://127.0.0.1:$port"
            val repo = FootballRepository(
                fixtureDao = liveDb.fixtureDao(),
                footballCacheDao = liveDb.footballCacheDao(),
                credentialVault = vault,
                provider = LivescoreFootballProvider(baseUrl = baseUrl),
                supabaseClient = SupabaseRestClient({ SupabaseConfig("", "") }),
                fotMobProvider = FotMobLiveApiProvider(baseUrl = baseUrl)
            )
            val uclMatch = sampleMatch(id = "ucl_991", leagueSlug = null)
            val result = repo.fetchMatchDetails(uclMatch)
            assertTrue("Expected secondary enrichment fallback to succeed invisibly", result.isSuccess)
            val bundle = result.getOrThrow()
            assertEquals("Old Trafford", bundle.venue)
            assertEquals("Szymon Marciniak", bundle.referee)
            assertEquals("3-4-2-1", bundle.homeLineup?.formation)
            assertEquals("8.1", bundle.homeLineup?.starters?.first()?.rating)
            assertNull(bundle.homeLineup?.sourceProvider)
            assertNull(bundle.availabilityNote)

            val candidates = listOf(
                ExternalFixtureCandidate("ext_1", "Man Utd", "PSG", 1_796_329_200L)
            )
            val matched = FootballMatchEnricher.findBestFixtureMatch(uclMatch, candidates)
            assertEquals("ext_1", matched?.id)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `ui screens never reveal source attribution provider names or repo urls`() {
        val match = sampleMatch()
        val bundle = MatchDetailBundle(
            matchId = match.id,
            roundLabel = "Quarter-Final",
            homeLineup = TeamLineup(
                teamName = match.homeTeam.name,
                formation = "4-2-3-1",
                coachName = "Ruben Amorim",
                sourceProvider = "fotmob-hidden",
                starters = listOf(
                    MatchPlayer("p1", "Bruno Fernandes", "8", "MID", formationPlace = 8, isStarter = true, rating = "8.5", goals = 1)
                )
            ),
            venue = "Old Trafford",
            referee = "Anthony Taylor",
            attendance = "73,450",
            dataProviders = listOf("livescoreFootball (worldcup26.ir)", "football-live-api", "MrTimonM/football-api"),
            lastSyncedAt = "2026-12-03T01:15:00Z",
            availabilityNote = "livescoreFootball fallback active"
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                MatchDetailScreen(
                    matchWithChannels = MatchWithChannels(match, emptyList()),
                    allChannels = emptyList(),
                    detailBundle = bundle,
                    onWatchChannel = {},
                    onAssignChannelToMatch = {},
                    onOpenLiveSettings = {},
                    onBack = {}
                )
            }
        }

        val forbiddenTerms = listOf(
            "Source:",
            "livescoreFootball",
            "worldcup26",
            "FotMob",
            "football-live-api",
            "MrTimonM",
            "GitHub",
            "MongoDB",
            "iptv-org",
            "Photo:",
            "CommonsPhotog"
        )
        val detailList = composeRule.onNodeWithTag("match_detail_list")
        detailList.performScrollToNode(hasTestTag("match_info_card"))
        composeRule.onNodeWithText("Anthony Taylor").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("73,450").performScrollTo().assertIsDisplayed()

        // Switch to Lineups tab and verify CONFIRMED XI badge has no source suffix
        detailList.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_lineups").performScrollTo().performClick()
        composeRule.waitForIdle()
        detailList.performScrollToNode(hasTestTag("football_pitch_view"))
        composeRule.onNodeWithText("CONFIRMED XI").performScrollTo().assertIsDisplayed()

        forbiddenTerms.forEach { term ->
            assertTrue(
                "Forbidden source text '$term' leaked in MatchDetailScreen",
                composeRule.onAllNodesWithText(term, substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().isEmpty()
            )
        }
    }

    @Test
    fun `liveSettingsScreen displays no GitHub MongoDB API key or iptv-org labels`() {
        composeRule.setContent {
            BeyondSpoiledTheme {
                LiveSettingsScreen(
                    providers = listOf(
                        LiveProvider("pub1", "Public Sports", ProviderType.PUBLIC_API, channelCount = 240)
                    ),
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
                    footballFreshnessInfo = FootballFreshnessInfo(
                        lastSuccessfulSyncAt = "2026-12-03T01:15:00Z",
                        activeClubCompetitions = 35,
                        matchesCount = 4120
                    ),
                    repoDiagnostics = listOf(
                        RepoSyncDiagnostic(
                            repoId = "iptv_org",
                            repoLabel = "iptv-org/iptv",
                            endpointsUsed = listOf("https://iptv-org.github.io/iptv"),
                            discoveredCount = 120,
                            arabicCount = 20,
                            sportsCount = 40,
                            workingCount = 15,
                            status = "OK",
                            errorMessage = null
                        )
                    ),
                    onSyncFootballDataNow = {},
                    onBack = {}
                )
            }
        }

        val list = composeRule.onNodeWithTag("live_settings_list")
        list.performScrollToNode(hasTestTag("settings_football_source_card"))
        composeRule.onNodeWithText("Football Fixtures Snapshot Sync").assertIsDisplayed()

        listOf("GitHub", "MongoDB", "API key", "iptv-org", "Public GitHub IPTV API").forEach { leaked ->
            assertTrue(
                "Forbidden technical term '$leaked' leaked in LiveSettingsScreen",
                composeRule.onAllNodesWithText(leaked, substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().isEmpty()
            )
        }
    }

    @Test
    fun `downloadsScreen shows pause control and allows partial offline playback at 5 percent threshold`() {
        val partFile6 = File(context.cacheDir, "partial_6pct.mp4").apply {
            writeBytes(ByteArray(96 * 1024))
            tempFiles.add(this)
        }
        val partFile3 = File(context.cacheDir, "partial_3pct.mp4").apply {
            writeBytes(ByteArray(96 * 1024))
            tempFiles.add(this)
        }

        var pausedId: String? = null
        var playedPartialId: String? = null

        val items = listOf(
            DownloadedMediaEntity(
                id = "dl_6pct",
                mediaId = "m1",
                title = "Sample Download Ready Part",
                filePath = partFile6.absolutePath,
                fileSizeBytes = 96 * 1024L,
                totalBytes = 1_600_000L,
                streamUrl = "https://example.org/video1.mp4",
                status = "DOWNLOADING",
                downloadProgress = 0.06f
            ),
            DownloadedMediaEntity(
                id = "dl_3pct",
                mediaId = "m2",
                title = "Sample Download Too Early",
                filePath = partFile3.absolutePath,
                fileSizeBytes = 96 * 1024L,
                totalBytes = 3_200_000L,
                streamUrl = "https://example.org/video2.mp4",
                status = "DOWNLOADING",
                downloadProgress = 0.03f
            )
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                DownloadsScreen(
                    downloadItems = items,
                    onPlayDownload = { playedPartialId = it.id },
                    onDeleteDownload = {},
                    onPauseDownload = { pausedId = it }
                )
            }
        }

        composeRule.onNodeWithTag("play_partial_download_dl_6pct").assertIsDisplayed().performClick()
        assertEquals("dl_6pct", playedPartialId)

        composeRule.onNodeWithTag("pause_download_dl_6pct").assertIsDisplayed().performClick()
        assertEquals("dl_6pct", pausedId)

        assertTrue(
            composeRule.onAllNodes(hasTestTag("play_partial_download_dl_3pct"))
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("pause_download_dl_3pct").assertIsDisplayed()
    }

    @Test
    fun `realDownloadManager preserves headers and appends exact bytes on 206 and 200 fallback resume`() = runBlocking {
        val fullPayload = ByteArray(180_000) { idx -> ((idx * 31) and 0xFF).toByte() }
        val splitPoint = 70_000
        val seenAuthHeaders = Collections.synchronizedList(mutableListOf<String?>())
        val modeRef = AtomicReference("partial_206")

        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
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
                        var rangeHeader: String? = null
                        var authHeader: String? = null
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                            val colon = line.indexOf(':')
                            if (colon > 0) {
                                val name = line.substring(0, colon).trim()
                                val value = line.substring(colon + 1).trim()
                                if (name.equals("Range", ignoreCase = true)) rangeHeader = value
                                if (name.equals("X-Test-Auth", ignoreCase = true)) authHeader = value
                            }
                        }
                        seenAuthHeaders.add(authHeader)
                        val out = s.getOutputStream()
                        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && modeRef.get() == "partial_206") {
                            val start = rangeHeader.removePrefix("bytes=").substringBefore("-").toIntOrNull() ?: 0
                            val slice = fullPayload.copyOfRange(start, fullPayload.size)
                            out.write(
                                (
                                    "HTTP/1.1 206 Partial Content\r\n" +
                                        "Content-Type: application/octet-stream\r\n" +
                                        "Content-Range: bytes $start-${fullPayload.size - 1}/${fullPayload.size}\r\n" +
                                        "Content-Length: ${slice.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    ).toByteArray()
                            )
                            out.write(slice)
                        } else {
                            out.write(
                                (
                                    "HTTP/1.1 200 OK\r\n" +
                                        "Content-Type: application/octet-stream\r\n" +
                                        "Content-Length: ${fullPayload.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    ).toByteArray()
                            )
                            out.write(fullPayload)
                        }
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            val manager = RealDownloadManager(
                context = context,
                downloadDao = appDb.downloadDao(),
                okHttpClient = client
            )

            // Case 1: Pre-existing 70KB partial file resumed via HTTP 206 + persisted headers
            val out206 = File(context.cacheDir, "resume_test_206.mp4").apply {
                writeBytes(fullPayload.copyOfRange(0, splitPoint))
                tempFiles.add(this)
            }
            val dlUrl = "http://127.0.0.1:$port/movie.mp4"
            val entity206 = DownloadedMediaEntity(
                id = "dl_test_206",
                mediaId = "m_206",
                title = "Resume 206 Test",
                filePath = out206.absolutePath,
                fileSizeBytes = splitPoint.toLong(),
                totalBytes = fullPayload.size.toLong(),
                streamUrl = dlUrl,
                status = "PAUSED",
                downloadProgress = splitPoint.toFloat() / fullPayload.size.toFloat()
            )
            appDb.downloadDao().insertOrUpdate(entity206)
            context.getSharedPreferences("beyond_download_headers", Context.MODE_PRIVATE)
                .edit()
                .putString("dl_test_206", """{"X-Test-Auth":"Bearer-Secret-99"}""")
                .commit()

            manager.resumeDownload(entity206)
            val deadline206 = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline206) {
                if (appDb.downloadDao().getDownload("dl_test_206")?.status == "COMPLETED") break
                delay(50L)
            }
            val final206 = appDb.downloadDao().getDownload("dl_test_206")
            assertEquals("COMPLETED", final206?.status)
            assertEquals(fullPayload.size.toLong(), out206.length())
            assertTrue(out206.readBytes().contentEquals(fullPayload))
            assertTrue(seenAuthHeaders.contains("Bearer-Secret-99"))

            // Case 2: Server ignores Range and replies HTTP 200 -> manager skips existingBytes without truncating
            modeRef.set("full_200_ignore_range")
            val out200 = File(context.cacheDir, "resume_test_200.mp4").apply {
                writeBytes(fullPayload.copyOfRange(0, splitPoint))
                tempFiles.add(this)
            }
            val entity200 = DownloadedMediaEntity(
                id = "dl_test_200",
                mediaId = "m_200",
                title = "Resume 200 Fallback Test",
                filePath = out200.absolutePath,
                fileSizeBytes = splitPoint.toLong(),
                totalBytes = fullPayload.size.toLong(),
                streamUrl = dlUrl,
                status = "PAUSED",
                downloadProgress = splitPoint.toFloat() / fullPayload.size.toFloat()
            )
            appDb.downloadDao().insertOrUpdate(entity200)
            manager.resumeDownload(entity200)
            val deadline200 = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline200) {
                if (appDb.downloadDao().getDownload("dl_test_200")?.status == "COMPLETED") break
                delay(50L)
            }
            val final200 = appDb.downloadDao().getDownload("dl_test_200")
            assertEquals("COMPLETED", final200?.status)
            assertEquals(fullPayload.size.toLong(), out200.length())
            assertTrue(out200.readBytes().contentEquals(fullPayload))
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `downloadForegroundService handles null and cancel_all intents safely without ForegroundService crash`() {
        val controller = Robolectric.buildService(DownloadForegroundService::class.java).create()
        val service = controller.get()

        val cancelIntent = Intent(context, DownloadForegroundService::class.java).apply {
            action = DownloadForegroundService.ACTION_CANCEL_ALL
        }
        val cancelResult = service.onStartCommand(cancelIntent, 0, 1)
        val nullResult = service.onStartCommand(null, 0, 2)

        assertTrue(cancelResult >= 0)
        assertTrue(nullResult >= 0)
        controller.destroy()
    }
}
