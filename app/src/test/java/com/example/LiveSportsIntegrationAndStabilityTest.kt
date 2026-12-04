package com.example

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.ExtendedLiveSportsProvider
import com.example.live.data.api.ImportedPriorityChannelsProvider
import com.example.live.data.api.LiveStreamResolveResult
import com.example.live.data.api.LiveStreamResolver
import com.example.live.data.api.ResolvedLivePlayback
import com.example.live.data.api.StreamValidationService
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.LiveProviderEntity
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.ProviderType
import com.example.live.data.models.TeamInfo
import com.example.live.data.parsers.XmltvEpgParser
import com.example.live.data.repositories.BroadcastMatchConfidence
import com.example.live.data.repositories.IptvRepository
import com.example.live.data.repositories.MatchChannelMatcher
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveSportsIntegrationAndStabilityTest {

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
    fun `extended 13 channels preserve exact urls names coexist with 1 to 12 and mbc3 stays non sports`() = runBlocking {
        val loaded = ExtendedLiveSportsProvider.loadChannels()
        assertEquals(13, loaded.size)

        val expectedUrlMap = mapOf(
            "beIN SPORTS EXTRA 1" to "https://max11.maxdatawordsonline.shop/adashnorm/ktivghupkmsh/index.html",
            "beIN SPORTS EXTRA 2" to "https://max11.maxdatawordsonline.shop/adashnorm/uzcuniiknmfc/index.html",
            "beIN SPORTS EXTRA 3" to "https://max11.maxdatawordsonline.shop/adashnorm/thpegnlkxtka/index.html",
            "beIN SPORTS EXTRA 4" to "https://max11.maxdatawords.shop/adashnorm/bfuqnkxeolva/index.html",
            "beIN SPORTS EXTRA 5" to "https://max11.maxdatawords.shop/adashnorm/omxpcerlfwzo/index.html",
            "beIN SPORTS EXTRA 6" to "https://max11.maxdatawordsonline.shop/adashnorm/czdkpfmhltdy/index.html",
            "beIN SPORTS EXTRA 7" to "https://max11.maxdatawordsonline.shop/adashnorm/hrvngvsjjhff/index.html",
            "beIN SPORTS EXTRA 8" to "https://max11.maxdatawords.shop/adashnorm/vxykkknymwab/index.html",
            "beIN SPORTS EXTRA 9" to "https://max11.maxdatawords.shop/adashnorm/haawgyonlgpx/index.html",
            "beIN SPORTS 8" to "https://aid8.aidatacenter.cyou/sd/qkznbxmwbwjz/index.html",
            "beIN SPORTS 9" to "https://max9.maxdataandroid.shop/malasp2/aflmsvizmrlb/index.html",
            "beIN MAX 1" to "https://max11.maxpcioscontent.shop/pages/tozqlxmphvos/index.html",
            "MBC 3 USA" to "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-3-usa/5d58265a862a476dc7f97694addb5ded/manifest/video/1080p2400kbps/video.m3u8"
        )
        assertEquals(expectedUrlMap, loaded.associate { it.name to it.streamUrl })

        val mbc3 = loaded.first { it.name == "MBC 3 USA" }
        assertEquals(
            "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-3-usa/5d58265a862a476dc7f97694addb5ded/manifest/audio1/192kbps/audio.m3u8",
            mbc3.audioStreamUrl
        )
        assertEquals("Kids", mbc3.category)
        assertFalse(mbc3.isSports)
        assertFalse(mbc3.isFootball)

        // All 13 endpoints are classified playable by ArabicSportsCatalog, while unknown third-party .html stays UNSUPPORTED
        loaded.forEach { ch ->
            val (fmt, status) = ArabicSportsCatalog.classifyStreamUrl(ch.streamUrl)
            assertEquals("HLS", fmt)
            assertEquals(ArabicSportsCatalog.STATUS_UNVERIFIED, status)
            assertTrue(ch.isPlayableInApp)
        }
        assertEquals(
            "UNSUPPORTED" to ArabicSportsCatalog.STATUS_UNSUPPORTED,
            ArabicSportsCatalog.classifyStreamUrl("https://unknown-third-party.example.org/page.html")
        )

        // Repository sync preserves 1-12 first, then 12 extended sports channels (ranks 13-24), then other existing sources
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
        db.providerDao().upsertProvider(
            LiveProviderEntity(
                id = "prov_existing_custom",
                name = "Existing Custom Provider",
                type = ProviderType.M3U_URL.name,
                url = "https://example.org/existing.m3u",
                isEnabled = true
            )
        )
        repo.syncImportedPriorityChannels(validateStreams = false).getOrThrow()
        repo.syncExtendedLiveChannels(validateStreams = false).getOrThrow()

        val active = repo.activeChannels.first()
        assertEquals(25, active.size)
        val displayed = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = active,
            selectedCategory = "All",
            searchQuery = ""
        )
        assertEquals("beIN SPORTS 1 HD", displayed[0].name)
        assertEquals("Falcone 1", displayed[11].name)
        assertEquals("beIN SPORTS EXTRA 1", displayed[12].name)
        assertEquals("beIN SPORTS 8", displayed[21].name)
        assertEquals("beIN SPORTS 9", displayed[22].name)
        assertEquals("beIN MAX 1", displayed[23].name)

        val kidsDisplayed = LiveChannelDirectoryFilter.selectDisplayedChannels(
            allChannels = active,
            selectedCategory = "Kids",
            searchQuery = ""
        )
        assertEquals(listOf("MBC 3 USA"), kidsDisplayed.map { it.name })
    }

    @Test
    fun `normalizeChannelKey distinguishes extra max and numbered bein channels cleanly and epg matching avoids mbc3`() {
        assertEquals("bein_sports_1", ArabicSportsCatalog.normalizeChannelKey("beIN SPORTS 1 HD"))
        assertEquals("bein_sports_8", ArabicSportsCatalog.normalizeChannelKey("beIN SPORTS 8", "beINSPORTS8.qa"))
        assertEquals("bein_sports_9", ArabicSportsCatalog.normalizeChannelKey("beIN SPORTS 9", "beINSPORTS9.qa"))
        assertEquals("bein_sports_extra_1", ArabicSportsCatalog.normalizeChannelKey("beIN SPORTS EXTRA 1", "beINSPORTSEXTRA1.qa"))
        assertEquals("bein_sports_extra_5", ArabicSportsCatalog.normalizeChannelKey("beIN Sports Xtra 5"))
        assertEquals("bein_sports_extra_9", ArabicSportsCatalog.normalizeChannelKey("بي إن سبورتس إكسترا 9"))
        assertEquals("bein_max_1", ArabicSportsCatalog.normalizeChannelKey("beIN MAX 1", "beINMAX1.qa"))
        assertEquals("bein_max_1", ArabicSportsCatalog.normalizeChannelKey("بي إن ماكس 1"))
        assertEquals("mbc_3", ArabicSportsCatalog.normalizeChannelKey("MBC 3 USA", "MBC3.us"))

        val imported = ImportedPriorityChannelsProvider.loadChannels(context)
        val extended = ExtendedLiveSportsProvider.loadChannels()
        val allChannels = imported + extended

        val kickoffMs = XmltvEpgParser.parseXmltvTimestamp("20261203200000 +0300")
        val uclMatch = FootballMatch(
            id = "fix_ucl_extra1",
            competitionId = 2,
            competitionName = "UEFA Champions League",
            competitionCategory = CompetitionCategory.CHAMPIONS_LEAGUE,
            homeTeam = TeamInfo(86, "Real Madrid"),
            awayTeam = TeamInfo(529, "Barcelona"),
            kickoffEpochSeconds = kickoffMs / 1000L,
            dateKey = "2026-12-03",
            status = MatchStatus.LIVE,
            statusShort = "LIVE"
        )

        val epgProgrammes = listOf(
            EpgProgrammeEntity(
                id = "epg_extra1",
                channelEpgId = "beINSPORTSEXTRA1.qa",
                channelDisplayName = "beIN SPORTS EXTRA 1",
                title = "Real Madrid vs Barcelona",
                description = "UEFA Champions League",
                category = "Sports",
                startEpochMs = kickoffMs,
                endEpochMs = kickoffMs + 120 * 60_000L,
                isFootballMatch = true
            ),
            EpgProgrammeEntity(
                id = "epg_max1",
                channelEpgId = "beINMAX1.qa",
                channelDisplayName = "beIN MAX 1",
                title = "Other Team A vs Other Team B",
                category = "Sports",
                startEpochMs = kickoffMs,
                endEpochMs = kickoffMs + 120 * 60_000L,
                isFootballMatch = true
            )
        )

        val matched = MatchChannelMatcher.matchChannelsForFixture(
            match = uclMatch,
            channels = allChannels,
            mappings = emptyList(),
            epgProgrammes = epgProgrammes,
            nowMs = kickoffMs
        )
        assertEquals(listOf("beIN SPORTS EXTRA 1"), matched.map { it.channel.name })
        assertEquals(BroadcastMatchConfidence.CONFIRMED_EPG, matched.first().confidence)
        assertTrue(matched.none { it.channel.name == "MBC 3 USA" })
        assertTrue(matched.none { it.channel.name == "beIN MAX 1" })
        assertTrue(matched.none { it.channel.name == "beIN SPORTS 1 HD" })
    }

    @Test
    fun `live stream resolver handles html-extension extm3u with js segments html wrappers split av and merging media source`() {
        val tsSeg = ByteArray(376).apply {
            this[0] = 0x47.toByte()
            this[188] = 0x47.toByte()
        }
        val audioSeg = ByteArray(376).apply {
            this[0] = 0x47.toByte()
            this[188] = 0x47.toByte()
        }
        val disguisedPlaylist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:10
            #EXTINF:10.0,
            chunk_001.js
        """.trimIndent()
        val encodedHlsB64 = Base64.encodeToString(
            "https://127.0.0.1/__PORT__/disguised/index.html".toByteArray(),
            Base64.NO_WRAP
        )
        lateinit var baseUrl: String

        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    val sock = server.accept()
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        val reqLine = reader.readLine().orEmpty()
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val path = reqLine.split(" ").getOrNull(1).orEmpty()
                        val out = s.getOutputStream()
                        when (path) {
                            "/disguised/index.html" -> {
                                val b = disguisedPlaylist.toByteArray()
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(b)
                            }
                            "/disguised/chunk_001.js" -> {
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/javascript\r\nContent-Length: ${tsSeg.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(tsSeg)
                            }
                            "/wrapper.html" -> {
                                val resolvedB64 = Base64.encodeToString(
                                    "$baseUrl/disguised/index.html".toByteArray(),
                                    Base64.NO_WRAP
                                )
                                val html = """
                                    <!doctype html><html><head><script>
                                    var target = atob("$resolvedB64");
                                    </script></head><body>Player</body></html>
                                """.trimIndent().toByteArray()
                                out.write("HTTP/1.1 200 OK\r\nSet-Cookie: edge_tok=abc123; Path=/\r\nContent-Type: text/html\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(html)
                            }
                            "/mbc/video.m3u8" -> {
                                val b = "#EXTM3U\n#EXTINF:6.0,\n/mbc/v0.ts\n".toByteArray()
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/x-mpegURL\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(b)
                            }
                            "/mbc/audio.m3u8" -> {
                                val b = "#EXTM3U\n#EXTINF:6.0,\n/mbc/a0.ts\n".toByteArray()
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/x-mpegURL\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(b)
                            }
                            "/mbc/v0.ts" -> {
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nContent-Length: ${tsSeg.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(tsSeg)
                            }
                            "/mbc/a0.ts" -> {
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: audio/mp2t\r\nContent-Length: ${audioSeg.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(audioSeg)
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
            baseUrl = "http://127.0.0.1:${server.localPort}"
            val resolver = LiveStreamResolver()

            // 1. Direct #EXTM3U served from .html with Content-Type: text/html and .js segments
            val directHls = resolver.resolve("$baseUrl/disguised/index.html")
            assertTrue(directHls is LiveStreamResolveResult.PlayableHls)
            directHls as LiveStreamResolveResult.PlayableHls
            assertTrue(directHls.hasDisguisedJsSegments)

            // Validate full chain through StreamValidationService (manifest -> .js MPEG-TS bytes)
            val validator = StreamValidationService()
            val directVal = validator.validateSingleUrl("$baseUrl/disguised/index.html")
            assertEquals(StreamValidationService.STATUS_WORKING, directVal.status)

            // 2. HTML wrapper extracting atob(...) encoded stream + propagating Referer/Origin/Cookie
            val wrapperRes = resolver.resolve("$baseUrl/wrapper.html")
            assertTrue(wrapperRes is LiveStreamResolveResult.PlayableHls)
            wrapperRes as LiveStreamResolveResult.PlayableHls
            assertEquals("$baseUrl/disguised/index.html", wrapperRes.manifestUrl)
            assertEquals("$baseUrl/wrapper.html", wrapperRes.referer)
            assertEquals(baseUrl, wrapperRes.origin)
            assertTrue(wrapperRes.headers["Cookie"]?.contains("edge_tok=abc123") == true)

            // 3. Split audio/video HLS resolution + Media3 MergingMediaSource instantiation
            val split = resolver.resolveForPlayback(
                streamUrl = "$baseUrl/mbc/video.m3u8",
                audioStreamUrl = "$baseUrl/mbc/audio.m3u8"
            )
            assertTrue(split is ResolvedLivePlayback.SplitHlsAudioVideo)
            split as ResolvedLivePlayback.SplitHlsAudioVideo

            val dsFactory = DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory())
            val hlsFactory = HlsMediaSource.Factory(dsFactory).setAllowChunklessPreparation(false)
            val videoSource = hlsFactory.createMediaSource(
                MediaItem.Builder().setUri(Uri.parse(split.video.manifestUrl)).setMimeType(MimeTypes.APPLICATION_M3U8).build()
            )
            val audioSource = hlsFactory.createMediaSource(
                MediaItem.Builder().setUri(Uri.parse(split.audio.manifestUrl)).setMimeType(MimeTypes.APPLICATION_M3U8).build()
            )
            val merged = MergingMediaSource(true, true, videoSource, audioSource)
            assertNotNull(merged)

            val splitVal = validator.validateSingleUrl(
                streamUrl = "$baseUrl/mbc/video.m3u8",
                audioStreamUrl = "$baseUrl/mbc/audio.m3u8"
            )
            assertEquals(StreamValidationService.STATUS_WORKING, splitVal.status)

            // 4. 404 & YouTube handling
            assertTrue(resolver.resolve("$baseUrl/missing") is LiveStreamResolveResult.Unavailable)
            assertTrue(resolver.resolve("https://www.youtube.com/watch?v=test") is LiveStreamResolveResult.Unsupported)
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun `live and movie player screens enforce keep screen on bounded buffer behind live window and single exoplayer`() {
        val livePlayerFile = File("src/main/java/com/example/live/player/LiveTvPlayerScreen.kt")
        val moviePlayerFile = File("src/main/java/com/example/ui/player/VideoPlayerScreen.kt")
        assertTrue(livePlayerFile.exists())
        assertTrue(moviePlayerFile.exists())

        val liveSrc = livePlayerFile.readText()
        val movieSrc = moviePlayerFile.readText()

        assertTrue(liveSrc.contains("FLAG_KEEP_SCREEN_ON"))
        assertTrue(movieSrc.contains("FLAG_KEEP_SCREEN_ON"))
        assertTrue(liveSrc.contains("ERROR_CODE_BEHIND_LIVE_WINDOW"))
        assertTrue(movieSrc.contains("ERROR_CODE_BEHIND_LIVE_WINDOW"))
        assertTrue(liveSrc.contains("setTargetBufferBytes"))
        assertTrue(movieSrc.contains("setTargetBufferBytes"))
        assertTrue(liveSrc.contains("MergingMediaSource"))
        assertTrue(liveSrc.contains("HlsMediaSource.Factory"))
        assertFalse(liveSrc.contains("remember(channel.id, activeStreamUrl, retryToken)"))
    }
}
