package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.LivescoreFootballProvider
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.SupabaseConfig
import com.example.live.data.database.XtreamCredentials
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchDateFilter
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import com.example.live.data.repositories.BeinEpgRepository
import com.example.live.data.repositories.FootballRepository
import com.example.live.data.repositories.IptvRepository
import com.example.live.data.repositories.MatchChannelMatcher
import kotlinx.coroutines.flow.first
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SupabaseHybridArchitectureTest {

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
    fun `priority broadcasters non-sports networks and competition-specific matching rank correctly`() {
        val priorityNames = listOf(
            "beIN SPORTS 1 HD",
            "beIN SPORTS 8",
            "beIN SPORTS 9",
            "beIN SPORTS EXTRA 1",
            "beIN SPORTS EXTRA 9",
            "beIN MAX 1",
            "beIN SPORTS NEWS",
            "Thamanya 1",
            "Thmanyah Sports 3",
            "ASO Sport",
            "Falcone 1",
            "MBC 3",
            "MBC 3 USA"
        )
        val supabaseRemoteNames = listOf(
            "SSC 1 HD",
            "SuperSport Premier League",
            "ESPN Africa",
            "Al Kass 1 HD",
            "Abu Dhabi Sports 1",
            "Dubai Sports 1",
            "Alwan Al Arabiya",
            "MBC 1",
            "MBC 2",
            "MBC Action",
            "MBC Max",
            "MBC Drama",
            "NBC News Now",
            "Al Jazeera Arabic",
            "BBC News",
            "CNN International",
            "CNBC Arabia",
            "CBC Drama",
            "National Geographic Abu Dhabi"
        )

        fun buildTestChannel(id: String, name: String): LiveChannel {
            val upper = name.uppercase(Locale.US)
            val isSport = upper.contains("SPORT") || upper.contains("BEIN") ||
                upper.contains("THAMANYA") || upper.contains("THMANYAH") ||
                upper.contains("SSC") || upper.contains("KASS") ||
                upper.contains("ASO") || upper.contains("FALCONE") ||
                upper.contains("ESPN")
            val isFoot = upper.contains("BEIN") || upper.contains("THAMANYA") ||
                upper.contains("THMANYAH") || upper.contains("SSC") ||
                upper.contains("SUPERSPORT") || upper.contains("ESPN") ||
                upper.contains("ASO") || upper.contains("FALCONE")
            return LiveChannel(
                id = id,
                providerId = "prov_test",
                name = name,
                streamUrl = "https://cdn.broadcaster.example/$id/live.m3u8",
                category = when {
                    isFoot -> "Football"
                    isSport -> "Sports"
                    upper.contains("MBC 3") -> "Kids"
                    else -> "Entertainment"
                },
                isSports = isSport,
                isFootball = isFoot
            )
        }

        val priorityChannels = priorityNames.mapIndexed { idx, name -> buildTestChannel("ch_p_$idx", name) }
        val supabaseRemoteChannels = supabaseRemoteNames.mapIndexed { idx, name -> buildTestChannel("ch_sb_$idx", name) }

        priorityChannels.forEach { ch ->
            assertTrue("Expected Beyond priority broadcaster: ${ch.name}", ArabicSportsCatalog.isPriorityBroadcaster(ch))
        }
        supabaseRemoteChannels.forEach { ch ->
            assertFalse("Expected Supabase remote broadcaster: ${ch.name}", ArabicSportsCatalog.isPriorityBroadcaster(ch))
        }

        val allChannels = priorityChannels + supabaseRemoteChannels

        // Add 500 filler non-priority channels and verify filterForLocalPriorityCatalog keeps priority locally and routes bulk/non-priority to Supabase
        val bulkChannels = allChannels + (1..500).map { i ->
            LiveChannel(
                id = "ch_bulk_$i",
                providerId = "prov_test",
                name = "Regional Local Access $i",
                streamUrl = "https://cdn.other.example/$i.m3u8",
                category = "General"
            )
        }
        val localBounded = ArabicSportsCatalog.filterForLocalPriorityCatalog(bulkChannels, maxLocalChannels = 100)
        assertTrue(localBounded.size <= 100)
        assertTrue(priorityNames.all { pname -> localBounded.any { it.name == pname } })
        assertTrue(supabaseRemoteNames.none { rname -> localBounded.any { it.name == rname } })

        // Competition-specific channel matching checks
        val eplMatch = FootballMatch(
            id = "lsf_eng.1_101",
            competitionId = 39,
            competitionName = "English Premier League",
            competitionCategory = CompetitionCategory.PREMIER_LEAGUE,
            homeTeam = TeamInfo(1, "Arsenal"),
            awayTeam = TeamInfo(2, "Liverpool"),
            kickoffEpochSeconds = 1_765_000_000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "LIVE"
        )
        val eplEpg = listOf(
            EpgProgrammeEntity(
                id = "epg_epl_bein1",
                channelEpgId = "beINSPORTS1.qa",
                channelDisplayName = "beIN SPORTS 1 HD",
                title = "Premier League: Arsenal vs Liverpool",
                category = "Sports",
                startEpochMs = eplMatch.kickoffEpochSeconds * 1000L,
                endEpochMs = (eplMatch.kickoffEpochSeconds + 7200L) * 1000L,
                isFootballMatch = true
            )
        )
        val eplMatched = MatchChannelMatcher.matchChannelsForFixture(
            match = eplMatch,
            channels = allChannels,
            mappings = emptyList(),
            epgProgrammes = eplEpg,
            nowMs = eplMatch.kickoffEpochSeconds * 1000L
        )
        assertTrue(eplMatched.isNotEmpty())
        assertTrue(eplMatched.first().channel.name.contains("beIN SPORTS", ignoreCase = true))

        val splMatch = FootballMatch(
            id = "lsf_sau.1_202",
            competitionId = 307,
            competitionName = "Saudi Pro League",
            competitionCategory = CompetitionCategory.SAUDI_PRO_LEAGUE,
            homeTeam = TeamInfo(10, "Al-Hilal"),
            awayTeam = TeamInfo(11, "Al-Nassr"),
            kickoffEpochSeconds = 1_765_000_000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "LIVE"
        )
        val splMatched = MatchChannelMatcher.matchChannelsForFixture(splMatch, allChannels, emptyList())
        assertTrue(splMatched.isEmpty())

        val cafMatch = FootballMatch(
            id = "lsf_caf_303",
            competitionId = 501,
            competitionName = "CAF Champions League",
            competitionCategory = CompetitionCategory.OTHER,
            homeTeam = TeamInfo(20, "Mamelodi Sundowns"),
            awayTeam = TeamInfo(21, "Al Ahly"),
            kickoffEpochSeconds = 1_765_000_000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "LIVE"
        )
        val cafMatched = MatchChannelMatcher.matchChannelsForFixture(cafMatch, allChannels, emptyList())
        assertTrue(cafMatched.isEmpty())
    }

    @Test
    fun `hybrid supabase iptv football and local encrypted xtream vault integrate end to end`() = runBlocking {
        val requestLog = ConcurrentHashMap<String, AtomicInteger>()
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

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
                        var contentLength = 0
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                            }
                        }
                        val bodyChars = if (contentLength > 0) {
                            CharArray(contentLength).also { buf ->
                                var read = 0
                                while (read < contentLength) {
                                    val r = reader.read(buf, read, contentLength - read)
                                    if (r <= 0) break
                                    read += r
                                }
                            }.concatToString()
                        } else ""

                        val pathAndQuery = reqLine.split(" ").getOrNull(1).orEmpty()
                        val path = pathAndQuery.substringBefore('?')
                        requestLog.computeIfAbsent(path) { AtomicInteger(0) }.incrementAndGet()

                        val json = when {
                            path == "/rest/v1/rpc/search_iptv_channels" -> {
                                when {
                                    bodyChars.contains("\"p_only_priority\":true") -> """
                                        [
                                          {
                                            "id": "sb_bein_1",
                                            "name": "beIN SPORTS 1",
                                            "stream_url": "https://direct-provider.example.com/bein1/master.m3u8",
                                            "category": "Football",
                                            "country_code": "QA",
                                            "country_name": "Qatar",
                                            "language_code": "ara",
                                            "language_name": "Arabic",
                                            "stream_format": "HLS",
                                            "source_repo": "Supabase Priority",
                                            "playback_status": "WORKING",
                                            "is_arabic": true,
                                            "tvg_id": "beINSPORTS1.qa",
                                            "is_sports": true,
                                            "is_football": true,
                                            "now_playing_title": "Premier League Live: Arsenal vs Chelsea",
                                            "next_up_title": "UCL Review",
                                            "total_matches": 2
                                          },
                                          {
                                            "id": "sb_mbc_1",
                                            "name": "MBC 1",
                                            "stream_url": "https://direct-provider.example.com/mbc1/master.m3u8",
                                            "category": "Entertainment",
                                            "country_code": "SA",
                                            "country_name": "Saudi Arabia",
                                            "language_code": "ara",
                                            "language_name": "Arabic",
                                            "stream_format": "HLS",
                                            "source_repo": "Supabase Priority",
                                            "playback_status": "WORKING",
                                            "is_arabic": true,
                                            "is_sports": false,
                                            "is_football": false,
                                            "total_matches": 2
                                          }
                                        ]
                                    """.trimIndent()
                                    bodyChars.contains("\"p_query\":\"kbs\"") || bodyChars.contains("\"p_query\":\"KBS\"") -> """
                                        [
                                          {
                                            "id": "sb_remote_9991",
                                            "name": "KBS World Asia",
                                            "stream_url": "https://direct-provider.example.com/kbs/live.m3u8",
                                            "category": "Entertainment",
                                            "country_code": "KR",
                                            "country_name": "South Korea",
                                            "language_code": "eng",
                                            "language_name": "English",
                                            "stream_format": "HLS",
                                            "source_repo": "iptv-org",
                                            "playback_status": "WORKING",
                                            "is_arabic": false,
                                            "is_sports": false,
                                            "is_football": false,
                                            "total_matches": 1
                                          }
                                        ]
                                    """.trimIndent()
                                    else -> """
                                        [
                                          {
                                            "id": "sb_remote_1001",
                                            "name": "Overflow Public TV 1001",
                                            "stream_url": "https://direct-provider.example.com/overflow1001.m3u8",
                                            "category": "News",
                                            "stream_format": "HLS",
                                            "source_repo": "iptv-org",
                                            "playback_status": "WORKING",
                                            "total_matches": 24000
                                          }
                                        ]
                                    """.trimIndent()
                                }
                            }
                            path == "/rest/v1/rpc/get_iptv_directory_stats" -> """
                                [{"total_active":24300,"priority_count":300,"remote_overflow_count":24000,"working_count":18500,"last_updated_at":"2026-12-03T05:00:00Z"}]
                            """.trimIndent()
                            path == "/rest/v1/football_sync_meta" -> """
                                [{"id":"soccer","source_name":"livescoreFootball","last_successful_sync_at":"2026-12-03T05:00:00Z","competitions_count":10,"active_club_competitions":10,"active_international_competitions":0,"matches_count":42}]
                            """.trimIndent()
                            path == "/rest/v1/football_leagues" -> """
                                [{"slug":"eng.1","league_id":"39","name":"English Premier League","abbreviation":"EPL","country":"England","kind":"club","season_year":2026,"active":true,"last_synced_at":"2026-12-03T05:00:00Z"}]
                            """.trimIndent()
                            path == "/rest/v1/football_fixtures" -> """
                                [
                                  {
                                    "id":"lsf_eng.1_777",
                                    "date_key":"$todayKey",
                                    "league_slug":"eng.1",
                                    "competition_id":39,
                                    "competition_name":"English Premier League",
                                    "competition_country":"England",
                                    "competition_category":"PREMIER_LEAGUE",
                                    "home_team_id":359,
                                    "home_team_name":"Arsenal",
                                    "away_team_id":363,
                                    "away_team_name":"Chelsea",
                                    "kickoff_epoch_seconds":1765010000,
                                    "status":"LIVE",
                                    "status_short":"62'",
                                    "elapsed_minutes":62,
                                    "home_score":2,
                                    "away_score":1
                                  }
                                ]
                            """.trimIndent()
                            path == "/rest/v1/football_standings" -> """
                                [{"league_slug":"eng.1","last_synced_at":"2026-12-03T05:00:00Z","raw_json":{"entries":[{"team":{"id":"359","displayName":"Arsenal"},"stats":{"rank":1,"gamesPlayed":12,"wins":9,"ties":2,"losses":1,"pointsFor":28,"pointsAgainst":9,"pointDifferential":19,"points":29}}]}}]
                            """.trimIndent()
                            path == "/rest/v1/football_match_details" -> """
                                [
                                  {
                                    "match_id":"lsf_eng.1_777",
                                    "league_slug":"eng.1",
                                    "last_synced_at":"2026-12-03T05:00:00Z",
                                    "summary_json":{"gameInfo":{"venue":{"fullName":"Emirates Stadium"},"attendance":60200},"rosters":[{"homeAway":"home","formation":"4-3-3","team":{"id":"359","displayName":"Arsenal"},"roster":[{"starter":true,"formationPlace":1,"jersey":"22","position":{"abbreviation":"GK"},"athlete":{"id":"1","displayName":"David Raya"}}]}]},
                                    "plays_json":{"plays":[]}
                                  }
                                ]
                            """.trimIndent()
                            path == "/functions/v1/get-match-detail" -> """
                                {
                                  "detail":{
                                    "match_id":"lsf_eng.1_777",
                                    "last_synced_at":"2026-12-03T05:00:00Z",
                                    "summary_json":{"gameInfo":{"venue":{"fullName":"Emirates Stadium"},"attendance":60200},"rosters":[{"homeAway":"home","formation":"4-3-3","team":{"id":"359","displayName":"Arsenal"},"roster":[{"starter":true,"formationPlace":1,"jersey":"22","position":{"abbreviation":"GK"},"athlete":{"id":"1","displayName":"David Raya"}}]}]},
                                    "plays_json":{"plays":[]}
                                  }
                                }
                            """.trimIndent()
                            path == "/rest/v1/football_clubs" -> """
                                [{"club_key":"eng.1_359","club_detail_json":{"club":{"id":"359","name":"Arsenal"},"coach":[{"firstName":"Mikel","lastName":"Arteta"}],"roster":[]}}]
                            """.trimIndent()
                            else -> "[]"
                        }

                        val bytes = json.toByteArray(Charsets.UTF_8)
                        val out = s.getOutputStream()
                        out.write(
                            (
                                "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: application/json\r\n" +
                                    "Content-Length: ${bytes.size}\r\n" +
                                    "Connection: close\r\n\r\n"
                                ).toByteArray(Charsets.UTF_8)
                        )
                        out.write(bytes)
                        out.flush()
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val supabaseClient = SupabaseRestClient(
                configProvider = { SupabaseConfig(url = baseUrl, anonKey = "test-anon-key") },
                client = httpClient
            )

            // 1. Personal Xtream credentials remain strictly encrypted on-device
            vault.saveXtreamCredentials(
                "prov_xt_private",
                XtreamCredentials("https://my-private-xtream.example", "alice", "s3cr3tPass!")
            )
            val decrypted = vault.getXtreamCredentials("prov_xt_private")
            assertEquals("alice", decrypted?.username)
            assertEquals("s3cr3tPass!", decrypted?.password)

            // 2. IptvRepository syncs ONLY priority channels locally + loads 24k overflow on demand
            val iptvRepo = IptvRepository(
                context = context,
                providerDao = db.providerDao(),
                channelDao = db.channelDao(),
                mappingDao = db.mappingDao(),
                credentialVault = vault,
                unifiedChannelDao = db.unifiedChannelDao(),
                channelSourceDao = db.channelSourceDao(),
                diagnosticDao = db.repoSyncDiagnosticDao(),
                supabaseClient = supabaseClient,
                epgDao = db.epgProgrammeDao(),
                httpClient = httpClient
            )
            val syncCount = iptvRepo.syncCuratedArabicAndSportsRepos(forceRefresh = true).getOrThrow()
            assertEquals(2, syncCount)

            val localChannels = iptvRepo.activeChannels.first()
            assertEquals(2, localChannels.size)
            assertTrue(localChannels.any { it.name == "beIN SPORTS 1" })
            assertTrue(localChannels.any { it.name == "MBC 1" })

            // Playback stream URL points DIRECTLY to broadcaster, never proxied through Supabase
            val beinDirectUrl = localChannels.first { it.name == "beIN SPORTS 1" }.streamUrl
            assertFalse(beinDirectUrl.contains(baseUrl))
            assertEquals("https://direct-provider.example.com/bein1/master.m3u8", beinDirectUrl)

            // Server Now/Next EPG metadata preserved cleanly without device XMLTV scrape
            val beinEpg = iptvRepo.serverEpgMap.value["sb_bein_1"]
            assertEquals("Premier League Live: Arsenal vs Chelsea", beinEpg?.nowPlaying?.title)

            val stats = iptvRepo.directoryStats.value
            assertEquals(24300, stats?.totalActive)
            assertEquals(24000, stats?.remoteOverflowCount)

            // Search remote ~24k overflow catalog cleanly
            val kbsPage = iptvRepo.fetchRemoteDirectoryPage(query = "kbs", excludePriority = false).getOrThrow()
            assertEquals(1, kbsPage.channels.size)
            assertEquals("KBS World Asia", kbsPage.channels.first().channel.name)

            // BeinEpgRepository uses fresh cached hybrid schedule when already populated
            val nowMs = System.currentTimeMillis()
            db.epgProgrammeDao().insertAll(
                (1..40).map { idx ->
                    com.example.live.data.database.EpgProgrammeEntity(
                        id = "epg_seed_$idx",
                        channelEpgId = "sb_bein_$idx",
                        channelDisplayName = "beIN SPORTS $idx",
                        title = "Matchday Live #$idx",
                        startEpochMs = nowMs - 1_800_000L,
                        endEpochMs = nowMs + 1_800_000L,
                        isFootballMatch = true
                    )
                }
            )
            vault.setLastEpgSyncMs(nowMs)
            val epgRepo = BeinEpgRepository(
                epgDao = db.epgProgrammeDao(),
                credentialVault = vault,
                epgSources = emptyList(),
                isHybridActive = { true }
            )
            val skipReport = epgRepo.refreshIfStale()
            assertEquals("Supabase & XMLTV schedule cache", skipReport.sourceUsed)

            // Client-side validation loop is skipped when Supabase health worker is active
            val probed = iptvRepo.validateSportsAndHighlightedSources(force = true, maxToProbe = 20)
            assertTrue(probed.isEmpty())

            // 3. FootballRepository routes fixtures, live scores, standings, details & clubs via Supabase
            val footballRepo = FootballRepository(
                fixtureDao = db.fixtureDao(),
                footballCacheDao = db.footballCacheDao(),
                credentialVault = vault,
                provider = LivescoreFootballProvider(httpClient, baseUrl = "$baseUrl/unused_upstream"),
                supabaseClient = supabaseClient
            )
            footballRepo.refreshFixturesForDate(MatchDateFilter.TODAY, forceRefresh = true)
            footballRepo.refreshLiveFixtures(forceRefresh = true)

            val todayMatches = footballRepo.observeFixtures(MatchDateFilter.TODAY).first()
            assertEquals(1, todayMatches.size)
            assertEquals("Arsenal", todayMatches.first().homeTeam.name)
            assertEquals(2, todayMatches.first().homeScore)

            val detail = footballRepo.fetchMatchDetails(todayMatches.first(), forceRefresh = true).getOrNull()
            assertNotNull(detail)
            assertEquals("Emirates Stadium", detail?.venue)
            assertEquals("Mikel Arteta", detail?.homeLineup?.coachName)

            val comp = footballRepo.fetchCompetitionOverview(CompetitionCategory.PREMIER_LEAGUE)
            assertEquals(1, comp.standings.size)
            assertEquals("Arsenal", comp.standings.first().teamName)

            val club = footballRepo.fetchClubOverview(CompetitionCategory.PREMIER_LEAGUE, 359, "Arsenal", null)
            assertEquals("Mikel Arteta", club.coachName)

            // Ensure upstream direct fallback was NEVER called while Supabase served everything
            assertFalse(requestLog.keys.any { it.startsWith("/unused_upstream") })
            assertTrue((requestLog["/rest/v1/football_fixtures"]?.get() ?: 0) >= 2)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }
}
