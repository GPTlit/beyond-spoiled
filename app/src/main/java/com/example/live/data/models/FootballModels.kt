package com.example.live.data.models

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class CompetitionCategory(
    val displayName: String,
    val shortName: String,
    val primaryApiId: Int?,
    val priorityRank: Int,
    val defaultSlug: String? = null
) {
    ALL("All Competitions", "All", null, 0, null),
    LA_LIGA("Spanish La Liga", "La Liga", 140, 1, "esp.1"),
    PREMIER_LEAGUE("English Premier League", "Premier League", 39, 2, "eng.1"),
    CHAMPIONS_LEAGUE("UEFA Champions League", "UCL", 2, 3, "uefa.champions"),
    SAUDI_PRO_LEAGUE("Saudi Pro League", "Saudi Pro", 307, 4, "ksa.1"),
    SERIE_A("Italian Serie A", "Serie A", 135, 5, "ita.1"),
    BUNDESLIGA("German Bundesliga", "Bundesliga", 78, 6, "ger.1"),
    LIGUE_1("French Ligue 1", "Ligue 1", 61, 7, "fra.1"),
    EREDIVISIE("Dutch Eredivisie", "Eredivisie", 88, 8, "ned.1"),
    FA_CUP("English FA Cup", "FA Cup", 45, 9, "eng.fa"),
    EUROPA_LEAGUE("UEFA Europa League", "Europa", 3, 10, "uefa.europa"),
    OTHER("Other Competitions", "Other", null, 11, null);

    companion object {
        fun fromSlug(slug: String, leagueName: String = "", country: String = ""): CompetitionCategory {
            val normalized = slug.trim().lowercase(Locale.US)
            entries.firstOrNull { it.defaultSlug == normalized }?.let { return it }
            return fromLeague(0, leagueName, country)
        }

        fun fromLeague(leagueId: Int, leagueName: String, country: String): CompetitionCategory {
            val lowerName = leagueName.lowercase(Locale.US)
            val lowerCountry = country.lowercase(Locale.US)
            return when {
                leagueId == 307 || (lowerCountry.contains("saudi") && lowerName.contains("pro")) ||
                    lowerName.contains("saudi pro") || lowerName.contains("roshn saudi") -> SAUDI_PRO_LEAGUE
                leagueId == 45 || (lowerCountry.contains("england") && lowerName.contains("fa cup")) ||
                    lowerName == "fa cup" || lowerName.contains("emirates fa cup") -> FA_CUP
                leagueId == 39 || (lowerCountry.contains("england") && lowerName.contains("premier league")) -> PREMIER_LEAGUE
                leagueId == 140 || (lowerCountry.contains("spain") && (lowerName.contains("la liga") || lowerName.contains("laliga"))) -> LA_LIGA
                leagueId == 2 || lowerName.contains("uefa champions league") ||
                    (lowerCountry.contains("world") && lowerName.contains("champions league")) -> CHAMPIONS_LEAGUE
                leagueId == 88 || (lowerCountry.contains("netherlands") && lowerName.contains("eredivisie")) ||
                    lowerName.contains("eredivisie") -> EREDIVISIE
                leagueId == 78 || (lowerCountry.contains("germany") && lowerName.contains("bundesliga")) -> BUNDESLIGA
                leagueId == 135 || (lowerCountry.contains("italy") && lowerName.contains("serie a")) -> SERIE_A
                leagueId == 61 || (lowerCountry.contains("france") && lowerName.contains("ligue 1")) -> LIGUE_1
                leagueId == 3 || lowerName.contains("europa league") -> EUROPA_LEAGUE
                else -> OTHER
            }
        }
    }
}

data class LeagueCatalogItem(
    val slug: String,
    val id: String,
    val name: String,
    val abbreviation: String = name,
    val country: String = "",
    val kind: String = "club",
    val logoUrl: String? = null,
    val seasonYear: Int? = null,
    val active: Boolean = true,
    val lastSyncedAt: String? = null
)

data class FootballFreshnessInfo(
    val sourceName: String = "livescoreFootball (worldcup26.ir)",
    val sourceRepoUrl: String = "https://github.com/rezarahiminia/livescoreFootball",
    val lastSuccessfulSyncAt: String? = null,
    val generatedAt: String? = null,
    val competitionsCount: Int = 0,
    val activeClubCompetitions: Int = 0,
    val activeInternationalCompetitions: Int = 0,
    val matchesCount: Int = 0,
    val upstreamCallsDuringRequest: Boolean = false,
    val rateLimitRemaining: Int? = null,
    val rateLimitLimit: Int? = 120,
    val errorNote: String? = null
)

enum class MatchDateFilter(val label: String, val dayOffset: Int) {
    YESTERDAY("Yesterday", -1),
    TODAY("Today", 0),
    TOMORROW("Tomorrow", 1)
}

enum class UpcomingRangeFilter(val label: String) {
    TOMORROW("Tomorrow"),
    NEXT_WEEK("Next Week"),
    THIS_MONTH("This Month"),
    NEXT_MONTH("Next Month")
}

data class CalendarDaySlot(
    val dateKey: String, // YYYY-MM-DD
    val dayOfWeekShort: String,
    val dayNumber: String,
    val monthShort: String,
    val isToday: Boolean,
    val matchCount: Int = 0
)

enum class MatchStatus(val label: String) {
    LIVE("LIVE"),
    UPCOMING("Upcoming"),
    FINISHED("Full Time"),
    POSTPONED("Postponed")
}

data class TeamInfo(
    val id: Int,
    val name: String,
    val logoUrl: String? = null
)

data class FootballMatch(
    val id: String,
    val competitionId: Int,
    val competitionName: String,
    val competitionLogoUrl: String? = null,
    val competitionCountry: String = "",
    val competitionCategory: CompetitionCategory,
    val homeTeam: TeamInfo,
    val awayTeam: TeamInfo,
    val kickoffEpochSeconds: Long,
    val dateKey: String,
    val status: MatchStatus,
    val statusShort: String,
    val elapsedMinutes: Int? = null,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val venueName: String? = null,
    val leagueSlug: String? = null
) {
    fun resolvedLeagueSlug(): String? = leagueSlug?.takeIf { it.isNotBlank() } ?: competitionCategory.defaultSlug

    val isLive: Boolean
        get() = status == MatchStatus.LIVE

    val localKickoffTimeFormatted: String
        get() {
            if (kickoffEpochSeconds <= 0L) return "--:--"
            val formatter = SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
                timeZone = TimeZone.getDefault()
            }
            return formatter.format(Date(kickoffEpochSeconds * 1000L))
        }

    val localDateDisplayFormatted: String
        get() {
            if (kickoffEpochSeconds <= 0L) return dateKey
            val formatter = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).apply {
                timeZone = TimeZone.getDefault()
            }
            return formatter.format(Date(kickoffEpochSeconds * 1000L))
        }

    val liveTimeOrKickoffLabel: String
        get() = when (status) {
            MatchStatus.LIVE -> when {
                statusShort.equals("HT", ignoreCase = true) -> "HT"
                elapsedMinutes != null && elapsedMinutes > 0 -> "${elapsedMinutes}'"
                else -> "LIVE"
            }
            MatchStatus.FINISHED -> statusShort.ifBlank { "FT" }
            MatchStatus.POSTPONED -> statusShort.ifBlank { "PST" }
            MatchStatus.UPCOMING -> localKickoffTimeFormatted
        }

    val involvesSaudiClub: Boolean
        get() {
            if (competitionCategory == CompetitionCategory.SAUDI_PRO_LEAGUE) return true
            val combined = "${homeTeam.name} ${awayTeam.name}".lowercase(Locale.US)
            return SAUDI_CLUB_KEYWORDS.any { combined.contains(it) }
        }

    companion object {
        private val SAUDI_CLUB_KEYWORDS = listOf(
            "al nassr", "al-nassr",
            "al hilal", "al-hilal",
            "al ittihad", "al-ittihad",
            "al ahli", "al-ahli",
            "al shabab", "al-shabab",
            "al ettifaq", "al-ettifaq",
            "al taawoun", "al-taawoun",
            "al qadsiah", "al-qadsiah",
            "al fateh", "al-fateh"
        )
    }
}
