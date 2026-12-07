package com.example.live.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.YouTubeHighlightsProvider
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchDetailBundle
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchLiveStreamSource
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
import com.example.live.ui.components.MatchHighlightsCard
import com.example.live.ui.components.MatchInfoCard
import com.example.live.ui.components.MatchMomentumCard
import com.example.live.ui.components.MatchPlayerRatingsCard
import com.example.live.ui.components.MatchShotMapCard
import com.example.live.ui.components.MatchStatsBreakdownCard
import com.example.live.ui.components.MatchTimelineEventCard
import com.example.live.ui.components.PredictionsCard
import com.example.live.ui.components.RecentFormCard
import com.example.live.ui.components.ScoreCenterColors
import com.example.live.ui.components.StandingsFilterTab
import com.example.live.ui.components.StandingsSegmentToggle
import com.example.live.ui.components.StandingsTableCard
import com.example.live.ui.components.SubstitutedPlayersCard
import com.example.live.ui.components.TeamBadge
import com.example.prefs.AppLanguage
import com.example.prefs.AppStrings
import com.example.prefs.LocalAppStrings
import com.example.ui.components.BeyondWaveLoader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.roundToInt

private enum class PrimaryMatchTab(val tag: String) {
    MATCH("primary_tab_match"),
    WATCH_AND_LIVE("primary_tab_broadcasts")
}

private enum class MatchSubPill(val tag: String) {
    DETAILS("match_tab_details"),
    LINEUPS("match_tab_lineups"),
    STATS("match_tab_stats"),
    STANDINGS("match_tab_standings")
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
    isFollowingMatch: Boolean? = null,
    onToggleFollowMatch: ((FootballMatch) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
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
    var activeEmbedHighlight by remember { mutableStateOf<MatchHighlightClip?>(null) }

    BackHandler(enabled = activeEmbedHighlight != null || true) {
        if (activeEmbedHighlight != null) {
            activeEmbedHighlight = null
        } else {
            onBack()
        }
    }

    val homeLineup = detailBundle?.homeLineup
    val awayLineup = detailBundle?.awayLineup
    val selectedLineup = if (selectedPitchSide == TeamSide.AWAY) awayLineup else homeLineup
    val selectedAccent = if (selectedPitchSide == TeamSide.AWAY) Color(0xFFF59E0B) else ScoreCenterColors.AccentBlue
    val primaryMatched = matchWithChannels.matchedChannels.firstOrNull()
    val fallbackStreamChannel = detailBundle?.liveStreams?.firstOrNull()?.toPlayableChannel(match)
    val primaryChannel = primaryMatched?.channel ?: fallbackStreamChannel
    val playHighlightClip: (MatchHighlightClip) -> Unit = { clip ->
        if (clip.isEmbedOnly) {
            activeEmbedHighlight = clip
        } else {
            onWatchChannel(clip.toPlayableChannel(match))
        }
    }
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
                        text = centerHeroMainLabel(match, strings.language),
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

                val alertsActive = isFollowingMatch ?: reminderEnabled
                IconButton(
                    onClick = {
                        if (onToggleFollowMatch != null) {
                            onToggleFollowMatch(match)
                        } else {
                            reminderEnabled = !reminderEnabled
                            Toast.makeText(
                                context,
                                if (reminderEnabled) "Match alerts enabled" else "Match alerts turned off",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("match_detail_alert_button")
                ) {
                    Icon(
                        imageVector = if (alertsActive) Icons.Rounded.NotificationsActive else Icons.Outlined.Notifications,
                        contentDescription = "Match Alerts",
                        tint = if (alertsActive) ScoreCenterColors.AccentBlue else ScoreCenterColors.TextWhite,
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
                                LiveBadgePill(text = "${strings.liveBadge} ${match.liveTimeOrKickoffLabel}")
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
                                text = centerHeroMainLabel(match, strings.language),
                                color = ScoreCenterColors.TextWhite,
                                fontSize = if (match.homeScore != null && match.awayScore != null) 28.sp else 24.sp,
                                fontWeight = FontWeight.Bold,
                                style = tnum
                            )

                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when (match.status) {
                                    MatchStatus.FINISHED -> strings.fullTimeLabel
                                    MatchStatus.POSTPONED -> strings.delayedLabel
                                    else -> match.localKickoffTimeFormatted
                                },
                                color = if (match.status == MatchStatus.POSTPONED) Color(0xFFFBBF24) else ScoreCenterColors.TextMuted,
                                fontSize = 12.sp,
                                fontWeight = if (match.status == MatchStatus.POSTPONED) FontWeight.Bold else FontWeight.Normal,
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
                            val tabLabel = when (tab) {
                                PrimaryMatchTab.MATCH -> strings.matchTabTitle
                                PrimaryMatchTab.WATCH_AND_LIVE -> strings.watchAndNotesTabTitle
                            }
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
                                    text = tabLabel,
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
                            val pillLabel = when (pill) {
                                MatchSubPill.DETAILS -> strings.subPillDetails
                                MatchSubPill.LINEUPS -> strings.subPillLineups
                                MatchSubPill.STATS -> strings.subPillStats
                                MatchSubPill.STANDINGS -> strings.subPillStandings
                            }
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
                                    text = pillLabel,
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
                        val highlights = detailBundle?.highlights.orEmpty()
                        if (highlights.isNotEmpty()) {
                            item(key = "details_highlights_section") {
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    MatchHighlightsCard(
                                        highlights = highlights,
                                        onPlayHighlight = playHighlightClip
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
                        val subTeamName = selectedLineup?.teamName
                            ?: if (selectedPitchSide == TeamSide.AWAY) match.awayTeam.name else match.homeTeam.name
                        val matchTimeline = detailBundle?.events.orEmpty()
                        if (subbedIn.isNotEmpty() || matchTimeline.any { it.type == com.example.live.data.models.MatchEventType.SUBSTITUTION && it.teamSide == selectedPitchSide }) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                    SubstitutedPlayersCard(
                                        teamName = subTeamName,
                                        lineup = selectedLineup,
                                        timelineEvents = matchTimeline,
                                        selectedSide = selectedPitchSide,
                                        onPlayerClick = onPlayerClick
                                    )
                                }
                            }
                        }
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
                        val activeTeamName = selectedLineup?.teamName
                            ?: if (selectedPitchSide == TeamSide.AWAY) match.awayTeam.name else match.homeTeam.name
                        val formationLabel = selectedLineup?.formation?.takeIf { it.isNotBlank() }
                        item {
                            LineupSectionTitle(
                                title = listOfNotNull(activeTeamName, formationLabel, lineupHeaderSuffix)
                                    .joinToString(" · "),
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
                                    title = "Substitutes (${bench.size})",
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
                        val momentum = detailBundle?.momentum.orEmpty()
                        val shotMap = detailBundle?.shotMap.orEmpty()
                        val hasRatings = listOfNotNull(homeLineup, awayLineup).any { l ->
                            (l.starters + l.subbedInPlayers).any { it.rating?.toDoubleOrNull() != null }
                        }
                        val hasAnyStatsContent = stats.isNotEmpty() || hasFormStats ||
                            momentum.isNotEmpty() || shotMap.isNotEmpty() || hasRatings

                        if (!hasAnyStatsContent) {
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
                                                text = "Possession, shots, shots on target, xG, chances created, passes, tackles, saves, and shot maps appear once the match starts.",
                                                color = ScoreCenterColors.TextMuted,
                                                fontSize = 13.sp,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            if (stats.isNotEmpty() || hasFormStats) {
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
                            if (momentum.isNotEmpty()) {
                                item {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                        MatchMomentumCard(
                                            homeTeamName = match.homeTeam.name,
                                            awayTeamName = match.awayTeam.name,
                                            momentum = momentum,
                                            events = detailBundle?.events.orEmpty()
                                        )
                                    }
                                }
                            }
                            if (shotMap.isNotEmpty()) {
                                item {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                        MatchShotMapCard(
                                            homeTeamName = match.homeTeam.name,
                                            awayTeamName = match.awayTeam.name,
                                            shots = shotMap
                                        )
                                    }
                                }
                            }
                            if (hasRatings) {
                                item {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                                        MatchPlayerRatingsCard(
                                            homeTeamName = match.homeTeam.name,
                                            awayTeamName = match.awayTeam.name,
                                            homeLineup = homeLineup,
                                            awayLineup = awayLineup,
                                            playerOfTheMatchId = detailBundle?.playerOfTheMatchId,
                                            onPlayerClick = onPlayerClick
                                        )
                                    }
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
                                            text = "${standingsFilter.label} Standings Unavailable",
                                            color = ScoreCenterColors.TextWhite,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Home and away split tables are not available for this competition. Tap Overall to view the main table.",
                                            color = ScoreCenterColors.TextMuted,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                } else {
                                    StandingsTableCard(
                                        title = if (standingsFilter == StandingsFilterTab.OVERALL) {
                                            match.competitionName
                                        } else {
                                            "${match.competitionName} · ${standingsFilter.label}"
                                        },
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
                val liveMatchStreams = detailBundle?.liveStreams.orEmpty()
                if (liveMatchStreams.isNotEmpty()) {
                    item(key = "match_live_streams_header") {
                        Text(
                            text = "Live Match Streams",
                            color = ScoreCenterColors.TextWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .testTag("match_live_streams_header")
                        )
                    }
                    items(
                        items = liveMatchStreams,
                        key = { "mls_${it.id}" }
                    ) { stream ->
                        val playable = remember(stream, match.id) { stream.toPlayableChannel(match) }
                        Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ScoreCenterColors.CardBg)
                                    .clickable { onWatchChannel(playable) }
                                    .padding(14.dp)
                                    .testTag("match_live_stream_row_${stream.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ScoreCenterColors.AccentBlue.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LiveTv,
                                        contentDescription = null,
                                        tint = ScoreCenterColors.AccentBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stream.label,
                                        color = ScoreCenterColors.TextWhite,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "In-app Live Stream · ${stream.streamType}",
                                        color = ScoreCenterColors.TextMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { onWatchChannel(playable) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.testTag("watch_match_stream_${stream.id}")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Watch Live", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                val watchHighlights = detailBundle?.highlights.orEmpty()
                if (watchHighlights.isNotEmpty()) {
                    item(key = "watch_tab_highlights_section") {
                        Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                            MatchHighlightsCard(
                                highlights = watchHighlights,
                                onPlayHighlight = playHighlightClip
                            )
                        }
                    }
                }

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

    activeEmbedHighlight?.let { clip ->
        HighlightEmbedPlayerDialog(
            clip = clip,
            allHighlights = detailBundle?.highlights.orEmpty().ifEmpty { listOf(clip) },
            matchTitle = "${match.homeTeam.name} vs ${match.awayTeam.name}",
            onSelectClip = { activeEmbedHighlight = it },
            onDismiss = { activeEmbedHighlight = null }
        )
    }
}

private fun MatchLiveStreamSource.toPlayableChannel(match: FootballMatch): LiveChannel {
    val enrichedHeaders = LinkedHashMap<String, String>(headers)
    if (!drmScheme.isNullOrBlank()) enrichedHeaders["X-Beyond-Drm-Scheme"] = drmScheme
    if (!drmLicenseUrl.isNullOrBlank()) enrichedHeaders["X-Beyond-Drm-License"] = drmLicenseUrl
    if (!origin.isNullOrBlank() && enrichedHeaders.keys.none { it.equals("Origin", ignoreCase = true) }) {
        enrichedHeaders["Origin"] = origin
    }
    return LiveChannel(
        id = id,
        providerId = "match_live_stream",
        name = "${match.homeTeam.name} vs ${match.awayTeam.name} · $label",
        streamUrl = streamUrl,
        category = "Football",
        streamFormat = streamType,
        sourceRepo = "Live",
        playbackStatus = ArabicSportsCatalog.STATUS_WORKING,
        isSports = true,
        isFootball = true,
        userAgent = userAgent,
        referer = referer,
        headers = enrichedHeaders
    )
}

private fun MatchHighlightClip.toPlayableChannel(match: FootballMatch): LiveChannel {
    return LiveChannel(
        id = id,
        providerId = "match_highlight_clip",
        name = "${match.homeTeam.name} vs ${match.awayTeam.name} · $title",
        logoUrl = thumbnailUrl,
        streamUrl = videoUrl,
        category = "Football",
        streamFormat = if (videoUrl.contains(".m3u8", ignoreCase = true)) "HLS" else "MP4",
        sourceRepo = "Highlights",
        playbackStatus = ArabicSportsCatalog.STATUS_WORKING,
        isSports = true,
        isFootball = true,
        headers = headers
    )
}

private data class HighlightCommentEntry(
    val id: String,
    val author: String,
    val text: String,
    val timeLabel: String
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HighlightEmbedPlayerDialog(
    clip: MatchHighlightClip,
    allHighlights: List<MatchHighlightClip> = listOf(clip),
    matchTitle: String = "",
    onSelectClip: (MatchHighlightClip) -> Unit = {},
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val youtubeVideoId = remember(clip.id, clip.videoUrl, clip.youtubeVideoId) {
        clip.youtubeVideoId?.takeIf { it.isNotBlank() }
            ?: YouTubeHighlightsProvider.extractYouTubeVideoId(clip.videoUrl)
    }
    val hasPlayableEmbed = youtubeVideoId != null ||
        clip.videoUrl.trim().startsWith("http", ignoreCase = true)
    var isPlayerLoading by remember(clip.id) { mutableStateOf(hasPlayableEmbed) }
    var embedErrorText by remember(clip.id) {
        mutableStateOf(
            if (hasPlayableEmbed) null
            else strings.highlightUnavailableTitle
        )
    }

    var webViewRef by remember(clip.id) { mutableStateOf<WebView?>(null) }
    var isPlaying by remember(clip.id) { mutableStateOf(true) }
    var currentTimeSec by remember(clip.id) { mutableFloatStateOf(0f) }
    var durationSec by remember(clip.id) { mutableFloatStateOf(0f) }
    var showOverlayControls by remember(clip.id) { mutableStateOf(true) }
    var playbackSpeed by remember(clip.id) { mutableFloatStateOf(1f) }
    var selectedDrawerTab by remember { mutableIntStateOf(0) } // 0 = Match Clips, 1 = Comments
    var commentDraft by remember { mutableStateOf("") }
    val commentsByClip = remember { mutableStateMapOf<String, MutableList<HighlightCommentEntry>>() }
    val reactionCounts = remember(clip.id) { mutableStateMapOf("⚽" to 0, "🔥" to 0, "👏" to 0, "🤯" to 0) }
    val clipComments = commentsByClip.getOrPut(clip.id) { mutableStateListOf() }

    LaunchedEffect(showOverlayControls, isPlaying, clip.id) {
        if (showOverlayControls && isPlaying && embedErrorText == null && !isPlayerLoading) {
            kotlinx.coroutines.delay(3500)
            showOverlayControls = false
        }
    }

    fun formatSec(totalSec: Float): String {
        val sec = totalSec.roundToInt().coerceAtLeast(0)
        val m = sec / 60
        val s = sec % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ScoreCenterColors.BgBlack)
                .border(1.dp, ScoreCenterColors.Divider, RoundedCornerShape(18.dp))
                .testTag("highlight_embed_dialog")
        ) {
            // Custom Beyond Player Header Bar (zero external brand badges)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ScoreCenterColors.CardBg)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("highlight_embed_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.closeAction,
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1F2430))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "BEYOND",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clip.title,
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitleLine = listOfNotNull(
                        matchTitle.takeIf { it.isNotBlank() },
                        clip.durationLabel?.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (subtitleLine.isNotBlank()) {
                        Text(
                            text = subtitleLine,
                            color = ScoreCenterColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (embedErrorText != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ScoreCenterColors.CardBg)
                        .padding(18.dp)
                        .testTag("highlight_embed_unavailable"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = strings.highlightUnavailableTitle,
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    val detailMessage = embedErrorText
                        ?.takeIf { it.isNotBlank() && it != strings.highlightUnavailableTitle }
                    if (detailMessage != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = detailMessage,
                            color = ScoreCenterColors.TextMuted,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black
                        )
                    ) {
                        Text(strings.closeAction, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                // 16:9 Beyond Highlight Viewport with custom JS-bridged controls
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!isPlayerLoading) {
                                showOverlayControls = !showOverlayControls
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    key(clip.id) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    isFocusable = true
                                    isFocusableInTouchMode = true
                                    setBackgroundColor(android.graphics.Color.BLACK)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    settings.loadWithOverviewMode = true
                                    settings.useWideViewPort = true
                                    settings.userAgentString =
                                        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    webChromeClient = WebChromeClient()

                                    val jsBridge = object {
                                        @JavascriptInterface
                                        fun onPlayerReady() {
                                            post { isPlayerLoading = false }
                                        }

                                        @JavascriptInterface
                                        fun onPlaybackTick(stateCode: Int, curSec: Float, durSec: Float) {
                                            post {
                                                // YT states: 1 = PLAYING, 2 = PAUSED, 0 = ENDED, 3 = BUFFERING
                                                if (stateCode == 1) isPlaying = true
                                                else if (stateCode == 2 || stateCode == 0) isPlaying = false
                                                if (curSec >= 0f) currentTimeSec = curSec
                                                if (durSec > 0f) durationSec = durSec
                                            }
                                        }

                                        @JavascriptInterface
                                        fun onPlayerError(code: Int) {
                                            post {
                                                isPlayerLoading = false
                                                embedErrorText = strings.highlightUnavailableTitle
                                            }
                                        }
                                    }
                                    addJavascriptInterface(jsBridge, "BeyondYtBridge")

                                    webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            if (youtubeVideoId == null) {
                                                isPlayerLoading = false
                                            }
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            if (request?.isForMainFrame == true) {
                                                isPlayerLoading = false
                                                embedErrorText = strings.connectionBeyondError
                                            }
                                        }

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val nextUrl = request?.url?.toString().orEmpty()
                                            val allowed = nextUrl.contains("/embed/", ignoreCase = true) ||
                                                nextUrl.contains("youtube.com", ignoreCase = true)
                                            return !allowed
                                        }
                                    }

                                    webViewRef = this
                                    if (youtubeVideoId != null) {
                                        loadDataWithBaseURL(
                                            "https://www.youtube.com",
                                            buildYouTubeIFrameHtml(youtubeVideoId),
                                            "text/html",
                                            "utf-8",
                                            null
                                        )
                                    } else {
                                        loadUrl(clip.videoUrl)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Custom Beyond Video Controls Overlay
                    if (youtubeVideoId != null && !isPlayerLoading) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showOverlayControls || !isPlaying,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.44f))
                            ) {
                                // Center transport row: -10s | Play/Pause | +10s
                                Row(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = {
                                            val next = (currentTimeSec - 10f).coerceAtLeast(0f)
                                            currentTimeSec = next
                                            webViewRef?.evaluateJavascript("if(window.beyondSeekTo) beyondSeekTo($next);", null)
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .testTag("beyond_player_rewind_10")
                                    ) {
                                        Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White)
                                    }

                                    IconButton(
                                        onClick = {
                                            if (isPlaying) {
                                                isPlaying = false
                                                webViewRef?.evaluateJavascript("if(window.beyondPause) beyondPause();", null)
                                            } else {
                                                isPlaying = true
                                                webViewRef?.evaluateJavascript("if(window.beyondPlay) beyondPlay();", null)
                                            }
                                        },
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                            .testTag("beyond_player_play_pause")
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlaying) strings.pausedLabel else strings.playLabel,
                                            tint = Color.Black,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val maxDur = if (durationSec > 0f) durationSec else currentTimeSec + 30f
                                            val next = (currentTimeSec + 10f).coerceAtMost(maxDur)
                                            currentTimeSec = next
                                            webViewRef?.evaluateJavascript("if(window.beyondSeekTo) beyondSeekTo($next);", null)
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .testTag("beyond_player_forward_10")
                                    ) {
                                        Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White)
                                    }
                                }

                                // Bottom Scrubber + Time + Speed Pill
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${formatSec(currentTimeSec)} / ${if (durationSec > 0f) formatSec(durationSec) else (clip.durationLabel ?: "00:00")}",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Slider(
                                        value = if (durationSec > 0f) (currentTimeSec / durationSec).coerceIn(0f, 1f) else 0f,
                                        onValueChange = { frac ->
                                            if (durationSec > 0f) {
                                                val sec = frac * durationSec
                                                currentTimeSec = sec
                                                webViewRef?.evaluateJavascript("if(window.beyondSeekTo) beyondSeekTo($sec);", null)
                                            }
                                        },
                                        colors = SliderDefaults.colors(
                                            thumbColor = Color.White,
                                            activeTrackColor = Color.White,
                                            inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF262A35))
                                            .clickable {
                                                val nextSpeed = when (playbackSpeed) {
                                                    1f -> 1.25f
                                                    1.25f -> 1.5f
                                                    1.5f -> 2f
                                                    else -> 1f
                                                }
                                                playbackSpeed = nextSpeed
                                                webViewRef?.evaluateJavascript("if(window.beyondSetRate) beyondSetRate($nextSpeed);", null)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("beyond_player_speed_pill")
                                    ) {
                                        val speedText = if (playbackSpeed % 1f == 0f) "${playbackSpeed.toInt()}x" else "${playbackSpeed}x"
                                        Text(
                                            text = speedText,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isPlayerLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center
                        ) {
                            BeyondWaveLoader(
                                subtitle = strings.highlightLoadingMsg,
                                tint = Color.White,
                                subtitleColor = ScoreCenterColors.TextMuted
                            )
                        }
                    }
                }
            }

            // Below Viewport: Beyond Interactive Switcher (Match Clips | Comments)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ScoreCenterColors.CardBg)
            ) {
                listOf(
                    0 to "${strings.highlightClipsTab} (${allHighlights.size})",
                    1 to "${strings.highlightCommentsTab} (${clipComments.size})"
                ).forEach { (tabIdx, label) ->
                    val selected = selectedDrawerTab == tabIdx
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clickable { selectedDrawerTab = tabIdx }
                            .padding(top = 10.dp)
                            .testTag(if (tabIdx == 0) "beyond_player_tab_clips" else "beyond_player_tab_comments"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.White else ScoreCenterColors.TextMuted,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(if (selected) Color.White else ScoreCenterColors.Divider)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 320.dp)
                    .background(ScoreCenterColors.BgBlack)
            ) {
                if (selectedDrawerTab == 0) {
                    LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 300.dp)
                    ) {
                        items(allHighlights, key = { it.id }) { itemClip ->
                            val isActive = itemClip.id == clip.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isActive) Color(0xFF232631) else ScoreCenterColors.CardBg)
                                    .border(
                                        width = if (isActive) 1.dp else 0.5.dp,
                                        color = if (isActive) Color.White.copy(alpha = 0.5f) else ScoreCenterColors.Divider,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectClip(itemClip) }
                                    .padding(10.dp)
                                    .testTag("beyond_player_clip_item_${itemClip.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(88.dp)
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF10131C)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!itemClip.thumbnailUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = itemClip.thumbnailUrl,
                                            contentDescription = itemClip.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.72f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isActive && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = itemClip.title,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(
                                        itemClip.minute?.takeIf { it.isNotBlank() },
                                        itemClip.durationLabel?.takeIf { it.isNotBlank() }
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            color = ScoreCenterColors.TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Quick Reactions + Interactive Comments Section
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        reactionCounts.keys.forEach { emoji ->
                            val count = reactionCounts[emoji] ?: 0
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(ScoreCenterColors.CardBg)
                                    .border(1.dp, ScoreCenterColors.Divider, RoundedCornerShape(18.dp))
                                    .clickable { reactionCounts[emoji] = count + 1 }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(emoji, fontSize = 14.sp)
                                if (count > 0) {
                                    Text(
                                        text = "$count",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = ScoreCenterColors.Divider)

                    LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp, max = 180.dp)
                    ) {
                        if (clipComments.isEmpty()) {
                            item {
                                Text(
                                    text = strings.highlightNoCommentsYet,
                                    color = ScoreCenterColors.TextMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp)
                                )
                            }
                        } else {
                            items(clipComments, key = { it.id }) { comment ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ScoreCenterColors.CardBg)
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = comment.author,
                                            color = Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = comment.timeLabel,
                                            color = ScoreCenterColors.TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Text(
                                        text = comment.text,
                                        color = Color(0xFFE5E7EB),
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ScoreCenterColors.CardBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = commentDraft,
                            onValueChange = { commentDraft = it },
                            placeholder = { Text(strings.highlightCommentsHint, fontSize = 12.5.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = ScoreCenterColors.Divider
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("beyond_player_comment_input")
                        )
                        Button(
                            onClick = {
                                val trimmed = commentDraft.trim()
                                if (trimmed.isNotEmpty()) {
                                    clipComments.add(
                                        0,
                                        HighlightCommentEntry(
                                            id = "cmt_${System.currentTimeMillis()}",
                                            author = strings.memberFallbackName,
                                            text = trimmed,
                                            timeLabel = formatSec(currentTimeSec)
                                        )
                                    )
                                    commentDraft = ""
                                }
                            },
                            enabled = commentDraft.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.testTag("beyond_player_comment_post")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = strings.highlightSendCommentAction, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun buildYouTubeIFrameHtml(videoId: String): String {
    val safeId = videoId.replace(Regex("[^A-Za-z0-9_-]"), "")
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
          <style>
            html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
            #player { position: absolute; top: 0; left: 0; width: 100%; height: 100%; pointer-events: none; }
          </style>
        </head>
        <body>
          <div id="player"></div>
          <script src="https://www.youtube.com/iframe_api"></script>
          <script>
            var player;
            var tickTimer;
            function startTick() {
              if (tickTimer) clearInterval(tickTimer);
              tickTimer = setInterval(function() {
                if (player && window.BeyondYtBridge && typeof player.getCurrentTime === 'function') {
                  var st = typeof player.getPlayerState === 'function' ? player.getPlayerState() : -1;
                  var cur = player.getCurrentTime() || 0;
                  var dur = (typeof player.getDuration === 'function' ? player.getDuration() : 0) || 0;
                  window.BeyondYtBridge.onPlaybackTick(st, cur, dur);
                }
              }, 500);
            }
            window.beyondPlay = function() { if (player && player.playVideo) player.playVideo(); };
            window.beyondPause = function() { if (player && player.pauseVideo) player.pauseVideo(); };
            window.beyondSeekTo = function(sec) { if (player && player.seekTo) player.seekTo(sec, true); };
            window.beyondSetRate = function(rate) { if (player && player.setPlaybackRate) player.setPlaybackRate(rate); };
            function onYouTubeIframeAPIReady() {
              player = new YT.Player('player', {
                videoId: '$safeId',
                width: '100%',
                height: '100%',
                playerVars: {
                  autoplay: 1,
                  controls: 0,
                  disablekb: 1,
                  fs: 0,
                  iv_load_policy: 3,
                  modestbranding: 1,
                  playsinline: 1,
                  enablejsapi: 1,
                  origin: 'https://www.youtube.com',
                  rel: 0
                },
                events: {
                  onReady: function() {
                    if (window.BeyondYtBridge) { window.BeyondYtBridge.onPlayerReady(); }
                    startTick();
                  },
                  onStateChange: function(e) {
                    if (player && window.BeyondYtBridge) {
                      var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : 0;
                      var dur = player.getDuration ? (player.getDuration() || 0) : 0;
                      window.BeyondYtBridge.onPlaybackTick(e ? e.data : -1, cur, dur);
                    }
                  },
                  onError: function(e) {
                    if (window.BeyondYtBridge) { window.BeyondYtBridge.onPlayerError(e ? e.data : -1); }
                  }
                }
              });
            }
          </script>
        </body>
        </html>
    """.trimIndent()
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

private fun centerHeroMainLabel(match: FootballMatch, language: AppLanguage = AppLanguage.EN): String {
    if (match.homeScore != null && match.awayScore != null) {
        return "${match.homeScore}  -  ${match.awayScore}"
    }
    if (match.kickoffEpochSeconds <= 0L) return match.localKickoffTimeFormatted
    val diffSec = match.kickoffEpochSeconds - (System.currentTimeMillis() / 1000L)
    val days = (diffSec / 86400L).toInt()
    val hours = max(1, (diffSec / 3600L).toInt())
    return when {
        days >= 2 -> when (language) {
            AppLanguage.AR -> "$days أيام"
            AppLanguage.FR -> "$days jours"
            AppLanguage.EN -> "$days Days"
        }
        days == 1 -> when (language) {
            AppLanguage.AR -> "يوم واحد"
            AppLanguage.FR -> "1 jour"
            AppLanguage.EN -> "1 Day"
        }
        diffSec > 0 -> when (language) {
            AppLanguage.AR -> "${hours} س"
            AppLanguage.FR -> "${hours}h"
            AppLanguage.EN -> "${hours}h"
        }
        else -> match.localKickoffTimeFormatted
    }
}

private fun shortDayMonth(match: FootballMatch): String {
    if (match.kickoffEpochSeconds <= 0L) return match.dateKey
    return SimpleDateFormat("d/M", Locale.US).apply {
        timeZone = TimeZone.getDefault()
    }.format(Date(match.kickoffEpochSeconds * 1000L))
}
