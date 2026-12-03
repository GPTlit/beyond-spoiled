package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.StreamValidationService
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.LiveProviderEntity
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.ProviderType
import com.example.live.data.parsers.XmltvEpgParser
import com.example.live.data.repositories.BeinEpgRepository
import com.example.live.data.repositories.IptvRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IptvUnifiedValidationEpgTest {

    @Test
    fun `xmltv parser parses channels programmes and timezones and repository builds now next map`() {
        val nowMs = XmltvEpgParser.parseXmltvTimestamp("20261201183000 +0300")
        assertTrue(nowMs > 0L)

        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="beINSPORTS1.qa">
                <display-name>beIN SPORTS 1</display-name>
              </channel>
              <channel id="beINSPORTSNEWS.qa">
                <display-name>beIN SPORTS NEWS</display-name>
              </channel>
              <programme start="20261201180000 +0300" stop="20261201200000 +0300" channel="beINSPORTS1.qa">
                <title>Real Madrid vs Barcelona</title>
                <desc>La Liga Live Match</desc>
                <category>Sports</category>
              </programme>
              <programme start="20261201200000 +0300" stop="20261201210000 +0300" channel="beINSPORTS1.qa">
                <title>Post Match Studio</title>
              </programme>
            </tv>
        """.trimIndent()

        val parsed = XmltvEpgParser.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        assertEquals(2, parsed.channels.size)
        assertEquals(2, parsed.programmes.size)
        assertTrue(parsed.programmes[0].isFootballMatch)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LiveDatabase.getInstance(context)
        val epgRepo = BeinEpgRepository(db.epgProgrammeDao(), LiveCredentialVault(context))

        val ch = LiveChannel(
            id = "ch_bein_1",
            providerId = "prov_test",
            name = "beIN Sports 1 HD Arabic",
            streamUrl = "https://example.org/bein1.m3u8",
            category = "Football",
            tvgId = "beINSPORTS1.qa",
            isSports = true,
            isFootball = true
        )
        val map = epgRepo.buildNowNextMap(listOf(ch), parsed.programmes, nowMs)
        val nowNext = map["ch_bein_1"]
        assertNotNull(nowNext)
        assertEquals("Real Madrid vs Barcelona", nowNext?.nowPlaying?.title)
        assertEquals("Post Match Studio", nowNext?.nextUp?.title)
        val progress = nowNext!!.progressFraction(nowMs)
        assertEquals(0.25f, progress, 0.02f)
    }

    @Test
    fun `stream validation service validates hls mpeg ts rejects html 200 and rejects 404`() {
        val tsSegment = ByteArray(376).apply {
            this[0] = 0x47.toByte()
            this[188] = 0x47.toByte()
        }
        val masterM3u8 = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1200000\n/variant.m3u8\n"
        val variantM3u8 = "#EXTM3U\n#EXTINF:6.0,\n/seg0.ts\n"
        val htmlPage = "<!doctype html><html><head><title>Login</title></head><body>Not a stream</body></html>"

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
                            "/html" -> {
                                val body = htmlPage.toByteArray(Charsets.UTF_8)
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(body)
                            }
                            "/missing" -> {
                                val body = "Not Found".toByteArray(Charsets.UTF_8)
                                out.write("HTTP/1.1 404 Not Found\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(body)
                            }
                            "/master.m3u8" -> {
                                val body = masterM3u8.toByteArray(Charsets.UTF_8)
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(body)
                            }
                            "/variant.m3u8" -> {
                                val body = variantM3u8.toByteArray(Charsets.UTF_8)
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(body)
                            }
                            "/seg0.ts" -> {
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nContent-Length: ${tsSegment.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(tsSegment)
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

            val htmlRes = validator.validateSingleUrl("$base/html")
            assertEquals(StreamValidationService.STATUS_UNAVAILABLE, htmlRes.status)

            val missingRes = validator.validateSingleUrl("$base/missing")
            assertEquals(StreamValidationService.STATUS_UNAVAILABLE, missingRes.status)
            assertTrue(missingRes.failureReason?.contains("404") == true)

            val hlsRes = validator.validateSingleUrl("$base/master.m3u8")
            assertEquals(StreamValidationService.STATUS_WORKING, hlsRes.status)
            assertTrue(hlsRes.latencyMs > 0L)
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun `arabic sports catalog failover and deprecated gist cleanup work reliably`() = runBlocking {
        assertTrue(ArabicSportsCatalog.MAURITANIA_ELIGIBILITY_NOTE.contains("Mauritania"))
        val official = ArabicSportsCatalog.buildOfficialGuideChannels()
        assertEquals(10, official.size)
        assertTrue(official.first().name.contains("NEWS"))
        assertTrue(official.all { it.streamUrl.startsWith("official://https://") })

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LiveDatabase.getInstance(context)
        val repo = IptvRepository(
            context = context,
            providerDao = db.providerDao(),
            channelDao = db.channelDao(),
            mappingDao = db.mappingDao(),
            credentialVault = LiveCredentialVault(context)
        )

        // Seed deprecated gist row and verify purge removes it completely
        db.providerDao().upsertProvider(
            LiveProviderEntity(
                id = "prov_featured_bein_gist",
                name = "Old Gist",
                type = ProviderType.M3U_URL.name,
                url = "https://example.org/old.m3u8"
            )
        )
        repo.purgeDeprecatedGistData()
        assertEquals(null, db.providerDao().getProvider("prov_featured_bein_gist"))

        // Seed mirrors for beIN SPORTS 1 -> verify failover picks WORKING over UNVERIFIED and skips UNAVAILABLE & OFFICIAL_LINK
        val canonical = ArabicSportsCatalog.normalizeChannelKey("beIN SPORTS 1 HD")
        db.channelSourceDao().upsertSources(
            listOf(
                ChannelSourceEntity(
                    sourceId = "s_official",
                    canonicalChannelId = canonical,
                    channelName = "beIN SPORTS 1",
                    streamUrl = "official://https://connect.bein.com/",
                    sourceRepo = "Official",
                    sourceType = "OFFICIAL_LINK",
                    validationStatus = StreamValidationService.STATUS_WORKING
                ),
                ChannelSourceEntity(
                    sourceId = "s_dead",
                    canonicalChannelId = canonical,
                    channelName = "beIN SPORTS 1",
                    streamUrl = "https://cdn.example.org/dead.m3u8",
                    sourceRepo = "iptv-org",
                    sourceType = "HLS",
                    validationStatus = StreamValidationService.STATUS_UNAVAILABLE
                ),
                ChannelSourceEntity(
                    sourceId = "s_unverified",
                    canonicalChannelId = canonical,
                    channelName = "beIN SPORTS 1",
                    streamUrl = "https://cdn.example.org/backup.m3u8",
                    sourceRepo = "AdeelWajid",
                    sourceType = "HLS",
                    validationStatus = StreamValidationService.STATUS_UNVERIFIED
                ),
                ChannelSourceEntity(
                    sourceId = "s_working",
                    canonicalChannelId = canonical,
                    channelName = "beIN SPORTS 1",
                    streamUrl = "https://cdn.example.org/healthy.m3u8",
                    sourceRepo = "iptv-org",
                    sourceType = "HLS",
                    validationStatus = StreamValidationService.STATUS_WORKING,
                    latencyMs = 45L
                )
            )
        )

        val ch = LiveChannel(
            id = "ch_test",
            providerId = "prov",
            name = "beIN SPORTS 1",
            streamUrl = "https://cdn.example.org/failed_primary.m3u8",
            category = "Football"
        )
        val failover = repo.getFailoverSource(ch, ch.streamUrl)
        assertNotNull(failover)
        assertEquals("https://cdn.example.org/healthy.m3u8", failover?.streamUrl)

        // Ensure no gist class or URL remains anywhere in app/src/main
        val mainDir = File("src/main")
        if (mainDir.exists()) {
            val hits = mainDir.walkTopDown()
                .filter { it.isFile }
                .filter { f ->
                    val txt = f.readText()
                    txt.contains("regragi-younes") || txt.contains("FeaturedSportsGistProvider")
                }
                .toList()
            assertTrue("Deprecated gist references found in: $hits", hits.isEmpty())
        }
        assertFalse(ch.streamUrl.startsWith("official://"))
    }
}
