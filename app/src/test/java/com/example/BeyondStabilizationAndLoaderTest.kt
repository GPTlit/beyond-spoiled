package com.example

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.parsers.XmltvEpgParser
import com.example.live.data.repositories.BeinEpgRepository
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondStabilizationAndLoaderTest {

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
    fun `xmltv parser bounds maxProgrammes and gzip epg repo parses compressed streams without oom`() = runBlocking {
        val xml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><tv>""")
            append("""<channel id="beINSPORTS1.qa"><display-name>beIN SPORTS 1</display-name></channel>""")
            // Expired old programme (should be filtered by minEndEpochMs)
            append("""<programme start="20200101100000 +0000" stop="20200101120000 +0000" channel="beINSPORTS1.qa"><title>Expired Classic</title></programme>""")
            for (i in 1..20) {
                val hour = (i % 10).toString().padStart(2, '0')
                val min = ((i / 10) * 15).toString().padStart(2, '0')
                append("""<programme start="20991205${hour}${min}00 +0000" stop="20991205${hour}5900 +0000" channel="beINSPORTS1.qa"><title>Match Programme $i vs Rival $i</title></programme>""")
            }
            append("</tv>")
        }
        val minEndMs = XmltvEpgParser.parseXmltvTimestamp("20991201000000 +0000")
        val bounded = XmltvEpgParser.parse(
            inputStream = ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
            minEndEpochMs = minEndMs,
            maxProgrammes = 5
        )
        assertEquals(5, bounded.programmes.size)
        assertTrue(bounded.programmes.none { it.title == "Expired Classic" })

        val gzBytes = ByteArrayOutputStream().also { baos ->
            GZIPOutputStream(baos).use { gz ->
                OutputStreamWriter(gz, Charsets.UTF_8).use { it.write(xml) }
            }
        }.toByteArray()

        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                sock.use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine()
                        if (line.isNullOrEmpty()) break
                    }
                    val out = s.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/gzip\r\n" +
                            "Content-Length: ${gzBytes.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8)
                    )
                    out.write(gzBytes)
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val epgRepo = BeinEpgRepository(
                epgDao = db.epgProgrammeDao(),
                credentialVault = vault,
                epgSources = listOf("gzip-test" to "http://127.0.0.1:$port/guide.xml.gz"),
                isHybridActive = { false }
            )
            val report = epgRepo.syncNow()
            assertEquals(20, report.programmeCount)
            assertEquals("gzip-test", report.sourceUsed)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `priority sports channels stay unverified instead of unavailable when background probes fail`() = runBlocking {
        val repo = IptvRepository(
            context = context,
            providerDao = db.providerDao(),
            channelDao = db.channelDao(),
            mappingDao = db.mappingDao(),
            credentialVault = vault,
            unifiedChannelDao = db.unifiedChannelDao(),
            channelSourceDao = db.channelSourceDao(),
            diagnosticDao = db.repoSyncDiagnosticDao(),
            epgDao = db.epgProgrammeDao()
        )
        repo.syncImportedPriorityChannels(validateStreams = false).getOrThrow()
        repo.syncExtendedLiveChannels(validateStreams = false).getOrThrow()

        // Force all imported & extended sources to point to closed local port to simulate unreachable probe
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val closedPort = server.localPort
        server.close()

        val allSources = db.channelSourceDao().getAllSourcesSnapshot()
        assertTrue(allSources.size >= 24)
        allSources.forEach { src ->
            db.channelSourceDao().upsertSource(
                src.copy(streamUrl = "http://127.0.0.1:$closedPort/live/${src.sourceId}.m3u8")
            )
        }

        repo.validateSportsAndHighlightedSources(force = true, maxToProbe = 30)

        val updatedChannels = repo.activeChannels.first()
        val updatedSources = db.channelSourceDao().getAllSourcesSnapshot()
        assertTrue(updatedSources.none { it.validationStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE })
        assertTrue(updatedChannels.none { it.playbackStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE })
    }

    @Test
    fun `match detail screen shows BeyondWaveLoader when loading and safely handles duplicate player keys`() {
        val match = FootballMatch(
            id = "lsf_test_999",
            competitionId = 2,
            competitionName = "UEFA Champions League",
            competitionCategory = CompetitionCategory.CHAMPIONS_LEAGUE,
            homeTeam = TeamInfo(10, "Real Madrid"),
            awayTeam = TeamInfo(20, "Bayern Munich"),
            kickoffEpochSeconds = 1_765_010_000L,
            dateKey = "2026-12-04",
            status = MatchStatus.LIVE,
            statusShort = "45'"
        )
        val wrapper = MatchWithChannels(match = match, matchedChannels = emptyList())

        val loadingState = mutableStateOf(true)
        val bundleState = mutableStateOf<MatchDetailBundle?>(null)

        composeRule.setContent {
            BeyondSpoiledTheme {
                MatchDetailScreen(
                    matchWithChannels = wrapper,
                    allChannels = emptyList(),
                    detailBundle = bundleState.value,
                    isLoadingDetails = loadingState.value,
                    detailError = if (loadingState.value) "Transient error hidden during reload" else null,
                    onWatchChannel = {},
                    onAssignChannelToMatch = {},
                    onOpenLiveSettings = {},
                    onBack = {}
                )
            }
        }

        // Details tab loading hides transient error and shows BeyondWaveLoader
        composeRule.onNodeWithText("Transient error hidden during reload").assertDoesNotExist()
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasTestTag("beyond_infinity_loader"))
        composeRule.onNodeWithTag("beyond_infinity_loader").assertIsDisplayed()

        // Lineups tab loading uses BeyondWaveLoader instead of "Lineup unavailable yet"
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_lineups").performClick()
        composeRule.onNodeWithText("Lineup unavailable yet", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasTestTag("beyond_infinity_loader"))
        composeRule.onAllNodesWithTag("beyond_infinity_loader").assertCountEquals(1)

        // Stats tab loading uses BeyondWaveLoader instead of "Match Stats Pending"
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_stats").performClick()
        composeRule.onNodeWithText("Match Stats Pending").assertDoesNotExist()
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasTestTag("beyond_infinity_loader"))
        composeRule.onAllNodesWithTag("beyond_infinity_loader").assertCountEquals(1)

        // Loaded lineups with duplicate player IDs render cleanly without LazyColumn key crash
        composeRule.runOnIdle {
            loadingState.value = false
            bundleState.value = MatchDetailBundle(
                matchId = match.id,
                homeLineup = TeamLineup(
                    teamName = "Real Madrid",
                    formation = "4-3-3",
                    starters = listOf(
                        MatchPlayer(id = "dup_1", name = "Thibaut Courtois", jerseyNumber = "1", position = "GK"),
                        MatchPlayer(id = "dup_1", name = "Dani Carvajal", jerseyNumber = "2", position = "RB")
                    ),
                    benchPlayers = listOf(
                        MatchPlayer(id = "dup_sub", name = "Luka Modric", jerseyNumber = "10", position = "CM"),
                        MatchPlayer(id = "dup_sub", name = "Eduardo Camavinga", jerseyNumber = "6", position = "CM")
                    ),
                    subbedInPlayers = listOf(
                        MatchPlayer(id = "dup_in", name = "Arda Guler", jerseyNumber = "15", position = "AM", subbedIn = true),
                        MatchPlayer(id = "dup_in", name = "Brahim Diaz", jerseyNumber = "21", position = "RW", subbedIn = true)
                    )
                )
            )
        }
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_lineups").performClick()
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasText("Thibaut Courtois"))
        composeRule.onNodeWithText("Thibaut Courtois").assertIsDisplayed()
        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasText("Dani Carvajal"))
        composeRule.onNodeWithText("Dani Carvajal").assertIsDisplayed()
    }

    @Test
    fun `fetchMatchDetails caches resolved bundle in finalDetailCache for instant subsequent opens`() = runBlocking {
        val calls = AtomicInteger(0)
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val bodyJson = """
            {
              "gameInfo": { "venue": { "fullName": "Santiago Bernabeu" }, "attendance": 81044 },
              "rosters": [
                {
                  "homeAway": "home",
                  "formation": "4-3-3",
                  "team": { "id": "86", "displayName": "Real Madrid" },
                  "roster": [
                    { "starter": true, "formationPlace": 1, "jersey": "1", "position": { "abbreviation": "GK" }, "athlete": { "id": "100", "displayName": "Courtois" } }
                  ]
                }
              ]
            }
        """.trimIndent()
        val bodyBytes = bodyJson.toByteArray(Charsets.UTF_8)

        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                calls.incrementAndGet()
                sock.use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine()
                        if (line.isNullOrEmpty()) break
                    }
                    val out = s.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/json\r\n" +
                            "Content-Length: ${bodyBytes.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8)
                    )
                    out.write(bodyBytes)
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build()
            val footballRepo = FootballRepository(
                fixtureDao = db.fixtureDao(),
                footballCacheDao = db.footballCacheDao(),
                credentialVault = vault,
                provider = LivescoreFootballProvider(client, baseUrl = "http://127.0.0.1:$port")
            )
            val match = FootballMatch(
                id = "lsf_esp.1_4040",
                competitionId = 140,
                competitionName = "LaLiga",
                competitionCategory = CompetitionCategory.LA_LIGA,
                homeTeam = TeamInfo(86, "Real Madrid"),
                awayTeam = TeamInfo(83, "Barcelona"),
                kickoffEpochSeconds = 1_765_020_000L,
                dateKey = "2026-12-04",
                status = MatchStatus.LIVE,
                statusShort = "55'"
            )

            val firstResult = footballRepo.fetchMatchDetails(match, forceRefresh = false).getOrNull()
            assertEquals("Santiago Bernabeu", firstResult?.venue)
            val callsAfterFirst = calls.get()
            assertTrue(callsAfterFirst >= 1)

            val secondResult = footballRepo.fetchMatchDetails(match, forceRefresh = false).getOrNull()
            assertEquals("Santiago Bernabeu", secondResult?.venue)
            assertEquals(callsAfterFirst, calls.get())
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }
}
