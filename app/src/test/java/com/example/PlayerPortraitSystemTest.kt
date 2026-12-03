package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.PlayerPortraitEntity
import com.example.live.portraits.ApiFootballPortraitSource
import com.example.live.portraits.EspnAthletePortraitSource
import com.example.live.portraits.FootballApiNetPortraitSource
import com.example.live.portraits.PlayerIdentityMatcher
import com.example.live.portraits.PlayerLookupQuery
import com.example.live.portraits.PlayerPortraitCache
import com.example.live.portraits.PlayerPortraitRepository
import com.example.live.portraits.PortraitProviderId
import com.example.live.portraits.PortraitStatus
import com.example.live.portraits.ProviderCandidate
import com.example.live.portraits.SportmonksPortraitSource
import com.example.live.portraits.TheSportsDbPortraitSource
import com.example.live.portraits.WikimediaWikidataPortraitSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerPortraitSystemTest {

    private lateinit var context: Context
    private lateinit var db: LiveDatabase
    private lateinit var vault: LiveCredentialVault
    private lateinit var httpClient: OkHttpClient
    private lateinit var pngBytes: ByteArray

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, LiveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = LiveCredentialVault(context)
        httpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        pngBytes = createRichTestPngBytes()
    }

    @After
    fun tearDown() {
        db.close()
        File(context.filesDir, "player_portraits").deleteRecursively()
    }

    private fun createRichTestPngBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        for (y in 0 until 96 step 8) {
            for (x in 0 until 96 step 8) {
                paint.color = android.graphics.Color.rgb((x * 3) % 255, (y * 3) % 255, ((x + y) * 2) % 255)
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + 8).toFloat(), (y + 8).toFloat(), paint)
            }
        }
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bmp.recycle()
        val bytes = baos.toByteArray()
        assertTrue("Generated test PNG must be >= 64 bytes", bytes.size >= 64)
        return bytes
    }

    @Test
    fun `identity matcher normalizes diacritics aliases rejects wrong sport dob and placeholders`() {
        assertEquals("vinicius junior", PlayerIdentityMatcher.normalizeAlias(PlayerIdentityMatcher.normalizeName("Vinícius Jr")))
        assertEquals("kylian mbappe", PlayerIdentityMatcher.normalizeName("Kylian Mbappé"))

        val viniciusQuery = PlayerLookupQuery(
            internalPlayerId = "vini",
            displayName = "Vinícius Júnior",
            dateOfBirth = "2000-07-12",
            nationality = "Brazil",
            clubName = "Real Madrid"
        )
        val exactMatch = ProviderCandidate(
            provider = PortraitProviderId.ESPN,
            providerPlayerId = "229900",
            fullName = "Vinicius Jr",
            sport = "Soccer",
            dateOfBirth = "2000-07-12",
            nationality = "Brazil",
            clubName = "Real Madrid",
            imageUrl = "https://cdn.example.org/vini.png"
        )
        assertTrue(PlayerIdentityMatcher.scoreCandidate(viniciusQuery, exactMatch) >= 50)
        assertNotNull(PlayerIdentityMatcher.selectBestCandidate(viniciusQuery, listOf(exactMatch)))

        val basketballWrongSport = exactMatch.copy(sport = "Basketball")
        assertTrue(PlayerIdentityMatcher.scoreCandidate(viniciusQuery, basketballWrongSport) < 0)

        val wrongDob = exactMatch.copy(dateOfBirth = "1992-01-01")
        assertTrue(PlayerIdentityMatcher.scoreCandidate(viniciusQuery, wrongDob) < 0)

        val svgUrl = exactMatch.copy(imageUrl = "https://cdn.example.org/vini.svg")
        assertTrue(PlayerIdentityMatcher.scoreCandidate(viniciusQuery, svgUrl) < 0)

        val nonFree = exactMatch.copy(isFreeLicense = false)
        assertTrue(PlayerIdentityMatcher.scoreCandidate(viniciusQuery, nonFree) < 0)
    }

    @Test
    fun `provider parsers decode espn apifootball sportmonks thesportsdb footballapinet and wikidata json`() {
        val espn = EspnAthletePortraitSource(httpClient)
        val espnParsed = espn.parseSearchJson(
            """
            {
              "items": [{
                "id": "239914",
                "displayName": "Kylian Mbappé",
                "sport": "soccer",
                "citizenship": "France",
                "dateOfBirth": "1998-12-20",
                "headshot": {"href": "https://a.espncdn.com/i/headshots/soccer/players/full/239914.png"},
                "teamRelationships": [{"core": {"displayName": "Real Madrid"}}]
              }]
            }
            """.trimIndent()
        )
        assertEquals(1, espnParsed.size)
        assertEquals("Kylian Mbappé", espnParsed[0].fullName)
        assertEquals("Real Madrid", espnParsed[0].clubName)

        val apiFb = ApiFootballPortraitSource(httpClient)
        val apiFbParsed = apiFb.parseProfilesJson(
            """
            {
              "response": [{
                "player": {
                  "id": 1100,
                  "name": "Erling Haaland",
                  "nationality": "Norway",
                  "birth": {"date": "2000-07-21"},
                  "photo": "https://media.api-sports.io/football/players/1100.png"
                },
                "statistics": [{"team": {"name": "Manchester City"}, "games": {"position": "Attacker"}}]
              }]
            }
            """.trimIndent()
        )
        assertEquals(1, apiFbParsed.size)
        assertEquals("Erling Haaland", apiFbParsed[0].fullName)
        assertEquals("https://media.api-sports.io/football/players/1100.png", apiFbParsed[0].imageUrl)

        val sportmonks = SportmonksPortraitSource(httpClient)
        val smParsed = sportmonks.parsePlayersJson(
            """
            {
              "data": [{
                "id": 999,
                "display_name": "Mohamed Salah",
                "date_of_birth": "1992-06-15",
                "image_path": "https://cdn.sportmonks.com/images/soccer/players/999.png",
                "nationality": {"name": "Egypt"},
                "teams": [{"team": {"name": "Liverpool"}}]
              }]
            }
            """.trimIndent()
        )
        assertEquals(1, smParsed.size)
        assertEquals("Egypt", smParsed[0].nationality)

        val tsdb = TheSportsDbPortraitSource(httpClient)
        val tsdbParsed = tsdb.parseSearchPlayersJson(
            """
            {
              "player": [{
                "idPlayer": "34146370",
                "strPlayer": "Jude Bellingham",
                "strSport": "Soccer",
                "dateBorn": "2003-06-29",
                "strNationality": "England",
                "strTeam": "Real Madrid",
                "strCutout": "https://www.thesportsdb.com/images/media/player/cutout/jb5.png",
                "strThumb": "https://www.thesportsdb.com/images/media/player/thumb/jb5.jpg"
              }]
            }
            """.trimIndent()
        )
        assertEquals(1, tsdbParsed.size)
        assertTrue(tsdbParsed[0].imageUrl!!.contains("cutout"))

        val fanet = FootballApiNetPortraitSource(httpClient)
        val b64Payload = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
        val fanetParsed = fanet.parseEnvelopeJson(
            """
            {
              "players": [{
                "id": "fan1",
                "name": "Lamine Yamal",
                "club": "Barcelona",
                "image": "$b64Payload"
              }]
            }
            """.trimIndent()
        )
        assertEquals(1, fanetParsed.size)
        assertNotNull(fanetParsed[0].base64ImageData)

        val wiki = WikimediaWikidataPortraitSource(httpClient)
        val entities = wiki.parseWikidataEntities(
            """
            {
              "entities": {
                "Q11571": {
                  "labels": {"en": {"value": "Cristiano Ronaldo"}},
                  "claims": {
                    "P31": [{"mainsnak": {"datavalue": {"value": {"id": "Q5"}}}}],
                    "P106": [{"mainsnak": {"datavalue": {"value": {"id": "Q937857"}}}}],
                    "P18": [{"mainsnak": {"datavalue": {"value": "Cristiano_Ronaldo_2023.jpg"}}}],
                    "P569": [{"mainsnak": {"datavalue": {"value": {"time": "+1985-02-05T00:00:00Z"}}}}]
                  }
                },
                "Q999999": {
                  "labels": {"en": {"value": "Some Fictional Character"}},
                  "claims": {
                    "P31": [{"mainsnak": {"datavalue": {"value": {"id": "Q95074"}}}}],
                    "P18": [{"mainsnak": {"datavalue": {"value": "Fictional.jpg"}}}]
                  }
                }
              }
            }
            """.trimIndent()
        )
        assertEquals(1, entities.size)
        assertEquals("Cristiano Ronaldo", entities[0].label)
        assertEquals("1985-02-05", entities[0].dob)

        val commonsFree = wiki.parseCommonsImageInfo(
            """
            {
              "query": {
                "pages": {
                  "123": {
                    "imageinfo": [{
                      "url": "https://upload.wikimedia.org/cr7.jpg",
                      "thumburl": "https://upload.wikimedia.org/thumb/cr7.jpg",
                      "mime": "image/jpeg",
                      "extmetadata": {
                        "LicenseShortName": {"value": "CC BY-SA 4.0"},
                        "Artist": {"value": "<a>SoccerPhotographer</a>"}
                      }
                    }]
                  }
                }
              }
            }
            """.trimIndent()
        )
        assertNotNull(commonsFree)
        assertTrue(commonsFree!!.isFreeLicense)
        assertEquals("SoccerPhotographer", commonsFree.attribution)
        assertEquals("CC BY-SA 4.0", commonsFree.licenseName)

        val commonsNonFree = wiki.parseCommonsImageInfo(
            """
            {
              "query": {
                "pages": {
                  "124": {
                    "imageinfo": [{
                      "url": "https://upload.wikimedia.org/nonfree.jpg",
                      "mime": "image/jpeg",
                      "extmetadata": {
                        "LicenseShortName": {"value": "Non-free fair use"}
                      }
                    }]
                  }
                }
              }
            }
            """.trimIndent()
        )
        assertNotNull(commonsNonFree)
        assertFalse(commonsNonFree!!.isFreeLicense)
    }

    @Test
    fun `portrait cache rejects html svg json and writes valid thumb and full webp files`() = runBlocking {
        val cache = PlayerPortraitCache(context, httpClient)
        assertFalse(cache.isValidRasterImage("<html><body>404</body></html>".toByteArray()))
        assertFalse(cache.isValidRasterImage("<svg xmlns='http://www.w3.org/2000/svg'></svg>".toByteArray()))
        assertFalse(cache.isValidRasterImage("{\"error\":true}".toByteArray()))
        assertTrue(cache.isValidRasterImage(pngBytes))

        val b64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
        val stored = cache.storeBase64Image("test_yamal", b64)
        assertNotNull(stored)
        assertTrue(File(stored!!.thumbPath).exists())
        assertTrue(File(stored.fullPath).exists())
        assertTrue(cache.isLocalCacheValid(stored.thumbPath, stored.fullPath))
    }

    @Test
    fun `waterfall resolves all seven star players caches hits for 14d misses for 7d and coalesces requests`() = runBlocking {
        val networkCalls = AtomicInteger(0)
        var currentTimeMs = 1_760_000_000_000L

        val server = ServerSocket(0)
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
                        networkCalls.incrementAndGet()
                        val path = requestLine.split(" ").getOrNull(1).orEmpty()
                        val out = s.getOutputStream()

                        fun writeJson(json: String) {
                            val bytes = json.toByteArray(Charsets.UTF_8)
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(bytes)
                            out.flush()
                        }

                        fun writePng() {
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${pngBytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(pngBytes)
                            out.flush()
                        }

                        when {
                            path.startsWith("/img/") -> writePng()
                            path.startsWith("/espn/search") && path.contains("Mbapp") -> writeJson(
                                """{"items":[{"id":"101","displayName":"Kylian Mbappé","sport":"soccer","headshot":{"href":"http://127.0.0.1:$port/img/mbappe.png"},"teamRelationships":[{"core":{"displayName":"Real Madrid"}}]}]}"""
                            )
                            path.startsWith("/espn/search") && path.contains("Haaland") -> writeJson(
                                """{"items":[{"id":"102","displayName":"Erling Haaland","sport":"soccer","headshot":{"href":"http://127.0.0.1:$port/img/haaland.png"},"teamRelationships":[{"core":{"displayName":"Manchester City"}}]}]}"""
                            )
                            path.startsWith("/espn/search") -> writeJson("""{"items":[]}""")
                            path.startsWith("/tsdb/") && path.contains("Salah") -> writeJson(
                                """{"player":[{"idPlayer":"303","strPlayer":"Mohamed Salah","strSport":"Soccer","strTeam":"Liverpool","strCutout":"http://127.0.0.1:$port/img/salah.png"}]}"""
                            )
                            path.startsWith("/tsdb/") && path.contains("Bellingham") -> writeJson(
                                """{"player":[{"idPlayer":"304","strPlayer":"Jude Bellingham","strSport":"Soccer","strTeam":"Real Madrid","strCutout":"http://127.0.0.1:$port/img/bellingham.png"}]}"""
                            )
                            path.startsWith("/tsdb/") && path.contains("Vin") -> writeJson(
                                """{"player":[{"idPlayer":"305","strPlayer":"Vinicius Jr","strSport":"Soccer","strTeam":"Real Madrid","strCutout":"http://127.0.0.1:$port/img/vini.png"}]}"""
                            )
                            path.startsWith("/tsdb/") -> writeJson("""{"player":null}""")
                            path.startsWith("/wikidata") && path.contains("wbsearchentities") && path.contains("Yamal") ->
                                writeJson("""{"search":[{"id":"Q1170"}]}""")
                            path.startsWith("/wikidata") && path.contains("wbgetentities") && path.contains("Q1170") ->
                                writeJson("""{"entities":{"Q1170":{"labels":{"en":{"value":"Lamine Yamal"}},"claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"Q5"}}}}],"P106":[{"mainsnak":{"datavalue":{"value":{"id":"Q937857"}}}}],"P18":[{"mainsnak":{"datavalue":{"value":"Yamal.jpg"}}}]}}}}""")
                            path.startsWith("/commons") && path.contains("Yamal.jpg") ->
                                writeJson("""{"query":{"pages":{"1":{"imageinfo":[{"url":"http://127.0.0.1:$port/img/yamal.png","mime":"image/png","extmetadata":{"LicenseShortName":{"value":"CC BY 4.0"},"Artist":{"value":"WikiAuthor"}}}]}}}}""")
                            path.startsWith("/wikidata") && path.contains("wbsearchentities") && path.contains("Ronaldo") ->
                                writeJson("""{"search":[{"id":"Q11571"}]}""")
                            path.startsWith("/wikidata") && path.contains("wbgetentities") && path.contains("Q11571") ->
                                writeJson("""{"entities":{"Q11571":{"labels":{"en":{"value":"Cristiano Ronaldo"}},"claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"Q5"}}}}],"P106":[{"mainsnak":{"datavalue":{"value":{"id":"Q937857"}}}}],"P18":[{"mainsnak":{"datavalue":{"value":"Ronaldo.jpg"}}}]}}}}""")
                            path.startsWith("/commons") && path.contains("Ronaldo.jpg") ->
                                writeJson("""{"query":{"pages":{"2":{"imageinfo":[{"url":"http://127.0.0.1:$port/img/ronaldo.png","mime":"image/png","extmetadata":{"LicenseShortName":{"value":"CC BY-SA 4.0"},"Artist":{"value":"CommonsPhotog"}}}]}}}}""")
                            else -> writeJson("""{"search":[],"entities":{}}""")
                        }
                    }
                }.start()
            }
        }.apply { isDaemon = true; start() }

        try {
            val base = "http://127.0.0.1:$port"
            val repo = PlayerPortraitRepository(
                dao = db.playerPortraitDao(),
                cache = PlayerPortraitCache(context, httpClient),
                credentialVault = vault,
                httpClient = httpClient,
                espnSource = EspnAthletePortraitSource(httpClient, "$base/espn/search", "$base/img"),
                apiFootballSource = ApiFootballPortraitSource(httpClient, "$base/apifb", "$base/img"),
                sportmonksSource = SportmonksPortraitSource(httpClient, "$base/sm"),
                footballApiNetSource = FootballApiNetPortraitSource(httpClient, "$base/fanet"),
                theSportsDbSource = TheSportsDbPortraitSource(httpClient, "$base/tsdb"),
                wikimediaSource = WikimediaWikidataPortraitSource(httpClient, "$base/wikidata", "$base/commons"),
                clockMs = { currentTimeMs }
            )

            val starPlayers = listOf(
                PlayerLookupQuery("p_mbappe", "Kylian Mbappé", clubName = "Real Madrid"),
                PlayerLookupQuery("p_haaland", "Erling Haaland", clubName = "Manchester City"),
                PlayerLookupQuery("p_salah", "Mohamed Salah", clubName = "Liverpool"),
                PlayerLookupQuery("p_bellingham", "Jude Bellingham", clubName = "Real Madrid"),
                PlayerLookupQuery("p_vinicius", "Vinícius Júnior", clubName = "Real Madrid"),
                PlayerLookupQuery("p_yamal", "Lamine Yamal", clubName = "Barcelona"),
                PlayerLookupQuery("p_ronaldo", "Cristiano Ronaldo", clubName = "Al-Nassr")
            )

            val results = starPlayers.map { repo.resolvePortrait(it) }
            results.forEach { res ->
                assertEquals("Expected VERIFIED portrait for ${res.displayName}", PortraitStatus.VERIFIED, res.status)
                assertNotNull(res.localThumbPath)
                assertTrue(File(res.localThumbPath!!).exists())
            }

            // Room cache prevents additional network hits within 14-day TTL
            val callsAfterFirstPass = networkCalls.get()
            currentTimeMs += 3L * 24L * 60L * 60L * 1000L // +3 days (< 14 days)
            val cachedMbappe = repo.resolvePortrait(starPlayers[0])
            assertEquals(PortraitStatus.VERIFIED, cachedMbappe.status)
            assertEquals(callsAfterFirstPass, networkCalls.get())

            // Unknown player caches negative MISSING result for 7 days
            val unknownQuery = PlayerLookupQuery("p_unknown_xyz", "Zzz Completely Unknown Player 987")
            val miss1 = repo.resolvePortrait(unknownQuery)
            assertEquals(PortraitStatus.MISSING, miss1.status)
            assertNull(miss1.localThumbPath)
            val callsAfterMiss = networkCalls.get()
            val miss2 = repo.resolvePortrait(unknownQuery)
            assertEquals(PortraitStatus.MISSING, miss2.status)
            assertEquals(callsAfterMiss, networkCalls.get())

            // In-flight deduplication coalesces parallel calls for the same uncached key
            val callsBeforeParallel = networkCalls.get()
            val unknownParallel = PlayerLookupQuery("p_coalesce", "Unseen Parallel Test Player 456")
            val concurrent = (1..5).map {
                async { repo.resolvePortrait(unknownParallel) }
            }.awaitAll()
            assertEquals(5, concurrent.size)
            assertTrue(concurrent.all { it.status == PortraitStatus.MISSING })
            // Waterfall does 1 ESPN + 1 TSDB + 1 Wikidata = 3 HTTP hits when executed once, vs 15 if uncoalesced
            val parallelDelta = networkCalls.get() - callsBeforeParallel
            assertTrue("Expected coalesced single waterfall pass (<= 4 requests), got $parallelDelta", parallelDelta <= 4)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }
}
