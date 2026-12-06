package com.example.live.data.api

import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballMatch
import java.util.Locale

enum class HighlightChannelTier(val rankBonus: Int) {
    RIGHTSHOLDER_BROADCASTER(40),
    CONFEDERATION_OFFICIAL(35),
    LEAGUE_OFFICIAL(30),
    CLUB_OFFICIAL(20),
    SPORTS_NETWORK(10)
}

data class ApprovedHighlightChannel(
    val channelId: String,
    val internalTag: String,
    val handle: String? = null,
    val primaryCompetitions: Set<CompetitionCategory> = emptySet(),
    val keywordHints: Set<String> = emptySet(),
    val clubHints: Set<String> = emptySet(),
    val tier: HighlightChannelTier = HighlightChannelTier.LEAGUE_OFFICIAL,
    val priority: Int = 5,
    val isOfficialVerified: Boolean = true
) {
    val uploadsPlaylistId: String
        get() = if (channelId.startsWith("UC") && channelId.length == 24) {
            "UU" + channelId.substring(2)
        } else {
            channelId
        }
}

/**
 * Internal curated registry of verified official football broadcaster, confederation, league,
 * and club YouTube channel IDs.
 * Never exposed to UI labels or attribution text.
 */
object ApprovedYouTubeHighlightChannels {

    private val CHANNEL_ID_REGEX = Regex("^UC[A-Za-z0-9_-]{22}$")

    val CURATED_CHANNELS: List<ApprovedHighlightChannel> = listOf(
        // Rightsholder broadcasters & confederations (highest verification priority)
        ApprovedHighlightChannel(
            channelId = "UCJUCcJUeh0Cz2xyKwkw5Q1w",
            internalTag = "bein_sports_mena",
            handle = "@beINSPORTS",
            primaryCompetitions = setOf(
                CompetitionCategory.CHAMPIONS_LEAGUE,
                CompetitionCategory.EUROPA_LEAGUE,
                CompetitionCategory.PREMIER_LEAGUE,
                CompetitionCategory.LA_LIGA,
                CompetitionCategory.LIGUE_1,
                CompetitionCategory.SERIE_A
            ),
            keywordHints = setOf(
                "champions", "premier league", "laliga", "serie a", "ligue 1",
                "caf", "afc", "arab", "bein", "europa", "world cup", "afcon"
            ),
            tier = HighlightChannelTier.RIGHTSHOLDER_BROADCASTER,
            priority = 1
        ),
        ApprovedHighlightChannel(
            channelId = "UCUPvZG-5k_eiXAhyDBHzgnw",
            internalTag = "uefa_official",
            handle = "@UEFA",
            primaryCompetitions = setOf(
                CompetitionCategory.CHAMPIONS_LEAGUE,
                CompetitionCategory.EUROPA_LEAGUE
            ),
            keywordHints = setOf("champions league", "europa", "conference", "uefa", "nations league", "euro"),
            tier = HighlightChannelTier.CONFEDERATION_OFFICIAL,
            priority = 1
        ),
        ApprovedHighlightChannel(
            channelId = "UCpcTrCXblq78GZrTUTLWeBw",
            internalTag = "fifa_official",
            handle = "@fifa",
            primaryCompetitions = setOf(CompetitionCategory.ALL, CompetitionCategory.OTHER),
            keywordHints = setOf("fifa", "world cup", "club world", "intercontinental", "international"),
            tier = HighlightChannelTier.CONFEDERATION_OFFICIAL,
            priority = 1
        ),

        // Official domestic league channels
        ApprovedHighlightChannel(
            channelId = "UCG5qGWdu8nIRZqJ_GgDwQ-w",
            internalTag = "epl_official",
            handle = "@premierleague",
            primaryCompetitions = setOf(CompetitionCategory.PREMIER_LEAGUE),
            keywordHints = setOf("premier league", "epl", "england"),
            tier = HighlightChannelTier.LEAGUE_OFFICIAL,
            priority = 1
        ),
        ApprovedHighlightChannel(
            channelId = "UCTv-XvfzLX3i4IGWAm4sbmA",
            internalTag = "laliga_official",
            handle = "@LaLiga",
            primaryCompetitions = setOf(CompetitionCategory.LA_LIGA),
            keywordHints = setOf("la liga", "laliga", "copa del rey", "spain"),
            tier = HighlightChannelTier.LEAGUE_OFFICIAL,
            priority = 1
        ),
        ApprovedHighlightChannel(
            channelId = "UC6UL29enLNe4mqwTfAyeNuw",
            internalTag = "bundesliga_official",
            handle = "@bundesliga",
            primaryCompetitions = setOf(CompetitionCategory.BUNDESLIGA),
            keywordHints = setOf("bundesliga", "dfb", "germany"),
            tier = HighlightChannelTier.LEAGUE_OFFICIAL,
            priority = 1
        ),
        ApprovedHighlightChannel(
            channelId = "UCBJeMCIeLQos7wacox4hmLQ",
            internalTag = "seriea_official",
            handle = "@seriea",
            primaryCompetitions = setOf(CompetitionCategory.SERIE_A),
            keywordHints = setOf("serie a", "coppa italia", "italy"),
            tier = HighlightChannelTier.LEAGUE_OFFICIAL,
            priority = 1
        ),
        ApprovedHighlightChannel(
            channelId = "UCQsH5XtIcJ_tcD2Yg9K9W9Q",
            internalTag = "ligue1_official",
            handle = "@Ligue1",
            primaryCompetitions = setOf(CompetitionCategory.LIGUE_1),
            keywordHints = setOf("ligue 1", "coupe de france", "france"),
            tier = HighlightChannelTier.LEAGUE_OFFICIAL,
            priority = 1
        ),
        ApprovedHighlightChannel(
            channelId = "UCqXAWrjSgLb0EPa_icPt-pw",
            internalTag = "spl_official",
            handle = "@spl_en",
            primaryCompetitions = setOf(CompetitionCategory.SAUDI_PRO_LEAGUE),
            keywordHints = setOf("saudi", "roshn", "spl", "king's cup"),
            tier = HighlightChannelTier.LEAGUE_OFFICIAL,
            priority = 1
        ),

        // Official rightsholder sports networks
        ApprovedHighlightChannel(
            channelId = "UCNAf1k0yIjyGu3k9BwAg3lg",
            internalTag = "sky_pl",
            handle = "@SkySportsFootball",
            primaryCompetitions = setOf(CompetitionCategory.PREMIER_LEAGUE),
            keywordHints = setOf("premier league", "fa cup", "carabao", "efl"),
            tier = HighlightChannelTier.RIGHTSHOLDER_BROADCASTER,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UCyFpI1Ft7ZhxA06je0R3MDg",
            internalTag = "nbc_pl",
            handle = "@NBCSportsSoccer",
            primaryCompetitions = setOf(CompetitionCategory.PREMIER_LEAGUE),
            keywordHints = setOf("premier league"),
            tier = HighlightChannelTier.RIGHTSHOLDER_BROADCASTER,
            priority = 3
        ),
        ApprovedHighlightChannel(
            channelId = "UCpVhuDR_SKswWJHSzMCINow",
            internalTag = "golazo_ucl",
            handle = "@CBSSportsGolazo",
            primaryCompetitions = setOf(
                CompetitionCategory.CHAMPIONS_LEAGUE,
                CompetitionCategory.EUROPA_LEAGUE,
                CompetitionCategory.SERIE_A
            ),
            keywordHints = setOf("champions league", "europa", "serie a", "concacaf"),
            tier = HighlightChannelTier.RIGHTSHOLDER_BROADCASTER,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UC6c1z7bA__85CIWZ_jpCK-Q",
            internalTag = "espn_multi",
            handle = "@ESPNFC",
            primaryCompetitions = setOf(
                CompetitionCategory.LA_LIGA,
                CompetitionCategory.BUNDESLIGA,
                CompetitionCategory.PREMIER_LEAGUE
            ),
            keywordHints = setOf("la liga", "bundesliga", "fa cup", "carabao", "eredivisie"),
            tier = HighlightChannelTier.SPORTS_NETWORK,
            priority = 3
        ),
        ApprovedHighlightChannel(
            channelId = "UCSZ21xyG8w_33KriMM69IxQ",
            internalTag = "dazn_multi",
            handle = "@DAZNFootball",
            primaryCompetitions = setOf(
                CompetitionCategory.SERIE_A,
                CompetitionCategory.LA_LIGA,
                CompetitionCategory.BUNDESLIGA,
                CompetitionCategory.CHAMPIONS_LEAGUE
            ),
            keywordHints = setOf("serie a", "la liga", "bundesliga", "champions", "club world"),
            tier = HighlightChannelTier.SPORTS_NETWORK,
            priority = 4
        ),

        // Official major club channels (always verified fallback for club fixtures)
        ApprovedHighlightChannel(
            channelId = "UCWV3obpZVGgJ3j9FVhEjF2Q",
            internalTag = "club_realmadrid",
            handle = "@realmadrid",
            primaryCompetitions = setOf(CompetitionCategory.LA_LIGA, CompetitionCategory.CHAMPIONS_LEAGUE),
            clubHints = setOf("real madrid"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UC14UlmYlSNiQCBe9Eookf_A",
            internalTag = "club_barcelona",
            handle = "@FCBarcelona",
            primaryCompetitions = setOf(CompetitionCategory.LA_LIGA, CompetitionCategory.CHAMPIONS_LEAGUE),
            clubHints = setOf("barcelona", "barca"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UCpryVRk_VDudG8SHXgWcG0w",
            internalTag = "club_arsenal",
            handle = "@arsenal",
            primaryCompetitions = setOf(CompetitionCategory.PREMIER_LEAGUE, CompetitionCategory.CHAMPIONS_LEAGUE),
            clubHints = setOf("arsenal"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UC9LQwHZoucFT94I2h6JOcjw",
            internalTag = "club_liverpool",
            handle = "@LiverpoolFC",
            primaryCompetitions = setOf(CompetitionCategory.PREMIER_LEAGUE, CompetitionCategory.CHAMPIONS_LEAGUE),
            clubHints = setOf("liverpool"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UCkzCjdRMrW2vXLx8mvPVLdQ",
            internalTag = "club_mancity",
            handle = "@mancity",
            primaryCompetitions = setOf(CompetitionCategory.PREMIER_LEAGUE, CompetitionCategory.CHAMPIONS_LEAGUE),
            clubHints = setOf("manchester city", "man city"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UC6yW44UGJJBvYT8C7CRg2Tg",
            internalTag = "club_manutd",
            handle = "@manutd",
            primaryCompetitions = setOf(CompetitionCategory.PREMIER_LEAGUE, CompetitionCategory.EUROPA_LEAGUE),
            clubHints = setOf("manchester united", "man united", "man utd"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UCt9a_qP9ByHDUAFf-36-bSA",
            internalTag = "club_psg",
            handle = "@PSG",
            primaryCompetitions = setOf(CompetitionCategory.LIGUE_1, CompetitionCategory.CHAMPIONS_LEAGUE),
            clubHints = setOf("paris saint-germain", "paris sg", "psg"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        ),
        ApprovedHighlightChannel(
            channelId = "UCZkcxFIsqW5htimoUQKA0iA",
            internalTag = "club_bayern",
            handle = "@fcbayern",
            primaryCompetitions = setOf(CompetitionCategory.BUNDESLIGA, CompetitionCategory.CHAMPIONS_LEAGUE),
            clubHints = setOf("bayern munich", "bayern munchen", "bayern"),
            tier = HighlightChannelTier.CLUB_OFFICIAL,
            priority = 2
        )
    )

    fun isValidChannelId(channelId: String): Boolean {
        return CHANNEL_ID_REGEX.matches(channelId.trim())
    }

    fun isApprovedChannel(
        channelId: String,
        channels: List<ApprovedHighlightChannel> = CURATED_CHANNELS
    ): Boolean {
        val clean = channelId.trim()
        return clean.isNotBlank() && channels.any { it.channelId == clean && it.isOfficialVerified }
    }

    fun findChannel(
        channelId: String,
        channels: List<ApprovedHighlightChannel> = CURATED_CHANNELS
    ): ApprovedHighlightChannel? {
        return channels.firstOrNull { it.channelId == channelId.trim() }
    }

    fun selectChannelsForMatch(
        match: FootballMatch,
        maxChannels: Int = 7,
        channels: List<ApprovedHighlightChannel> = CURATED_CHANNELS
    ): List<ApprovedHighlightChannel> {
        val valid = channels.filter { isValidChannelId(it.channelId) }
        if (valid.isEmpty()) return emptyList()

        val compNameLower = "${match.competitionName} ${match.competitionCountry}".lowercase(Locale.US)
        val teamsLower = "${match.homeTeam.name} ${match.awayTeam.name}".lowercase(Locale.US)

        val scored = valid.map { ch ->
            var score = ch.tier.rankBonus
            if (match.competitionCategory != CompetitionCategory.OTHER &&
                match.competitionCategory != CompetitionCategory.ALL &&
                match.competitionCategory in ch.primaryCompetitions
            ) {
                score += 100
            }
            if (ch.keywordHints.any { hint -> compNameLower.contains(hint) }) {
                score += 45
            }
            if (ch.clubHints.any { hint -> teamsLower.contains(hint) }) {
                score += 110
            }
            if (match.involvesSaudiClub && CompetitionCategory.SAUDI_PRO_LEAGUE in ch.primaryCompetitions) {
                score += 90
            }
            if (ch.internalTag == "fifa_official" &&
                (compNameLower.contains("world cup") || compNameLower.contains("fifa") || compNameLower.contains("friendly"))
            ) {
                score += 120
            }
            score -= ch.priority
            ch to score
        }.sortedByDescending { it.second }

        return scored.map { it.first }.take(maxChannels.coerceAtLeast(1))
    }
}
