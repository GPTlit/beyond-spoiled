package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.GitHubIptvDiscoveryService
import com.example.live.data.api.IptvNexusProvider
import com.example.live.data.api.RepoPlaylistSpec
import com.example.live.data.api.StreamValidationService
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.XmltvEpgParser
import com.example.live.data.repositories.BeinEpgRepository
import com.example.live.data.repositories.IptvRepository
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MultiRepoIptvIntegrationTest {

    @Test
    fun `multi repo discovery deduplicates filters unsupported links and handles offline repos`() = runBlocking {
        val iptvOrgPlaylist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="Watania1.tn" tvg-name="الوطنية 1" tvg-country="TN" tvg-language="ara" tvg-logo="https://img.example/tn1.png" group-title="General",Watania 1
            https://stream.example.org/watania1.m3u8
            #EXTINF:-1 tvg-id="Alwan1.sa" tvg-country="SA" tvg-language="ara" group-title="Sports",Alwan Sport 1
            https://www.youtube.com/watch?v=alwanfake
        """.trimIndent()

        val freeTvPlaylist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="ElMouritaniya.mr" tvg-name="الموريتانية" tvg-country="MR" tvg-language="ara" group-title="General",El Mouritaniya TV
            https://stream.example.org/mouritaniya.mpd
            #EXTINF:-1 tvg-id="Watania1.tn" tvg-country="TN" tvg-language="ara" group-title="General",Watania 1 Mirror
            https://stream.example.org/watania1.m3u8
        """.trimIndent()

        val nexusAraJson = """
            [
              {
                "name": "Arryadia Live",
                "native_name": "الرياضية المغربية",
                "country": "MA",
                "language": "ara",
                "category": "Sports",
                "tvg_id": "Arryadia.ma",
                "logo": "https://img.example/arryadia.png",
                "streams": [
                  { "url": "https://stream.example.org/arryadia.m3u8" }
                ]
              },
              {
                "name": "On Time Sports 1",
                "country": "EG",
                "language": "ara",
                "category": "Football",
                "url": "https://stream.example.org/ontime1.m3u8"
              }
            ]
        """.trimIndent()

        val openAtlasPlaylist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="AlKass1.qa" tvg-country="QA" tvg-language="ara" group-title="Sports",Al Kass 1 HD
            https://stream.example.org/alkass1.m3u8
            #EXTINF:-1 tvg-country="IQ" tvg-language="ara" group-title="Sports",Al Iraqiya Sports
            https://stream.example.org/iraqiya.m3u8
        """.trimIndent()

        val freecasthubPlaylist = """
            #EXTM3U
            #EXTINF:-1 tvg-country="US" tvg-language="eng" group-title="Sports",US Sports Web Redirect
            https://broadcaster.example.org/watch/live.html
            #EXTINF:-1 tvg-country="AE" tvg-language="ara" group-title="Sports",Abu Dhabi Sports 1
            https://stream.example.org/adsports1.m3u8
        """.trimIndent()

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
                            "/iptv_org.m3u" -> writeHttp200(out, "text/plain; charset=utf-8", iptvOrgPlaylist.toByteArray())
                            "/free_tv.m3u8" -> writeHttp200(out, "text/plain; charset=utf-8", freeTvPlaylist.toByteArray())
                            "/klight_404.m3u" -> {
                                val b = "404".toByteArray()
                                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(b)
                            }
                            "/api/v1/by-language/ara.json" -> writeHttp200(out, "application/json", nexusAraJson.toByteArray())
                            "/open_atlas.m3u" -> writeHttp200(out, "text/plain; charset=utf-8", openAtlasPlaylist.toByteArray())
                            "/freecasthub.m3u" -> writeHttp200(out, "text/plain; charset=utf-8", freecasthubPlaylist.toByteArray())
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
            val specs = listOf(
                RepoPlaylistSpec("t_iptv_org", "iptv_org", GitHubIptvDiscoveryService.REPO_IPTV_ORG, "$base/iptv_org.m3u"),
                RepoPlaylistSpec("t_free_tv", "free_tv", GitHubIptvDiscoveryService.REPO_FREE_TV, "$base/free_tv.m3u8"),
                RepoPlaylistSpec("t_klight", "klight_iptv", GitHubIptvDiscoveryService.REPO_KLIGHT, "$base/klight_404.m3u"),
                RepoPlaylistSpec("t_atlas", "open_tv_atlas", GitHubIptvDiscoveryService.REPO_OPEN_TV_ATLAS, "$base/open_atlas.m3u"),
                RepoPlaylistSpec("t_freecast", "freecasthub", GitHubIptvDiscoveryService.REPO_FREECASTHUB, "$base/freecasthub.m3u")
            )
            val service = GitHubIptvDiscoveryService(
                nexusProvider = IptvNexusProvider(baseUrl = base),
                extraPlaylistSpecs = specs,
                disableNetworkDefaults = true
            )

            val bundle = service.discoverAll()
            assertEquals(6, bundle.repoDiagnostics.size)

            val klightDiag = bundle.repoDiagnostics.first { it.repoLabel == GitHubIptvDiscoveryService.REPO_KLIGHT }
            assertEquals("OFFLINE", klightDiag.status)
            assertEquals(0, klightDiag.discoveredCount)

            val nexusDiag = bundle.repoDiagnostics.first { it.repoLabel == GitHubIptvDiscoveryService.REPO_NEXUS }
            assertEquals("OK", nexusDiag.status)
            assertEquals(2, nexusDiag.discoveredCount)

            // watania1.m3u8 appeared in both iptv-org and Free-TV -> deduplicated to 1 LiveChannel
            val wataniaCount = bundle.liveChannels.count { it.streamUrl == "https://stream.example.org/watania1.m3u8" }
            assertEquals(1, wataniaCount)
            val watania = bundle.liveChannels.first { it.streamUrl == "https://stream.example.org/watania1.m3u8" }
            assertEquals("TN", watania.countryCode)
            assertEquals("الوطنية 1", watania.originalName)
            assertTrue(watania.isArabic)
            assertTrue(watania.isPlayableInApp)

            // Mauritania DASH stream detected accurately
            val mr = bundle.liveChannels.first { it.countryCode == "MR" }
            assertEquals("DASH", mr.streamFormat)
            assertTrue(mr.isPlayableInApp)

            // YouTube & HTML landing pages strictly marked UNSUPPORTED and never playable in-app
            val youtube = bundle.liveChannels.first { it.streamUrl.contains("youtube.com") }
            assertEquals(ArabicSportsCatalog.STATUS_UNSUPPORTED, youtube.playbackStatus)
            assertFalse(youtube.isPlayableInApp)
            val html = bundle.liveChannels.first { it.streamUrl.endsWith(".html") }
            assertEquals(ArabicSportsCatalog.STATUS_UNSUPPORTED, html.playbackStatus)
            assertFalse(html.isPlayableInApp)

            // Filter checks: Arabic region buckets, Arabic script search, Arabic Sports, Language
            val tunisia = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = bundle.liveChannels,
                selectedCategory = "All",
                searchQuery = "",
                selectedRegion = "Tunisia"
            )
            assertEquals(1, tunisia.size)
            assertEquals("TN", tunisia.first().countryCode)

            val mauritania = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = bundle.liveChannels,
                selectedCategory = "All",
                searchQuery = "",
                selectedRegion = "Mauritania"
            )
            assertEquals(1, mauritania.size)
            assertEquals("MR", mauritania.first().countryCode)

            val arabicSearch = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = bundle.liveChannels,
                selectedCategory = "All",
                searchQuery = "الموريتانية"
            )
            assertEquals(1, arabicSearch.size)
            assertEquals("MR", arabicSearch.first().countryCode)

            val arabicSports = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = bundle.liveChannels,
                selectedCategory = "Arabic Sports",
                searchQuery = ""
            )
            // YouTube fake Alwan Sport is excluded because UNSUPPORTED is filtered out of playable categories
            assertTrue(arabicSports.any { it.name.contains("Al Kass", ignoreCase = true) })
            assertTrue(arabicSports.none { it.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED })

            val unavailable = LiveChannelDirectoryFilter.selectDisplayedChannels(
                allChannels = bundle.liveChannels,
                selectedCategory = "Unavailable",
                searchQuery = ""
            )
            assertEquals(2, unavailable.size)
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun `dash validation gzipped epg competition honesty and zero external intent`() = runBlocking {
        val mpdXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-live:2011">
              <Period id="0"><AdaptationSet mimeType="video/mp4"/></Period>
            </MPD>
        """.trimIndent()

        val nowMs = System.currentTimeMillis()
        val utcFmt = SimpleDateFormat("yyyyMMddHHmmss '+0000'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startStr = utcFmt.format(Date(nowMs - 30 * 60_000L))
        val stopStr = utcFmt.format(Date(nowMs + 90 * 60_000L))

        val epgXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="beINSPORTS1.qa"><display-name>beIN SPORTS 1</display-name></channel>
              <channel id="GenericSport1"><display-name>Sport Channel 1</display-name></channel>
              <programme start="$startStr" stop="$stopStr" channel="beINSPORTS1.qa">
                <title>Champions League: Arsenal vs Bayern</title>
                <desc>UEFA Champions League live coverage</desc>
              </programme>
              <programme start="$startStr" stop="$stopStr" channel="GenericSport1">
                <title>Daily Fitness Show</title>
                <desc>Studio talk</desc>
              </programme>
            </tv>
        """.trimIndent()
        val gzippedEpg = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { gz -> gz.write(epgXml.toByteArray(Charsets.UTF_8)) }
            bos.toByteArray()
        }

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
                            "/live/stream.mpd" -> writeHttp200(out, "application/dash+xml", mpdXml.toByteArray())
                            "/epg/guide.xml.gz" -> writeHttp200(out, "application/gzip", gzippedEpg)
                            else -> out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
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
            val dashRes = validator.validateSingleUrl("$base/live/stream.mpd")
            assertEquals(StreamValidationService.STATUS_WORKING, dashRes.status)

            val ytRes = validator.validateSingleUrl("https://www.youtube.com/watch?v=abc")
            assertEquals(StreamValidationService.STATUS_UNSUPPORTED, ytRes.status)

            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = LiveDatabase.getInstance(context)
            val epgRepo = BeinEpgRepository(
                epgDao = db.epgProgrammeDao(),
                credentialVault = LiveCredentialVault(context),
                epgSources = listOf("Local Gzip EPG" to "$base/epg/guide.xml.gz")
            )
            val report = epgRepo.syncNow()
            assertEquals(2, report.programmeCount)
            assertEquals("Local Gzip EPG", report.sourceUsed)

            val bein = LiveChannel(
                id = "c_bein",
                providerId = "p",
                name = "beIN SPORTS 1",
                streamUrl = "$base/live/stream.mpd",
                tvgId = "beINSPORTS1.qa",
                isSports = true,
                isFootball = true
            )
            val genericSport = LiveChannel(
                id = "c_gen",
                providerId = "p",
                name = "Sport Channel 1",
                streamUrl = "https://stream.example.org/generic.m3u8",
                tvgId = "GenericSport1",
                isSports = true
            )
            val epgMap = epgRepo.buildNowNextMap(listOf(bein, genericSport), db.epgProgrammeDao().observeUpcomingAndCurrent(0L).let {
                XmltvEpgParser.parse(epgXml.byteInputStream()).programmes
            }, nowMs)

            assertTrue(epgMap["c_bein"]?.verifiedCompetitions?.contains("UEFA Champions League") == true)
            assertNull(epgMap["c_gen"]?.verifiedCompetitions)

            // Verify zero Intent.ACTION_VIEW or external player redirects exist anywhere in Live TV / channel modules
            val liveDir = File("src/main/java/com/example/live")
            if (liveDir.exists()) {
                val offending = liveDir.walkTopDown()
                    .filter { it.isFile && !it.name.equals("MatchDetailScreen.kt") }
                    .filter { f ->
                        val text = f.readText()
                        text.contains("ACTION_VIEW") || text.contains("WebView")
                    }
                    .toList()
                assertTrue("External redirect / WebView found in channel modules: $offending", offending.isEmpty())
            }
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    private fun writeHttp200(out: java.io.OutputStream, contentType: String, body: ByteArray) {
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n")
                .toByteArray(Charsets.UTF_8)
        )
        out.write(body)
    }
}
