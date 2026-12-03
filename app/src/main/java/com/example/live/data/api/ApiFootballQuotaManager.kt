package com.example.live.data.api

import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.TeamLineup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Optimizes API-Football v3 requests against the 100-requests/day free plan:
 * - Tracks UTC-day request count and respects safety budget.
 * - Caches confirmed lineups & fixture details so identical requests never repeat.
 * - Gates /fixtures/lineups by competition coverage and relevance window (<=90m pre-kickoff, LIVE, or uncached FT).
 */
class ApiFootballQuotaManager(
    private val dailyLimit: Int = DEFAULT_DAILY_LIMIT
) {
    companion object {
        const val DEFAULT_DAILY_LIMIT = 100
        private const val LINEUP_RELEVANCE_WINDOW_SEC = 90 * 60L

        val SUPPORTED_LINEUP_LEAGUES = setOf(
            CompetitionCategory.PREMIER_LEAGUE,
            CompetitionCategory.LA_LIGA,
            CompetitionCategory.CHAMPIONS_LEAGUE,
            CompetitionCategory.SAUDI_PRO_LEAGUE,
            CompetitionCategory.SERIE_A,
            CompetitionCategory.BUNDESLIGA,
            CompetitionCategory.LIGUE_1,
            CompetitionCategory.EUROPA_LEAGUE
        )
    }

    private var currentUtcDay: String = utcDayKey()
    private val requestsToday = AtomicInteger(0)

    private val confirmedLineupCache = ConcurrentHashMap<String, Pair<TeamLineup?, TeamLineup?>>()
    private val matchDetailsCache = ConcurrentHashMap<String, MatchDetailBundle>()

    @Synchronized
    fun canSpendRequest(cost: Int = 1): Boolean {
        rollDayIfNeeded()
        return requestsToday.get() + cost <= dailyLimit
    }

    @Synchronized
    fun recordRequest(cost: Int = 1): Int {
        rollDayIfNeeded()
        return requestsToday.addAndGet(cost)
    }

    @Synchronized
    fun remainingRequests(): Int {
        rollDayIfNeeded()
        return (dailyLimit - requestsToday.get()).coerceAtLeast(0)
    }

    fun isCompetitionCovered(category: CompetitionCategory): Boolean {
        return category in SUPPORTED_LINEUP_LEAGUES || category == CompetitionCategory.OTHER
    }

    fun isWithinLineupRelevanceWindow(
        match: FootballMatch,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): Boolean {
        return when (match.status) {
            MatchStatus.LIVE -> true
            MatchStatus.FINISHED -> true
            MatchStatus.POSTPONED -> false
            MatchStatus.UPCOMING -> {
                if (match.kickoffEpochSeconds <= 0L) false
                else {
                    val secondsUntilKickoff = match.kickoffEpochSeconds - nowEpochSeconds
                    secondsUntilKickoff <= LINEUP_RELEVANCE_WINDOW_SEC
                }
            }
        }
    }

    fun getCachedConfirmedLineups(fixtureId: String): Pair<TeamLineup?, TeamLineup?>? {
        return confirmedLineupCache[fixtureId]
    }

    fun cacheConfirmedLineupsIfReady(fixtureId: String, lineups: Pair<TeamLineup?, TeamLineup?>) {
        val (home, away) = lineups
        if (home != null && away != null && home.starters.size >= 11 && away.starters.size >= 11) {
            confirmedLineupCache[fixtureId] = lineups
        }
    }

    fun getCachedMatchDetail(matchId: String): MatchDetailBundle? = matchDetailsCache[matchId]

    fun cacheMatchDetailIfStable(match: FootballMatch, bundle: MatchDetailBundle) {
        val hasConfirmedXis = (bundle.homeLineup?.starters?.size ?: 0) >= 11 &&
            (bundle.awayLineup?.starters?.size ?: 0) >= 11 &&
            bundle.homeLineup?.isProjected != true &&
            bundle.awayLineup?.isProjected != true
        if (match.status == MatchStatus.FINISHED || hasConfirmedXis) {
            matchDetailsCache[match.id] = bundle
        }
    }

    fun shouldFetchLineupsEndpoint(
        fixtureId: String,
        match: FootballMatch,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): Boolean {
        if (confirmedLineupCache.containsKey(fixtureId)) return false
        if (!isCompetitionCovered(match.competitionCategory)) return false
        if (!isWithinLineupRelevanceWindow(match, nowEpochSeconds)) return false
        return canSpendRequest(1)
    }

    private fun rollDayIfNeeded() {
        val today = utcDayKey()
        if (today != currentUtcDay) {
            currentUtcDay = today
            requestsToday.set(0)
        }
    }

    private fun utcDayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
    }
}
