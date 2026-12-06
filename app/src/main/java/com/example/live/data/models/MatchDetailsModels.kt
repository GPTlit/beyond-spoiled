package com.example.live.data.models

enum class MatchEventType {
    GOAL,
    SUBSTITUTION,
    YELLOW_CARD,
    RED_CARD,
    VAR,
    OTHER
}

enum class TeamSide {
    HOME,
    AWAY,
    NEUTRAL
}

enum class PredictionChoice {
    HOME,
    DRAW,
    AWAY
}

enum class StandingZoneType {
    NONE,
    CHAMPIONS_LEAGUE,
    EUROPA_LEAGUE,
    CONFERENCE_LEAGUE,
    RELEGATION
}

enum class LineupConfirmationStatus {
    CONFIRMED,
    PROBABLE,
    HISTORICAL_REFERENCE,
    UNAVAILABLE
}

data class MatchPlayer(
    val id: String,
    val name: String,
    val jerseyNumber: String,
    val position: String,
    val formationPlace: Int? = null,
    val isStarter: Boolean = false,
    val subbedIn: Boolean = false,
    val subbedOut: Boolean = false,
    val subMinute: String? = null,
    val replacedPlayerName: String? = null,
    val goals: Int = 0,
    val assists: Int = 0,
    val appearances: Int = 0,
    val yellowCards: Int = 0,
    val redCards: Int = 0,
    val photoUrl: String? = null,
    val countryFlagUrl: String? = null,
    val countryFlagEmoji: String? = null,
    val nationality: String? = null,
    val dateOfBirth: String? = null,
    val teamName: String? = null,
    val rating: String? = null,
    val minutesPlayed: Int? = null,
    val portraitAttribution: String? = null,
    val shots: Int = 0,
    val chancesCreated: Int = 0,
    val passesCompleted: Int = 0,
    val tackles: Int = 0,
    val interceptions: Int = 0,
    val recoveries: Int = 0,
    val dribbles: Int = 0,
    val saves: Int = 0,
    val detailedPosition: String? = null,
    val layoutX: Float? = null,
    val layoutY: Float? = null
)

data class TeamLineup(
    val teamName: String,
    val teamLogoUrl: String? = null,
    val formation: String? = null,
    val coachName: String? = null,
    val coachPhotoUrl: String? = null,
    val coachCountryFlagUrl: String? = null,
    val coachCountryEmoji: String? = null,
    val isProjected: Boolean = false,
    val confirmationStatus: LineupConfirmationStatus = if (isProjected) {
        LineupConfirmationStatus.PROBABLE
    } else {
        LineupConfirmationStatus.CONFIRMED
    },
    val referenceMatchDateLabel: String? = null,
    val sourceProvider: String? = null,
    val starters: List<MatchPlayer> = emptyList(),
    val subbedInPlayers: List<MatchPlayer> = emptyList(),
    val benchPlayers: List<MatchPlayer> = emptyList(),
    val teamId: Int = 0
)

enum class StatCategory(val label: String) {
    OVERVIEW("Overview"),
    SHOOTING("Attacking & xG"),
    PASSING("Passing"),
    DEFENDING("Defending & Duels"),
    DISCIPLINE("Goalkeeping & Discipline")
}

enum class ShotOutcome {
    GOAL,
    ON_TARGET,
    OFF_TARGET,
    BLOCKED,
    POST
}

data class MatchShotEvent(
    val id: String,
    val teamSide: TeamSide,
    val playerId: String? = null,
    val playerName: String,
    val minute: String,
    val x: Float,
    val y: Float,
    val expectedGoals: Double? = null,
    val expectedGoalsOnTarget: Double? = null,
    val outcome: ShotOutcome,
    val situation: String? = null,
    val bodyPart: String? = null
)

data class MatchMomentumPoint(
    val minute: Int,
    val value: Float
)

data class MatchStatRow(
    val label: String,
    val homeValue: String,
    val awayValue: String,
    val homeRatio: Float = 0.5f,
    val awayRatio: Float = 0.5f,
    val category: StatCategory = StatCategory.OVERVIEW
)

data class MatchTimelineEvent(
    val minute: String,
    val type: MatchEventType,
    val teamSide: TeamSide,
    val title: String,
    val subtitle: String? = null,
    val playerId: String? = null,
    val playerName: String? = null,
    val playerPhotoUrl: String? = null,
    val assistPlayerId: String? = null,
    val assistPlayerName: String? = null,
    val assistPlayerPhotoUrl: String? = null,
    val playerNationality: String? = null
)

data class TeamStandingRow(
    val rank: Int,
    val teamId: Int,
    val teamName: String,
    val teamLogoUrl: String? = null,
    val played: Int,
    val wins: Int = 0,
    val draws: Int = 0,
    val losses: Int = 0,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val goalDiff: Int,
    val points: Int,
    val zoneLabel: String? = null,
    val zoneType: StandingZoneType = StandingZoneType.NONE,
    val form: String? = null
)

data class PlayerStatLeader(
    val playerId: String,
    val name: String,
    val teamName: String,
    val teamLogoUrl: String? = null,
    val photoUrl: String? = null,
    val nationality: String? = null,
    val countryFlagEmoji: String? = null,
    val goals: Int = 0,
    val assists: Int = 0,
    val appearances: Int = 0,
    val position: String = ""
)

data class KeyPlayerSpotlight(
    val id: String,
    val name: String,
    val photoUrl: String? = null,
    val goals: Int = 0,
    val assists: Int = 0,
    val appearances: Int = 0,
    val position: String = "",
    val nationality: String? = null
)

data class KeyPlayerComparison(
    val category: String,
    val homePlayer: KeyPlayerSpotlight? = null,
    val awayPlayer: KeyPlayerSpotlight? = null
)

data class RecentFormMatch(
    val opponentName: String,
    val opponentLogoUrl: String? = null,
    val scoreLabel: String,
    val result: String,
    val isHome: Boolean = true
)

data class TeamFormSummary(
    val sampleSize: Int = 5,
    val recentMatches: List<RecentFormMatch> = emptyList(),
    val wins: Int = 0,
    val winPct: Int = 0,
    val bothTeamsScored: Int = 0,
    val bothTeamsScoredPct: Int = 0,
    val over25Goals: Int = 0,
    val over25GoalsPct: Int = 0,
    val scoredFirst: Int = 0,
    val scoredFirstPct: Int = 0,
    val concededFirst: Int = 0,
    val concededFirstPct: Int = 0,
    val winOrDraw: Int = 0,
    val winOrDrawPct: Int = 0,
    val firstHalfWins: Int = 0,
    val firstHalfWinsPct: Int = 0,
    val cleanSheets: Int = 0,
    val cleanSheetsPct: Int = 0,
    val goalsConcededAvg: Double = 0.0,
    val expectedGoalsAvg: Double = 0.0
)

data class HeadToHeadSummary(
    val homeWins: Int = 0,
    val draws: Int = 0,
    val awayWins: Int = 0,
    val recentMeetings: List<RecentFormMatch> = emptyList()
)

data class CompetitionOverviewBundle(
    val category: CompetitionCategory,
    val competitionName: String,
    val logoUrl: String? = null,
    val standings: List<TeamStandingRow> = emptyList(),
    val topScorers: List<PlayerStatLeader> = emptyList(),
    val topAssists: List<PlayerStatLeader> = emptyList(),
    val upcomingMatches: List<FootballMatch> = emptyList(),
    val leagueSlug: String? = null,
    val lastSyncedAt: String? = null,
    val availabilityNote: String? = null,
    val homeStandings: List<TeamStandingRow> = emptyList(),
    val awayStandings: List<TeamStandingRow> = emptyList()
)

data class ClubOverviewBundle(
    val teamId: Int,
    val teamName: String,
    val teamLogoUrl: String? = null,
    val competitionCategory: CompetitionCategory,
    val competitionName: String? = null,
    val coachName: String? = null,
    val coachPhotoUrl: String? = null,
    val squad: List<MatchPlayer> = emptyList(),
    val upcomingMatches: List<FootballMatch> = emptyList(),
    val stadiumName: String? = null,
    val lastSyncedAt: String? = null
)

data class MatchHighlightClip(
    val id: String,
    val title: String,
    val videoUrl: String,
    val thumbnailUrl: String? = null,
    val minute: String? = null,
    val isEmbedOnly: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val durationLabel: String? = null,
    val descriptionSummary: String? = null,
    val publishedAtMs: Long? = null,
    val youtubeVideoId: String? = null
)

data class MatchLiveStreamSource(
    val id: String,
    val label: String,
    val streamUrl: String,
    val streamType: String = "HLS",
    val userAgent: String? = null,
    val referer: String? = null,
    val origin: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val drmLicenseUrl: String? = null,
    val drmScheme: String? = null
)

data class MatchDetailBundle(
    val matchId: String,
    val roundLabel: String? = null,
    val homeLineup: TeamLineup? = null,
    val awayLineup: TeamLineup? = null,
    val stats: List<MatchStatRow> = emptyList(),
    val events: List<MatchTimelineEvent> = emptyList(),
    val liveCommentary: List<String> = emptyList(),
    val overallStandings: List<TeamStandingRow> = emptyList(),
    val homeStandings: List<TeamStandingRow> = emptyList(),
    val awayStandings: List<TeamStandingRow> = emptyList(),
    val keyPlayers: List<KeyPlayerComparison> = emptyList(),
    val homeForm: TeamFormSummary? = null,
    val awayForm: TeamFormSummary? = null,
    val headToHead: HeadToHeadSummary? = null,
    val venue: String? = null,
    val referee: String? = null,
    val attendance: String? = null,
    val topScorers: List<PlayerStatLeader> = emptyList(),
    val topAssists: List<PlayerStatLeader> = emptyList(),
    val highlights: List<MatchHighlightClip> = emptyList(),
    val liveStreams: List<MatchLiveStreamSource> = emptyList(),
    val dataProviders: List<String> = emptyList(),
    val broadcasts: List<String> = emptyList(),
    val lastSyncedAt: String? = null,
    val availabilityNote: String? = null,
    val shotMap: List<MatchShotEvent> = emptyList(),
    val momentum: List<MatchMomentumPoint> = emptyList(),
    val playerOfTheMatchId: String? = null
)
