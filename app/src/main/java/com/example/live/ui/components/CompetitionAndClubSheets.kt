package com.example.live.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.live.data.models.ClubOverviewBundle
import com.example.live.data.models.CompetitionOverviewBundle
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.PlayerStatLeader
import com.example.live.domain.models.MatchWithChannels

private enum class CompetitionTab(val label: String) {
    TABLE("Table"),
    SCORERS("Top Scorers"),
    ASSISTS("Assists"),
    FIXTURES("Fixtures")
}

@Composable
fun CompetitionOverviewSheet(
    bundle: CompetitionOverviewBundle,
    isLoading: Boolean,
    onLeaderClick: (PlayerStatLeader) -> Unit,
    onClubClick: (teamId: Int, teamName: String, teamLogoUrl: String?) -> Unit,
    onMatchClick: (FootballMatch) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember(bundle.category) { mutableStateOf(CompetitionTab.TABLE) }
    var standingsFilter by remember(bundle.category) { mutableStateOf(StandingsFilterTab.OVERALL) }
    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScoreCenterColors.BgBlack)
            .statusBarsPadding()
            .testTag("competition_overview_sheet")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ScoreCenterColors.CardBg)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("competition_sheet_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            if (!bundle.logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = bundle.logoUrl,
                    contentDescription = bundle.competitionName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
            } else {
                Icon(
                    imageVector = Icons.Rounded.SportsSoccer,
                    contentDescription = null,
                    tint = ScoreCenterColors.AccentBlue,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bundle.competitionName,
                    color = ScoreCenterColors.TextWhite,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Standings, Top Scorers & Upcoming Schedule",
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.5.sp
                )
            }
            if (isLoading) {
                CircularProgressIndicator(
                    color = ScoreCenterColors.AccentBlue,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(18.dp)
                )
            }
        }

        // Segmented Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ScoreCenterColors.CardBg)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            CompetitionTab.entries.forEach { tab ->
                val active = tab == selectedTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (active) Color.White else Color.Transparent)
                        .clickable { selectedTab = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) Color.Black else ScoreCenterColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                CompetitionTab.TABLE -> {
                    item {
                        StandingsSegmentToggle(
                            selected = standingsFilter,
                            onSelect = { standingsFilter = it }
                        )
                    }
                    val activeRows = when (standingsFilter) {
                        StandingsFilterTab.OVERALL -> bundle.standings
                        StandingsFilterTab.HOME -> bundle.homeStandings
                        StandingsFilterTab.AWAY -> bundle.awayStandings
                    }
                    if (activeRows.isEmpty() &&
                        standingsFilter != StandingsFilterTab.OVERALL &&
                        bundle.standings.isNotEmpty()
                    ) {
                        item {
                            EmptySectionNote(
                                "${standingsFilter.label} split standings are not available for this competition. Tap Overall to view the main table."
                            )
                        }
                    } else {
                        item {
                            StandingsTableCard(
                                title = if (standingsFilter == StandingsFilterTab.OVERALL) {
                                    "${bundle.competitionName} Table"
                                } else {
                                    "${bundle.competitionName} · ${standingsFilter.label}"
                                },
                                rows = activeRows,
                                homeTeamId = -1,
                                awayTeamId = -1,
                                homeTeamName = "",
                                awayTeamName = "",
                                onTeamClick = { row ->
                                    onClubClick(row.teamId, row.teamName, row.teamLogoUrl)
                                }
                            )
                        }
                    }
                }
                CompetitionTab.SCORERS -> {
                    if (bundle.topScorers.isEmpty()) {
                        item {
                            EmptySectionNote(
                                bundle.availabilityNote
                                    ?: "Top scorers are not available for this competition."
                            )
                        }
                    } else {
                        itemsIndexed(bundle.topScorers, key = { idx, s -> "sc_${idx}_${s.playerId}_${s.name}" }) { idx, leader ->
                            PlayerStatLeaderRow(
                                rank = idx + 1,
                                leader = leader,
                                metricLabel = "Goals",
                                metricValue = leader.goals,
                                onClick = { onLeaderClick(leader) }
                            )
                        }
                    }
                }
                CompetitionTab.ASSISTS -> {
                    if (bundle.topAssists.isEmpty()) {
                        item {
                            EmptySectionNote(
                                bundle.availabilityNote
                                    ?: "Assist leaderboards are not available for this competition."
                            )
                        }
                    } else {
                        itemsIndexed(bundle.topAssists, key = { idx, a -> "as_${idx}_${a.playerId}_${a.name}" }) { idx, leader ->
                            PlayerStatLeaderRow(
                                rank = idx + 1,
                                leader = leader,
                                metricLabel = "Assists",
                                metricValue = leader.assists,
                                onClick = { onLeaderClick(leader) }
                            )
                        }
                    }
                }
                CompetitionTab.FIXTURES -> {
                    if (bundle.upcomingMatches.isEmpty()) {
                        item {
                            EmptySectionNote("No upcoming matches cached for ${bundle.competitionName}. Open Upcoming tab to sync the full month schedule.")
                        }
                    } else {
                        items(bundle.upcomingMatches.distinctBy { it.id }, key = { it.id }) { m ->
                            FootballMatchCard(
                                item = MatchWithChannels(m, emptyList()),
                                showDateBadge = true,
                                onMatchClick = { onMatchClick(m) }
                            )
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun PlayerStatLeaderRow(
    rank: Int,
    leader: PlayerStatLeader,
    metricLabel: String,
    metricValue: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ScoreCenterColors.CardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$rank",
            color = if (rank <= 3) ScoreCenterColors.AccentBlue else ScoreCenterColors.TextMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.width(24.dp)
        )
        PlayerAvatarPortrait(
            name = leader.name,
            photoUrl = leader.photoUrl,
            countryFlagEmoji = leader.countryFlagEmoji,
            size = 44.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = leader.name,
                color = ScoreCenterColors.TextWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!leader.teamLogoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = leader.teamLogoUrl,
                        contentDescription = leader.teamName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                }
                Text(
                    text = buildString {
                        append(leader.teamName)
                        if (leader.appearances > 0) append(" · ${leader.appearances} apps")
                    },
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(ScoreCenterColors.AccentBlue.copy(alpha = 0.18f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$metricValue",
                    color = ScoreCenterColors.AccentBlue,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text(
                    text = metricLabel,
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 9.5.sp
                )
            }
        }
    }
}

private enum class ClubSheetTab(val label: String) {
    SQUAD("Squad"),
    FIXTURES("Fixtures")
}

@Composable
fun ClubOverviewSheet(
    bundle: ClubOverviewBundle,
    isLoading: Boolean,
    onPlayerClick: (MatchPlayer) -> Unit,
    onMatchClick: (FootballMatch) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember(bundle.teamId, bundle.teamName) { mutableStateOf(ClubSheetTab.SQUAD) }
    BackHandler(onBack = onBack)

    val groupedSquad = remember(bundle.squad) {
        val order = listOf("GK", "DEF", "MID", "FWD")
        order.mapNotNull { pos ->
            val players = bundle.squad.filter { it.position.equals(pos, ignoreCase = true) }
            if (players.isEmpty()) null else pos to players
        } + bundle.squad.filter { p ->
            order.none { it.equals(p.position, ignoreCase = true) }
        }.let { others -> if (others.isEmpty()) emptyList() else listOf("SQUAD" to others) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScoreCenterColors.BgBlack)
            .statusBarsPadding()
            .testTag("club_overview_sheet")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ScoreCenterColors.CardBg)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("club_sheet_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            TeamBadge(logoUrl = bundle.teamLogoUrl, teamName = bundle.teamName, sizeDp = 36)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bundle.teamName,
                    color = ScoreCenterColors.TextWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = bundle.competitionName ?: bundle.competitionCategory.displayName,
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 12.sp
                )
            }
            if (isLoading) {
                CircularProgressIndicator(
                    color = ScoreCenterColors.AccentBlue,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(18.dp)
                )
            }
        }

        // Squad / Fixtures Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ScoreCenterColors.CardBg)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            ClubSheetTab.entries.forEach { tab ->
                val active = tab == selectedTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (active) Color.White else Color.Transparent)
                        .clickable { selectedTab = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) Color.Black else ScoreCenterColors.TextMuted,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                ClubSheetTab.SQUAD -> {
                    if (!bundle.coachName.isNullOrBlank()) {
                        item {
                            ScoreSectionCard(title = "Manager") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PlayerAvatarPortrait(
                                        name = bundle.coachName,
                                        photoUrl = bundle.coachPhotoUrl,
                                        size = 44.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = bundle.coachName,
                                        color = ScoreCenterColors.TextWhite,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (groupedSquad.isEmpty()) {
                        item {
                            EmptySectionNote("Official club squad roster will load once available.")
                        }
                    } else {
                        groupedSquad.forEach { (posGroup, players) ->
                            item {
                                Text(
                                    text = when (posGroup) {
                                        "GK" -> "Goalkeepers"
                                        "DEF" -> "Defenders"
                                        "MID" -> "Midfielders"
                                        "FWD" -> "Forwards"
                                        else -> "Squad"
                                    },
                                    color = ScoreCenterColors.AccentBlue,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                )
                            }
                            items(players.distinctBy { "${it.id}_${it.name}" }, key = { "club_sq_${it.id}_${it.name}" }) { player ->
                                LineupPlayerRow(
                                    player = player,
                                    accentColor = ScoreCenterColors.AccentBlue,
                                    onClick = { onPlayerClick(player) }
                                )
                            }
                        }
                    }
                }
                ClubSheetTab.FIXTURES -> {
                    if (bundle.upcomingMatches.isEmpty()) {
                        item {
                            EmptySectionNote("No upcoming matches cached for ${bundle.teamName} in the 2-month calendar.")
                        }
                    } else {
                        items(bundle.upcomingMatches.distinctBy { it.id }, key = { it.id }) { m ->
                            FootballMatchCard(
                                item = MatchWithChannels(m, emptyList()),
                                showDateBadge = true,
                                onMatchClick = { onMatchClick(m) }
                            )
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun EmptySectionNote(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ScoreCenterColors.CardBg)
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = ScoreCenterColors.TextMuted,
            fontSize = 13.sp
        )
    }
}
