package com.example

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.FotMobLiveApiProvider
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.CompetitionOverviewBundle
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchMomentumPoint
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchShotEvent
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.ShotOutcome
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.StatCategory
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import com.example.live.data.repositories.FootballMatchEnricher
import com.example.live.data.repositories.FootballRepository
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.components.CompetitionOverviewSheet
import com.example.live.ui.screens.MatchDetailScreen
import com.example.ui.theme.BeyondSpoiledTheme
import kotlinx.coroutines.runBlocking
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
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RyzellxFootballEnhancementTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: LiveDatabase
    private lateinit var credentialVault: LiveCredentialVault

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LiveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        credentialVault = LiveCredentialVault(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleMatch(): FootballMatch = FootballMatch(
        id = "lsf_eng.1_7001",
        competitionId = 47,
        competitionName = "Premier League",
        competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
        competitionCountry = "England",
        homeTeam = TeamInfo(9825, "Arsenal"),
        awayTeam = TeamInfo(8456, "Manchester City"),
        kickoffEpochSeconds = 1765000000L,
        dateKey = "2026-12-05",
        status = MatchStatus.LIVE,
        statusShort = "82'",
        elapsedMinutes = 82,
        homeScore = 2,
        awayScore = 1,
        venueName = "Emirates Stadium",
        leagueSlug = "eng.1"
    )

    @Test
    fun `fotmob live api provider parses confirmed lineups extended stats shot map momentum and player ratings`() = runBlocking {
        val match = sampleMatch()
        val matchJson = """
        {
          "general": {
            "matchId": "4500123",
            "homeTeam": {"id": 9825, "name": "Arsenal"},
            "awayTeam": {"id": 8456, "name": "Manchester City"},
            "leagueName": "Premier League"
          },
          "content": {
            "matchFacts": {
              "infoBox": {
                "Stadium": {"name": "Emirates Stadium"},
                "Referee": {"text": "Michael Oliver"},
                "Attendance": 60240
              },
              "playerOfTheMatch": {
                "id": 961995,
                "name": {"fullName": "Bukayo Saka"},
                "rating": {"num": 8.9}
              },
              "events": {
                "events": [
                  {
                    "type": "Goal",
                    "time": 24,
                    "isHome": true,
                    "nameStr": "Bukayo Saka",
                    "assistInput": "Martin Odegaard"
                  }
                ]
              },
              "momentum": {
                "main": {
                  "data": [
                    {"minute": 10, "value": 28},
                    {"minute": 24, "value": 64},
                    {"minute": 52, "value": -41}
                  ]
                }
              }
            },
            "shotmap": {
              "shots": [
                {
                  "id": "s1",
                  "eventType": "Goal",
                  "teamId": 9825,
                  "playerId": 961995,
                  "playerName": "Bukayo Saka",
                  "min": 24,
                  "x": 92.4,
                  "y": 31.2,
                  "expectedGoals": 0.42,
                  "situation": "RegularPlay",
                  "shotType": "LeftFoot"
                },
                {
                  "id": "s2",
                  "eventType": "AttemptSaved",
                  "teamId": 8456,
                  "playerId": 737066,
                  "playerName": "Erling Haaland",
                  "min": 53,
                  "x": 95.0,
                  "y": 36.0,
                  "expectedGoals": 0.56
                },
                {
                  "id": "s3",
                  "eventType": "Miss",
                  "teamId": 8456,
                  "playerId": 169200,
                  "playerName": "Phil Foden",
                  "min": 67,
                  "x": 86.0,
                  "y": 44.0,
                  "expectedGoals": 0.08
                }
              ]
            },
            "lineup": {
              "lineupType": "confirmed",
              "homeTeam": {
                "id": 9825,
                "name": "Arsenal",
                "formation": "4-3-3",
                "coach": {"name": "Mikel Arteta"},
                "starters": [
                  {"id": 1, "name": "David Raya", "shirtNumber": 22, "role": "GK"},
                  {"id": 961995, "name": "Bukayo Saka", "shirtNumber": 7, "role": "FWD"}
                ],
                "subs": [
                  {"id": 3, "name": "Leandro Trossard", "shirtNumber": 19, "role": "FWD"}
                ]
              },
              "awayTeam": {
                "id": 8456,
                "name": "Manchester City",
                "formation": "4-2-3-1",
                "coach": {"name": "Pep Guardiola"},
                "starters": [
                  {"id": 737066, "name": "Erling Haaland", "shirtNumber": 9, "role": "FWD"}
                ],
                "subs": []
              }
            },
            "playerStats": {
              "961995": {
                "rating": {"num": 8.9},
                "minutesPlayed": 82,
                "stats": [
                  {
                    "title": "Attack",
                    "stats": {
                      "Goals": {"stat": {"value": 1}},
                      "Assists": {"stat": {"value": 0}},
                      "Total shots": {"stat": {"value": 4}},
                      "Chances created": {"stat": {"value": 5}},
                      "Successful dribbles": {"stat": {"value": 3}}
                    }
                  },
                  {
                    "title": "Passing & Defense",
                    "stats": {
                      "Accurate passes": {"stat": {"value": 38}},
                      "Tackles won": {"stat": {"value": 2}},
                      "Interceptions": {"stat": {"value": 1}},
                      "Recoveries": {"stat": {"value": 6}}
                    }
                  }
                ]
              },
              "1": {
                "rating": {"num": 7.6},
                "stats": [
                  {
                    "title": "Goalkeeping",
                    "stats": {
                      "Saves": {"stat": {"value": 4}}
                    }
                  }
                ]
              }
            },
            "stats": {
              "Periods": {
                "All": {
                  "stats": [
                    {
                      "title": "Top stats",
                      "stats": [
                        {"title": "Ball possession", "stats": ["54%", "46%"]},
                        {"title": "Expected goals (xG)", "stats": ["2.14", "1.32"]},
                        {"title": "Total shots", "stats": ["15", "11"]},
                        {"title": "Shots on target", "stats": ["6", "4"]},
                        {"title": "Big chances", "stats": ["4", "2"]},
                        {"title": "Passes", "stats": ["512", "430"]},
                        {"title": "Accurate passes", "stats": ["456 (89%)", "370 (86%)"]},
                        {"title": "Pass accuracy", "stats": ["89%", "86%"]},
                        {"title": "Chances created", "stats": ["12", "8"]},
                        {"title": "Tackles", "stats": ["17", "14"]},
                        {"title": "Interceptions", "stats": ["9", "6"]},
                        {"title": "Recoveries", "stats": ["48", "41"]},
                        {"title": "Successful dribbles", "stats": ["10", "7"]},
                        {"title": "Keeper saves", "stats": ["3", "4"]}
                      ]
                    },
                    {
                      "title": "Expected goals (xG) breakdown",
                      "stats": [
                        {"title": "xG open play", "stats": ["1.70", "1.02"]},
                        {"title": "xG on target (xGOT)", "stats": ["2.45", "1.40"]}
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
        val bundle = provider.parseMatchDetailJson(matchJson, match)
        assertNotNull(bundle)
        bundle!!

        // Confirmed lineup & formation
        assertEquals(LineupConfirmationStatus.CONFIRMED, bundle.homeLineup?.confirmationStatus)
        assertEquals("4-3-3", bundle.homeLineup?.formation)
        assertEquals("4-2-3-1", bundle.awayLineup?.formation)
        assertEquals(1, bundle.homeLineup?.benchPlayers?.size)

        // PlayerStats enrichment applied to lineup players
        val saka = bundle.homeLineup?.starters?.first { it.name == "Bukayo Saka" }!!
        assertEquals("8.9", saka.rating)
        assertEquals(82, saka.minutesPlayed)
        assertEquals(5, saka.chancesCreated)
        assertEquals(38, saka.passesCompleted)
        assertEquals(2, saka.tackles)
        assertEquals(1, saka.interceptions)
        assertEquals(6, saka.recoveries)
        assertEquals(3, saka.dribbles)

        val raya = bundle.homeLineup?.starters?.first { it.name == "David Raya" }!!
        assertEquals("7.6", raya.rating)
        assertEquals(4, raya.saves)
        assertEquals("ext_961995", bundle.playerOfTheMatchId)

        // Shot Map & Momentum
        assertEquals(3, bundle.shotMap.size)
        assertEquals(ShotOutcome.GOAL, bundle.shotMap[0].outcome)
        assertEquals(TeamSide.HOME, bundle.shotMap[0].teamSide)
        assertEquals(TeamSide.AWAY, bundle.shotMap[1].teamSide)
        assertEquals(3, bundle.momentum.size)
        assertEquals(64f, bundle.momentum[1].value, 0.01f)
        assertEquals(-41f, bundle.momentum[2].value, 0.01f)

        // Extended Stats Metrics
        val labels = bundle.stats.map { it.label }.toSet()
        listOf(
            "Possession",
            "Expected Goals (xG)",
            "xG Open Play",
            "xG on Target (xGOT)",
            "Total Shots",
            "Shots on Target",
            "Big Chances",
            "Passes",
            "Accurate Passes",
            "Pass Accuracy",
            "Chances Created",
            "Tackles",
            "Interceptions",
            "Recoveries",
            "Dribbles",
            "Goalkeeper Saves"
        ).forEach { expected ->
            assertTrue("Missing stat $expected in $labels", expected in labels)
        }
        assertTrue(bundle.dataProviders.isEmpty())
    }

    @Test
    fun `fetchLeagueStandingsSplit fetches all home and away tables caches in room and feeds competition overview`() = runBlocking {
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        var tableRequestsCount = 0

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
                            path == "/api/leagues" -> 200 to """
                                {
                                  "popular": [
                                    {"id": 47, "name": "Premier League", "country": "England"}
                                  ]
                                }
                            """.trimIndent()
                            path.startsWith("/api/league/47/table") -> {
                                tableRequestsCount++
                                when {
                                    path.contains("scope=home") -> 200 to """
                                        [
                                          {"idx": 1, "id": 9825, "name": "Arsenal", "played": 8, "wins": 7, "draws": 1, "losses": 0, "scoresStr": "21-5", "pts": 22},
                                          {"idx": 2, "id": 8456, "name": "Manchester City", "played": 8, "wins": 6, "draws": 1, "losses": 1, "scoresStr": "19-7", "pts": 19}
                                        ]
                                    """.trimIndent()
                                    path.contains("scope=away") -> 200 to """
                                        [
                                          {"idx": 1, "id": 8456, "name": "Manchester City", "played": 7, "wins": 5, "draws": 1, "losses": 1, "scoresStr": "15-6", "pts": 16},
                                          {"idx": 2, "id": 9825, "name": "Arsenal", "played": 7, "wins": 4, "draws": 2, "losses": 1, "scoresStr": "12-7", "pts": 14}
                                        ]
                                    """.trimIndent()
                                    else -> 200 to """
                                        [
                                          {"idx": 1, "id": 9825, "name": "Arsenal", "played": 15, "wins": 11, "draws": 3, "losses": 1, "scoresStr": "33-12", "pts": 36},
                                          {"idx": 2, "id": 8456, "name": "Manchester City", "played": 15, "wins": 11, "draws": 2, "losses": 2, "scoresStr": "34-13", "pts": 35}
                                        ]
                                    """.trimIndent()
                                }
                            }
                            else -> 404 to "{}"
                        }
                        val bytes = bodyStr.toByteArray(Charsets.UTF_8)
                        val out = s.getOutputStream()
                        out.write(
                            ("HTTP/1.1 $code OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
                                .toByteArray()
                        )
                        out.write(bytes)
                        out.flush()
                    }
                }.start()
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val baseUrl = "http://127.0.0.1:$port"
            val fotMob = FotMobLiveApiProvider(baseUrl = baseUrl)
            val repo = FootballRepository(
                fixtureDao = db.fixtureDao(),
                footballCacheDao = db.footballCacheDao(),
                credentialVault = credentialVault,
                provider = LivescoreFootballProvider(baseUrl = "$baseUrl/unused_primary"),
                fotMobProvider = fotMob
            )

            val overview = repo.fetchCompetitionOverview(CompetitionCategory.PREMIER_LEAGUE)
            assertEquals(2, overview.standings.size)
            assertEquals(2, overview.homeStandings.size)
            assertEquals(2, overview.awayStandings.size)

            assertEquals("Arsenal", overview.homeStandings[0].teamName)
            assertEquals(21, overview.homeStandings[0].goalsFor)
            assertEquals(5, overview.homeStandings[0].goalsAgainst)
            assertEquals(22, overview.homeStandings[0].points)

            assertEquals("Manchester City", overview.awayStandings[0].teamName)
            assertEquals(15, overview.awayStandings[0].goalsFor)
            assertEquals(6, overview.awayStandings[0].goalsAgainst)
            assertEquals(16, overview.awayStandings[0].points)

            // Verify persisted in Room cache
            val cachedPayload = db.footballCacheDao().getPayload("standings_split_PREMIER_LEAGUE_eng.1")
            assertNotNull(cachedPayload)
            assertEquals("STANDINGS_SPLIT", cachedPayload?.payloadType)

            // Second call uses Room cache without hitting server again
            val beforeSecondCount = tableRequestsCount
            val overviewCached = repo.fetchCompetitionOverview(CompetitionCategory.PREMIER_LEAGUE)
            assertEquals(beforeSecondCount, tableRequestsCount)
            assertEquals(2, overviewCached.homeStandings.size)
            assertEquals(2, overviewCached.awayStandings.size)
        } finally {
            server.close()
        }
    }

    @Test
    fun `enricher prefers confirmed xi over probable xi and keeps sources hidden`() {
        val match = sampleMatch()
        val probablePrimary = MatchDetailBundle(
            matchId = match.id,
            homeLineup = TeamLineup(
                teamName = "Arsenal",
                formation = "4-3-3",
                confirmationStatus = LineupConfirmationStatus.PROBABLE,
                starters = listOf(MatchPlayer("p1", "Old Probable", "9", "FWD"))
            ),
            stats = listOf(MatchStatRow("Possession", "52%", "48%", 0.52f, 0.48f)),
            dataProviders = listOf("ShouldBeStripped")
        )
        val confirmedSecondary = MatchDetailBundle(
            matchId = match.id,
            homeLineup = TeamLineup(
                teamName = "Arsenal",
                formation = "4-2-3-1",
                confirmationStatus = LineupConfirmationStatus.CONFIRMED,
                starters = listOf(
                    MatchPlayer("p2", "Bukayo Saka", "7", "FWD", rating = "8.7", chancesCreated = 4, dribbles = 3)
                ),
                benchPlayers = listOf(MatchPlayer("p3", "Leandro Trossard", "19", "FWD"))
            ),
            stats = listOf(
                MatchStatRow("Expected Goals (xG)", "2.05", "1.10", 0.65f, 0.35f, StatCategory.SHOOTING),
                MatchStatRow("Interceptions", "8", "5", 0.62f, 0.38f, StatCategory.DEFENDING)
            ),
            shotMap = listOf(
                MatchShotEvent(
                    id = "s1",
                    teamSide = TeamSide.HOME,
                    playerName = "Bukayo Saka",
                    minute = "20'",
                    x = 0.9f,
                    y = 0.5f,
                    expectedGoals = 0.35,
                    outcome = ShotOutcome.GOAL
                )
            ),
            momentum = listOf(MatchMomentumPoint(20, 45f)),
            homeStandings = listOf(
                TeamStandingRow(
                    rank = 1,
                    teamId = 9825,
                    teamName = "Arsenal",
                    played = 10,
                    wins = 8,
                    draws = 2,
                    losses = 0,
                    goalsFor = 25,
                    goalsAgainst = 6,
                    goalDiff = 19,
                    points = 26
                )
            ),
            dataProviders = listOf("Ryzellx", "FotMob")
        )

        val merged = FootballMatchEnricher.mergeMatchDetailBundles(
            match = match,
            primary = probablePrimary,
            enrichments = listOf(confirmedSecondary)
        )!!

        assertEquals(LineupConfirmationStatus.CONFIRMED, merged.homeLineup?.confirmationStatus)
        assertEquals("Bukayo Saka", merged.homeLineup?.starters?.first()?.name)
        assertEquals("8.7", merged.homeLineup?.starters?.first()?.rating)
        assertEquals(1, merged.shotMap.size)
        assertEquals(1, merged.momentum.size)
        assertEquals(1, merged.homeStandings.size)
        assertTrue(merged.stats.any { it.label == "Expected Goals (xG)" })
        assertTrue(merged.stats.any { it.label == "Interceptions" })
        assertTrue(merged.dataProviders.isEmpty())
        assertNull(merged.availabilityNote)
    }

    @Test
    fun `match detail screen and competition overview render lineups ratings momentum shot map home away standings without exposing sources`() {
        val match = sampleMatch()
        val overallRows = listOf(
            TeamStandingRow(1, 9825, "Arsenal", null, 15, 11, 3, 1, 33, 12, 21, 36, zoneType = StandingZoneType.CHAMPIONS_LEAGUE),
            TeamStandingRow(2, 8456, "Manchester City", null, 15, 11, 2, 2, 34, 13, 21, 35, zoneType = StandingZoneType.CHAMPIONS_LEAGUE)
        )
        val homeRows = listOf(
            TeamStandingRow(1, 9825, "Arsenal", null, 8, 7, 1, 0, 21, 5, 16, 22),
            TeamStandingRow(2, 8456, "Manchester City", null, 8, 6, 1, 1, 19, 7, 12, 19)
        )
        val awayRows = listOf(
            TeamStandingRow(1, 8456, "Manchester City", null, 7, 5, 1, 1, 15, 6, 9, 16),
            TeamStandingRow(2, 9825, "Arsenal", null, 7, 4, 2, 1, 12, 7, 5, 14)
        )

        val bundle = MatchDetailBundle(
            matchId = match.id,
            homeLineup = TeamLineup(
                teamName = "Arsenal",
                formation = "4-3-3",
                coachName = "Mikel Arteta",
                confirmationStatus = LineupConfirmationStatus.CONFIRMED,
                starters = listOf(
                    MatchPlayer("p1", "David Raya", "22", "GK", formationPlace = 1, isStarter = true, rating = "7.6", saves = 4),
                    MatchPlayer("p7", "Bukayo Saka", "7", "FWD", formationPlace = 9, isStarter = true, goals = 1, rating = "8.9", chancesCreated = 5, dribbles = 3)
                ),
                benchPlayers = listOf(
                    MatchPlayer("p19", "Leandro Trossard", "19", "FWD", isStarter = false)
                )
            ),
            awayLineup = TeamLineup(
                teamName = "Manchester City",
                formation = "4-2-3-1",
                coachName = "Pep Guardiola",
                confirmationStatus = LineupConfirmationStatus.CONFIRMED,
                starters = listOf(
                    MatchPlayer("a9", "Erling Haaland", "9", "FWD", formationPlace = 11, isStarter = true, goals = 1, rating = "7.8")
                ),
                benchPlayers = emptyList()
            ),
            stats = listOf(
                MatchStatRow("Possession", "54%", "46%", 0.54f, 0.46f, StatCategory.OVERVIEW),
                MatchStatRow("Expected Goals (xG)", "2.14", "1.32", 0.62f, 0.38f, StatCategory.SHOOTING),
                MatchStatRow("Chances Created", "12", "8", 0.60f, 0.40f, StatCategory.SHOOTING),
                MatchStatRow("Pass Accuracy", "89%", "86%", 0.51f, 0.49f, StatCategory.PASSING),
                MatchStatRow("Tackles", "17", "14", 0.55f, 0.45f, StatCategory.DEFENDING),
                MatchStatRow("Interceptions", "9", "6", 0.60f, 0.40f, StatCategory.DEFENDING),
                MatchStatRow("Goalkeeper Saves", "3", "4", 0.43f, 0.57f, StatCategory.DISCIPLINE)
            ),
            events = listOf(
                MatchTimelineEvent("24'", MatchEventType.GOAL, TeamSide.HOME, "Bukayo Saka", "Martin Odegaard")
            ),
            overallStandings = overallRows,
            homeStandings = homeRows,
            awayStandings = awayRows,
            shotMap = listOf(
                MatchShotEvent(
                    id = "s1",
                    teamSide = TeamSide.HOME,
                    playerName = "Bukayo Saka",
                    minute = "24'",
                    x = 0.89f,
                    y = 0.46f,
                    expectedGoals = 0.42,
                    outcome = ShotOutcome.GOAL
                ),
                MatchShotEvent(
                    id = "s2",
                    teamSide = TeamSide.AWAY,
                    playerName = "Erling Haaland",
                    minute = "53'",
                    x = 0.91f,
                    y = 0.52f,
                    expectedGoals = 0.56,
                    outcome = ShotOutcome.ON_TARGET
                )
            ),
            momentum = listOf(
                MatchMomentumPoint(15, 32f),
                MatchMomentumPoint(24, 65f),
                MatchMomentumPoint(55, -42f)
            ),
            playerOfTheMatchId = "p7"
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

        val list = composeRule.onNodeWithTag("match_detail_list")

        // 1. Lineups tab -> formation, confirmed XI, pitch ratings, substitutes
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_lineups").performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("football_pitch_view"))
        composeRule.onNodeWithTag("football_pitch_view").assertIsDisplayed()
        composeRule.onNodeWithTag("pitch_player_rating_p7", useUnmergedTree = true).assertIsDisplayed()
        list.performScrollToNode(hasTestTag("starters_header"))
        composeRule.onNodeWithText("Arsenal · 4-3-3 · Confirmed Starting XI (2)").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("bench_header"))
        composeRule.onNodeWithText("Substitutes (1)").assertIsDisplayed()

        // 2. Stats tab -> extended stats, momentum, shot map, player ratings
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_stats").performScrollTo().performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("match_stats_section"))
        composeRule.onNodeWithText("Expected Goals (xG)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Chances Created").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Interceptions").performScrollTo().assertIsDisplayed()
        list.performScrollToNode(hasTestTag("match_momentum_card"))
        composeRule.onNodeWithTag("match_momentum_card").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("match_shot_map_card"))
        composeRule.onNodeWithTag("match_shot_map_card").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("match_player_ratings_card"))
        composeRule.onNodeWithTag("match_player_ratings_card").assertIsDisplayed()
        composeRule.onNodeWithText("POTM").performScrollTo().assertIsDisplayed()

        // 3. Standings tab -> Overall, Home, Away columns (GF, GA, Pts)
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_standings").performScrollTo().performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("standings_segment_toggle"))
        composeRule.onNodeWithTag("standings_tab_overall").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("standings_table_card"))
        composeRule.onNodeWithText("GF").assertIsDisplayed()
        composeRule.onNodeWithText("GA").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("standings_segment_toggle"))
        composeRule.onNodeWithTag("standings_tab_home").performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("standings_table_card"))
        composeRule.onNodeWithText("Premier League · Home").assertIsDisplayed()
        composeRule.onNodeWithText("22").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("standings_segment_toggle"))
        composeRule.onNodeWithTag("standings_tab_away").performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("standings_table_card"))
        composeRule.onNodeWithText("Premier League · Away").assertIsDisplayed()
        composeRule.onNodeWithText("16").assertIsDisplayed()

        assertNoForbiddenSourceBranding(composeRule.onRoot().fetchSemanticsNode())
    }

    @Test
    fun `competition overview sheet toggles overall home and away standings tables cleanly`() {
        val overall = listOf(
            TeamStandingRow(1, 9825, "Arsenal", null, 15, 11, 3, 1, 33, 12, 21, 36)
        )
        val home = listOf(
            TeamStandingRow(1, 9825, "Arsenal", null, 8, 7, 1, 0, 21, 5, 16, 22)
        )
        val away = listOf(
            TeamStandingRow(1, 8456, "Manchester City", null, 7, 5, 1, 1, 15, 6, 9, 16)
        )

        val compBundle = CompetitionOverviewBundle(
            category = CompetitionCategory.PREMIER_LEAGUE,
            competitionName = "Premier League",
            standings = overall,
            homeStandings = home,
            awayStandings = away
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                CompetitionOverviewSheet(
                    bundle = compBundle,
                    isLoading = false,
                    onLeaderClick = {},
                    onClubClick = { _, _, _ -> },
                    onMatchClick = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("standings_tab_overall").assertIsDisplayed()
        composeRule.onNodeWithText("36").assertIsDisplayed()
        composeRule.onNodeWithTag("standings_tab_home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Premier League · Home").assertIsDisplayed()
        composeRule.onNodeWithText("22").assertIsDisplayed()
        composeRule.onNodeWithTag("standings_tab_away").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Premier League · Away").assertIsDisplayed()
        composeRule.onNodeWithText("Manchester City").assertIsDisplayed()

        assertNoForbiddenSourceBranding(composeRule.onRoot().fetchSemanticsNode())
    }

    private fun assertNoForbiddenSourceBranding(node: androidx.compose.ui.semantics.SemanticsNode) {
        val texts = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
            .joinToString(" ") { it.text }
            .lowercase(Locale.US)
        val desc = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
            .joinToString(" ")
            .lowercase(Locale.US)
        val combined = "$texts $desc"
        listOf("ryzellx", "fotmob", "football-live-api", "github", "espn", "mrimonm", "timon", "highlightly", "1xapi").forEach { forbidden ->
            assertFalse("Forbidden provider branding '$forbidden' leaked into UI: $combined", combined.contains(forbidden))
        }
        node.children.forEach { assertNoForbiddenSourceBranding(it) }
    }
}
