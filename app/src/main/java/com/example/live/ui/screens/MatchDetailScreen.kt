package com.example.live.ui.screens

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchStatus
import com.example.live.data.models.PredictionChoice
import com.example.live.data.models.TeamSide
import com.example.live.data.repositories.BroadcastMatchConfidence
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.components.ChannelLogoBadge
import com.example.live.ui.components.ChannelPickerMappingDialog
import com.example.live.ui.components.FootballPitchView
import com.example.live.ui.components.HeadToHeadCard
import com.example.live.ui.components.KeyPlayersCard
import com.example.live.ui.components.LineupPlayerRow
import com.example.live.ui.components.LiveBadgePill
import com.example.live.ui.components.MatchCommentaryCard
import com.example.live.ui.components.MatchInfoCard
import com.example.live.ui.components.MatchStatsBreakdownCard
import com.example.live.ui.components.MatchTimelineEventCard
import com.example.live.ui.components.PredictionsCard
import com.example.live.ui.components.RecentFormCard
import com.example.live.ui.components.ScoreCenterColors
import com.example.live.ui.components.StandingsFilterTab
import com.example.live.ui.components.StandingsSegmentToggle
import com.example.live.ui.components.StandingsTableCard
import com.example.live.ui.components.TeamBadge
import com.example.ui.components.BeyondWaveLoader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

private enum class PrimaryMatchTab(val label: String, val tag: String) {
    MATCH("Match", "primary_tab_match"),
    WATCH_AND_LIVE("Watch & Notes", "primary_tab_broadcasts")
}

private enum class MatchSubPill(val label: String, val tag: String) {
    DETAILS("Details", "match_tab_details"),
    LINEUPS("Lineups", "match_tab_lineups"),
    STATS("Stats", "match_tab_stats"),
    STANDINGS("Standings", "match_tab_standings")
}

@Composable
fun MatchDetailScreen(
    matchWithChannels: MatchWithChannels,
    allChannels: List<LiveChannel>,
    detailBundle: MatchDetailBundle? = null,
    isLoadingDetails: Boolean = false,
    detailError: String? = null,
    onRefreshDetails: () -> Unit = {},
    onWatchChannel: (LiveChannel) -> Unit,
    onAssignChannelToMatch: (LiveChannel) -> Unit,
    onOpenLiveSettings: () -> Unit,
    onBack: () -> Unit,
    onPlayerClick: (com.example.live.data.models.MatchPlayer) -> Unit = {},
    onLeaderClick: (com.example.live.data.models.PlayerStatLeader) -> Unit = {},
    onClubClick: (teamId: Int, teamName: String, teamLogoUrl: String?, com.example.live.data.models.CompetitionCategory) -> Unit = { _, _, _, _ -> },
    onCompetitionClick: (com.example.live.data.models.CompetitionCategory) -> Unit = {},
    onSearchChannels: (suspend (String) -> List<LiveChannel>)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val match = matchWithChannels.match
    val listState = rememberLazyListState()
    val isCollapsedHeader by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 }
    }

    var primaryTab by remember { mutableStateOf(PrimaryMatchTab.MATCH) }
    var activeSubPill by remember { mutableStateOf(MatchSubPill.DETAILS) }
    var selectedPitchSide by remember { mutableStateOf(TeamSide.HOME) }
    var standingsFilter by remember { mutableStateOf(StandingsFilterTab.OVERALL) }
    var selectedPrediction by remember { mutableStateOf<PredictionChoice?>(null) }
    var reminderEnabled by remember { mutableStateOf(false) }
    var showChannelPicker by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    val homeLineup = detailBundle?.homeLineup
    val awayLineup = detailBundle?.awayLineup
    val selectedLineup = if (selectedPitchSide == TeamSide.AWAY) awayLineup else homeLineup
    val selectedAccent = if (selectedPitchSide == TeamSide.AWAY) Color(0xFFF59E0B) else ScoreCenterColors.AccentBlue
    val primaryMatched = matchWithChannels.matchedChannels.firstOrNull()
    val primaryChannel = primaryMatched?.channel
    val tnum = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScoreCenterColors.BgBlack)
            .statusBarsPadding()
            .testTag("match_detail_screen")
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ScoreCenterColors.CardBg)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("match_detail_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ScoreCenterColors.TextWhite
                )
            }

            if (isCollapsedHeader) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TeamBadge(logoUrl = match.homeTeam.logoUrl, teamName = match.homeTeam.name, sizeDp = 26)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = centerHeroMainLabel(match),
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        style = tnum
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    TeamBadge(logoUrl = match.awayTeam.logoUrl, teamName = match.awayTeam.name, sizeDp = 26)
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onCompetitionClick(match.competitionCategory) }
                        .testTag("match_competition_header"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = listOfNotNull(
                            match.competitionCountry.takeIf { it.isNotBlank() },
                            match.competitionName
                        ).joinToString(", "),
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = detailBundle?.roundLabel ?: match.dateKey,
                        color = ScoreCenterColors.AccentBlue,
                        fontSize = 11.5.sp,
                        maxLines = 1
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLoadingDetails) {
                    CircularProgressIndicator(
                        color = ScoreCenterColors.AccentBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .size(18.dp)
                    )
                } else {
                    IconButton(
                        onClick = onRefreshDetails,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("match_detail_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh Match Details",
                            tint = ScoreCenterColors.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        reminderEnabled = !reminderEnabled
                        Toast.makeText(
                            context,
                            if (reminderEnabled) "Match alerts enabled" else "Match alerts turned off",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (reminderEnabled) Icons.Rounded.NotificationsActive else Icons.Outlined.Notifications,
                        contentDescription = "Match Alerts",
                        tint = if (reminderEnabled) ScoreCenterColors.AccentBlue else ScoreCenterColors.TextWhite,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = {
                        val shareText = "${match.homeTeam.name} vs ${match.awayTeam.name} · ${match.competitionName} (${match.localKickoffTimeFormatted})"
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Match"))
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share Match",
                        tint = ScoreCenterColors.TextWhite,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Scrollable Match Center Body
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("match_detail_list"),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Item 0: Hero Scoreboard + Primary 2-Tab Bar (Match | Watch & Notes)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ScoreCenterColors.CardBg)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Home Crest & Name (clickable -> Club Squad Sheet)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onClubClick(
                                        match.homeTeam.id,
                                        match.homeTeam.name,
                                        match.homeTeam.logoUrl,
                                        match.competitionCategory
                                    )
                                }
                                .testTag("match_home_club_button"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TeamBadge(logoUrl = match.homeTeam.logoUrl, teamName = match.homeTeam.name, sizeDp = 56)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = match.homeTeam.name,
                                color = ScoreCenterColors.TextWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Center Date / Countdown or Live Score / Time
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (match.isLive) {
                                LiveBadgePill(text = "LIVE ${match.liveTimeOrKickoffLabel}")
                                Spacer(modifier = Modifier.height(6.dp))
                            } else {
                                Text(
                                    text = shortDayMonth(match),
                                    color = ScoreCenterColors.TextMuted,
                                    fontSize = 11.5.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }

                            Text(
                                text = centerHeroMainLabel(match),
                                color = ScoreCenterColors.TextWhite,
                                fontSize = if (match.homeScore != null && match.awayScore != null) 28.sp else 24.sp,
                                fontWeight = FontWeight.Bold,
                                style = tnum
                            )

                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (match.status == MatchStatus.FINISHED) "Full Time" else match.localKickoffTimeFormatted,
                                color = ScoreCenterColors.TextMuted,
                                fontSize = 12.sp,
                                style = tnum
                            )
                        }

                        // Away Crest & Name (clickable -> Club Squad Sheet)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onClubClick(
                                        match.awayTeam.id,
                                        match.awayTeam.name,
                                        match.awayTeam.logoUrl,
                                        match.competitionCategory
                                    )
                                }
                                .testTag("match_away_club_button"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TeamBadge(logoUrl = match.awayTeam.logoUrl, teamName = match.awayTeam.name, sizeDp = 56)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = match.awayTeam.name,
                                color = ScoreCenterColors.TextWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Primary 2-Tab Bar
                    Row(modifier = Modifier.fillMaxWidth()) {
                        PrimaryMatchTab.entries.forEach { tab ->
                            val selected = tab == primaryTab
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clickable { primaryTab = tab }
                                    .padding(top = 8.dp)
                                    .testTag(tab.tag),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = tab.label,
                                    color = if (selected) ScoreCenterColors.TextWhite else ScoreCenterColors.TextMuted,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(
                                            if (selected) ScoreCenterColors.AccentBlue else ScoreCenterColors.Divider
                                        )
                                )
                            }
                        }
                    }
                }
            }

            if (primaryTab == PrimaryMatchTab.MATCH) {
                // Item 1: 4 Rounded Sub-Pills (Details | Lineups | Stats | Standings)
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("match_tabs_row")
                    ) {
                        items(MatchSubPill.entries, key = { it.name }) { pill ->
                            val selected = pill == activeSubPill
                            val pillScale by androidx.compose.animation.core.animateFloatAsState(
                                targetValue = if (selected) 1.05f else 1f,
                                label = "subpill_scale"
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .graphicsLayer {
                                        scaleX = pillScale
                                        scaleY = pillScale
                                    }
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (selected) Color.White else ScoreCenterColors.CardBg)
                                    .clickable { activeSubPill = pill }
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                                    .testTag(pill.tag),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = pill.label,
                                    color = if (selected) Color.Black else ScoreCenterColors.TextMuted,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                if (!detailError.isNullOrBlank() && detailBundle == null && !isLoadingDetails) {
                    item {
                        Box(modifier = Modifier.padding(horizontal = 14.dp)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ScoreCenterColors.CardBg)
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(detailError, color = ScoreCenterColors.TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = onRefreshDetails,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                                ) {
                                    Text("Retry", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                when (activeSubPill) {
                    MatchSubPill.DETAILS -> {
                        item {
                            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                PredictionsCard(
                                    match = match,
                                    selectedPrediction = selectedPrediction,
                                    onSelectPrediction = { selectedPrediction = it }
                                )
                            }
                        }
                        item {
                            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                MatchInfoCard(
                                    match = match,
                                    roundLabel = detailBundle?.roundLabel,
                                    venue = detailBundle?.venue ?: match.venueName,
                                    referee = detailBundle?.referee,
                                    attendance = detailBundle?.attendance,
                                    primaryChannel = primaryChannel,
                                    onWatchClick = {
                                        if (primaryChannel != null) {
                                            onWatchChannel(primaryChannel)
                                        } else {
                                            showChannelPicker = true
                                        }
                                    },
                                    onAddScheduleClick = {
                                        reminderEnabled = true
                                        Toast.makeText(context, "Added to your match schedule", Toast.LENGTH_SHORT).show()
                                    },
                                    onCompetitionClick = { onCompetitionClick(match.competitionCategory) },
                                    isRecommended = primaryMatched?.isRecommended == true,
                                    isConfirmedMatch = primaryMatched?.confidence == BroadcastMatchConfidence.CONFIRMED_EPG,
                                    isUncertainMatch = primaryMatched?.confidence == BroadcastMatchConfidence.UNCERTAIN_EPG
                                )
                            }
                        }
                        if (isLoadingDetails && (
                                detailBundle == null ||
                                    (detailBundle.events.isEmpty() && detailBundle.stats.isEmpty() && detailBundle.homeLineup == null)
                                )
                        ) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 14.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ScoreCenterColors.CardBg)
                                        .padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BeyondWaveLoader(
                                        subtitle = "Loading match stats & events...",
                                        tint = Color.White,
                                        subtitleColor = ScoreCenterColors.TextMuted
                                    )
                                }
                            }
                        }
                        val keyEvents = detailBundle?.events.orEmpty()
                        if (keyEvents.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Goal Scorers & Match Events",
                                    color = ScoreCenterColors.TextWhite,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                                )
                            }
                            itemsIndexed(
                                items = keyEvents.take(6),
                                key = { idx, ev -> "detail_ev_${idx}_${ev.minute}_${ev.type.name}" }
                            ) { _, ev ->
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    MatchTimelineEventCard(
                                        event = ev,
                                        homeTeamName = match.homeTeam.name,
                                        awayTeamName = match.awayTeam.name,
                                        onPlayerClick = { pId, pName, pPhoto, side, nat ->
                                            val clubName = when (side) {
                                                TeamSide.HOME -> match.homeTeam.name
                                                TeamSide.AWAY -> match.awayTeam.name
                                                else -> null
                                            }
                                            onPlayerClick(
                                                com.example.live.data.models.MatchPlayer(
                                                    id = pId ?: pName.orEmpty(),
                                                    name = pName.orEmpty(),
                                                    jerseyNumber = "",
                                                    position = "",
                                                    photoUrl = pPhoto,
                                                    nationality = nat,
                                                    teamName = clubName
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                        if (detailBundle?.keyPlayers?.isNotEmpty() == true) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    KeyPlayersCard(
                                        comparisons = detailBundle.keyPlayers,
                                        onPlayerClick = { spotlight, isHome ->
                                            onPlayerClick(
                                                com.example.live.data.models.MatchPlayer(
                                                    id = spotlight.id,
                                                    name = spotlight.name,
                                                    jerseyNumber = "",
                                                    position = spotlight.position,
                                                    goals = spotlight.goals,
                                                    assists = spotlight.assists,
                                                    appearances = spotlight.appearances,
                                                    photoUrl = spotlight.photoUrl,
                                                    nationality = spotlight.nationality,
                                                    teamName = if (isHome) match.homeTeam.name else match.awayTeam.name
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                        val twoTeamStandings = detailBundle?.overallStandings.orEmpty().filter { row ->
                            row.teamId == match.homeTeam.id ||
                                row.teamId == match.awayTeam.id ||
                                row.teamName.equals(match.homeTeam.name, ignoreCase = true) ||
                                row.teamName.equals(match.awayTeam.name, ignoreCase = true)
                        }
                        if (twoTeamStandings.isNotEmpty()) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    StandingsTableCard(
                                        title = "Team Standings",
                                        rows = twoTeamStandings,
                                        homeTeamId = match.homeTeam.id,
                                        awayTeamId = match.awayTeam.id,
                                        homeTeamName = match.homeTeam.name,
                                        awayTeamName = match.awayTeam.name,
                                        onTeamClick = { row ->
                                            onClubClick(row.teamId, row.teamName, row.teamLogoUrl, match.competitionCategory)
                                        },
                                        onSeeMore = { activeSubPill = MatchSubPill.STANDINGS }
                                    )
                                }
                            }
                        }
                        if (detailBundle?.topScorers?.isNotEmpty() == true) {
                            item {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Competition Top Scorers",
                                            color = ScoreCenterColors.TextWhite,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "All Leaders",
                                            color = ScoreCenterColors.AccentBlue,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable { onCompetitionClick(match.competitionCategory) }
                                        )
                                    }
                                    detailBundle.topScorers.take(5).forEachIndexed { idx, leader ->
                                        com.example.live.ui.components.PlayerStatLeaderRow(
                                            rank = idx + 1,
                                            leader = leader,
                                            metricLabel = "Goals",
                                            metricValue = leader.goals,
                                            onClick = { onLeaderClick(leader) }
                                        )
                                    }
                                }
                            }
                        }
                        if (detailBundle?.homeForm != null || detailBundle?.awayForm != null) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    RecentFormCard(
                                        homeTeamName = match.homeTeam.name,
                                        awayTeamName = match.awayTeam.name,
                                        homeForm = detailBundle.homeForm,
                                        awayForm = detailBundle.awayForm,
                                        onSeeMore = { activeSubPill = MatchSubPill.STATS }
                                    )
                                }
                            }
                        }
                        if (detailBundle?.headToHead != null) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    HeadToHeadCard(
                                        match = match,
                                        headToHead = detailBundle.headToHead
                                    )
                                }
                            }
                        }
                    }

                    MatchSubPill.LINEUPS -> {
                        item {
                            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                FootballPitchView(
                                    homeTeamName = match.homeTeam.name,
                                    awayTeamName = match.awayTeam.name,
                                    homeLineup = homeLineup,
                                    awayLineup = awayLineup,
                                    selectedSide = selectedPitchSide,
                                    onSelectSide = { selectedPitchSide = it },
                                    onPlayerClick = onPlayerClick
                                )
                            }
                        }

                        val subbedIn = selectedLineup?.subbedInPlayers.orEmpty()
                        if (subbedIn.isNotEmpty()) {
                            item {
                                LineupSectionTitle(
                                    title = "Subbed In (${subbedIn.size})",
                                    accentColor = Color(0xFF4ADE80),
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp)
                                        .testTag("subbed_in_header")
                                )
                            }
                            itemsIndexed(
                                items = subbedIn,
                                key = { idx, player -> "subin_${selectedPitchSide.name}_${idx}_${player.id}" }
                            ) { _, player ->
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    LineupPlayerRow(
                                        player = player,
                                        accentColor = Color(0xFF4ADE80),
                                        highlightSubbedIn = true,
                                        onClick = { onPlayerClick(player) }
                                    )
                                }
                            }
                        }

                        val starters = selectedLineup?.starters.orEmpty()
                        val lineupHeaderSuffix = when {
                            starters.isEmpty() && isLoadingDetails -> "Starting XI (Loading)"
                            starters.isEmpty() -> "Starting XI (Pending)"
                            selectedLineup?.confirmationStatus == com.example.live.data.models.LineupConfirmationStatus.CONFIRMED ->
                                "Confirmed Starting XI (${starters.size})"
                            selectedLineup?.confirmationStatus == com.example.live.data.models.LineupConfirmationStatus.HISTORICAL_REFERENCE ->
                                "${selectedLineup.referenceMatchDateLabel ?: "Previous Match XI"} (${starters.size})"
                            selectedLineup?.confirmationStatus == com.example.live.data.models.LineupConfirmationStatus.PROBABLE ->
                                "Probable XI · Unconfirmed (${starters.size})"
                            else -> "Starting XI (${starters.size})"
                        }
                        item {
                            LineupSectionTitle(
                                title = "${selectedLineup?.teamName ?: if (selectedPitchSide == TeamSide.AWAY) match.awayTeam.name else match.homeTeam.name} · $lineupHeaderSuffix",
                                accentColor = selectedAccent,
                                modifier = Modifier
                                    .padding(horizontal = 14.dp)
                                    .testTag("starters_header")
                            )
                        }
                        if (starters.isEmpty()) {
                            if (isLoadingDetails) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(ScoreCenterColors.CardBg)
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BeyondWaveLoader(
                                            subtitle = "Loading lineups & formations...",
                                            tint = Color.White,
                                            subtitleColor = ScoreCenterColors.TextMuted
                                        )
                                    }
                                }
                            } else {
                                item {
                                    Text(
                                        text = "Lineup unavailable yet — official starting XI typically drops 60–90 minutes before kickoff.",
                                        color = ScoreCenterColors.TextMuted,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = starters,
                                key = { idx, player -> "start_${selectedPitchSide.name}_${idx}_${player.id}" }
                            ) { _, player ->
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    LineupPlayerRow(
                                        player = player,
                                        accentColor = selectedAccent,
                                        onClick = { onPlayerClick(player) }
                                    )
                                }
                            }
                        }

                        val bench = selectedLineup?.benchPlayers.orEmpty()
                        if (bench.isNotEmpty()) {
                            item {
                                LineupSectionTitle(
                                    title = "Bench (${bench.size})",
                                    accentColor = ScoreCenterColors.TextMuted,
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp)
                                        .testTag("bench_header")
                                )
                            }
                            itemsIndexed(
                                items = bench,
                                key = { idx, player -> "bench_${selectedPitchSide.name}_${idx}_${player.id}" }
                            ) { _, player ->
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    LineupPlayerRow(
                                        player = player,
                                        accentColor = ScoreCenterColors.TextMuted,
                                        onClick = { onPlayerClick(player) }
                                    )
                                }
                            }
                        }
                    }

                    MatchSubPill.STATS -> {
                        val stats = detailBundle?.stats.orEmpty()
                        val hasFormStats = detailBundle?.homeForm != null || detailBundle?.awayForm != null
                        if (stats.isEmpty() && !hasFormStats) {
                            if (isLoadingDetails) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(ScoreCenterColors.CardBg)
                                            .padding(vertical = 28.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BeyondWaveLoader(
                                            subtitle = "Loading match stats...",
                                            tint = Color.White,
                                            subtitleColor = ScoreCenterColors.TextMuted
                                        )
                                    }
                                }
                            } else {
                                item {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(ScoreCenterColors.CardBg)
                                                .padding(20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "Match Stats Pending",
                                                color = ScoreCenterColors.TextWhite,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "Possession, shots, shots on target, xG, corners, passes, pass accuracy, offsides, fouls, and cards appear once the match starts.",
                                                color = ScoreCenterColors.TextMuted,
                                                fontSize = 13.sp,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    MatchStatsBreakdownCard(
                                        homeTeamName = match.homeTeam.name,
                                        awayTeamName = match.awayTeam.name,
                                        matchStats = stats,
                                        homeForm = detailBundle?.homeForm,
                                        awayForm = detailBundle?.awayForm
                                    )
                                }
                            }
                        }
                    }

                    MatchSubPill.STANDINGS -> {
                        item {
                            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                StandingsSegmentToggle(
                                    selected = standingsFilter,
                                    onSelect = { standingsFilter = it }
                                )
                            }
                        }
                        val activeRows = when (standingsFilter) {
                            StandingsFilterTab.OVERALL -> detailBundle?.overallStandings.orEmpty()
                            StandingsFilterTab.HOME -> detailBundle?.homeStandings.orEmpty()
                            StandingsFilterTab.AWAY -> detailBundle?.awayStandings.orEmpty()
                        }
                        item {
                            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                if (isLoadingDetails && activeRows.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(ScoreCenterColors.CardBg)
                                            .padding(vertical = 28.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BeyondWaveLoader(
                                            subtitle = "Loading standings...",
                                            tint = Color.White,
                                            subtitleColor = ScoreCenterColors.TextMuted
                                        )
                                    }
                                } else if (activeRows.isEmpty() &&
                                    standingsFilter != StandingsFilterTab.OVERALL &&
                                    detailBundle?.overallStandings?.isNotEmpty() == true
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(ScoreCenterColors.CardBg)
                                            .padding(16.dp)
                                            .testTag("standings_split_unsupported_note"),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${standingsFilter.label} Standings Not Exposed",
                                            color = ScoreCenterColors.TextWhite,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Overall competition table only. Tap Standings above to view the full table.",
                                            color = ScoreCenterColors.TextMuted,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                } else {
                                    StandingsTableCard(
                                        title = match.competitionName,
                                        rows = activeRows,
                                        homeTeamId = match.homeTeam.id,
                                        awayTeamId = match.awayTeam.id,
                                        homeTeamName = match.homeTeam.name,
                                        awayTeamName = match.awayTeam.name,
                                        onTeamClick = { row ->
                                            onClubClick(row.teamId, row.teamName, row.teamLogoUrl, match.competitionCategory)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Primary Tab 2: Watch & Notes
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live TV Broadcasts",
                            color = ScoreCenterColors.TextWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = { showChannelPicker = true },
                            modifier = Modifier.testTag("assign_match_channel_button")
                        ) {
                            Icon(Icons.Rounded.AddLink, contentDescription = null, tint = ScoreCenterColors.AccentBlue, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Assign Channel", color = ScoreCenterColors.TextWhite, fontSize = 12.sp)
                        }
                    }
                }

                if (matchWithChannels.matchedChannels.isEmpty()) {
                    item {
                        Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ScoreCenterColors.CardBg)
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LiveTv,
                                    contentDescription = null,
                                    tint = ScoreCenterColors.TextMuted,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No confirmed channel available",
                                    color = ScoreCenterColors.TextWhite,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (allChannels.isEmpty()) "Public Live TV channels are syncing. Tap Assign Channel once loaded." else "No broadcast listing is confirmed yet. Tap Assign Channel to bind any Live TV stream.",
                                    color = ScoreCenterColors.TextMuted,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(
                                    onClick = { showChannelPicker = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                                ) {
                                    Text("Assign Channel", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = matchWithChannels.matchedChannels.distinctBy { it.channel.id },
                        key = { it.channel.id }
                    ) { matched ->
                        val ch = matched.channel
                        val isPlayable = ch.isPlayableInApp && ch.playbackStatus != ArabicSportsCatalog.STATUS_UNAVAILABLE
                        val confidenceLabel = when (matched.confidence) {
                            BroadcastMatchConfidence.CONFIRMED_EPG -> "Confirmed broadcast"
                            BroadcastMatchConfidence.UNCERTAIN_EPG -> "Possible match"
                            BroadcastMatchConfidence.MANUAL -> "Assigned channel"
                            BroadcastMatchConfidence.CATALOG_FALLBACK -> matched.matchReason
                        }
                        val formatOrHealth = when {
                            !ch.isPlayableInApp || ch.playbackStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE -> "Stream unavailable"
                            ch.streamUrl.contains("hevc", ignoreCase = true) -> "${ch.streamFormat} · HEVC"
                            else -> ch.streamFormat
                        }
                        Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ScoreCenterColors.CardBg)
                                    .clickable { onWatchChannel(ch) }
                                    .padding(14.dp)
                                    .testTag("matched_broadcaster_row_${ch.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ChannelLogoBadge(channel = ch, sizeDp = 38)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = ch.name,
                                            color = ScoreCenterColors.TextWhite,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (matched.isRecommended) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(ScoreCenterColors.AccentBlue.copy(alpha = 0.2f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    .testTag("recommended_badge_${ch.id}")
                                            ) {
                                                Text(
                                                    text = "Recommended",
                                                    color = ScoreCenterColors.AccentBlue,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "$confidenceLabel · $formatOrHealth · ${ch.category}",
                                        color = ScoreCenterColors.TextMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { onWatchChannel(ch) },
                                    colors = if (isPlayable) {
                                        ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                                    } else {
                                        ButtonDefaults.buttonColors(containerColor = Color(0xFF27272F), contentColor = Color.White)
                                    },
                                    modifier = Modifier.testTag("watch_live_channel_${ch.id}")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isPlayable) "Watch Live" else "Check", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                val events = detailBundle?.events.orEmpty()
                if (events.isNotEmpty()) {
                    item {
                        Text(
                            text = "Key Match Events",
                            color = ScoreCenterColors.TextWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                    itemsIndexed(
                        items = events,
                        key = { idx, ev -> "watch_ev_${idx}_${ev.minute}_${ev.type.name}" }
                    ) { _, ev ->
                        Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                            MatchTimelineEventCard(
                                event = ev,
                                homeTeamName = match.homeTeam.name,
                                awayTeamName = match.awayTeam.name,
                                onPlayerClick = { pId, pName, pPhoto, side, nat ->
                                    val clubName = when (side) {
                                        TeamSide.HOME -> match.homeTeam.name
                                        TeamSide.AWAY -> match.awayTeam.name
                                        else -> null
                                    }
                                    onPlayerClick(
                                        com.example.live.data.models.MatchPlayer(
                                            id = pId ?: pName.orEmpty(),
                                            name = pName.orEmpty(),
                                            jerseyNumber = "",
                                            position = "",
                                            photoUrl = pPhoto,
                                            nationality = nat,
                                            teamName = clubName
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                item {
                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                        MatchCommentaryCard(commentary = detailBundle?.liveCommentary.orEmpty())
                    }
                }
            }
        }
    }

    if (showChannelPicker) {
        ChannelPickerMappingDialog(
            title = "Assign Channel to ${match.homeTeam.name} vs ${match.awayTeam.name}",
            channels = allChannels,
            onSelectChannel = onAssignChannelToMatch,
            onDismiss = { showChannelPicker = false },
            onSearchChannels = onSearchChannels
        )
    }
}

@Composable
private fun LineupSectionTitle(
    title: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            color = ScoreCenterColors.TextWhite,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun centerHeroMainLabel(match: FootballMatch): String {
    if (match.homeScore != null && match.awayScore != null) {
        return "${match.homeScore}  -  ${match.awayScore}"
    }
    if (match.kickoffEpochSeconds <= 0L) return match.localKickoffTimeFormatted
    val diffSec = match.kickoffEpochSeconds - (System.currentTimeMillis() / 1000L)
    val days = (diffSec / 86400L).toInt()
    val hours = max(1, (diffSec / 3600L).toInt())
    return when {
        days >= 2 -> "$days Days"
        days == 1 -> "1 Day"
        diffSec > 0 -> "${hours}h"
        else -> match.localKickoffTimeFormatted
    }
}

private fun shortDayMonth(match: FootballMatch): String {
    if (match.kickoffEpochSeconds <= 0L) return match.dateKey
    return SimpleDateFormat("d/M", Locale.US).apply {
        timeZone = TimeZone.getDefault()
    }.format(Date(match.kickoffEpochSeconds * 1000L))
}
