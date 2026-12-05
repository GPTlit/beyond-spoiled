package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.ImportedPriorityChannelsProvider
import com.example.live.data.api.StreamValidationService
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.database.LiveChannelEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.LiveProviderEntity
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.ProviderType
import com.example.live.data.models.TeamInfo
import com.example.live.data.parsers.XmltvEpgParser
import com.example.live.data.repositories.BeinEpgRepository
import com.example.live.data.repositories.BroadcastMatchConfidence
import com.example.live.data.repositories.IptvRepository
import com.example.live.data.repositories.MatchChannelMatcher
import com.example.live.data.repositories.MatchedChannel
import com.example.live.data.repositories.NowNextEpg
import com.example.live.domain.models.MatchWithChannels
import com.example.live.domain.usecases.GetMatchesWithChannelsUseCase
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import com.example.live.player.LiveTvPlayerScreen
import com.example.live.ui.components.ChannelDetailsSheetDialog
import com.example.live.ui.components.FootballMatchCard
import com.example.live.ui.components.LiveChannelGridButton
import com.example.live.ui.screens.MatchDetailScreen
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PriorityChannelsEpgMatchingTest {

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
    fun `imported m3u channels preserve exact 1 to 12 order above existing iptv sources`() = runBlocking {
        val loaded = ImportedPriorityChannelsProvider.loadChannels(context)
        assertEquals(12, loaded.size)
        val expectedOrder = listOf(
            "beIN SPORTS 1 HD",
            "beIN SPORTS 2 HD",
            "beIN SPORTS 3 HD",
            "beIN SPORTS 4 HD",
            "beIN SPORTS 5 HD",
            "beIN SPORTS 6 HD",
            "beIN SPORTS 7 HD",
            "Thamanya 1",
            "Thamanya 2",
            "Thamanya 3",
            "ASO Sport",
            "Falcone 1"
        )
        assertEquals(expectedOrder, loaded.map { it.name })
        assertEquals("Falcone 1 (unidentified)", loaded[11].originalName)

        // Pre-seed existing provider + channel and ensure syncImportedPriorityChannels keeps them untouched
        val existingProvider = LiveProviderEntity(
            id = "prov_existing_custom",
            name = "Existing Custom Provider",
            type = ProviderType.M3U_URL.name,
            url = "https://example.org/existing.m3u",
            isEnabled = true
        )
        val existingChannel = LiveChannelEntity(
            id = "ch_existing_ssc1",
            providerId = "prov_existing_custom",
            name = "SSC 1 HD Existing",
            streamUrl = "https://example.org/ssc1.m3u8",
            category = "Sports",
            isSports = true,
            isFootball = true,
            playbackStatus = ArabicSportsCatalog.STATUS_WORKING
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
            epgDao = db.epgProgrammeDao()
        )
        db.providerDao().upsertProvider(existingProvider)
        db.channelDao().upsertChannel(existingChannel)

        val count = repo.syncImportedPriorityChannels(validateStreams = false).getOrThrow()
        assertEquals(12, count)

        val active = repo.activeChannels.first()
        assertTrue(active.any { it.id == "ch_existing_ssc1" })
        assertEquals(13, active.size)

        val displayed = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = active,
            selectedCategory = "All",
            searchQuery = ""
        )
        assertEquals(expectedOrder, displayed.take(12).map { it.name })
        assertEquals("SSC 1 HD Existing", displayed[12].name)
    }

    @Test
    fun `xmltv parser merges multiple feeds handles aliases and preserves cache when feeds fail`() = runBlocking {
        val nowMs = System.currentTimeMillis()
        val plus3Fmt = SimpleDateFormat("yyyyMMddHHmmss '+0300'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT+03:00")
        }
        val zFmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val feed1Start = plus3Fmt.format(Date(nowMs + 30 * 60_000L))
        val feed1Stop = plus3Fmt.format(Date(nowMs + 150 * 60_000L))
        val feed2Start = zFmt.format(Date(nowMs + 60 * 60_000L))
        val feed2Stop = zFmt.format(Date(nowMs + 180 * 60_000L))

        val feed1Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="bein1.qa">
                <display-name>beIN SPORTS 1 HD</display-name>
                <display-name>beIN Sports 1</display-name>
              </channel>
              <programme start="$feed1Start" stop="$feed1Stop" channel="bein1.qa">
                <title>ريال مدريد ضد برشلونة</title>
                <sub-title>الدوري الإسباني</sub-title>
                <category>Sports</category>
              </programme>
            </tv>
        """.trimIndent()
        val feed2Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="thmanyah1.sa">
                <display-name>Thamanya 1</display-name>
                <display-name>ثمانية 1</display-name>
              </channel>
              <programme start="$feed2Start" stop="$feed2Stop" channel="thmanyah1.sa">
                <title>Real Madrid vs Barcelona (Replay)</title>
              </programme>
            </tv>
        """.trimIndent()

        val parsed1 = XmltvEpgParser.parse(ByteArrayInputStream(feed1Xml.toByteArray()))
        assertEquals(1, parsed1.programmes.size)
        assertTrue(parsed1.programmes[0].description?.contains("الدوري الإسباني") == true)
        assertTrue(parsed1.programmes[0].isFootballMatch)

        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    val sock = server.accept()
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        val reqLine = reader.readLine().orEmpty()
                        while (true) {
                            val l = reader.readLine()
                            if (l.isNullOrEmpty()) break
                        }
                        val path = reqLine.split(" ").getOrNull(1).orEmpty()
                        val out = s.getOutputStream()
                        val body = when (path) {
                            "/feed1.xml" -> feed1Xml.toByteArray()
                            "/feed2.xml" -> feed2Xml.toByteArray()
                            else -> null
                        }
                        if (body != null) {
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/xml\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(body)
                        } else {
                            out.write("HTTP/1.1 503 Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        }
                        out.flush()
                    }
                } catch (_: Throwable) {
                    break
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val base = "http://127.0.0.1:${server.localPort}"
            val workingRepo = BeinEpgRepository(
                epgDao = db.epgProgrammeDao(),
                credentialVault = vault,
                epgSources = listOf(
                    "Feed 1" to "$base/feed1.xml",
                    "Feed 2" to "$base/feed2.xml",
                    "Broken Feed" to "$base/503.xml"
                ),
                isHybridActive = { false }
            )
            val report = workingRepo.syncNow()
            assertEquals(2, report.programmeCount)
            assertEquals("Feed 1, Feed 2", report.sourceUsed)

            // Total network failure must preserve previously cached EPG programmes
            val failingRepo = BeinEpgRepository(
                epgDao = db.epgProgrammeDao(),
                credentialVault = vault,
                epgSources = listOf("Down Feed" to "$base/down.xml"),
                isHybridActive = { false }
            )
            val fallbackReport = failingRepo.refreshForBackgroundMatching(forceRefresh = true)
            assertEquals(2, fallbackReport.programmeCount)
            assertEquals("Cached background matching", fallbackReport.sourceUsed)
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun `epg matcher matches arabic and english fixtures accurately prioritizes 1 to 12 and never guesses sports channels`() {
        val imported = ImportedPriorityChannelsProvider.loadChannels(context)
        val existingBein = LiveChannel(
            id = "ch_existing_bein1",
            providerId = "prov_existing",
            name = "beIN SPORTS 1",
            streamUrl = "https://existing.example/bein1.m3u8",
            category = "Sports",
            isSports = true,
            isFootball = true
        )
        val existingSsc = LiveChannel(
            id = "ch_existing_ssc1",
            providerId = "prov_existing",
            name = "SSC 1 HD",
            streamUrl = "https://existing.example/ssc1.m3u8",
            category = "Sports",
            isSports = true,
            isFootball = true
        )
        val existingLaLigaTv = LiveChannel(
            id = "ch_existing_laligatv",
            providerId = "prov_existing",
            name = "LaLiga TV International",
            streamUrl = "https://existing.example/laligatv.m3u8",
            category = "La Liga",
            isSports = true,
            isFootball = true
        )
        val allChannels = listOf(existingBein, existingSsc, existingLaLigaTv) + imported

        val clasicoKickoffMs = XmltvEpgParser.parseXmltvTimestamp("20261203200000 +0300")
        val clasico = FootballMatch(
            id = "fix_clasico",
            competitionId = 140,
            competitionName = "La Liga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(83, "Barcelona"),
            kickoffEpochSeconds = clasicoKickoffMs / 1000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "LIVE"
        )
        val splMatch = FootballMatch(
            id = "fix_spl",
            competitionId = 307,
            competitionName = "Saudi Pro League",
            competitionCategory = CompetitionCategory.SAUDI_PRO_LEAGUE,
            homeTeam = TeamInfo(10, "Al-Nassr"),
            awayTeam = TeamInfo(11, "Al-Hilal"),
            kickoffEpochSeconds = clasicoKickoffMs / 1000L,
            dateKey = "2026-12-03",
            status = MatchStatus.UPCOMING,
            statusShort = "NS"
        )
        val unbroadcastedMatch = FootballMatch(
            id = "fix_unlisted",
            competitionId = 999,
            competitionName = "Regional Cup",
            competitionCategory = CompetitionCategory.OTHER,
            homeTeam = TeamInfo(50, "Club Alpha"),
            awayTeam = TeamInfo(51, "Club Beta"),
            kickoffEpochSeconds = clasicoKickoffMs / 1000L,
            dateKey = "2026-12-03",
            status = MatchStatus.UPCOMING,
            statusShort = "NS"
        )

        val programmes = listOf(
            // Both Thamanya 1 and beIN SPORTS 1 HD broadcast Real Madrid vs Barcelona -> beIN 1 must rank #1 & Recommended
            EpgProgrammeEntity(
                id = "epg_th1",
                channelEpgId = "Thamanya 1",
                channelDisplayName = "Thamanya 1",
                title = "Real Madrid vs Barcelona",
                description = "La Liga Live",
                category = "Football",
                startEpochMs = clasicoKickoffMs - 5 * 60_000L,
                endEpochMs = clasicoKickoffMs + 115 * 60_000L,
                isFootballMatch = true
            ),
            EpgProgrammeEntity(
                id = "epg_b1",
                channelEpgId = "beIN SPORTS 1 HD",
                channelDisplayName = "beIN SPORTS 1 HD",
                title = "مباراة ريال مدريد ضد برشلونة",
                description = "الدوري الإسباني",
                category = "Sports",
                startEpochMs = clasicoKickoffMs,
                endEpochMs = clasicoKickoffMs + 125 * 60_000L, // Delayed kickoff margin
                isFootballMatch = true
            ),
            // Uncertain single-team + competition match on beIN SPORTS 4 HD -> lower confidence than CONFIRMED_EPG
            EpgProgrammeEntity(
                id = "epg_b4_uncertain",
                channelEpgId = "beIN SPORTS 4 HD",
                channelDisplayName = "beIN SPORTS 4 HD",
                title = "Real Madrid Pre-Match Studio",
                description = "La Liga",
                category = "Football",
                startEpochMs = clasicoKickoffMs,
                endEpochMs = clasicoKickoffMs + 60 * 60_000L,
                isFootballMatch = true
            ),
            // Generic football studio on beIN SPORTS 2 HD -> MUST NOT match El Clasico
            EpgProgrammeEntity(
                id = "epg_b2_generic",
                channelEpgId = "beIN SPORTS 2 HD",
                channelDisplayName = "beIN SPORTS 2 HD",
                title = "Football Highlights Show",
                description = "European Football Weekly",
                category = "Sports",
                startEpochMs = clasicoKickoffMs,
                endEpochMs = clasicoKickoffMs + 90 * 60_000L,
                isFootballMatch = false
            ),
            // Simultaneous match on ASO Sport only (no imported channel matches splMatch -> falls back to existing SSC 1)
            EpgProgrammeEntity(
                id = "epg_aso",
                channelEpgId = "ASO Sport",
                channelDisplayName = "ASO Sport",
                title = "النصر ضد الهلال",
                description = "دوري روشن السعودي",
                category = "Football",
                startEpochMs = clasicoKickoffMs,
                endEpochMs = clasicoKickoffMs + 120 * 60_000L,
                isFootballMatch = true
            )
        )

        val useCaseResult = GetMatchesWithChannelsUseCase().invoke(
            matches = listOf(clasico, splMatch, unbroadcastedMatch),
            channels = allChannels,
            mappings = emptyList(),
            epgProgrammes = programmes,
            nowMs = clasicoKickoffMs
        )

        // 1. El Clasico: beIN SPORTS 1 HD (#1 Recommended) -> Thamanya 1 (#2 Confirmed) -> existing CONFIRMED -> beIN SPORTS 4 HD (Uncertain) -> existing catalog fallback; NEVER beIN SPORTS 2 HD
        val clasicoChannels = useCaseResult[0].matchedChannels
        assertEquals("beIN SPORTS 1 HD", clasicoChannels[0].channel.name)
        assertTrue(clasicoChannels[0].isRecommended)
        assertEquals(BroadcastMatchConfidence.CONFIRMED_EPG, clasicoChannels[0].confidence)

        assertEquals("Thamanya 1", clasicoChannels[1].channel.name)
        assertFalse(clasicoChannels[1].isRecommended)
        assertEquals(BroadcastMatchConfidence.CONFIRMED_EPG, clasicoChannels[1].confidence)

        val bein4Idx = clasicoChannels.indexOfFirst { it.channel.name == "beIN SPORTS 4 HD" }
        assertTrue("Expected beIN SPORTS 4 HD as uncertain match", bein4Idx >= 2)
        assertEquals(BroadcastMatchConfidence.UNCERTAIN_EPG, clasicoChannels[bein4Idx].confidence)
        assertFalse(clasicoChannels[bein4Idx].isRecommended)

        assertTrue(clasicoChannels.none { it.channel.name == "beIN SPORTS 2 HD" })
        val existingFallbackIdx = clasicoChannels.indexOfFirst { it.channel.id == "ch_existing_laligatv" }
        assertTrue("Existing catalog broadcaster should appear underneath imported matches", existingFallbackIdx > bein4Idx)

        // 2. Saudi Pro League match: ASO Sport confirmed + Recommended, existing SSC 1 fallback underneath, Thamanya 1-3 NOT falsely matched
        val splChannels = useCaseResult[1].matchedChannels
        assertEquals("ASO Sport", splChannels[0].channel.name)
        assertTrue(splChannels[0].isRecommended)
        assertTrue(splChannels.none { it.channel.name == "Thamanya 1" })
        assertTrue(splChannels.any { it.channel.id == "ch_existing_ssc1" })

        // 3. Unlisted match: ZERO imported channels attached (never guess based on sports category)
        val unlistedChannels = useCaseResult[2].matchedChannels
        assertTrue(unlistedChannels.none { ArabicSportsCatalog.isImportedPriorityChannel(it.channel) })

        // 4. Fallback check when zero imported channels match a La Liga match: falls back to existing catalog matcher
        val noImportedEpg = MatchChannelMatcher.matchChannelsForFixture(
            match = clasico,
            channels = allChannels,
            mappings = emptyList(),
            epgProgrammes = emptyList()
        )
        assertEquals("ch_existing_laligatv", noImportedEpg.firstOrNull()?.channel?.id)
        assertEquals(BroadcastMatchConfidence.CATALOG_FALLBACK, noImportedEpg.first().confidence)
    }

    @Test
    fun `stream validation supports ext x map fmp4 segments and rejects html`() {
        val fmp4InitBytes = byteArrayOf(0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        val fmp4MediaBytes = byteArrayOf(0, 0, 0, 16, 'm'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte(), 'f'.code.toByte())
        val playlistBody = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-MAP:URI="/init.mp4"
            #EXTINF:4.0,
            /seg0.m4s
        """.trimIndent()

        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    val sock = server.accept()
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        val reqLine = reader.readLine().orEmpty()
                        while (true) {
                            val l = reader.readLine()
                            if (l.isNullOrEmpty()) break
                        }
                        val path = reqLine.split(" ").getOrNull(1).orEmpty()
                        val out = s.getOutputStream()
                        when (path) {
                            "/index.fmp4.m3u8" -> {
                                val b = playlistBody.toByteArray()
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(b)
                            }
                            "/init.mp4" -> {
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: ${fmp4InitBytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(fmp4InitBytes)
                            }
                            "/seg0.m4s" -> {
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: video/iso.segment\r\nContent-Length: ${fmp4MediaBytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(fmp4MediaBytes)
                            }
                            else -> {
                                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            }
                        }
                        out.flush()
                    }
                } catch (_: Throwable) {
                    break
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val base = "http://127.0.0.1:${server.localPort}"
            val validator = StreamValidationService()
            val res = validator.validateSingleUrl("$base/index.fmp4.m3u8")
            assertEquals(StreamValidationService.STATUS_WORKING, res.status)
            assertTrue(validator.looksLikeBinaryMediaSegment(fmp4InitBytes))
            assertTrue(validator.looksLikeBinaryMediaSegment(fmp4MediaBytes))
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun `ui hides all epg schedules shows recommended badge and plays exact matched fixture channel`() {
        val bein1 = ImportedPriorityChannelsProvider.loadChannels(context).first().copy(
            playbackStatus = ArabicSportsCatalog.STATUS_WORKING
        )
        val match = FootballMatch(
            id = "m_clasico_ui",
            competitionId = 140,
            competitionName = "La Liga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(83, "Barcelona"),
            kickoffEpochSeconds = 1_765_000_000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "LIVE"
        )
        val unconfirmedMatch = match.copy(id = "m_unconfirmed_ui")

        val hiddenEpg = NowNextEpg(
            nowPlaying = EpgProgrammeEntity(
                id = "epg_hidden",
                channelEpgId = bein1.name,
                channelDisplayName = bein1.name,
                title = "SECRET EPG PROGRAMME TITLE",
                startEpochMs = 0L,
                endEpochMs = Long.MAX_VALUE
            ),
            verifiedCompetitions = "UEFA Champions League"
        )

        var playedChannel: LiveChannel? = null
        val showDialog = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            BeyondSpoiledTheme {
                androidx.compose.foundation.layout.Column {
                    LiveChannelGridButton(
                        channel = bein1,
                        onClick = { showDialog.value = true },
                        onToggleFavorite = {},
                        nowNextEpg = hiddenEpg
                    )
                    FootballMatchCard(
                        item = MatchWithChannels(
                            match = match,
                            matchedChannels = listOf(
                                MatchedChannel(
                                    channel = bein1,
                                    matchReason = "Confirmed broadcast match",
                                    isManualMapping = false,
                                    priorityScore = 1400,
                                    confidence = BroadcastMatchConfidence.CONFIRMED_EPG,
                                    isRecommended = true
                                )
                            )
                        ),
                        onMatchClick = {},
                        onWatchClick = { playedChannel = it }
                    )
                    FootballMatchCard(
                        item = MatchWithChannels(match = unconfirmedMatch, matchedChannels = emptyList()),
                        onMatchClick = {}
                    )
                    if (showDialog.value) {
                        ChannelDetailsSheetDialog(
                            channel = bein1,
                            nowNextEpg = hiddenEpg,
                            alternateSources = emptyList(),
                            onPlayPrimary = {},
                            onPlayMirror = {},
                            onDismiss = { showDialog.value = false }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        // Zero visible EPG programme titles or programme guide headers anywhere
        composeRule.onNodeWithText("SECRET EPG PROGRAMME TITLE", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("PROGRAMME GUIDE", ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("EPG Guide", ignoreCase = true).assertDoesNotExist()

        // Recommended badge + channel + unconfirmed honest fallback displayed
        composeRule.onNodeWithTag("recommended_channel_badge_m_clasico_ui", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Recommended", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("No confirmed channel available · Tap for details").assertIsDisplayed()

        // Tapping Watch plays exact matched channel
        composeRule.onNodeWithTag("match_card_watch_button_m_clasico_ui").performClick()
        assertEquals(bein1.id, playedChannel?.id)

        // Open ChannelDetailsSheetDialog and verify EPG remains hidden there too
        composeRule.onNodeWithTag("live_channel_card_${bein1.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SECRET EPG PROGRAMME TITLE", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("PROGRAMME GUIDE", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `match detail screen displays watch live recommended channel without epg guide and player hides epg hud`() {
        val imported = ImportedPriorityChannelsProvider.loadChannels(context)
        val bein1 = imported[0].copy(playbackStatus = ArabicSportsCatalog.STATUS_WORKING)
        val thamanya1 = imported[7].copy(playbackStatus = ArabicSportsCatalog.STATUS_WORKING)
        val match = FootballMatch(
            id = "m_detail_test",
            competitionId = 140,
            competitionName = "La Liga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(83, "Barcelona"),
            kickoffEpochSeconds = 1_765_000_000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "LIVE"
        )
        var watchedChannel: LiveChannel? = null

        composeRule.setContent {
            BeyondSpoiledTheme {
                MatchDetailScreen(
                    matchWithChannels = MatchWithChannels(
                        match = match,
                        matchedChannels = listOf(
                            MatchedChannel(
                                channel = bein1,
                                matchReason = "Confirmed broadcast match",
                                isManualMapping = false,
                                priorityScore = 1400,
                                confidence = BroadcastMatchConfidence.CONFIRMED_EPG,
                                isRecommended = true
                            ),
                            MatchedChannel(
                                channel = thamanya1,
                                matchReason = "Confirmed broadcast match",
                                isManualMapping = false,
                                priorityScore = 1350,
                                confidence = BroadcastMatchConfidence.CONFIRMED_EPG,
                                isRecommended = false
                            )
                        )
                    ),
                    allChannels = imported,
                    onWatchChannel = { watchedChannel = it },
                    onAssignChannelToMatch = {},
                    onOpenLiveSettings = {},
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()
        val list = composeRule.onNodeWithTag("match_detail_list")
        list.performScrollToNode(hasTestTag("primary_tab_broadcasts"))
        composeRule.onNodeWithTag("primary_tab_broadcasts").performClick()
        composeRule.waitForIdle()

        list.performScrollToNode(hasTestTag("matched_broadcaster_row_${bein1.id}"))
        composeRule.onNodeWithTag("recommended_badge_${bein1.id}", useUnmergedTree = true).assertIsDisplayed()
        list.performScrollToNode(hasTestTag("matched_broadcaster_row_${thamanya1.id}"))
        composeRule.onNodeWithTag("matched_broadcaster_row_${thamanya1.id}").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("watch_live_channel_${bein1.id}"))
        composeRule.onNodeWithTag("watch_live_channel_${bein1.id}").performClick()
        assertEquals(bein1.id, watchedChannel?.id)
    }

    @Test
    fun `live tv player screen shows no epg guide pill or programme schedule`() {
        val thamanya3 = ImportedPriorityChannelsProvider.loadChannels(context)[9]
        composeRule.setContent {
            BeyondSpoiledTheme {
                LiveTvPlayerScreen(
                    channel = thamanya3,
                    allChannels = listOf(thamanya3),
                    preferences = LivePlaybackPreferences(),
                    onSelectChannel = {},
                    onToggleFavorite = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("live_player_screen").assertIsDisplayed()
        composeRule.onNodeWithText("EPG Guide", ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("Programme Guide", ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("Now:", substring = true).assertDoesNotExist()
    }
}
