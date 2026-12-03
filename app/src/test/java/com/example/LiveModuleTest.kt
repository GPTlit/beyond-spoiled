package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.parsers.M3uParser
import com.example.live.data.repositories.MatchChannelMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveModuleTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `m3u parser extracts extinf attributes vlc headers pipe headers and sports flags`() {
        val samplePlaylist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="ssc1.sa" tvg-logo="https://example.org/ssc.png" group-title="Saudi Sports",SSC Sport 1 HD
            #EXTVLCOPT:http-user-agent=CustomUA/2.0
            #EXTVLCOPT:http-referrer=https://broadcaster.example/
            https://stream.example.org/live/ssc1.m3u8|Origin=https://origin.example
            #EXTINF:-1 group-title="News",World News 24
            https://stream.example.org/news/live.m3u8
        """.trimIndent()

        val channels = M3uParser.parseText(samplePlaylist, providerId = "prov_test")
        assertEquals(2, channels.size)

        val ssc = channels[0]
        assertEquals("SSC Sport 1 HD", ssc.name)
        assertEquals("ssc1.sa", ssc.tvgId)
        assertEquals("Saudi Sports", ssc.category)
        assertEquals("CustomUA/2.0", ssc.userAgent)
        assertEquals("https://broadcaster.example/", ssc.referer)
        assertEquals("https://origin.example", ssc.headers["Origin"])
        assertEquals("https://stream.example.org/live/ssc1.m3u8", ssc.streamUrl)
        assertTrue(ssc.isSports)

        val news = channels[1]
        assertFalse(news.isSports)
        assertFalse(news.isFootball)
    }

    @Test
    fun `competition category classifies saudi pro league epl la liga ucl and detects saudi clubs`() {
        assertEquals(
            CompetitionCategory.SAUDI_PRO_LEAGUE,
            CompetitionCategory.fromLeague(307, "Pro League", "Saudi Arabia")
        )
        assertEquals(
            CompetitionCategory.PREMIER_LEAGUE,
            CompetitionCategory.fromLeague(39, "Premier League", "England")
        )
        assertEquals(
            CompetitionCategory.LA_LIGA,
            CompetitionCategory.fromLeague(140, "La Liga", "Spain")
        )
        assertEquals(
            CompetitionCategory.CHAMPIONS_LEAGUE,
            CompetitionCategory.fromLeague(2, "UEFA Champions League", "World")
        )

        val saudiFriendly = FootballMatch(
            id = "fix_999",
            competitionId = 667,
            competitionName = "Club Friendly",
            competitionCategory = CompetitionCategory.OTHER,
            homeTeam = TeamInfo(1, "Al-Nassr"),
            awayTeam = TeamInfo(2, "Al-Hilal"),
            kickoffEpochSeconds = 1760000000L,
            dateKey = "2026-10-09",
            status = MatchStatus.UPCOMING,
            statusShort = "NS"
        )
        assertTrue(saudiFriendly.involvesSaudiClub)
    }

    @Test
    fun `match channel matcher prioritizes manual assignment and never returns unrelated channels`() {
        val match = FootballMatch(
            id = "fix_spl_1",
            competitionId = 307,
            competitionName = "Saudi Pro League",
            competitionCategory = CompetitionCategory.SAUDI_PRO_LEAGUE,
            homeTeam = TeamInfo(10, "Al-Nassr"),
            awayTeam = TeamInfo(20, "Al-Ittihad"),
            kickoffEpochSeconds = 1760000000L,
            dateKey = "2026-10-09",
            status = MatchStatus.LIVE,
            statusShort = "1H",
            elapsedMinutes = 32,
            homeScore = 2,
            awayScore = 1
        )

        val channels = listOf(
            LiveChannel(
                id = "ch_news",
                providerId = "p1",
                name = "Documentary HD",
                streamUrl = "https://example.org/doc.m3u8",
                category = "Documentary",
                isSports = false,
                isFootball = false
            ),
            LiveChannel(
                id = "ch_ssc",
                providerId = "p1",
                name = "SSC 1 HD",
                streamUrl = "https://example.org/ssc1.m3u8",
                category = "Sports",
                isSports = true,
                isFootball = true
            ),
            LiveChannel(
                id = "ch_custom",
                providerId = "p1",
                name = "Arena Backup Feed",
                streamUrl = "https://example.org/arena.m3u8",
                category = "General",
                isSports = false,
                isFootball = false
            )
        )

        // Unrelated channels only -> zero match false positives
        val unrelatedOnly = MatchChannelMatcher.matchChannelsForFixture(match, listOf(channels[0]), emptyList())
        assertTrue(unrelatedOnly.isEmpty())

        // Auto-match + Manual match-level mapping override priority
        val manualMapping = ChannelMapping(
            id = "map_1",
            channelId = "ch_custom",
            matchId = "fix_spl_1"
        )
        val matched = MatchChannelMatcher.matchChannelsForFixture(match, channels, listOf(manualMapping))
        assertEquals(2, matched.size)
        assertEquals("ch_custom", matched[0].channel.id)
        assertTrue(matched[0].isManualMapping)
        assertEquals("ch_ssc", matched[1].channel.id)
        assertFalse(matched[1].isManualMapping)
    }

    @Test
    fun `livescore football provider parses saudi pro league live scores crests and kickoff timestamps`() {
        val sampleJson = """
            {
              "league": {"id": "307", "name": "Saudi Pro League", "slug": "ksa.1"},
              "events": [{
                "id": "701234",
                "date": "2026-11-30T17:00:00Z",
                "status": {
                  "state": "in",
                  "shortDetail": "64'",
                  "detail": "64'",
                  "displayClock": "64'",
                  "clock": 3840,
                  "completed": false
                },
                "venue": {"fullName": "Al-Awwal Park"},
                "competitors": [
                  {
                    "homeAway": "home",
                    "score": "2",
                    "team": {
                      "id": "8123",
                      "displayName": "Al Nassr",
                      "logo": "https://example.org/alnassr.png"
                    }
                  },
                  {
                    "homeAway": "away",
                    "score": "1",
                    "team": {
                      "id": "8124",
                      "displayName": "Al Hilal",
                      "logo": "https://example.org/alhilal.png"
                    }
                  }
                ]
              }]
            }
        """.trimIndent()

        val matches = com.example.live.data.api.LivescoreFootballProvider().parseScoreboardJson(
            rawJson = sampleJson,
            leagueSlug = "ksa.1"
        )
        assertEquals(1, matches.size)
        val match = matches[0]
        assertEquals("lsf_ksa.1_701234", match.id)
        assertEquals("Al Nassr", match.homeTeam.name)
        assertEquals("Al Hilal", match.awayTeam.name)
        assertEquals(2, match.homeScore)
        assertEquals(1, match.awayScore)
        assertEquals(MatchStatus.LIVE, match.status)
        assertEquals(64, match.elapsedMinutes)
        assertTrue(match.involvesSaudiClub)
        assertEquals("Al-Awwal Park", match.venueName)
        assertTrue(match.kickoffEpochSeconds > 0L)
    }

    @Test
    fun `tapping middle LIVE nav opens Live Hub with researching state, hides settings button, and opens filter sheet`() {
        composeTestRule.onNodeWithTag("nav_live").performClick()
        composeTestRule.onNodeWithTag("live_hub_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_search_field").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_filter_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_two_step_switcher").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_tab_live_matches").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_tab_all_channels").assertIsDisplayed()

        // Settings gear and visible LIVE TV header pill removed from Live Hub top bar
        composeTestRule.onNodeWithTag("live_settings_button").assertDoesNotExist()
        composeTestRule.onNodeWithText("LIVE TV").assertDoesNotExist()
        composeTestRule.onNodeWithText("No Fixtures Available", ignoreCase = true).assertDoesNotExist()

        // Continuous fixtures section is rendered without old date/toggle clutter
        composeTestRule.onNodeWithTag("football_matches_section").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_only_toggle").assertDoesNotExist()
        composeTestRule.onNodeWithTag("date_filter_today").assertDoesNotExist()
        composeTestRule.onNodeWithTag("schedule_day_strip").assertDoesNotExist()

        // Live Channels tab hides inline category, region, and language button rows from main screen
        composeTestRule.onNodeWithTag("live_tab_all_channels").performClick()
        composeTestRule.onNodeWithTag("channel_category_all").assertDoesNotExist()
        composeTestRule.onNodeWithTag("channel_category_working").assertDoesNotExist()
        composeTestRule.onNodeWithTag("region_filter_tunisia").assertDoesNotExist()
        composeTestRule.onNodeWithTag("language_filter_arabic").assertDoesNotExist()

        // Tap search filter button -> opens Live Now, Sports, Categories & Features, Region, and Languages inside filter sheet
        composeTestRule.onNodeWithTag("live_filter_button").performClick()
        composeTestRule.onNodeWithTag("live_filter_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("filter_live_only").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Arabic Sports").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("International Sports").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Working").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Favorites").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Recent").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Tunisia").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Mauritania").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Morocco").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Algeria").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Arabic").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("English").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("French").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Spanish").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_filter_reset").performClick()
        composeTestRule.onNodeWithTag("live_filter_apply").performClick()
    }

    @Test
    fun `match countdown formatter computes minutes hours and days accurately`() {
        val nowSec = 1_760_000_000L
        val nowMs = nowSec * 1000L
        assertEquals("In 45 min", com.example.live.ui.components.formatMatchCountdownLabel(nowSec + 45 * 60L, MatchStatus.UPCOMING, nowMs))
        assertEquals("In 3h 15m", com.example.live.ui.components.formatMatchCountdownLabel(nowSec + (3 * 3600L) + (15 * 60L), MatchStatus.UPCOMING, nowMs))
        assertEquals("In 2 days", com.example.live.ui.components.formatMatchCountdownLabel(nowSec + 50 * 3600L, MatchStatus.UPCOMING, nowMs))
    }

    @Test
    fun `livescore football summary parser extracts pitch starters subbed in bench stats commentary and standings`() {
        val sampleMatch = FootballMatch(
            id = "lsf_eng.1_701234",
            competitionId = 39,
            competitionName = "Premier League",
            competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
            homeTeam = TeamInfo(101, "Arsenal"),
            awayTeam = TeamInfo(102, "Chelsea"),
            kickoffEpochSeconds = 1760000000L,
            dateKey = "2026-11-30",
            status = MatchStatus.LIVE,
            statusShort = "65'",
            elapsedMinutes = 65,
            homeScore = 2,
            awayScore = 1,
            leagueSlug = "eng.1"
        )

        val summaryJson = """
            {
              "gameInfo": {
                "venue": {"fullName": "Emirates Stadium"},
                "attendance": 60250,
                "officials": [{"displayName": "Michael Oliver"}]
              },
              "rosters": [
                {
                  "homeAway": "home",
                  "formation": "4-3-3",
                  "coach": {"displayName": "Mikel Arteta"},
                  "team": {"id": "101", "displayName": "Arsenal"},
                  "roster": [
                    {
                      "starter": true,
                      "formationPlace": 1,
                      "jersey": "22",
                      "position": {"abbreviation": "GK"},
                      "athlete": {
                        "id": "h1",
                        "displayName": "David Raya",
                        "citizenship": "Spain",
                        "headshot": {"href": "https://cdn.worldcup26.ir/players/h1.png"}
                      }
                    },
                    {
                      "starter": true,
                      "formationPlace": 9,
                      "jersey": "7",
                      "subbedOut": true,
                      "position": {"abbreviation": "FWD"},
                      "athlete": {"id": "h2", "displayName": "Bukayo Saka", "citizenship": "England"}
                    },
                    {
                      "starter": false,
                      "subbedIn": true,
                      "jersey": "19",
                      "position": {"abbreviation": "FWD"},
                      "athlete": {"id": "h3", "displayName": "Leandro Trossard", "citizenship": "Belgium"}
                    },
                    {
                      "starter": false,
                      "subbedIn": false,
                      "jersey": "20",
                      "position": {"abbreviation": "MID"},
                      "athlete": {"id": "h4", "displayName": "Jorginho", "citizenship": "Italy"}
                    }
                  ]
                },
                {
                  "homeAway": "away",
                  "formation": "4-2-3-1",
                  "coach": {"displayName": "Enzo Maresca", "citizenship": "Italy"},
                  "team": {"id": "102", "displayName": "Chelsea"},
                  "roster": [
                    {
                      "starter": true,
                      "formationPlace": 1,
                      "jersey": "1",
                      "position": {"abbreviation": "GK"},
                      "athlete": {"id": "a1", "displayName": "Robert Sanchez", "citizenship": "Spain"}
                    }
                  ]
                }
              ],
              "boxscore": {
                "teams": [
                  {
                    "team": {"id": "101"},
                    "statistics": [
                      {"name": "possessionPct", "displayValue": "58%"},
                      {"name": "wonCorners", "displayValue": "7"},
                      {"name": "totalPasses", "displayValue": "512"},
                      {"name": "passPct", "displayValue": "89%"},
                      {"name": "offsides", "displayValue": "2"}
                    ]
                  },
                  {
                    "team": {"id": "102"},
                    "statistics": [
                      {"name": "possessionPct", "displayValue": "42%"},
                      {"name": "wonCorners", "displayValue": "3"},
                      {"name": "totalPasses", "displayValue": "371"},
                      {"name": "passPct", "displayValue": "83%"},
                      {"name": "offsides", "displayValue": "4"}
                    ]
                  }
                ],
                "form": [
                  {
                    "team": {"id": "101"},
                    "events": [
                      {"homeAway": "home", "homeTeamScore": "2", "awayTeamScore": "0", "gameResult": "W", "opponent": {"displayName": "Everton"}}
                    ]
                  },
                  {
                    "team": {"id": "102"},
                    "events": [
                      {"homeAway": "away", "homeTeamScore": "1", "awayTeamScore": "1", "gameResult": "D", "opponent": {"displayName": "Fulham"}}
                    ]
                  }
                ]
              },
              "headToHeadGames": [
                {
                  "events": [
                    {"homeTeam": {"id": "101"}, "homeTeamScore": "3", "awayTeamScore": "1"}
                  ]
                }
              ],
              "keyEvents": [
                {
                  "type": {"text": "Goal"},
                  "scoringPlay": true,
                  "clock": {"displayValue": "24'"},
                  "team": {"id": "101"},
                  "text": "Bukayo Saka scores right corner"
                }
              ],
              "commentary": [
                {
                  "time": {"displayValue": "65'"},
                  "text": "Arsenal control midfield possession."
                }
              ]
            }
        """.trimIndent()

        val playsJson = """
            {
              "plays": [
                {
                  "id": "play_sub_1",
                  "type": "substitution",
                  "typeText": "Substitution",
                  "clock": {"displayValue": "62'"},
                  "team": {"side": "unknown", "name": ""},
                  "text": "Substitution, Arsenal. Leandro Trossard replaces Bukayo Saka.",
                  "scoringPlay": false,
                  "yellowCard": false,
                  "redCard": false
                }
              ]
            }
        """.trimIndent()

        val standingsJson = """
            {
              "entries": [
                {
                  "team": {"id": "101", "displayName": "Arsenal"},
                  "stats": {
                    "rank": 1,
                    "gamesPlayed": 14,
                    "wins": 10,
                    "ties": 4,
                    "losses": 0,
                    "pointsFor": 30,
                    "pointsAgainst": 11,
                    "pointDifferential": 19,
                    "points": 34
                  }
                }
              ]
            }
        """.trimIndent()

        val provider = com.example.live.data.api.LivescoreFootballProvider()
        val standings = provider.parseStandingsJson(standingsJson).rows
        val plays = provider.parsePlaysJson(playsJson)
        val bundle = provider.parseMatchDetailJson(
            summaryJson = summaryJson,
            match = sampleMatch,
            plays = plays,
            standingsRows = standings
        )

        assertEquals("Mikel Arteta", bundle.homeLineup?.coachName)
        assertEquals("Enzo Maresca", bundle.awayLineup?.coachName)
        assertEquals("🇮🇹", bundle.awayLineup?.coachCountryEmoji)
        assertEquals("4-3-3", bundle.homeLineup?.formation)
        assertEquals(2, bundle.homeLineup?.starters?.size)
        assertEquals("https://cdn.worldcup26.ir/players/h1.png", bundle.homeLineup?.starters?.first()?.photoUrl)
        assertEquals("🇪🇸", bundle.homeLineup?.starters?.first()?.countryFlagEmoji)
        assertEquals(1, bundle.homeLineup?.subbedInPlayers?.size)
        assertEquals("Leandro Trossard", bundle.homeLineup?.subbedInPlayers?.first()?.name)
        assertEquals("62'", bundle.homeLineup?.subbedInPlayers?.first()?.subMinute)
        assertEquals("Bukayo Saka", bundle.homeLineup?.subbedInPlayers?.first()?.replacedPlayerName)
        assertEquals(1, bundle.homeLineup?.benchPlayers?.size)
        assertEquals("Jorginho", bundle.homeLineup?.benchPlayers?.first()?.name)

        assertEquals("Emirates Stadium", bundle.venue)
        assertEquals("Michael Oliver", bundle.referee)
        assertEquals("60,250", bundle.attendance)

        val statMap = bundle.stats.associateBy { it.label }
        assertEquals("58%", statMap["Possession"]?.homeValue)
        assertEquals("7", statMap["Corners"]?.homeValue)
        assertEquals("512", statMap["Passes"]?.homeValue)
        assertEquals("4", statMap["Offsides"]?.awayValue)
        assertTrue(bundle.events.isNotEmpty())
        assertEquals(1, bundle.liveCommentary.size)
        assertEquals(1, bundle.overallStandings.size)
        assertEquals("Arsenal", bundle.overallStandings.first().teamName)
        assertEquals(34, bundle.overallStandings.first().points)
        assertEquals(1, bundle.homeForm?.wins)
        assertEquals(1, bundle.headToHead?.homeWins)
    }

    @Test
    fun `public iptv org provider joins channels streams and logos filtering nsfw and keeping headers`() {
        val provider = com.example.live.data.api.PublicIptvOrgProvider()
        val channelsJson = """
            [
              {"id": "SSC1.sa", "name": "SSC Sports 1", "country": "SA", "is_nsfw": false, "categories": ["sports"]},
              {"id": "Adult.xx", "name": "Adult Stream", "country": "US", "is_nsfw": true, "categories": ["xxx"]}
            ]
        """.trimIndent()
        val logosJson = """
            [
              {"channel": "SSC1.sa", "url": "https://example.org/ssc1.png", "in_use": true}
            ]
        """.trimIndent()
        val streamsJson = """
            [
              {"channel": "SSC1.sa", "url": "https://cdn.example.org/ssc1.m3u8", "user_agent": "BeyondPlayer/1.0", "referrer": "https://sports.example.org/"},
              {"channel": "Adult.xx", "url": "https://cdn.example.org/adult.m3u8"}
            ]
        """.trimIndent()

        val channelsMap = provider.parseChannelsStream(channelsJson.byteInputStream())
        val logosMap = provider.parseLogosStream(logosJson.byteInputStream())
        val streams = provider.parseStreamsJsonStream(streamsJson.byteInputStream())

        val joined = provider.joinPublicDirectory(channelsMap, logosMap, streams)
        assertEquals(1, joined.size)
        val ch = joined[0]
        assertEquals("SSC Sports 1", ch.name)
        assertEquals("https://example.org/ssc1.png", ch.logoUrl)
        assertEquals("BeyondPlayer/1.0", ch.userAgent)
        assertEquals("https://sports.example.org/", ch.headers["Referer"] ?: ch.referer)
        assertTrue(ch.isSports)
    }

    @Test
    fun `arabic sports catalog normalizes channel keys and sorts official bein news and arabic sports first`() {
        val sampleM3u = """
            #EXTM3U
            #EXTINF:-1,World News 24
            https://example.org/news.m3u8
            #EXTINF:-1,beINSports-fr1
            https://example.org/beinfr1.m3u8
            #EXTINF:-1,beIN SPORTS 1 HD Arabic
            https://example.org/beinar1.m3u8
            #EXTINF:-1,Al Kass 1 HD
            https://example.org/alkass1.m3u8
            #EXTINF:-1,Abu Dhabi Sports 1
            https://example.org/ads1.m3u8
        """.trimIndent()

        val parsed = M3uParser.parseText(
            sampleM3u,
            providerId = com.example.live.data.api.GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID
        )
        assertEquals(5, parsed.size)
        val beinAr = parsed.first { it.name == "beIN SPORTS 1 HD Arabic" }
        assertTrue(beinAr.isSports)
        assertTrue(beinAr.isFootball)
        assertEquals("bein_sports_1", com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey(beinAr.name))
        assertEquals("alkass_1", com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey("Al Kass 1 HD"))
        assertEquals("ad_sports_1", com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey("Abu Dhabi Sports 1"))

        val sorted = com.example.live.data.api.ArabicSportsCatalog.sortHighlightedChannels(parsed)
        assertEquals("beIN SPORTS 1 HD Arabic", sorted.first().name)
        assertTrue(com.example.live.data.api.ArabicSportsCatalog.isArabicBeinChannel(beinAr))
        assertFalse(com.example.live.data.api.ArabicSportsCatalog.isArabicBeinChannel(parsed.first { it.name == "World News 24" }))
    }

    @Test
    fun `competition category fromSlug resolves livescoreFootball slugs accurately`() {
        assertEquals(CompetitionCategory.PREMIER_LEAGUE, CompetitionCategory.fromSlug("eng.1"))
        assertEquals(CompetitionCategory.LA_LIGA, CompetitionCategory.fromSlug("esp.1"))
        assertEquals(CompetitionCategory.SAUDI_PRO_LEAGUE, CompetitionCategory.fromSlug("ksa.1"))
        assertEquals(CompetitionCategory.BUNDESLIGA, CompetitionCategory.fromSlug("ger.1"))
        assertEquals(CompetitionCategory.SERIE_A, CompetitionCategory.fromSlug("ita.1"))
        assertEquals(CompetitionCategory.LIGUE_1, CompetitionCategory.fromSlug("fra.1"))
    }
}
