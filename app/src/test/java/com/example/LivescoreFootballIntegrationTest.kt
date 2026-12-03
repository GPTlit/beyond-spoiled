package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.FootballApiResult
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamSide
import com.example.live.data.repositories.FootballRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LivescoreFootballIntegrationTest {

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
    fun `provider parses leagues clubs club detail plays and enriches substitutions onto team lineups`() {
        val provider = LivescoreFootballProvider(httpClient)

        val leaguesJson = """
            {
              "leagues": [
                {
                  "slug": "eng.1",
                  "id": "39",
                  "name": "English Premier League",
                  "abbreviation": "EPL",
                  "country": "England",
                  "kind": "club",
                  "logo": "https://cdn.worldcup26.ir/leagues/eng1.png",
                  "season": {"year": 2026},
                  "active": true,
                  "lastSyncedAt": "2026-12-03T01:00:00Z"
                }
              ]
            }
        """.trimIndent()
        val leagues = provider.parseLeaguesJson(leaguesJson)
        assertEquals(1, leagues.size)
        assertEquals("eng.1", leagues[0].slug)
        assertEquals("England", leagues[0].country)
        assertEquals(2026, leagues[0].seasonYear)

        val clubsJson = """
            {
              "clubs": [
                {
                  "id": "359",
                  "slug": "arsenal",
                  "name": "Arsenal",
                  "shortName": "Arsenal",
                  "logo": "https://cdn.worldcup26.ir/teams/359.png"
                }
              ]
            }
        """.trimIndent()
        val clubs = provider.parseClubsJson(clubsJson)
        assertEquals(1, clubs.size)
        assertEquals(359, clubs[0].id)
        assertEquals("Arsenal", clubs[0].name)

        val clubDetailJson = """
            {
              "club": {
                "id": "359",
                "name": "Arsenal",
                "logo": "https://cdn.worldcup26.ir/teams/359.png",
                "venue": {"fullName": "Emirates Stadium"}
              },
              "coach": [
                {"firstName": "Mikel", "lastName": "Arteta"}
              ],
              "roster": [
                {
                  "id": "701",
                  "fullName": "Martin Odegaard",
                  "jersey": "8",
                  "position": {"abbreviation": "MID"},
                  "citizenship": "Norway",
                  "dateOfBirth": "1998-12-17",
                  "flag": {"href": "https://cdn.worldcup26.ir/flags/nor.png"}
                }
              ],
              "lastSyncedAt": "2026-12-03T01:00:00Z"
            }
        """.trimIndent()
        val clubBundle = provider.parseClubDetailJson(
            rawJson = clubDetailJson,
            category = CompetitionCategory.PREMIER_LEAGUE,
            fallbackTeamId = 359,
            fallbackTeamName = "Arsenal",
            fallbackTeamLogoUrl = null,
            upcomingMatches = emptyList()
        )
        assertEquals("Mikel Arteta", clubBundle.coachName)
        assertEquals("Emirates Stadium", clubBundle.stadiumName)
        assertEquals(1, clubBundle.squad.size)
        assertEquals("Martin Odegaard", clubBundle.squad[0].name)
        assertEquals("https://cdn.worldcup26.ir/flags/nor.png", clubBundle.squad[0].countryFlagUrl)

        val playsJson = """
            {
              "plays": [
                {
                  "id": "p1",
                  "type": "goal",
                  "typeText": "Goal",
                  "clock": {"displayValue": "18'"},
                  "team": {"side": "unknown", "name": ""},
                  "text": "Goal! Arsenal. Bukayo Saka (Arsenal) left footed shot. Assisted by Martin Odegaard.",
                  "scoringPlay": true,
                  "yellowCard": false,
                  "redCard": false
                },
                {
                  "id": "p2",
                  "type": "yellow-card",
                  "typeText": "Yellow Card",
                  "clock": {"displayValue": "41'"},
                  "team": {"side": "unknown", "name": ""},
                  "text": "Cole Palmer (Chelsea) is shown the yellow card for a bad foul.",
                  "scoringPlay": false,
                  "yellowCard": true,
                  "redCard": false
                },
                {
                  "id": "p3",
                  "type": "substitution",
                  "typeText": "Substitution",
                  "clock": {"displayValue": "71'"},
                  "team": {"side": "unknown", "name": ""},
                  "text": "Substitution, Arsenal. Leandro Trossard replaces Gabriel Martinelli.",
                  "scoringPlay": false,
                  "yellowCard": false,
                  "redCard": false
                }
              ]
            }
        """.trimIndent()
        val plays = provider.parsePlaysJson(playsJson)
        assertEquals(3, plays.size)
        assertEquals("Bukayo Saka", plays[0].goalScorerName)
        assertEquals("Martin Odegaard", plays[0].assistPlayerName)
        assertEquals("Cole Palmer", plays[1].cardPlayerName)
        assertEquals("Leandro Trossard", plays[2].playerInName)
        assertEquals("Gabriel Martinelli", plays[2].playerOutName)

        val match = FootballMatch(
            id = "lsf_eng.1_9001",
            competitionId = 39,
            competitionName = "English Premier League",
            competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
            homeTeam = TeamInfo(359, "Arsenal"),
            awayTeam = TeamInfo(363, "Chelsea"),
            kickoffEpochSeconds = 1_760_000_000L,
            dateKey = "2026-12-03",
            status = MatchStatus.FINISHED,
            statusShort = "FT",
            homeScore = 2,
            awayScore = 0,
            leagueSlug = "eng.1"
        )
        val summaryJson = """
            {
              "meta": {"dataAvailability": {"leagueTopScorers": {"available": false}}},
              "rosters": [
                {
                  "homeAway": "home",
                  "formation": "4-3-3",
                  "team": {"id": "359", "displayName": "Arsenal"},
                  "roster": [
                    {"starter": true, "formationPlace": 11, "jersey": "11", "position": {"abbreviation": "FWD"}, "athlete": {"id": "11", "displayName": "Gabriel Martinelli"}},
                    {"starter": false, "subbedIn": true, "jersey": "19", "position": {"abbreviation": "FWD"}, "athlete": {"id": "19", "displayName": "Leandro Trossard"}}
                  ]
                }
              ]
            }
        """.trimIndent()
        val merged = provider.parseMatchDetailJson(
            summaryJson = summaryJson,
            match = match,
            plays = plays,
            standingsRows = emptyList()
        )
        assertTrue(merged.events.any { it.type == MatchEventType.GOAL && it.teamSide == TeamSide.HOME })
        assertTrue(merged.events.any { it.type == MatchEventType.YELLOW_CARD && it.teamSide == TeamSide.AWAY })
        assertTrue(merged.events.any { it.type == MatchEventType.SUBSTITUTION && it.teamSide == TeamSide.HOME })
        val subPlayer = merged.homeLineup?.subbedInPlayers?.firstOrNull()
        assertNotNull(subPlayer)
        assertEquals("71'", subPlayer?.subMinute)
        assertEquals("Gabriel Martinelli", subPlayer?.replacedPlayerName)
        assertNotNull(merged.availabilityNote)
    }

    @Test
    fun `repository caches payloads in Room deduplicates concurrent calls and handles 429 rate limits`() = runBlocking {
        val endpointHits = ConcurrentHashMap<String, AtomicInteger>()
        val forceRateLimit = AtomicInteger(0)

        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val serverThread = Thread {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                Thread {
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val requestLine = reader.readLine() ?: return@use
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val pathAndQuery = requestLine.split(" ").getOrNull(1).orEmpty()
                        val path = pathAndQuery.substringBefore('?')
                        endpointHits.computeIfAbsent(path) { AtomicInteger(0) }.incrementAndGet()

                        val out = s.getOutputStream()
                        if (forceRateLimit.get() > 0 && path.contains("/standings")) {
                            val body = """{"error":"rate limit exceeded"}""".toByteArray()
                            out.write(
                                (
                                    "HTTP/1.1 429 Too Many Requests\r\n" +
                                        "Content-Type: application/json\r\n" +
                                        "Retry-After: 5\r\n" +
                                        "RateLimit-Remaining: 0\r\n" +
                                        "RateLimit-Limit: 120\r\n" +
                                        "Content-Length: ${body.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    ).toByteArray()
                            )
                            out.write(body)
                            out.flush()
                            return@use
                        }

                        val json = when {
                            path == "/get/soccer/meta" -> """
                                {"service":{"name":"livescoreFootball","upstreamCallsDuringRequest":false},"coverage":{"competitions":1,"activeClubCompetitions":1,"activeInternationalCompetitions":0,"matches":1},"lastSuccessfulSyncAt":"2026-12-03T02:00:00Z"}
                            """.trimIndent()
                            path == "/get/soccer/leagues" -> """
                                {"leagues":[{"slug":"eng.1","id":"39","name":"Premier League","country":"England","kind":"club","active":true,"lastSyncedAt":"2026-12-03T02:00:00Z"}]}
                            """.trimIndent()
                            path == "/get/soccer/eng.1/summary" -> """
                                {
                                  "gameInfo":{"venue":{"fullName":"Emirates Stadium"},"attendance":60000,"officials":[{"displayName":"Chris Kavanagh"}]},
                                  "rosters":[
                                    {"homeAway":"home","formation":"4-3-3","team":{"id":"359","displayName":"Arsenal"},"roster":[{"starter":true,"formationPlace":1,"jersey":"22","position":{"abbreviation":"GK"},"athlete":{"id":"1","displayName":"David Raya"}}]},
                                    {"homeAway":"away","formation":"4-2-3-1","team":{"id":"363","displayName":"Chelsea"},"roster":[{"starter":true,"formationPlace":1,"jersey":"1","position":{"abbreviation":"GK"},"athlete":{"id":"2","displayName":"Robert Sanchez"}}]}
                                  ]
                                }
                            """.trimIndent()
                            path == "/get/soccer/eng.1/events/7001/plays" -> """{"plays":[]}"""
                            path == "/get/soccer/eng.1/standings" -> """
                                {"entries":[{"team":{"id":"359","displayName":"Arsenal"},"stats":{"rank":1,"gamesPlayed":10,"wins":8,"ties":1,"losses":1,"pointsFor":24,"pointsAgainst":7,"pointDifferential":17,"points":25}}],"lastSyncedAt":"2026-12-03T02:00:00Z"}
                            """.trimIndent()
                            path == "/get/soccer/eng.1/clubs/359" -> """
                                {"club":{"id":"359","name":"Arsenal"},"coach":[{"firstName":"Mikel","lastName":"Arteta"}],"roster":[]}
                            """.trimIndent()
                            path == "/get/soccer/eng.1/clubs/363" -> """
                                {"club":{"id":"363","name":"Chelsea"},"coach":[{"firstName":"Enzo","lastName":"Maresca"}],"roster":[]}
                            """.trimIndent()
                            else -> """{"items":[]}"""
                        }
                        val bytes = json.toByteArray(Charsets.UTF_8)
                        out.write(
                            (
                                "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: application/json\r\n" +
                                    "RateLimit-Limit: 120\r\n" +
                                    "RateLimit-Remaining: 115\r\n" +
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
            val provider = LivescoreFootballProvider(httpClient, baseUrl = baseUrl)
            var nowMs = 1_765_000_000_000L
            val repo = FootballRepository(
                fixtureDao = db.fixtureDao(),
                footballCacheDao = db.footballCacheDao(),
                credentialVault = vault,
                provider = provider,
                clockMs = { nowMs }
            )

            val match = FootballMatch(
                id = "lsf_eng.1_7001",
                competitionId = 39,
                competitionName = "Premier League",
                competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
                homeTeam = TeamInfo(359, "Arsenal"),
                awayTeam = TeamInfo(363, "Chelsea"),
                kickoffEpochSeconds = 1_765_010_000L,
                dateKey = "2026-12-03",
                status = MatchStatus.UPCOMING,
                statusShort = "NS",
                leagueSlug = "eng.1"
            )

            // 1. Concurrent detail calls coalesce to a single network pass
            val results = (1..3).map {
                async { repo.fetchMatchDetails(match) }
            }.awaitAll()
            val bundles = results.mapNotNull { it.getOrNull() }
            assertEquals(3, bundles.size)
            assertTrue(bundles.all { it.venue == "Emirates Stadium" })
            assertEquals("Mikel Arteta", bundles.first().homeLineup?.coachName)
            assertEquals("Enzo Maresca", bundles.first().awayLineup?.coachName)
            assertEquals(1, endpointHits["/get/soccer/eng.1/summary"]?.get())
            assertEquals(1, endpointHits["/get/soccer/eng.1/standings"]?.get())

            // 2. Subsequent call hits Room payload cache -> 0 extra network hits
            nowMs += 30_000L
            val cachedBundle = repo.fetchMatchDetails(match).getOrNull()
            assertEquals("Emirates Stadium", cachedBundle?.venue)
            assertEquals(1, endpointHits["/get/soccer/eng.1/summary"]?.get())

            // 3. Direct HTTP 429 produces Error(isRateLimited = true, retryAfterSeconds = 5)
            forceRateLimit.set(1)
            val rateLimitedRes = provider.fetchStandings("eng.1")
            assertTrue(rateLimitedRes is FootballApiResult.Error)
            val err = rateLimitedRes as FootballApiResult.Error
            assertTrue(err.isRateLimited)
            assertEquals(5L, err.retryAfterSeconds)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `live smoke test verifies real worldcup26 meta and club leagues endpoint if internet is available`() = runBlocking {
        val liveProvider = LivescoreFootballProvider()
        val metaResult = liveProvider.fetchMeta()
        if (metaResult is FootballApiResult.Success) {
            val info = metaResult.data.data
            assertTrue("Expected >= 1 club competition from worldcup26.ir", info.activeClubCompetitions > 0)
            assertFalse("Public snapshot endpoint should not trigger upstream calls per request", info.upstreamCallsDuringRequest)

            val leaguesResult = liveProvider.fetchLeagues(kind = "club", availableOnly = true)
            assertTrue(leaguesResult is FootballApiResult.Success)
            val leagues = (leaguesResult as FootballApiResult.Success).data.data
            assertTrue(leagues.isNotEmpty())
            val slug = leagues.firstOrNull { it.slug == "eng.1" }?.slug
                ?: leagues.firstOrNull { it.slug == "esp.1" }?.slug
                ?: leagues.first().slug

            // Verify fixtures endpoint & pagination
            val fixturesRes = liveProvider.fetchFixturesPage(leagueSlug = slug, status = "all", page = 1, limit = 20)
            assertTrue("Expected fixtures success for $slug", fixturesRes is FootballApiResult.Success)
            val fixturesPage = (fixturesRes as FootballApiResult.Success).data.data
            assertTrue("Expected at least 1 fixture in $slug", fixturesPage.matches.isNotEmpty())

            // Verify live status query succeeds cleanly (may be empty if no live game at this minute)
            val liveRes = liveProvider.fetchFixturesPage(leagueSlug = slug, status = "live", page = 1, limit = 20)
            assertTrue("Expected live fixtures query success for $slug", liveRes is FootballApiResult.Success)

            // Verify standings endpoint
            val standingsRes = liveProvider.fetchStandings(leagueSlug = slug)
            assertTrue("Expected standings success for $slug", standingsRes is FootballApiResult.Success)
            val standings = (standingsRes as FootballApiResult.Success).data.data.rows
            assertTrue("Expected non-empty standings rows for $slug", standings.isNotEmpty())

            // Verify clubs endpoint
            val clubsRes = liveProvider.fetchClubs(leagueSlug = slug)
            assertTrue("Expected clubs success for $slug", clubsRes is FootballApiResult.Success)
            assertTrue("Expected clubs list for $slug", (clubsRes as FootballApiResult.Success).data.data.isNotEmpty())

            // Verify match summary + plays using a real finished or live event from fixtures
            val finishedOrLive = liveProvider.fetchFixturesPage(leagueSlug = slug, status = "finished", page = 1, limit = 5)
            val targetMatch = (finishedOrLive as? FootballApiResult.Success)?.data?.data?.matches?.firstOrNull()
                ?: fixturesPage.matches.first()
            val rawEventId = LivescoreFootballProvider.extractRawEventId(targetMatch.id)

            val summaryRes = liveProvider.fetchMatchSummary(slug, rawEventId)
            assertTrue("Expected summary success for $slug/$rawEventId", summaryRes is FootballApiResult.Success)
            val summaryJson = (summaryRes as FootballApiResult.Success).data.rawJson

            val playsRes = liveProvider.fetchMatchPlays(slug, rawEventId, page = 1, limit = 200, importantOnly = true)
            assertTrue("Expected plays success for $slug/$rawEventId", playsRes is FootballApiResult.Success)
            val plays = (playsRes as FootballApiResult.Success).data.data

            val bundle = liveProvider.parseMatchDetailJson(
                summaryJson = summaryJson,
                match = targetMatch,
                plays = plays,
                standingsRows = standings
            )
            assertEquals(targetMatch.id, bundle.matchId)
            assertTrue(bundle.dataProviders.isNotEmpty())
        } else {
            assertTrue(metaResult is FootballApiResult.Error)
        }
    }
}
