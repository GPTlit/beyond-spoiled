package com.example.live.data.repositories

import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.database.EpgProgrammeDao
import com.example.live.data.database.EpgProgrammeEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.XmltvEpgParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

data class NowNextEpg(
    val nowPlaying: EpgProgrammeEntity? = null,
    val nextUp: EpgProgrammeEntity? = null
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
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    companion object {
        val EPG_SOURCES = listOf(
            "al7omed/bein-epg" to "https://al7omed.github.io/bein-epg/guide.xml",
            "al7omed/bein-epg (main raw)" to "https://raw.githubusercontent.com/al7omed/bein-epg/main/guide.xml",
            "open-epg Qatar Sports" to "https://www.open-epg.com/files/qatar1.xml"
        )
        private const val EPG_STALE_MS = 3 * 60 * 60_000L
    }

    fun observeUpcomingProgrammes(): Flow<List<EpgProgrammeEntity>> {
        val cutoff = System.currentTimeMillis() - 3 * 60 * 60_000L
        return epgDao.observeUpcomingAndCurrent(cutoff)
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
        val lastSync = credentialVault.getLastEpgSyncMs()
        val count = epgDao.getCount()
        if (count > 0 && System.currentTimeMillis() - lastSync < EPG_STALE_MS) {
            return@withContext EpgSyncReport(programmeCount = count, sourceUsed = "Room cache")
        }
        syncNow()
    }

    suspend fun syncNow(): EpgSyncReport = withContext(Dispatchers.IO) {
        var lastError: String? = null
        for ((label, url) in EPG_SOURCES) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "BeyondLive/1.0 (Android; XMLTV)")
                    .header("Accept", "application/xml, text/xml, */*")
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
                    val parsed = XmltvEpgParser.parse(ByteArrayInputStream(bytes))
                    if (parsed.programmes.isNotEmpty()) {
                        epgDao.clearAll()
                        epgDao.insertAll(parsed.programmes)
                        credentialVault.setLastEpgSyncMs(System.currentTimeMillis())
                        return@withContext EpgSyncReport(
                            programmeCount = parsed.programmes.size,
                            sourceUsed = label
                        )
                    } else {
                        lastError = "$label returned 0 programmes"
                    }
                }
            } catch (e: Exception) {
                lastError = "$label: ${e.message ?: "network error"}"
            }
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
                val nextProg = list.firstOrNull { it.startEpochMs > nowMs }
                if (nowProg != null || nextProg != null) {
                    map[ch.id] = NowNextEpg(nowPlaying = nowProg, nextUp = nextProg)
                }
            }
        }
        return map
    }
}
