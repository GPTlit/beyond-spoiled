package com.example

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ApprovedHighlightChannel
import com.example.live.data.api.ApprovedYouTubeHighlightChannels
import com.example.live.data.api.FotMobLiveApiProvider
import com.example.live.data.api.HighlightVideoCandidate
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.YouTubeHighlightsProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDateFilter
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.repositories.FootballRepository
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.screens.MatchDetailScreen
import com.example.live.ui.screens.formatFixtureDateHeaderLabel
import com.example.live.ui.sortContinuousFixtures
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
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
import java.net.InetAddress
import java.net.ServerSocket
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class BeyondContinuousFixturesAndYouTubeHighlightsTest {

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
    fun `approved channel registry enforces 24-char UC ids and selects competition channels first`() {
        assertTrue(ApprovedYouTubeHighlightChannels.CURATED_CHANNELS.isNotEmpty())
        ApprovedYouTubeHighlightChannels.CURATED_CHANNELS.forEach { ch ->
            assertTrue("Invalid channelId ${ch.channelId}", ApprovedYouTubeHighlightChannels.isValidChannelId(ch.channelId))
            assertTrue(ch.uploadsPlaylistId.startsWith("UU"))
            assertEquals(24, ch.uploadsPlaylistId.length)
        }
        assertFalse(ApprovedYouTubeHighlightChannels.isValidChannelId("not_a_channel_id"))

        val uclMatch = FootballMatch(
            id = "m_ucl_1",
            competitionId = 2,
            competitionName = "UEFA Champions League",
            competitionCategory = CompetitionCategory.CHAMPIONS_LEAGUE,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(50, "Manchester City"),
            kickoffEpochSeconds = 1_765_000_000L,
            dateKey = "2026-12-05",
            status = MatchStatus.FINISHED,
            statusShort = "FT"
        )
        val picked = ApprovedYouTubeHighlightChannels.selectChannelsForMatch(uclMatch, maxChannels = 3)
        assertTrue(picked.isNotEmpty())
        assertTrue(picked.any { CompetitionCategory.CHAMPIONS_LEAGUE in it.primaryCompetitions })
    }

    @Test
    fun `youtube provider verifies exact match highlights rejects noise and sanitizes branding`() {
        val kickoffSec = 1_765_000_000L
        val kickoffMs = kickoffSec * 1000L
        val match = FootballMatch(
            id = "lsf_eng.1_101",
            competitionId = 39,
            competitionName = "Premier League",
            competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
            homeTeam = TeamInfo(42, "Arsenal"),
            awayTeam = TeamInfo(40, "Liverpool"),
            kickoffEpochSeconds = kickoffSec,
            dateKey = "2026-12-05",
            status = MatchStatus.FINISHED,
            statusShort = "FT",
            homeScore = 2,
            awayScore = 2
        )

        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">
              <entry>
                <yt:videoId>AbCdEfGhI01</yt:videoId>
                <yt:channelId>UCG5qGWdu8nIRZqJ_GgDwQ-w</yt:channelId>
                <title>Arsenal 2-2 Liverpool | Extended Highlights | Premier League | YouTube</title>
                <published>${formatIsoUtc(kickoffMs + 3 * 3600_000L)}</published>
                <media:group>
                  <media:thumbnail url="https://i.ytimg.com/vi/AbCdEfGhI01/hqdefault.jpg" />
                  <media:description>Extended match highlights as Arsenal draw 2-2 with Liverpool.</media:description>
                </media:group>
              </entry>
              <entry>
                <yt:videoId>NoIsEvId002</yt:videoId>
                <yt:channelId>UCG5qGWdu8nIRZqJ_GgDwQ-w</yt:channelId>
                <title>Arsenal vs Liverpool | Watchalong &amp; Press Conference</title>
                <published>${formatIsoUtc(kickoffMs + 2 * 3600_000L)}</published>
              </entry>
              <entry>
                <yt:videoId>WrOnGScOr03</yt:videoId>
                <yt:channelId>UCG5qGWdu8nIRZqJ_GgDwQ-w</yt:channelId>
                <title>Arsenal 3-0 Liverpool | Match Highlights</title>
                <published>${formatIsoUtc(kickoffMs + 2 * 3600_000L)}</published>
              </entry>
              <entry>
                <yt:videoId>OlDyEaR0004</yt:videoId>
                <yt:channelId>UCG5qGWdu8nIRZqJ_GgDwQ-w</yt:channelId>
                <title>Arsenal vs Liverpool | Match Highlights</title>
                <published>${formatIsoUtc(kickoffMs - 200 * 3600_000L)}</published>
              </entry>
              <entry>
                <yt:videoId>SiNgLeTm005</yt:videoId>
                <yt:channelId>UCG5qGWdu8nIRZqJ_GgDwQ-w</yt:channelId>
                <title>Arsenal vs Chelsea | Match Highlights</title>
                <published>${formatIsoUtc(kickoffMs + 2 * 3600_000L)}</published>
              </entry>
            </feed>
        """.trimIndent()

        val provider = YouTubeHighlightsProvider()
        val parsed = provider.parseAtomFeedXml(rssXml, "UCG5qGWdu8nIRZqJ_GgDwQ-w")
        assertEquals(5, parsed.size)

        val verified = provider.matchHighlightsForFixture(match, parsed)
        assertEquals(1, verified.size)
        assertEquals("AbCdEfGhI01", verified.first().videoId)

        // ISO duration formatting and Data API v3 JSON parsing
        assertEquals("04:12", YouTubeHighlightsProvider.formatIso8601Duration("PT4M12S"))
        assertEquals("1:05:09", YouTubeHighlightsProvider.formatIso8601Duration("PT1H5M9S"))

        val videoDetailsJson = """
            {
              "items": [
                {
                  "id": "AbCdEfGhI01",
                  "snippet": {
                    "channelId": "UCG5qGWdu8nIRZqJ_GgDwQ-w",
                    "title": "Arsenal 2-2 Liverpool | Extended Highlights",
                    "description": "Full match recap"
                  },
                  "contentDetails": { "duration": "PT4M12S" },
                  "status": { "privacyStatus": "public", "embeddable": true }
                },
                {
                  "id": "PrIvAtE0009",
                  "snippet": { "title": "Arsenal vs Liverpool Highlights" },
                  "contentDetails": { "duration": "PT3M10S" },
                  "status": { "privacyStatus": "public", "embeddable": false }
                }
              ]
            }
        """.trimIndent()
        val detailsMap = provider.parseVideoDetailsJson(videoDetailsJson)
        assertEquals("04:12", detailsMap["AbCdEfGhI01"]?.durationLabel)
        assertTrue(detailsMap["AbCdEfGhI01"]?.embeddable == true)
        assertFalse(detailsMap["PrIvAtE0009"]?.embeddable == true)
    }

    @Test
    fun `repository discovers caches retries delayed highlights and excludes non-embeddable videos`() = runBlocking {
        val nowMs = AtomicLong(1_765_020_000_000L)
        val publishHighlights = AtomicBoolean(false)
        val rssCalls = AtomicInteger(0)

        val matchKickoffSec = (nowMs.get() / 1000L) - 7200L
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
                    val requestLine = reader.readLine().orEmpty()
                    while (true) {
                        val line = reader.readLine()
                        if (line.isNullOrEmpty()) break
                    }
                    val path = requestLine.split(" ").getOrElse(1) { "/" }
                    val (status, contentType, body) = when {
                        path.startsWith("/rss") -> {
                            rssCalls.incrementAndGet()
                            val entriesXml = if (publishHighlights.get()) {
                                """
                                <entry>
                                  <yt:videoId>ReAlBaRcA01</yt:videoId>
                                  <yt:channelId>UCTv-XvfzLX3i4IGWAm4sbmA</yt:channelId>
                                  <title>Real Madrid 2-1 Barcelona | Match Highlights | LaLiga | Highlightly</title>
                                  <published>${formatIsoUtc(nowMs.get() - 1800_000L)}</published>
                                  <media:group>
                                    <media:thumbnail url="https://i.ytimg.com/vi/ReAlBaRcA01/hqdefault.jpg" />
                                  </media:group>
                                </entry>
                                <entry>
                                  <yt:videoId>NoEmBeD0002</yt:videoId>
                                  <yt:channelId>UCTv-XvfzLX3i4IGWAm4sbmA</yt:channelId>
                                  <title>Real Madrid 2-1 Barcelona | Extended Highlights</title>
                                  <published>${formatIsoUtc(nowMs.get() - 1800_000L)}</published>
                                </entry>
                                """.trimIndent()
                            } else {
                                ""
                            }
                            Triple(
                                "200 OK",
                                "application/atom+xml",
                                """<?xml version="1.0" encoding="UTF-8"?><feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">$entriesXml</feed>"""
                            )
                        }
                        path.startsWith("/oembed") && path.contains("NoEmBeD0002") -> {
                            Triple("401 Unauthorized", "application/json", """{"error":"Unauthorized"}""")
                        }
                        path.startsWith("/oembed") && path.contains("ReAlBaRcA01") -> {
                            Triple("200 OK", "application/json", """{"title":"Real Madrid vs Barcelona","html":"<iframe></iframe>"}""")
                        }
                        else -> Triple("404 Not Found", "application/json", "{}")
                    }
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    val out = s.getOutputStream()
                    out.write(
                        ("HTTP/1.1 $status\r\n" +
                            "Content-Type: $contentType\r\n" +
                            "Content-Length: ${bytes.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8)
                    )
                    out.write(bytes)
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build()
            val ytProvider = YouTubeHighlightsProvider(
                apiKeyProvider = { "" },
                client = client,
                rssBaseUrl = "http://127.0.0.1:$port/rss",
                dataApiBaseUrl = "http://127.0.0.1:$port/v3",
                oEmbedBaseUrl = "http://127.0.0.1:$port/oembed",
                approvedChannels = listOf(
                    ApprovedHighlightChannel(
                        channelId = "UCTv-XvfzLX3i4IGWAm4sbmA",
                        internalTag = "laliga_official",
                        primaryCompetitions = setOf(CompetitionCategory.LA_LIGA),
                        priority = 1
                    )
                ),
                verifyEmbedViaOEmbed = true,
                clockMs = { nowMs.get() }
            )
            val repo = FootballRepository(
                fixtureDao = db.fixtureDao(),
                footballCacheDao = db.footballCacheDao(),
                credentialVault = vault,
                provider = LivescoreFootballProvider(client, baseUrl = "http://127.0.0.1:$port"),
                fotMobProvider = FotMobLiveApiProvider(baseUrl = "http://127.0.0.1:$port", client = client),
                youTubeHighlightsProvider = ytProvider,
                clockMs = { nowMs.get() }
            )

            val match = FootballMatch(
                id = "lsf_esp.1_777",
                competitionId = 140,
                competitionName = "LaLiga",
                competitionCategory = CompetitionCategory.LA_LIGA,
                homeTeam = TeamInfo(86, "Real Madrid"),
                awayTeam = TeamInfo(83, "Barcelona"),
                kickoffEpochSeconds = matchKickoffSec,
                dateKey = "2026-12-05",
                status = MatchStatus.FINISHED,
                statusShort = "FT",
                homeScore = 2,
                awayScore = 1
            )

            // 1. Initial attempt when upload is delayed -> empty & enters backoff cooldown
            val initialClips = repo.resolveYouTubeHighlightsCached(match, forceRefresh = false)
            assertTrue(initialClips.isEmpty())
            val callsAfterInitial = rssCalls.get()
            assertEquals(1, callsAfterInitial)

            // Immediate second call respects backoff cooldown (0 extra HTTP calls)
            val duringCooldown = repo.resolveYouTubeHighlightsCached(match, forceRefresh = false)
            assertTrue(duringCooldown.isEmpty())
            assertEquals(callsAfterInitial, rssCalls.get())

            // 2. Upload arrives after 16 minutes -> background retry resolves embeddable clip & excludes oEmbed-rejected clip
            publishHighlights.set(true)
            nowMs.addAndGet(16 * 60_000L)
            val recovered = repo.resolveYouTubeHighlightsCached(match, forceRefresh = false)
            assertEquals(1, recovered.size)
            val clip = recovered.first()
            assertEquals("ReAlBaRcA01", clip.youtubeVideoId)
            assertTrue(clip.isEmbedOnly)
            assertFalse(clip.title.contains("Highlightly", ignoreCase = true))
            assertFalse(clip.title.contains("YouTube", ignoreCase = true))

            // 3. Cached positive hit avoids repeated network calls
            val callsAfterRecovery = rssCalls.get()
            val cachedAgain = repo.resolveYouTubeHighlightsCached(match, forceRefresh = false)
            assertEquals(1, cachedAgain.size)
            assertEquals(callsAfterRecovery, rssCalls.get())
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `match detail screen renders highlights card only when present and never leaks provider terms`() {
        val match = FootballMatch(
            id = "lsf_eng.1_505",
            competitionId = 39,
            competitionName = "Premier League",
            competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
            homeTeam = TeamInfo(42, "Arsenal"),
            awayTeam = TeamInfo(49, "Chelsea"),
            kickoffEpochSeconds = 1_765_010_000L,
            dateKey = "2026-12-05",
            status = MatchStatus.FINISHED,
            statusShort = "FT",
            homeScore = 3,
            awayScore = 1
        )
        val wrapper = MatchWithChannels(match = match, matchedChannels = emptyList())
        val bundleState = mutableStateOf(
            MatchDetailBundle(
                matchId = match.id,
                highlights = emptyList()
            )
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                MatchDetailScreen(
                    matchWithChannels = wrapper,
                    allChannels = emptyList(),
                    detailBundle = bundleState.value,
                    isLoadingDetails = false,
                    detailError = null,
                    onWatchChannel = {},
                    onAssignChannelToMatch = {},
                    onOpenLiveSettings = {},
                    onBack = {}
                )
            }
        }

        // Hidden completely when no verified highlights exist
        composeRule.onNodeWithTag("match_highlights_card").assertDoesNotExist()

        // Appear cleanly when highlights load
        val validClip = MatchHighlightClip(
            id = "clip_valid",
            title = "Arsenal 3-1 Chelsea · Extended Match Highlights",
            videoUrl = "https://www.youtube.com/embed/AbCdEfGhI01",
            thumbnailUrl = "https://i.ytimg.com/vi/AbCdEfGhI01/hqdefault.jpg",
            minute = "Highlights",
            isEmbedOnly = true,
            durationLabel = "04:12",
            descriptionSummary = "Arsenal 3-1 Chelsea · Premier League · 04:12",
            youtubeVideoId = "AbCdEfGhI01"
        )
        val brokenClip = MatchHighlightClip(
            id = "clip_broken",
            title = "Unavailable Test Highlight",
            videoUrl = "not-a-valid-embed-url",
            isEmbedOnly = true
        )

        composeRule.runOnIdle {
            bundleState.value = MatchDetailBundle(
                matchId = match.id,
                highlights = listOf(validClip, brokenClip)
            )
        }

        composeRule.onNodeWithTag("match_detail_list").performScrollToNode(hasTestTag("match_highlights_card"))
        composeRule.onNodeWithTag("match_highlights_card").assertIsDisplayed()
        composeRule.onNodeWithText("Match Highlights").assertIsDisplayed()
        composeRule.onNodeWithTag("highlight_duration_clip_valid", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("04:12", useUnmergedTree = true).assertIsDisplayed()

        // Ensure zero leaked API/provider terms appear anywhere in UI text
        val forbiddenTerms = listOf("YouTube", "Data API", "oEmbed", "RSS", "Highlightly", "FotMob", "1xAPI", "GitHub", "vaastav", "Fantasy Premier")
        forbiddenTerms.forEach { term ->
            composeRule.onNodeWithText(term, substring = true, ignoreCase = true).assertDoesNotExist()
        }

        // Clicking broken embed clip displays graceful unavailable dialog without crashing or launching external app
        composeRule.onNodeWithTag("match_highlight_item_clip_broken").performScrollTo().performClick()
        composeRule.onNodeWithTag("highlight_embed_unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Highlight Clip Unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
    }

    @Test
    fun `continuous fixtures preserve Today finished matches order Yesterday backwards and cache history on refresh`() = runBlocking {
        val repo = FootballRepository(
            fixtureDao = db.fixtureDao(),
            footballCacheDao = db.footballCacheDao(),
            credentialVault = vault,
            provider = LivescoreFootballProvider()
        )
        val todayKey = repo.dateKeyFor(MatchDateFilter.TODAY)
        val yesterdayKey = repo.dateKeyForOffset(-1)
        val twoDaysAgoKey = repo.dateKeyForOffset(-2)
        val threeDaysAgoKey = repo.dateKeyForOffset(-3)
        val tomorrowKey = repo.dateKeyForOffset(1)

        assertEquals("Today", formatFixtureDateHeaderLabel(todayKey, 0L))
        assertEquals("Yesterday", formatFixtureDateHeaderLabel(yesterdayKey, 0L))
        assertEquals("2 Days Ago", formatFixtureDateHeaderLabel(twoDaysAgoKey, 0L))
        assertEquals("3 Days Ago", formatFixtureDateHeaderLabel(threeDaysAgoKey, 0L))

        fun mkMatch(
            id: String,
            compId: Int,
            compName: String,
            cat: CompetitionCategory,
            home: TeamInfo,
            away: TeamInfo,
            kickoffSec: Long,
            dateKey: String,
            status: MatchStatus,
            statusShort: String = if (status == MatchStatus.FINISHED) "FT" else "NS",
            homeScore: Int? = null,
            awayScore: Int? = null
        ) = FootballMatch(
            id = id,
            competitionId = compId,
            competitionName = compName,
            competitionCategory = cat,
            homeTeam = home,
            awayTeam = away,
            kickoffEpochSeconds = kickoffSec,
            dateKey = dateKey,
            status = status,
            statusShort = statusShort,
            homeScore = homeScore,
            awayScore = awayScore
        )

        fun FootballMatch.toCachedEntity(nowMs: Long) = com.example.live.data.database.CachedFixtureEntity(
            id = id,
            dateKey = dateKey,
            competitionId = competitionId,
            competitionName = competitionName,
            competitionLogoUrl = competitionLogoUrl,
            competitionCountry = competitionCountry,
            competitionCategory = competitionCategory.name,
            homeTeamId = homeTeam.id,
            homeTeamName = homeTeam.name,
            homeTeamLogoUrl = homeTeam.logoUrl,
            awayTeamId = awayTeam.id,
            awayTeamName = awayTeam.name,
            awayTeamLogoUrl = awayTeam.logoUrl,
            kickoffEpochSeconds = kickoffEpochSeconds,
            status = status.name,
            statusShort = statusShort,
            elapsedMinutes = elapsedMinutes,
            homeScore = homeScore,
            awayScore = awayScore,
            venueName = venueName,
            fetchedAtMs = nowMs,
            leagueSlug = leagueSlug
        )

        val baseSec = 1_765_000_000L
        val sampleMatches = listOf(
            mkMatch("m_3ago", 39, "Premier League", CompetitionCategory.PREMIER_LEAGUE, TeamInfo(1, "Everton"), TeamInfo(2, "Wolves"), baseSec - 3 * 86400L, threeDaysAgoKey, MatchStatus.FINISHED, homeScore = 1, awayScore = 0),
            mkMatch("m_2ago", 140, "LaLiga", CompetitionCategory.LA_LIGA, TeamInfo(3, "Sevilla"), TeamInfo(4, "Valencia"), baseSec - 2 * 86400L, twoDaysAgoKey, MatchStatus.FINISHED, homeScore = 2, awayScore = 2),
            mkMatch("m_yest", 39, "Premier League", CompetitionCategory.PREMIER_LEAGUE, TeamInfo(5, "Arsenal"), TeamInfo(6, "Chelsea"), baseSec - 86400L, yesterdayKey, MatchStatus.FINISHED, homeScore = 3, awayScore = 1),
            mkMatch("m_today_fin", 39, "Premier League", CompetitionCategory.PREMIER_LEAGUE, TeamInfo(7, "Liverpool"), TeamInfo(8, "Fulham"), baseSec - 3600L, todayKey, MatchStatus.FINISHED, homeScore = 2, awayScore = 0),
            mkMatch("m_today_up", 140, "LaLiga", CompetitionCategory.LA_LIGA, TeamInfo(9, "Barcelona"), TeamInfo(10, "Getafe"), baseSec + 3600L, todayKey, MatchStatus.UPCOMING),
            mkMatch("m_today_live", 2, "UEFA Champions League", CompetitionCategory.CHAMPIONS_LEAGUE, TeamInfo(11, "Real Madrid"), TeamInfo(12, "Milan"), baseSec, todayKey, MatchStatus.LIVE, statusShort = "58'"),
            mkMatch("m_tomorrow", 39, "Premier League", CompetitionCategory.PREMIER_LEAGUE, TeamInfo(13, "Tottenham"), TeamInfo(14, "Brentford"), baseSec + 86400L, tomorrowKey, MatchStatus.UPCOMING)
        )

        val ordered = sortContinuousFixtures(
            matches = sampleMatches,
            todayKey = todayKey,
            favorites = emptySet()
        )
        // Today LIVE -> UPCOMING -> FINISHED (finished Today kept!), then Yesterday -> 2 Days Ago -> 3 Days Ago (Tomorrow excluded from continuous backfill list)
        assertEquals(
            listOf("m_today_live", "m_today_up", "m_today_fin", "m_yest", "m_2ago", "m_3ago"),
            ordered.map { it.id }
        )

        // Room persistence: refreshing Today key does NOT wipe cached historical fixtures
        val nowMs = System.currentTimeMillis()
        db.fixtureDao().upsertFixtures(sampleMatches.filter { it.id != "m_tomorrow" }.map { it.toCachedEntity(nowMs) })
        val refreshedTodayOnly = listOf(
            mkMatch("m_today_live", 2, "UEFA Champions League", CompetitionCategory.CHAMPIONS_LEAGUE, TeamInfo(11, "Real Madrid"), TeamInfo(12, "Milan"), baseSec, todayKey, MatchStatus.LIVE, statusShort = "65'")
        )
        db.fixtureDao().clearFixturesForDate(todayKey)
        db.fixtureDao().upsertFixtures(refreshedTodayOnly.map { it.toCachedEntity(nowMs + 1000L) })

        val rangeInDb = repo.observeFixturesInRange(threeDaysAgoKey, todayKey).first()
        val idsInDb = rangeInDb.map { it.id }.toSet()
        assertTrue("Expected Today live match", "m_today_live" in idsInDb)
        assertTrue("Yesterday match must survive Today refresh", "m_yest" in idsInDb)
        assertTrue("2 Days Ago match must survive Today refresh", "m_2ago" in idsInDb)
        assertTrue("3 Days Ago match must survive Today refresh", "m_3ago" in idsInDb)
    }

    private fun formatIsoUtc(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(java.util.Date(epochMs))
    }
}
