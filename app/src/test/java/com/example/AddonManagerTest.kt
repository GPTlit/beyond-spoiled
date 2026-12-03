package com.example

import com.example.data.stremio.AddonManager
import com.example.data.stremio.model.StremioManifest
import com.example.data.stremio.model.StremioResourceDefinition
import com.example.data.stremio.model.StremioResourceJsonAdapter
import com.example.data.stremio.transport.HttpAddonTransport
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AddonManagerTest {

    private lateinit var addonManager: AddonManager
    private val transport = HttpAddonTransport()

    @Before
    fun setUp() {
        addonManager = AddonManager()
    }

    @Test
    fun testDefaultInstalledAddons() {
        val installed = addonManager.installedAddons.value
        assertTrue(installed.isNotEmpty())
        assertTrue(installed.any { it.name.contains("Cinemeta") })
        assertTrue(installed.any { it.name.contains("WatchHub") })
        assertTrue(installed.any { it.name.contains("OpenSubtitles") })
    }

    @Test
    fun testToggleAddon() {
        val first = addonManager.installedAddons.value.first()
        assertTrue(first.isEnabled)

        addonManager.toggleAddon(first.id)

        val updated = addonManager.installedAddons.value.first { it.id == first.id }
        assertFalse(updated.isEnabled)
    }

    @Test
    fun testUninstallAddon() {
        val initialCount = addonManager.installedAddons.value.size
        val first = addonManager.installedAddons.value.first()

        addonManager.uninstallAddon(first.id)

        val updated = addonManager.installedAddons.value
        assertEquals(initialCount - 1, updated.size)
        assertFalse(updated.any { it.id == first.id })
    }

    @Test
    fun testInstallFromCommunity() = runBlocking {
        val torrentio = addonManager.communityDirectory.first { it.name == "Torrentio" }
        addonManager.installFromCommunity(torrentio)

        val installed = addonManager.installedAddons.value
        assertTrue(installed.any { it.name == torrentio.name })
    }

    @Test
    fun testUrlNormalization() {
        val normalized1 = transport.normalizeManifestUrl("stremio://torrentio.strem.fun/manifest.json")
        assertEquals("https://torrentio.strem.fun/manifest.json", normalized1)

        val normalized2 = transport.normalizeManifestUrl("https://v3-cinemeta.strem.io")
        assertEquals("https://v3-cinemeta.strem.io/manifest.json", normalized2)

        val normalized3 = transport.normalizeManifestUrl("https://torrentio.strem.fun/configure")
        assertEquals("https://torrentio.strem.fun/manifest.json", normalized3)

        val base = transport.getBaseUrl("https://v3-cinemeta.strem.io/manifest.json")
        assertEquals("https://v3-cinemeta.strem.io", base)
    }

    @Test
    fun testPolymorphicResourceParsing() {
        val moshi = Moshi.Builder()
            .add(StremioResourceDefinition::class.java, StremioResourceJsonAdapter())
            .addLast(KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(StremioManifest::class.java)

        // Case 1: Simple strings
        val jsonString = """
            {
              "id": "org.test.simple",
              "name": "Simple Addon",
              "version": "1.0.0",
              "types": ["movie", "series"],
              "resources": ["catalog", "stream", "meta"]
            }
        """.trimIndent()

        val manifest1 = adapter.fromJson(jsonString)
        assertNotNull(manifest1)
        assertEquals(3, manifest1?.resources?.size)
        assertTrue(manifest1!!.supportsResource("stream", "movie", "tt12345"))

        // Case 2: Object-based resources with type and idPrefix filtering
        val jsonObject = """
            {
              "id": "org.test.complex",
              "name": "Complex Addon",
              "version": "1.0.0",
              "types": ["movie", "series", "anime"],
              "resources": [
                {
                  "name": "stream",
                  "types": ["movie"],
                  "idPrefixes": ["tt"]
                },
                "subtitles"
              ]
            }
        """.trimIndent()

        val manifest2 = adapter.fromJson(jsonObject)
        assertNotNull(manifest2)
        assertEquals(2, manifest2?.resources?.size)

        // "stream" only supports "movie" with "tt" prefix
        assertTrue(manifest2!!.supportsResource("stream", "movie", "tt12345"))
        assertFalse(manifest2.supportsResource("stream", "series", "tt12345"))
        assertFalse(manifest2.supportsResource("stream", "movie", "kitsu:123"))

        // "subtitles" is string-based, falls back to manifest types
        assertTrue(manifest2.supportsResource("subtitles", "series", "anything"))
    }

    @Test
    fun testStreamBehaviorHintsAndHeaders() {
        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.data.stremio.model.StremioStream::class.java)

        val json = """
            {
              "name": "Debrid Stream",
              "title": "1080p · 2.5 GB",
              "url": "https://debrid.example.com/stream.mp4",
              "behaviorHints": {
                "notWebReady": true,
                "bingeGroup": "stremio-test",
                "headers": {
                  "User-Agent": "CustomUA/2.0",
                  "Referer": "https://example.com"
                },
                "proxyHeaders": {
                  "request": {
                    "Authorization": "Bearer token123"
                  }
                }
              }
            }
        """.trimIndent()

        val stream = adapter.fromJson(json)
        assertNotNull(stream)
        assertEquals("Debrid Stream", stream?.name)
        val headers = stream!!.getResolvedHeaders()
        assertEquals("CustomUA/2.0", headers["User-Agent"])
        assertEquals("https://example.com", headers["Referer"])
        assertEquals("Bearer token123", headers["Authorization"])
    }

    @Test
    fun testMetaWithVideosParsing() {
        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.data.stremio.model.StremioMetaResponse::class.java)

        val json = """
            {
              "meta": {
                "id": "tt11280740",
                "type": "series",
                "name": "Severance",
                "year": "2022",
                "genres": ["Drama", "Mystery", "Sci-Fi"],
                "videos": [
                  {
                    "id": "tt11280740:1:1",
                    "title": "Good News About Hell",
                    "season": 1,
                    "episode": 1,
                    "released": "2022-02-18"
                  },
                  {
                    "id": "tt11280740:1:2",
                    "title": "Half Loop",
                    "season": 1,
                    "episode": 2,
                    "released": "2022-02-18"
                  }
                ]
              }
            }
        """.trimIndent()

        val resp = adapter.fromJson(json)
        assertNotNull(resp?.meta)
        assertEquals("Severance", resp?.meta?.name)
        val videos = resp?.meta?.videos
        assertNotNull(videos)
        assertEquals(2, videos?.size)
        assertEquals(1, videos?.first()?.season)
        assertEquals(1, videos?.first()?.episode)
        assertEquals("Good News About Hell", videos?.first()?.title)
    }

    @Test
    fun testProviderFilteringByCapability() {
        val streamProviders = addonManager.getStreamProvidersFor("movie", "tt12345")
        // Stream providers are empty initially until torrentio/stream addon enabled
        assertTrue(streamProviders.all { it.isEnabled })

        val metaProviders = addonManager.getMetaProvidersFor("movie", "tt12345")
        assertTrue(metaProviders.any { it.name.contains("Cinemeta") })

        val subtitleProviders = addonManager.getSubtitleProvidersFor("movie", "tt12345")
        assertTrue(subtitleProviders.any { it.name.contains("OpenSubtitles") })
    }
}
