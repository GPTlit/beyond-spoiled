package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.HeadToHeadSummary
import com.example.live.data.models.KeyPlayerComparison
import com.example.live.data.models.KeyPlayerSpotlight
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.RecentFormMatch
import com.example.live.data.models.TeamFormSummary
import com.example.live.data.models.TeamInfo
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.screens.MatchDetailScreen
import com.example.ui.theme.BeyondSpoiledTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatchDetailUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `match detail screen displays details lineups pitch coaches stats standings and watch subtitles`() {
        val match = FootballMatch(
            id = "espn_uefa.champions_901",
            competitionId = 2,
            competitionName = "UEFA Champions League",
            competitionCategory = CompetitionCategory.CHAMPIONS_LEAGUE,
            competitionCountry = "Europe",
            homeTeam = TeamInfo(1, "Real Madrid"),
            awayTeam = TeamInfo(2, "Manchester City"),
            kickoffEpochSeconds = 1760000000L,
            dateKey = "2026-11-30",
            status = MatchStatus.LIVE,
            statusShort = "78'",
            elapsedMinutes = 78,
            homeScore = 2,
            awayScore = 2,
            venueName = "Santiago Bernabeu"
        )

        val homeStanding = TeamStandingRow(
            rank = 1,
            teamId = 1,
            teamName = "Real Madrid",
            played = 14,
            wins = 11,
            draws = 2,
            losses = 1,
            goalsFor = 34,
            goalsAgainst = 13,
            goalDiff = 21,
            points = 35
        )
        val awayStanding = TeamStandingRow(
            rank = 2,
            teamId = 2,
            teamName = "Manchester City",
            played = 14,
            wins = 10,
            draws = 3,
            losses = 1,
            goalsFor = 31,
            goalsAgainst = 14,
            goalDiff = 17,
            points = 33
        )

        val bundle = MatchDetailBundle(
            matchId = match.id,
            roundLabel = "Round 23",
            homeLineup = TeamLineup(
                teamName = "Real Madrid",
                formation = "4-3-3",
                coachName = "Carlo Ancelotti",
                coachCountryEmoji = "🇮🇹",
                starters = listOf(
                    MatchPlayer(
                        id = "h1",
                        name = "Thibaut Courtois",
                        jerseyNumber = "1",
                        position = "GK",
                        formationPlace = 1,
                        isStarter = true,
                        photoUrl = "https://example.org/courtois.png",
                        countryFlagEmoji = "🇧🇪"
                    ),
                    MatchPlayer(
                        id = "h2",
                        name = "Jude Bellingham",
                        jerseyNumber = "5",
                        position = "MID",
                        formationPlace = 8,
                        isStarter = true,
                        goals = 1,
                        photoUrl = "https://example.org/bellingham.png",
                        countryFlagEmoji = "🏴󠁧󠁢󠁥󠁮󠁧󠁿"
                    )
                ),
                subbedInPlayers = listOf(
                    MatchPlayer(
                        id = "h3",
                        name = "Brahim Diaz",
                        jerseyNumber = "21",
                        position = "MID",
                        isStarter = false,
                        subbedIn = true,
                        subMinute = "70'",
                        replacedPlayerName = "For Rodrygo",
                        photoUrl = "https://example.org/brahim.png",
                        countryFlagEmoji = "🇲🇦"
                    )
                ),
                benchPlayers = listOf(
                    MatchPlayer(
                        id = "h4",
                        name = "Luka Modric",
                        jerseyNumber = "10",
                        position = "MID",
                        isStarter = false,
                        photoUrl = "https://example.org/modric.png",
                        countryFlagEmoji = "🇭🇷"
                    )
                )
            ),
            awayLineup = TeamLineup(
                teamName = "Manchester City",
                formation = "4-2-3-1",
                coachName = "Pep Guardiola",
                coachCountryEmoji = "🇪🇸",
                starters = listOf(
                    MatchPlayer(
                        id = "a1",
                        name = "Ederson",
                        jerseyNumber = "31",
                        position = "GK",
                        formationPlace = 1,
                        isStarter = true,
                        photoUrl = "https://example.org/ederson.png",
                        countryFlagEmoji = "🇧🇷"
                    ),
                    MatchPlayer(
                        id = "a2",
                        name = "Erling Haaland",
                        jerseyNumber = "9",
                        position = "FWD",
                        formationPlace = 11,
                        isStarter = true,
                        goals = 1,
                        photoUrl = "https://example.org/haaland.png",
                        countryFlagEmoji = "🇳🇴"
                    )
                ),
                subbedInPlayers = listOf(
                    MatchPlayer(
                        id = "a3",
                        name = "Jeremy Doku",
                        jerseyNumber = "11",
                        position = "FWD",
                        isStarter = false,
                        subbedIn = true,
                        subMinute = "68'",
                        photoUrl = "https://example.org/doku.png",
                        countryFlagEmoji = "🇧🇪"
                    )
                ),
                benchPlayers = listOf(
                    MatchPlayer(
                        id = "a4",
                        name = "Stefan Ortega",
                        jerseyNumber = "18",
                        position = "GK",
                        isStarter = false,
                        photoUrl = "https://example.org/ortega.png",
                        countryFlagEmoji = "🇩🇪"
                    )
                )
            ),
            stats = listOf(
                MatchStatRow("Possession", "46%", "54%", 0.46f, 0.54f),
                MatchStatRow("Corners", "5", "8", 5f / 13f, 8f / 13f),
                MatchStatRow("Passes", "420", "560", 420f / 980f, 560f / 980f),
                MatchStatRow("Offsides", "3", "1", 0.75f, 0.25f)
            ),
            events = listOf(
                MatchTimelineEvent("55'", MatchEventType.GOAL, TeamSide.HOME, "Jude Bellingham", "Goal")
            ),
            liveCommentary = listOf("[78'] End-to-end tempo at the Bernabeu."),
            overallStandings = listOf(homeStanding, awayStanding),
            homeStandings = listOf(homeStanding, awayStanding),
            awayStandings = listOf(awayStanding, homeStanding),
            keyPlayers = listOf(
                KeyPlayerComparison(
                    category = "Attack",
                    homePlayer = KeyPlayerSpotlight("h2", "Jude Bellingham", "https://example.org/bellingham.png", goals = 12, assists = 5, appearances = 20, position = "MID"),
                    awayPlayer = KeyPlayerSpotlight("a2", "Erling Haaland", "https://example.org/haaland.png", goals = 18, assists = 3, appearances = 21, position = "FWD")
                )
            ),
            homeForm = TeamFormSummary(
                sampleSize = 5,
                recentMatches = listOf(RecentFormMatch("Getafe", null, "2-0", "W")),
                wins = 4,
                winPct = 80
            ),
            awayForm = TeamFormSummary(
                sampleSize = 5,
                recentMatches = listOf(RecentFormMatch("Arsenal", null, "1-1", "D")),
                wins = 3,
                winPct = 60
            ),
            headToHead = HeadToHeadSummary(homeWins = 4, draws = 3, awayWins = 3),
            venue = "Santiago Bernabeu",
            referee = "Daniele Orsato"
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

        composeRule.waitForIdle()
        val list = composeRule.onNodeWithTag("match_detail_list")

        // Default sub-pill (Details): Predictions, Match Info, Key Players, Form, Comparison
        list.performScrollToNode(hasTestTag("predictions_card"))
        composeRule.onNodeWithTag("predictions_card").assertIsDisplayed()
        composeRule.onNodeWithTag("predict_home_button").performClick()
        composeRule.waitForIdle()

        list.performScrollToNode(hasTestTag("match_info_card"))
        composeRule.onNodeWithTag("match_info_card").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("key_players_card"))
        composeRule.onNodeWithTag("key_players_card").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("recent_form_card"))
        composeRule.onNodeWithTag("recent_form_card").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("head_to_head_card"))
        composeRule.onNodeWithTag("head_to_head_card").assertIsDisplayed()

        // Tap Lineups sub-pill -> verifies pitch, coach, subbed in, bench, and Away team switch
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_lineups").performClick()
        composeRule.waitForIdle()

        list.performScrollToNode(hasTestTag("football_pitch_view"))
        composeRule.onNodeWithTag("football_pitch_view").assertIsDisplayed()
        composeRule.onNodeWithText("Coach: Carlo Ancelotti").performScrollTo().assertIsDisplayed()

        list.performScrollToNode(hasTestTag("subbed_in_header"))
        composeRule.onNodeWithTag("subbed_in_header").assertIsDisplayed()
        list.performScrollToNode(hasText("Brahim Diaz"))
        composeRule.onNodeWithText("Brahim Diaz").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("bench_header"))
        composeRule.onNodeWithTag("bench_header").assertIsDisplayed()
        list.performScrollToNode(hasText("Luka Modric"))
        composeRule.onNodeWithText("Luka Modric").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("football_pitch_view"))
        composeRule.onNodeWithTag("pitch_away_team_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Coach: Pep Guardiola").performScrollTo().assertIsDisplayed()
        list.performScrollToNode(hasText("Jeremy Doku"))
        composeRule.onNodeWithText("Jeremy Doku").assertIsDisplayed()
        list.performScrollToNode(hasText("Stefan Ortega"))
        composeRule.onNodeWithText("Stefan Ortega").assertIsDisplayed()

        // Tap Stats sub-pill -> verifies Possession, Corners, Passes, Offsides
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_stats").performScrollTo().performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("match_stats_section"))
        composeRule.onNodeWithTag("match_stats_section").assertIsDisplayed()
        composeRule.onNodeWithText("Possession").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Corners").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Passes").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Offsides").performScrollTo().assertIsDisplayed()

        // Tap Standings sub-pill -> verifies segment toggle and standings table
        list.performScrollToNode(hasTestTag("match_tabs_row"))
        composeRule.onNodeWithTag("match_tab_standings").performScrollTo().performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("standings_segment_toggle"))
        composeRule.onNodeWithTag("standings_segment_toggle").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("standings_table_card"))
        composeRule.onNodeWithTag("standings_table_card").assertIsDisplayed()

        // Tap Primary Watch & Notes tab -> verifies events and live subtitles / commentary
        list.performScrollToNode(hasTestTag("primary_tab_broadcasts"))
        composeRule.onNodeWithTag("primary_tab_broadcasts").performScrollTo().performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("match_commentary_section"))
        composeRule.onNodeWithTag("match_commentary_section").assertIsDisplayed()
        composeRule.onNodeWithText("[78'] End-to-end tempo at the Bernabeu.").performScrollTo().assertIsDisplayed()
    }
}
