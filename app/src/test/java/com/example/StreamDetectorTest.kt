package com.example

import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.stremio.StreamDetector
import com.example.data.stremio.StreamFilterMode
import com.example.data.stremio.model.StremioStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamDetectorTest {

    @Test
    fun `filters out external redirects, cam releases, and wrong titles while prioritizing 1080p bluray arabic`() {
        val movie = MediaItem(
            id = "tt0816692",
            title = "Interstellar",
            type = MediaType.MOVIE,
            year = "2014"
        )

        val externalOnly = StremioStream(
            name = "WatchHub",
            title = "Watch on Netflix",
            externalUrl = "https://netflix.com/watch/123"
        )
        val camRelease = StremioStream(
            name = "Torrentio",
            title = "Interstellar.2014.HDCAM.x264 👤 120",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        val wrongMovie = StremioStream(
            name = "Torrentio",
            title = "Inception.2010.1080p.BluRay.Arabic.x264 👤 90",
            infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        )
        val lower720p = StremioStream(
            name = "Torrentio",
            title = "Interstellar.2014.720p.WEB-DL.x264 👤 50",
            infoHash = "cccccccccccccccccccccccccccccccccccccccc"
        )
        val exact1080pBluRayArabic = StremioStream(
            name = "Torrentio",
            title = "Interstellar.2014.1080p.BluRay.Arabic.x264 👤 85",
            infoHash = "dddddddddddddddddddddddddddddddddddddddd"
        )
        val exact1080pBluRay = StremioStream(
            name = "Torrentio",
            title = "Interstellar.2014.1080p.BluRay.x265 👤 110",
            infoHash = "eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"
        )

        val filtered = StreamDetector.filterAndRank(
            streams = listOf(externalOnly, camRelease, wrongMovie, lower720p, exact1080pBluRay, exact1080pBluRayArabic),
            item = movie,
            mode = StreamFilterMode.RECOMMENDED
        )

        // Excludes externalOnly, camRelease, wrongMovie, and non-1080p/non-BluRay lower720p
        assertEquals(2, filtered.size)
        assertEquals(exact1080pBluRayArabic.infoHash, filtered[0].stream.infoHash)
        assertTrue(filtered[0].is1080p)
        assertTrue(filtered[0].isBluRay)
        assertTrue(filtered[0].hasArabic)
        assertTrue(filtered[0].isExactTitleMatch)
        assertEquals(exact1080pBluRay.infoHash, filtered[1].stream.infoHash)
        assertFalse(filtered.any { it.stream.externalUrl != null })
    }

    @Test
    fun `arabic filter chip isolates streams tagged with arabic`() {
        val movie = MediaItem(
            id = "tt1375666",
            title = "Inception",
            type = MediaType.MOVIE,
            year = "2010"
        )
        val englishOnly = StremioStream(
            name = "Torrentio",
            title = "Inception.2010.1080p.BluRay.x264 👤 100",
            infoHash = "1111111111111111111111111111111111111111"
        )
        val arabicSubbed = StremioStream(
            name = "Torrentio",
            title = "Inception.2010.1080p.BluRay.Arabic.Sub.x264 👤 60",
            infoHash = "2222222222222222222222222222222222222222"
        )

        val arabicOnly = StreamDetector.filterAndRank(
            streams = listOf(englishOnly, arabicSubbed),
            item = movie,
            mode = StreamFilterMode.ARABIC
        )

        assertEquals(1, arabicOnly.size)
        assertEquals(arabicSubbed.infoHash, arabicOnly[0].stream.infoHash)
    }

    @Test
    fun `deprioritizes and filters dead zero-seeder torrents when active healthy sources exist`() {
        val movie = MediaItem(
            id = "tt0816692",
            title = "Interstellar",
            type = MediaType.MOVIE,
            year = "2014"
        )
        val deadTorrent = StremioStream(
            name = "Torrentio",
            title = "Interstellar.2014.1080p.BluRay.Arabic.x264 👤 0",
            infoHash = "0000000000000000000000000000000000000000"
        )
        val activeTorrent = StremioStream(
            name = "Torrentio",
            title = "Interstellar.2014.1080p.BluRay.x264 👤 42",
            infoHash = "1111111111111111111111111111111111111111"
        )
        val directHttp = StremioStream(
            name = "WebStreamr",
            title = "Interstellar 2014 1080p BluRay",
            url = "https://cdn.example.com/interstellar.mp4"
        )

        val ranked = StreamDetector.filterAndRank(
            streams = listOf(deadTorrent, activeTorrent, directHttp),
            item = movie,
            mode = StreamFilterMode.RECOMMENDED
        )

        assertEquals(2, ranked.size)
        assertFalse(ranked.any { it.isDeadZeroSeeds })
        assertEquals(directHttp.url, ranked[0].stream.url)
        assertEquals(activeTorrent.infoHash, ranked[1].stream.infoHash)
    }

    @Test
    fun `keeps webstreamr direct http streams without repeated movie title in recommended mode`() {
        val movie = MediaItem(
            id = "tt0816692",
            title = "Interstellar",
            type = MediaType.MOVIE,
            year = "2014"
        )
        val webStreamr = StremioStream(
            name = "WebStreamr | 1080p",
            title = "VixSrc · English",
            url = "https://proxy.example.com/stream/abc"
        )
        val torrent = StremioStream(
            name = "Torrentio",
            title = "Interstellar.2014.1080p.BluRay.x264 👤 95",
            infoHash = "1111111111111111111111111111111111111111"
        )

        val ranked = StreamDetector.filterAndRank(
            streams = listOf(torrent, webStreamr),
            item = movie,
            mode = StreamFilterMode.RECOMMENDED
        )

        assertEquals(2, ranked.size)
        assertTrue(ranked[0].isDirectHttp)
        assertEquals(webStreamr.url, ranked[0].stream.url)
        assertEquals(torrent.infoHash, ranked[1].stream.infoHash)
    }
}
