package com.example.live.data.repositories

import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.database.EpgProgrammeDao
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.XmltvEpgParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class NowNextEpg(
    val nowPlaying: EpgProgrammeEntity? = null,
    val nextUp: EpgProgrammeEntity? = null,
    val upcomingSchedule: List<EpgProgrammeEntity> = emptyList(),
    val verifiedCompetitions: String? = null
) {
    fun progressFraction(nowMs: Long = System.currentTimeMillis()): Float {
        val cur = nowPlaying ?: return 0f
        val duration = (cur.endEpochMs - cur.startEpochMs).coerceAtLeast(1L)
        return ((nowMs - cur.startEpochMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    }
}

data class EpgSyncReport(
    val programmeCount: Int,
    val sourceUsed: String? = null,
    val error: String? = null
)

class BeinEpgRepository(
    private val epgDao: EpgProgrammeDao,
    private val credentialVault: LiveCredentialVault,
    private val epgSources: List<Pair<String, String>> = EPG_SOURCES,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val isHybridActive: () -> Boolean = { credentialVault.isSupabaseConfigured() }
) {
    companion object {
        val EPG_SOURCES = listOf(
            "al7omed/bein-epg" to "https://al7omed.github.io/bein-epg/guide.xml",
            "al7omed/bein-epg (main raw)" to "https://raw.githubusercontent.com/al7omed/bein-epg/main/guide.xml",
            "open-epg Qatar" to "https://www.open-epg.com/files/qatar1.xml",
            "open-epg Saudi Arabia" to "https://www.open-epg.com/files/saudiarabia1.xml",
            "open-epg beIN Sports" to "https://www.open-epg.com/files/beinsports1.xml",
            "dearbulut/iptv EPG (gzip)" to "https://dearbulut.github.io/iptv/epg/guide.xml.gz"
        )
        private const val EPG_STALE_MS = 3 * 60 * 60_000L
    }

    fun observeUpcomingProgrammes(): Flow<List<EpgProgrammeEntity>> {
        val cutoff = System.currentTimeMillis() - 3 * 60 * 60_000L
        return epgDao.observeUpcomingAndCurrent(cutoff)
    }

    fun observeMatchingProgrammes(): Flow<List<EpgProgrammeEntity>> {
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60_000L
        return epgDao.observeAllForMatching(cutoff)
    }

    fun observeChannelNowNextMap(channelsFlow: Flow<List<LiveChannel>>): Flow<Map<String, NowNextEpg>> {
        return kotlinx.coroutines.flow.combine(
            channelsFlow,
            observeUpcomingProgrammes()
        ) { channels, programmes ->
            buildNowNextMap(channels, programmes, System.currentTimeMillis())
        }
    }

    suspend fun refreshIfStale(): EpgSyncReport = withContext(Dispatchers.IO) {
        if (isHybridActive()) {
            return@withContext EpgSyncReport(
                programmeCount = epgDao.getCount(),
                sourceUsed = "Supabase server-processed EPG"
            )
        }
        refreshForBackgroundMatching(forceRefresh = false)
    }

    suspend fun refreshForBackgroundMatching(forceRefresh: Boolean = false): EpgSyncReport = withContext(Dispatchers.IO) {
        val lastSync = credentialVault.getLastEpgSyncMs()
        val count = epgDao.getCount()
        if (!forceRefresh && count > 0 && System.currentTimeMillis() - lastSync < EPG_STALE_MS) {
            return@withContext EpgSyncReport(
                programmeCount = count,
                sourceUsed = if (isHybridActive()) "Supabase & local cache" else "Room cache"
            )
        }
        val report = syncNow()
        if (report.error != null && count > 0) {
            EpgSyncReport(programmeCount = count, sourceUsed = "Cached background matching")
        } else {
            report
        }
    }

    suspend fun syncNow(): EpgSyncReport = withContext(Dispatchers.IO) {
        var lastError: String? = null
        val collectedProgrammes = ArrayList<EpgProgrammeEntity>()
        val succeededLabels = ArrayList<String>()

        for ((label, url) in epgSources) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "BeyondLive/1.0 (Android; XMLTV)")
                    .header("Accept", "application/xml, text/xml, application/gzip, */*")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "$label returned HTTP ${resp.code}"
                        return@use
                    }
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    if (bytes.isEmpty()) {
                        lastError = "$label returned empty XMLTV feed"
                        return@use
                    }
                    val isGzip = url.endsWith(".gz", ignoreCase = true) ||
                        (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte())
                    val xmlStream: InputStream = if (isGzip) {
                        GZIPInputStream(ByteArrayInputStream(bytes))
                    } else {
                        ByteArrayInputStream(bytes)
                    }
                    val parsed = xmlStream.use { XmltvEpgParser.parse(it) }
                    if (parsed.programmes.isNotEmpty()) {
                        collectedProgrammes.addAll(parsed.programmes)
                        succeededLabels.add(label)
                    } else {
                        lastError = "$label returned 0 programmes"
                    }
                }
            } catch (e: Exception) {
                lastError = "$label: ${e.message ?: "network error"}"
            }
        }

        if (collectedProgrammes.isNotEmpty()) {
            val deduplicated = collectedProgrammes.distinctBy { prog ->
                Triple(
                    ArabicSportsCatalog.normalizeChannelKey(prog.channelDisplayName, prog.channelEpgId),
                    prog.startEpochMs,
                    prog.title.trim().lowercase(Locale.US)
                )
            }
            epgDao.clearAll()
            deduplicated.chunked(500).forEach { chunk ->
                epgDao.insertAll(chunk)
            }
            credentialVault.setLastEpgSyncMs(System.currentTimeMillis())
            return@withContext EpgSyncReport(
                programmeCount = deduplicated.size,
                sourceUsed = succeededLabels.joinToString(", ")
            )
        }

        EpgSyncReport(
            programmeCount = epgDao.getCount(),
            error = lastError ?: "All XMLTV EPG sources unreachable"
        )
    }

    fun buildNowNextMap(
        channels: List<LiveChannel>,
        programmes: List<EpgProgrammeEntity>,
        nowMs: Long
    ): Map<String, NowNextEpg> {
        if (channels.isEmpty() || programmes.isEmpty()) return emptyMap()
        val byEpgKey = HashMap<String, MutableList<EpgProgrammeEntity>>()
        programmes.forEach { prog ->
            val k1 = prog.channelEpgId.lowercase(Locale.US)
            val k2 = ArabicSportsCatalog.normalizeChannelKey(prog.channelDisplayName, prog.channelEpgId)
            byEpgKey.getOrPut(k1) { mutableListOf() }.add(prog)
            byEpgKey.getOrPut(k2) { mutableListOf() }.add(prog)
        }

        val map = LinkedHashMap<String, NowNextEpg>(channels.size)
        channels.forEach { ch ->
            val tvgKey = ch.tvgId?.lowercase(Locale.US)
            val normKey = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.tvgId)
            val list = (tvgKey?.let { byEpgKey[it] } ?: byEpgKey[normKey]).orEmpty()
                .distinctBy { it.id }
                .sortedBy { it.startEpochMs }
            if (list.isNotEmpty()) {
                val nowProg = list.firstOrNull { nowMs in it.startEpochMs..it.endEpochMs }
                val upcoming = list.filter { it.startEpochMs > nowMs }.take(8)
                val nextProg = upcoming.firstOrNull()
                if (nowProg != null || nextProg != null) {
                    val compText = ArabicSportsCatalog.extractVerifiedCompetitionsFromText(
                        nowProg?.title,
                        nowProg?.description,
                        nextProg?.title,
                        nextProg?.description
                    )
                    map[ch.id] = NowNextEpg(
                        nowPlaying = nowProg,
                        nextUp = nextProg,
                        upcomingSchedule = upcoming,
                        verifiedCompetitions = compText
                    )
                }
            }
        }
        return map
    }
}
