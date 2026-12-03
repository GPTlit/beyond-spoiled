package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.EspnSummaryParser
import com.example.live.data.api.PublicEspnFootballProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.CalendarDaySlot
import com.example.live.data.models.ClubOverviewBundle
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.CompetitionOverviewBundle
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.PlayerStatLeader
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import com.example.live.data.models.UpcomingRangeFilter
import com.example.live.data.repositories.FootballRepository
import com.example.live.domain.models.MatchWithChannels
import com.example.live.portraits.PlayerSearchResult
import com.example.live.portraits.PortraitProviderId
import com.example.live.portraits.PortraitStatus
import com.example.live.portraits.ResolvedPortrait
import com.example.live.ui.components.ClubOverviewSheet
import com.example.live.ui.components.CompetitionOverviewSheet
import com.example.live.ui.components.PlayerProfileDialog
import com.example.live.ui.screens.MatchDetailScreen
import com.example.live.ui.screens.UpcomingMatchesSection
import com.example.ui.search.UniversalSearchScreen
import com.example.ui.theme.BeyondSpoiledTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FootballExperienceUpdateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: LiveDatabase
    private lateinit var repository: FootballRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LiveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FootballRepository(
            fixtureDao = db.fixtureDao(),
            credentialVault = LiveCredentialVault(context),
            provider = PublicEspnFootballProvider()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `espn parser extracts shots xg cards event player photos zone standings leaders and full squad`() {
        val match = FootballMatch(
            id = "espn_esp.1_501",
            competitionId = 140,
            competitionName = "La Liga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(83, "Barcelona"),
            kickoffEpochSeconds = 1760000000L,
            dateKey = "2026-12-02",
            status = MatchStatus.LIVE,
            statusShort = "64'",
            elapsedMinutes = 64,
            homeScore = 2,
            awayScore = 1
        )

        val summaryJson = """
        {
          "rosters": [
            {
              "homeAway": "home",
              "formation": "4-3-3",
              "team": {"id": "86", "displayName": "Real Madrid"},
              "roster": [
                {
                  "starter": true,
                  "formationPlace": 9,
                  "jersey": "9",
                  "position": {"abbreviation": "FWD"},
                  "athlete": {
                    "id": "239914",
                    "displayName": "Kylian Mbappé",
                    "citizenship": "France",
                    "headshot": {"href": "https://a.espncdn.com/i/headshots/soccer/players/full/239914.png"}
                  }
                },
                {
                  "starter": true,
                  "formationPlace": 8,
                  "jersey": "5",
                  "position": {"abbreviation": "MID"},
                  "athlete": {
                    "id": "255110",
                    "displayName": "Jude Bellingham",
                    "citizenship": "England"
                  }
                }
              ]
            },
            {
              "homeAway": "away",
              "formation": "4-2-3-1",
              "team": {"id": "83", "displayName": "Barcelona"},
              "roster": []
            }
          ],
          "keyEvents": [
            {
              "clock": {"displayValue": "28'"},
              "type": {"text": "Goal"},
              "text": "Kylian Mbappé goal",
              "scoringPlay": true,
              "team": {"id": "86"},
              "participants": [
                {"athlete": {"id": "239914", "displayName": "Kylian Mbappé"}},
                {"athlete": {"id": "255110", "displayName": "Jude Bellingham"}}
              ]
            }
          ],
          "boxscore": {
            "teams": [
              {
                "team": {"id": "86"},
                "statistics": [
                  {"name": "possessionPct", "displayValue": "48"},
                  {"name": "totalShots", "displayValue": "14"},
                  {"name": "shotsOnTarget", "displayValue": "7"},
                  {"name": "expectedGoals", "displayValue": "2.15"},
                  {"name": "wonCorners", "displayValue": "6"},
                  {"name": "foulsCommitted", "displayValue": "9"},
                  {"name": "yellowCards", "displayValue": "2"},
                  {"name": "redCards", "displayValue": "0"},
                  {"name": "passPct", "displayValue": "89"}
                ]
              },
              {
                "team": {"id": "83"},
                "statistics": [
                  {"name": "possessionPct", "displayValue": "52"},
                  {"name": "totalShots", "displayValue": "11"},
                  {"name": "shotsOnTarget", "displayValue": "4"},
                  {"name": "expectedGoals", "displayValue": "1.34"},
                  {"name": "wonCorners", "displayValue": "5"},
                  {"name": "foulsCommitted", "displayValue": "12"},
                  {"name": "yellowCards", "displayValue": "3"},
                  {"name": "redCards", "displayValue": "1"},
                  {"name": "passPct", "displayValue": "91"}
                ]
              }
            ]
          }
        }
        """.trimIndent()

        val standingsJson = """
        {
          "children": [{
            "standings": {
              "entries": [
                {
                  "team": {"id": "86", "displayName": "Real Madrid"},
                  "note": {"description": "UEFA Champions League"},
                  "stats": [
                    {"name": "rank", "value": 1},
                    {"name": "gamesPlayed", "value": 15},
                    {"name": "wins", "value": 12},
                    {"name": "ties", "value": 2},
                    {"name": "losses", "value": 1},
                    {"name": "pointDifferential", "value": 24},
                    {"name": "points", "value": 38}
                  ]
                },
                {
                  "team": {"id": "100", "displayName": "Club Bottom"},
                  "note": {"description": "Relegation"},
                  "stats": [
                    {"name": "rank", "value": 20},
                    {"name": "gamesPlayed", "value": 15},
                    {"name": "wins", "value": 1},
                    {"name": "ties", "value": 3},
                    {"name": "losses", "value": 11},
                    {"name": "pointDifferential", "value": -20},
                    {"name": "points", "value": 6}
                  ]
                }
              ]
            }
          }]
        }
        """.trimIndent()

        val leadersJson = """
        {
          "leaders": [
            {
              "name": "goalsLeaders",
              "leaders": [{
                "value": 16,
                "athlete": {"id": "239914", "displayName": "Kylian Mbappé", "citizenship": "France"},
                "team": {"displayName": "Real Madrid"}
              }]
            },
            {
              "name": "assistsLeaders",
              "leaders": [{
                "value": 9,
                "athlete": {"id": "255110", "displayName": "Jude Bellingham", "citizenship": "England"},
                "team": {"displayName": "Real Madrid"}
              }]
            }
          ]
        }
        """.trimIndent()

        val bundle = EspnSummaryParser.parseSummaryJson(summaryJson, match, standingsJson, leadersJson)
        assertTrue(bundle.stats.any { it.label == "Expected Goals (xG)" && it.homeValue == "2.15" })
        assertTrue(bundle.stats.any { it.label == "Shots on Target" && it.homeValue == "7" })
        assertTrue(bundle.stats.any { it.label == "Yellow Cards" && it.awayValue == "3" })
        assertTrue(bundle.stats.any { it.label == "Red Cards" && it.awayValue == "1" })

        val goalEvent = bundle.events.firstOrNull()
        assertNotNull(goalEvent)
        assertEquals("239914", goalEvent!!.playerId)
        assertEquals("Kylian Mbappé", goalEvent.playerName)
        assertEquals("Jude Bellingham", goalEvent.assistPlayerName)
        assertTrue(goalEvent.playerPhotoUrl!!.contains("239914.png"))

        assertEquals(StandingZoneType.CHAMPIONS_LEAGUE, bundle.overallStandings[0].zoneType)
        assertEquals(StandingZoneType.RELEGATION, bundle.overallStandings[1].zoneType)
        assertEquals(12, bundle.overallStandings[0].wins)
        assertEquals(1, bundle.topScorers.size)
        assertEquals(16, bundle.topScorers[0].goals)
        assertEquals(1, bundle.topAssists.size)
        assertEquals(9, bundle.topAssists[0].assists)
    }

    @Test
    fun `upcoming calendar date ranges two month bounds and league priority ranks are consistent`() {
        val tomorrow = repository.rangeKeysForUpcomingFilter(UpcomingRangeFilter.TOMORROW)
        assertEquals(tomorrow.first, tomorrow.second)

        val week = repository.rangeKeysForUpcomingFilter(UpcomingRangeFilter.NEXT_WEEK)
        assertTrue(week.first <= week.second)

        val thisMonth = repository.rangeKeysForUpcomingFilter(UpcomingRangeFilter.THIS_MONTH)
        val nextMonth = repository.rangeKeysForUpcomingFilter(UpcomingRangeFilter.NEXT_MONTH)
        assertTrue(thisMonth.second < nextMonth.first)

        val twoMonth = repository.fullTwoMonthBounds()
        assertEquals(nextMonth.second, twoMonth.second)

        val slots = repository.buildCalendarSlotsForMonth(1, mapOf(nextMonth.first to 4))
        assertTrue(slots.size in 28..31)
        assertEquals(4, slots.first().matchCount)

        assertTrue(CompetitionCategory.LA_LIGA.priorityRank < CompetitionCategory.OTHER.priorityRank)
        assertTrue(CompetitionCategory.PREMIER_LEAGUE.priorityRank < CompetitionCategory.OTHER.priorityRank)
        assertTrue(CompetitionCategory.CHAMPIONS_LEAGUE.priorityRank < CompetitionCategory.OTHER.priorityRank)
        assertTrue(CompetitionCategory.SAUDI_PRO_LEAGUE.priorityRank < CompetitionCategory.OTHER.priorityRank)
    }

    @Test
    fun `match detail callbacks trigger player profile club overview competition overview and show xg and standings zones`() {
        var clickedPlayer: MatchPlayer? = null
        var clickedClub: String? = null
        var clickedCompetition: CompetitionCategory? = null

        val match = FootballMatch(
            id = "m_ucl_1",
            competitionId = 2,
            competitionName = "UEFA Champions League",
            competitionCategory = CompetitionCategory.CHAMPIONS_LEAGUE,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(85, "Manchester City"),
            kickoffEpochSeconds = 1760000000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "72'",
            elapsedMinutes = 72,
            homeScore = 2,
            awayScore = 1
        )
        val starter = MatchPlayer(
            id = "239914",
            name = "Kylian Mbappé",
            jerseyNumber = "9",
            position = "FWD",
            formationPlace = 9,
            isStarter = true,
            goals = 1,
            assists = 1,
            rating = "8.7"
        )
        val bundle = MatchDetailBundle(
            matchId = match.id,
            homeLineup = TeamLineup(
                teamName = "Real Madrid",
                formation = "4-3-3",
                coachName = "Carlo Ancelotti",
                starters = listOf(starter)
            ),
            awayLineup = TeamLineup(
                teamName = "Manchester City",
                formation = "4-2-3-1",
                coachName = "Pep Guardiola",
                starters = listOf(
                    MatchPlayer("1100", "Erling Haaland", "9", "FWD", formationPlace = 9, isStarter = true)
                )
            ),
            stats = listOf(
                MatchStatRow("Possession", "51%", "49%", 0.51f, 0.49f),
                MatchStatRow("Expected Goals (xG)", "2.40", "1.10", 0.68f, 0.32f),
                MatchStatRow("Shots on Target", "8", "3", 0.72f, 0.28f),
                MatchStatRow("Yellow Cards", "1", "3", 0.25f, 0.75f)
            ),
            events = listOf(
                MatchTimelineEvent(
                    minute = "42'",
                    type = MatchEventType.GOAL,
                    teamSide = TeamSide.HOME,
                    title = "Goal by Kylian Mbappé",
                    subtitle = "Assist: Jude Bellingham",
                    playerId = "239914",
                    playerName = "Kylian Mbappé",
                    assistPlayerId = "255110",
                    assistPlayerName = "Jude Bellingham"
                )
            ),
            overallStandings = listOf(
                TeamStandingRow(1, 86, "Real Madrid", null, 5, 4, 1, 0, 12, 4, 8, 13, "Champions League", StandingZoneType.CHAMPIONS_LEAGUE)
            )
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
                    onBack = {},
                    onPlayerClick = { clickedPlayer = it },
                    onClubClick = { _, name, _, _ -> clickedClub = name },
                    onCompetitionClick = { clickedCompetition = it }
                )
            }
        }

        composeRule.waitForIdle()
        val list = composeRule.onNodeWithTag("match_detail_list")

        // Click competition pill & club crest
        composeRule.onNodeWithTag("match_competition_header").performClick()
        assertEquals(CompetitionCategory.CHAMPIONS_LEAGUE, clickedCompetition)

        composeRule.onNodeWithTag("match_home_club_button").performClick()
        assertEquals("Real Madrid", clickedClub)

        // Open Lineups and click player node on pitch
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_lineups").performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("pitch_coach_name"))
        composeRule.onNodeWithTag("pitch_player_239914").performScrollTo().performClick()
        assertEquals("Kylian Mbappé", clickedPlayer?.name)

        // Check Stats tab renders xG & Shots on Target
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_stats").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Expected Goals (xG)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Shots on Target").performScrollTo().assertIsDisplayed()

        // Check Standings tab renders W/D/L columns and zone legend
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_standings").performScrollTo().performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("standings_table_card"))
        composeRule.onNodeWithText("GD").assertIsDisplayed()
        composeRule.onNodeWithText("UCL").assertIsDisplayed()
    }

    @Test
    fun `upcoming section displays calendar strip range chips and month switcher`() {
        var selectedFilter: UpcomingRangeFilter? = null
        var selectedDay: String? = null
        var monthOffsetRequested: Int? = null

        val upcomingMatch = FootballMatch(
            id = "up_1",
            competitionId = 140,
            competitionName = "La Liga",
            competitionCategory = CompetitionCategory.LA_LIGA,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(83, "Barcelona"),
            kickoffEpochSeconds = 1765000000L,
            dateKey = "2026-12-08",
            status = MatchStatus.UPCOMING,
            statusShort = "NS"
        )
        val slots = listOf(
            CalendarDaySlot("2026-12-08", "Tue", "8", "Dec", isToday = false, matchCount = 2),
            CalendarDaySlot("2026-12-09", "Wed", "9", "Dec", isToday = false, matchCount = 0)
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                UpcomingMatchesSection(
                    matches = listOf(MatchWithChannels(upcomingMatch, emptyList())),
                    rangeFilter = UpcomingRangeFilter.THIS_MONTH,
                    calendarSlots = slots,
                    selectedCalendarDateKey = null,
                    displayedMonthOffset = 0,
                    displayedMonthLabel = "December 2026",
                    selectedCompetition = CompetitionCategory.ALL,
                    isLoadingUpcoming = false,
                    errorMessage = null,
                    onSelectRangeFilter = { selectedFilter = it },
                    onSelectMonthOffset = { monthOffsetRequested = it },
                    onSelectCalendarDay = { selectedDay = it },
                    onSelectCompetition = {},
                    onOpenCompetitionOverview = {},
                    onOpenClubOverview = { _, _, _, _ -> },
                    onMatchClick = {},
                    onWatchChannel = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithTag("upcoming_filter_tomorrow").performClick()
        assertEquals(UpcomingRangeFilter.TOMORROW, selectedFilter)

        composeRule.onNodeWithTag("calendar_month_next").performClick()
        assertEquals(1, monthOffsetRequested)

        composeRule.onNodeWithTag("calendar_day_2026-12-08").performClick()
        assertEquals("2026-12-08", selectedDay)
    }

    @Test
    fun `universal search screen runs concurrent player search and triggers click`() {
        var openedSearchPlayer: PlayerSearchResult? = null

        composeRule.setContent {
            BeyondSpoiledTheme {
                UniversalSearchScreen(
                    allItems = emptyList(),
                    onItemClick = {},
                    onSearchPlayers = { q ->
                        if (q.contains("yamal", ignoreCase = true)) {
                            listOf(
                                PlayerSearchResult(
                                    internalPlayerId = "espn_9991",
                                    displayName = "Lamine Yamal",
                                    position = "FWD",
                                    clubName = "Barcelona",
                                    nationality = "Spain",
                                    goals = 8,
                                    assists = 12,
                                    appearances = 22
                                )
                            )
                        } else emptyList()
                    },
                    onPlayerClick = { openedSearchPlayer = it }
                )
            }
        }

        composeRule.onNodeWithTag("search_text_field").performTextInput("Yamal")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            runCatching {
                composeRule.onNodeWithTag("search_players_section").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("search_player_espn_9991").performClick()
        assertEquals("Lamine Yamal", openedSearchPlayer?.displayName)
    }

    @Test
    fun `player profile dialog displays stats attribution and dismisses cleanly`() {
        var dismissedDialog = false

        composeRule.setContent {
            BeyondSpoiledTheme {
                PlayerProfileDialog(
                    player = MatchPlayer(
                        id = "espn_9991",
                        name = "Lamine Yamal",
                        jerseyNumber = "19",
                        position = "FWD",
                        goals = 8,
                        assists = 12,
                        appearances = 22,
                        nationality = "Spain",
                        teamName = "Barcelona"
                    ),
                    resolvedPortrait = ResolvedPortrait(
                        internalPlayerId = "espn_9991",
                        displayName = "Lamine Yamal",
                        status = PortraitStatus.VERIFIED,
                        sourceProvider = PortraitProviderId.WIKIMEDIA_WIKIDATA,
                        attribution = "CommonsPhotog",
                        licenseName = "CC BY-SA 4.0"
                    ),
                    onDismiss = { dismissedDialog = true }
                )
            }
        }
        composeRule.onNodeWithTag("player_profile_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Lamine Yamal").assertIsDisplayed()
        composeRule.onNodeWithText("Photo: CommonsPhotog (CC BY-SA 4.0)").assertIsDisplayed()
        composeRule.onNodeWithTag("player_profile_close_button").performClick()
        assertTrue(dismissedDialog)
    }

    @Test
    fun `competition overview sheet renders table and top scorers with callbacks`() {
        var clickedLeaderName: String? = null
        var clickedClubFromTable: String? = null

        val compBundle = CompetitionOverviewBundle(
            category = CompetitionCategory.PREMIER_LEAGUE,
            competitionName = "Premier League",
            standings = listOf(
                TeamStandingRow(1, 364, "Liverpool", null, 14, 11, 2, 1, 30, 11, 19, 35, "UCL", StandingZoneType.CHAMPIONS_LEAGUE)
            ),
            topScorers = listOf(
                PlayerStatLeader("100", "Mohamed Salah", "Liverpool", goals = 13, assists = 8, appearances = 14, position = "FWD")
            )
        )

        composeRule.setContent {
            BeyondSpoiledTheme {
                CompetitionOverviewSheet(
                    bundle = compBundle,
                    isLoading = false,
                    onLeaderClick = { clickedLeaderName = it.name },
                    onClubClick = { _, name, _ -> clickedClubFromTable = name },
                    onMatchClick = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("competition_overview_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Liverpool").performClick()
        assertEquals("Liverpool", clickedClubFromTable)

        composeRule.onNodeWithText("Top Scorers").performClick()
        composeRule.onNodeWithText("Mohamed Salah").performClick()
        assertEquals("Mohamed Salah", clickedLeaderName)
    }

    @Test
    fun `club overview sheet renders manager and squad with player click callback`() {
        var clickedSquadPlayer: String? = null
        val clubBundle = ClubOverviewBundle(
            teamId = 364,
            teamName = "Liverpool",
            competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
            coachName = "Arne Slot",
            squad = listOf(
                MatchPlayer("100", "Mohamed Salah", "11", "FWD", goals = 13)
            )
        )
        composeRule.setContent {
            BeyondSpoiledTheme {
                ClubOverviewSheet(
                    bundle = clubBundle,
                    isLoading = false,
                    onPlayerClick = { clickedSquadPlayer = it.name },
                    onMatchClick = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("club_overview_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Arne Slot").assertIsDisplayed()
        composeRule.onNodeWithText("Mohamed Salah").performClick()
        assertEquals("Mohamed Salah", clickedSquadPlayer)
    }
}
