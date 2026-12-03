package com.example.live.data.api

import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Integrates Open Matchday (https://github.com/oladeeayo/open-matchday) CSV fixtures,
 * historical results, matchdays, and available match statistics.
 * Note: Open Matchday CSVs do NOT supply lineups; do not expect lineups from this source.
 */
class OpenMatchdayProvider(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        const val SUPPORTS_LINEUPS = false
        private const val RAW_BASE = "https://raw.githubusercontent.com/oladeeayo/open-matchday/main/data"
        private val LEAGUE_CSVS = mapOf(
            CompetitionCategory.PREMIER_LEAGUE to "E0.csv",
            CompetitionCategory.LA_LIGA to "SP1.csv",
            CompetitionCategory.SERIE_A to "I1.csv",
            CompetitionCategory.BUNDESLIGA to "D1.csv",
            CompetitionCategory.LIGUE_1 to "F1.csv"
        )
    }

    data class CsvMatchRecord(
        val dateKey: String,
        val matchday: Int?,
        val homeTeam: String,
        val awayTeam: String,
        val homeGoals: Int?,
        val awayGoals: Int?,
        val stats: List<MatchStatRow>,
        val competitionCategory: CompetitionCategory
    )

    suspend fun fetchMatchesForCategory(
        category: CompetitionCategory
    ): List<FootballMatch> = withContext(Dispatchers.IO) {
        val csvFile = LEAGUE_CSVS[category] ?: return@withContext emptyList()
        val csvText = fetchText("$RAW_BASE/$csvFile") ?: return@withContext emptyList()
        parseCsvRecords(csvText, category).map { rec ->
            val slug = rec.homeTeam.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") +
                "_vs_" + rec.awayTeam.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            val status = if (rec.homeGoals != null && rec.awayGoals != null) MatchStatus.FINISHED else MatchStatus.UPCOMING
            FootballMatch(
                id = "omd_${category.name.lowercase(Locale.US)}_${rec.dateKey}_$slug",
                competitionId = category.primaryApiId ?: 0,
                competitionName = category.displayName,
                competitionCategory = category,
                homeTeam = TeamInfo(abs(rec.homeTeam.hashCode()), rec.homeTeam),
                awayTeam = TeamInfo(abs(rec.awayTeam.hashCode()), rec.awayTeam),
                kickoffEpochSeconds = parseDateKeyToEpochSec(rec.dateKey),
                dateKey = rec.dateKey,
                status = status,
                statusShort = if (status == MatchStatus.FINISHED) "FT" else "NS",
                homeScore = rec.homeGoals,
                awayScore = rec.awayGoals
            )
        }
    }

    suspend fun findMatchStatsAndRound(match: FootballMatch): CsvMatchRecord? = withContext(Dispatchers.IO) {
        val csvFile = LEAGUE_CSVS[match.competitionCategory] ?: return@withContext null
        val csvText = fetchText("$RAW_BASE/$csvFile") ?: return@withContext null
        val records = parseCsvRecords(csvText, match.competitionCategory)
        records.firstOrNull { rec ->
            (rec.dateKey == match.dateKey || match.dateKey.isBlank()) &&
                teamsLooselyMatch(rec.homeTeam, match.homeTeam.name) &&
                teamsLooselyMatch(rec.awayTeam, match.awayTeam.name)
        }
    }

    internal fun parseCsvRecords(csvText: String, category: CompetitionCategory): List<CsvMatchRecord> {
        val lines = csvText.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        if (lines.size < 2) return emptyList()

        val header = lines.first().split(',').map { it.trim().trim('"') }
        val idxMap = header.withIndex().associate { it.value.lowercase(Locale.US) to it.index }

        val dateIdx = idxMap["date"] ?: return emptyList()
        val homeIdx = idxMap["hometeam"] ?: idxMap["home"] ?: return emptyList()
        val awayIdx = idxMap["awayteam"] ?: idxMap["away"] ?: return emptyList()
        val fthgIdx = idxMap["fthg"] ?: idxMap["home_goals"]
        val ftagIdx = idxMap["ftag"] ?: idxMap["away_goals"]
        val mwIdx = idxMap["mw"] ?: idxMap["matchday"] ?: idxMap["round"]

        val out = mutableListOf<CsvMatchRecord>()
        for (i in 1 until lines.size) {
            val cols = lines[i].split(',').map { it.trim().trim('"') }
            if (cols.size <= maxOf(dateIdx, homeIdx, awayIdx)) continue
            val isoDate = normalizeDate(cols[dateIdx]) ?: continue
            val home = cols[homeIdx]
            val away = cols[awayIdx]
            if (home.isBlank() || away.isBlank()) continue

            val hg = fthgIdx?.let { cols.getOrNull(it)?.toIntOrNull() }
            val ag = ftagIdx?.let { cols.getOrNull(it)?.toIntOrNull() }
            val mw = mwIdx?.let { cols.getOrNull(it)?.toIntOrNull() }

            val stats = buildList {
                addStatIfPresent(this, cols, idxMap, "Shots", "hs", "as")
                addStatIfPresent(this, cols, idxMap, "Shots on Target", "hst", "ast")
                addStatIfPresent(this, cols, idxMap, "Corners", "hc", "ac")
                addStatIfPresent(this, cols, idxMap, "Fouls", "hf", "af")
                addStatIfPresent(this, cols, idxMap, "Yellow Cards", "hy", "ay")
                addStatIfPresent(this, cols, idxMap, "Red Cards", "hr", "ar")
            }

            out.add(
                CsvMatchRecord(
                    dateKey = isoDate,
                    matchday = mw,
                    homeTeam = home,
                    awayTeam = away,
                    homeGoals = hg,
                    awayGoals = ag,
                    stats = stats,
                    competitionCategory = category
                )
            )
        }
        return out
    }

    private fun addStatIfPresent(
        target: MutableList<MatchStatRow>,
        cols: List<String>,
        idxMap: Map<String, Int>,
        label: String,
        hKey: String,
        aKey: String
    ) {
        val hVal = idxMap[hKey]?.let { cols.getOrNull(it)?.toFloatOrNull() } ?: return
        val aVal = idxMap[aKey]?.let { cols.getOrNull(it)?.toFloatOrNull() } ?: return
        val sum = hVal + aVal
        target.add(
            MatchStatRow(
                label = label,
                homeValue = hVal.toInt().toString(),
                awayValue = aVal.toInt().toString(),
                homeRatio = if (sum > 0f) hVal / sum else 0.5f,
                awayRatio = if (sum > 0f) aVal / sum else 0.5f
            )
        )
    }

    private fun normalizeDate(raw: String): String? {
        val clean = raw.trim()
        if (Regex("""\d{4}-\d{2}-\d{2}""").matches(clean)) return clean
        val formats = listOf("dd/MM/yyyy", "dd/MM/yy", "yyyy/MM/dd")
        for (pattern in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(clean)
            }.getOrNull()
            if (parsed != null) {
                return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
            }
        }
        return null
    }

    private fun parseDateKeyToEpochSec(dateKey: String): Long {
        val parsed = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(dateKey)
        }.getOrNull() ?: return 0L
        return parsed.time / 1000L
    }

    private fun teamsLooselyMatch(a: String, b: String): Boolean {
        val na = a.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        val nb = b.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        return na == nb || na.contains(nb) || nb.contains(na)
    }

    private fun fetchText(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "text/csv, text/plain")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}
