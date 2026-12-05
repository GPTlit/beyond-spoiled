package com.example.live.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchStatRow
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.StandingZoneType
import com.example.live.data.models.StatCategory
import com.example.live.data.models.TeamFormSummary
import com.example.live.data.models.TeamSide
import com.example.live.data.models.TeamStandingRow
import java.util.Locale

enum class StandingsFilterTab(val label: String) {
    OVERALL("Overall"),
    HOME("Home"),
    AWAY("Away")
}

@Composable
fun StandingsSegmentToggle(
    selected: StandingsFilterTab,
    onSelect: (StandingsFilterTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(ScoreCenterColors.CardBg)
            .padding(3.dp)
            .testTag("standings_segment_toggle"),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        StandingsFilterTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (isSelected) Color.White else Color.Transparent)
                    .clickable { onSelect(tab) }
                    .padding(vertical = 8.dp)
                    .testTag("standings_tab_${tab.name.lowercase(Locale.US)}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tab.label,
                    color = if (isSelected) Color.Black else ScoreCenterColors.TextMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun StandingsTableCard(
    title: String,
    rows: List<TeamStandingRow>,
    homeTeamId: Int,
    awayTeamId: Int,
    homeTeamName: String,
    awayTeamName: String,
    onTeamClick: ((TeamStandingRow) -> Unit)? = null,
    onSeeMore: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")
    val hasZones = rows.any { it.zoneType != StandingZoneType.NONE }

    ScoreSectionCard(
        title = title,
        modifier = modifier.testTag("standings_table_card")
    ) {
        if (rows.isEmpty()) {
            Text(
                text = "League table will update once competition standings are available.",
                color = ScoreCenterColors.TextMuted,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(16.dp)
            )
            return@ScoreSectionCard
        }

        // Responsive mobile header row: # | Club | P | W | D | L | GF | GA | GD | Pts
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF101620))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("#", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
            Text("Club", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("P", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(19.dp))
            Text("W", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(19.dp))
            Text("D", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(19.dp))
            Text("L", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(19.dp))
            Text("GF", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(22.dp))
            Text("GA", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(22.dp))
            Text("GD", color = ScoreCenterColors.TextSubtle, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(26.dp))
            Text("Pts", color = ScoreCenterColors.TextWhite, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End, modifier = Modifier.width(26.dp))
        }
        HorizontalDivider(color = ScoreCenterColors.Divider)

        rows.forEachIndexed { idx, row ->
            val isMatchClub = row.teamId == homeTeamId ||
                row.teamId == awayTeamId ||
                (homeTeamName.isNotBlank() && row.teamName.equals(homeTeamName, ignoreCase = true)) ||
                (awayTeamName.isNotBlank() && row.teamName.equals(awayTeamName, ignoreCase = true))

            val zoneColor = when (row.zoneType) {
                StandingZoneType.CHAMPIONS_LEAGUE -> ScoreCenterColors.ZoneUcl
                StandingZoneType.EUROPA_LEAGUE -> ScoreCenterColors.ZoneEuropa
                StandingZoneType.CONFERENCE_LEAGUE -> ScoreCenterColors.ZoneConf
                StandingZoneType.RELEGATION -> ScoreCenterColors.ZoneRelegation
                StandingZoneType.NONE -> Color.Transparent
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isMatchClub) ScoreCenterColors.AccentBlue.copy(alpha = 0.12f) else Color.Transparent
                    )
                    .let { base ->
                        if (onTeamClick != null) base.clickable { onTeamClick(row) } else base
                    }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.width(22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(15.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(zoneColor)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = row.rank.toString(),
                        color = if (isMatchClub) ScoreCenterColors.AccentBlue else ScoreCenterColors.TextWhite,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        style = tnumStyle
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!row.teamLogoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = row.teamLogoUrl,
                            contentDescription = row.teamName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                    }
                    Text(
                        text = row.teamName,
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 12.sp,
                        fontWeight = if (isMatchClub) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = row.played.toString(),
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.sp,
                    style = tnumStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(19.dp)
                )
                Text(
                    text = row.wins.toString(),
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.sp,
                    style = tnumStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(19.dp)
                )
                Text(
                    text = row.draws.toString(),
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.sp,
                    style = tnumStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(19.dp)
                )
                Text(
                    text = row.losses.toString(),
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.sp,
                    style = tnumStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(19.dp)
                )
                Text(
                    text = row.goalsFor.toString(),
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.sp,
                    style = tnumStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(22.dp)
                )
                Text(
                    text = row.goalsAgainst.toString(),
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.sp,
                    style = tnumStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(22.dp)
                )
                Text(
                    text = if (row.goalDiff > 0) "+${row.goalDiff}" else row.goalDiff.toString(),
                    color = when {
                        row.goalDiff > 0 -> Color(0xFF4ADE80)
                        row.goalDiff < 0 -> Color(0xFFF87171)
                        else -> ScoreCenterColors.TextMuted
                    },
                    fontSize = 11.sp,
                    style = tnumStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(26.dp)
                )
                Text(
                    text = row.points.toString(),
                    color = ScoreCenterColors.TextWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = tnumStyle,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(26.dp)
                )
            }
            if (idx < rows.lastIndex) {
                HorizontalDivider(color = ScoreCenterColors.Divider)
            }
        }

        if (hasZones) {
            HorizontalDivider(color = ScoreCenterColors.Divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StandingZoneLegendItem("UCL", ScoreCenterColors.ZoneUcl)
                StandingZoneLegendItem("Europa", ScoreCenterColors.ZoneEuropa)
                StandingZoneLegendItem("Conf", ScoreCenterColors.ZoneConf)
                StandingZoneLegendItem("Relegation", ScoreCenterColors.ZoneRelegation)
            }
        }

        if (onSeeMore != null) {
            HorizontalDivider(color = ScoreCenterColors.Divider)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSeeMore)
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "See full table",
                    color = ScoreCenterColors.AccentBlue,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun StandingZoneLegendItem(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = ScoreCenterColors.TextMuted,
            fontSize = 10.sp
        )
    }
}

@Composable
fun MatchStatsBreakdownCard(
    homeTeamName: String,
    awayTeamName: String,
    matchStats: List<MatchStatRow>,
    homeForm: TeamFormSummary?,
    awayForm: TeamFormSummary?,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<StatCategory?>(null) }
    val availableCategories = remember(matchStats) {
        matchStats.map { it.category }.distinct().filter { it != StatCategory.OVERVIEW }
    }
    val visibleStats = remember(matchStats, selectedCategory) {
        if (selectedCategory == null) matchStats
        else matchStats.filter { it.category == selectedCategory || (selectedCategory == StatCategory.SHOOTING && it.category == StatCategory.OVERVIEW) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("match_stats_section"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (availableCategories.isNotEmpty() && matchStats.size > 4) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                item {
                    val allSelected = selectedCategory == null
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (allSelected) Color.White else ScoreCenterColors.CardBg)
                            .clickable { selectedCategory = null }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "All Stats",
                            color = if (allSelected) Color.Black else ScoreCenterColors.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                items(availableCategories, key = { it.name }) { cat ->
                    val isSelected = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isSelected) Color.White else ScoreCenterColors.CardBg)
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cat.label,
                            color = if (isSelected) Color.Black else ScoreCenterColors.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatsFilterDropdownPill(text = "All Competitions", modifier = Modifier.weight(1.2f))
                StatsFilterDropdownPill(text = "Match Stats", modifier = Modifier.weight(1f))
            }
        }

        if (visibleStats.isNotEmpty()) {
            ScoreSectionCard(title = selectedCategory?.label ?: "Match Statistics") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(homeTeamName, color = ScoreCenterColors.AccentBlue, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    Text(awayTeamName, color = Color(0xFFF59E0B), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = ScoreCenterColors.Divider)

                visibleStats.forEachIndexed { idx, stat ->
                    val animHome by animateFloatAsState(
                        targetValue = stat.homeRatio.coerceIn(0.05f, 0.95f),
                        animationSpec = tween(durationMillis = 420),
                        label = "stat_bar_${stat.label}"
                    )
                    val animAway = (1f - animHome).coerceIn(0.05f, 0.95f)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatNumberBadge(
                                text = stat.homeValue,
                                highlighted = stat.homeRatio > stat.awayRatio + 0.04f,
                                accentColor = ScoreCenterColors.AccentBlue
                            )
                            Text(
                                text = stat.label,
                                color = ScoreCenterColors.TextMuted,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            StatNumberBadge(
                                text = stat.awayValue,
                                highlighted = stat.awayRatio > stat.homeRatio + 0.04f,
                                accentColor = Color(0xFFF59E0B)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(ScoreCenterColors.StatBoxDark)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(animHome)
                                    .fillMaxHeight()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF0A66C2), ScoreCenterColors.AccentBlue)
                                        )
                                    )
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Box(
                                modifier = Modifier
                                    .weight(animAway)
                                    .fillMaxHeight()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFFF59E0B), Color(0xFFD97706))
                                        )
                                    )
                            )
                        }
                    }
                    if (idx < visibleStats.lastIndex) {
                        HorizontalDivider(color = ScoreCenterColors.Divider)
                    }
                }
            }
        }

        if (homeForm != null || awayForm != null) {
            ScoreSectionCard(title = "Stats Breakdown") {
                FormSampleHeaderRow(
                    leftText = "Last ${homeForm?.sampleSize ?: 5} matches",
                    rightText = "Last ${awayForm?.sampleSize ?: 5} matches"
                )
                HorizontalDivider(color = ScoreCenterColors.Divider)
                FormCompareRow("${homeForm?.wins ?: 0} (${homeForm?.winPct ?: 0}%)", "Won match", "${awayForm?.wins ?: 0} (${awayForm?.winPct ?: 0}%)")
                HorizontalDivider(color = ScoreCenterColors.Divider)
                FormCompareRow("${homeForm?.bothTeamsScored ?: 0} (${homeForm?.bothTeamsScoredPct ?: 0}%)", "Both teams scored", "${awayForm?.bothTeamsScored ?: 0} (${awayForm?.bothTeamsScoredPct ?: 0}%)")
                HorizontalDivider(color = ScoreCenterColors.Divider)
                FormCompareRow("${homeForm?.over25Goals ?: 0} (${homeForm?.over25GoalsPct ?: 0}%)", "Over 2.5 goals", "${awayForm?.over25Goals ?: 0} (${awayForm?.over25GoalsPct ?: 0}%)")
                HorizontalDivider(color = ScoreCenterColors.Divider)
                FormCompareRow("${homeForm?.winOrDraw ?: 0} (${homeForm?.winOrDrawPct ?: 0}%)", "Win or draw", "${awayForm?.winOrDraw ?: 0} (${awayForm?.winOrDrawPct ?: 0}%)")
                HorizontalDivider(color = ScoreCenterColors.Divider)
                FormCompareRow("${homeForm?.cleanSheets ?: 0} (${homeForm?.cleanSheetsPct ?: 0}%)", "Clean sheets", "${awayForm?.cleanSheets ?: 0} (${awayForm?.cleanSheetsPct ?: 0}%)")
            }

            ScoreSectionCard(title = "Stats Averages") {
                FormSampleHeaderRow(
                    leftText = "Last ${homeForm?.sampleSize ?: 5} matches",
                    rightText = "Last ${awayForm?.sampleSize ?: 5} matches"
                )
                HorizontalDivider(color = ScoreCenterColors.Divider)
                val hCon = homeForm?.goalsConcededAvg ?: 0.0
                val aCon = awayForm?.goalsConcededAvg ?: 0.0
                FormCompareRow(
                    leftText = String.format(Locale.US, "%.2f", hCon),
                    label = "Goals conceded",
                    rightText = String.format(Locale.US, "%.2f", aCon),
                    highlightLeft = hCon < aCon,
                    highlightRight = aCon < hCon
                )
                HorizontalDivider(color = ScoreCenterColors.Divider)
                val hExp = homeForm?.expectedGoalsAvg ?: 0.0
                val aExp = awayForm?.expectedGoalsAvg ?: 0.0
                FormCompareRow(
                    leftText = String.format(Locale.US, "%.2f", hExp),
                    label = "Goals scored avg",
                    rightText = String.format(Locale.US, "%.2f", aExp),
                    highlightLeft = hExp > aExp,
                    highlightRight = aExp > hExp
                )
            }
        }
    }
}

@Composable
private fun StatsFilterDropdownPill(
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(ScoreCenterColors.CardBg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = ScoreCenterColors.TextWhite,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = ScoreCenterColors.TextMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun StatNumberBadge(
    text: String,
    highlighted: Boolean,
    accentColor: Color = ScoreCenterColors.GreenPill
) {
    val tnum = TextStyle(fontFeatureSettings = "tnum")
    if (highlighted) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.16f))
                .padding(horizontal = 9.dp, vertical = 3.dp)
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                style = tnum
            )
        }
    } else {
        Text(
            text = text,
            color = ScoreCenterColors.TextWhite,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            style = tnum
        )
    }
}

@Composable
fun FormSampleHeaderRow(leftText: String, rightText: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(leftText, color = ScoreCenterColors.TextMuted, fontSize = 11.5.sp)
        Text(rightText, color = ScoreCenterColors.TextMuted, fontSize = 11.5.sp)
    }
}

@Composable
fun FormCompareRow(
    leftText: String,
    label: String,
    rightText: String,
    highlightLeft: Boolean = false,
    highlightRight: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(modifier = Modifier.width(86.dp), contentAlignment = Alignment.CenterStart) {
            StatNumberBadge(text = leftText, highlighted = highlightLeft)
        }
        Text(
            text = label,
            color = ScoreCenterColors.TextWhite,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        Box(modifier = Modifier.width(86.dp), contentAlignment = Alignment.CenterEnd) {
            StatNumberBadge(text = rightText, highlighted = highlightRight)
        }
    }
}

@Composable
fun LineupPlayerRow(
    player: MatchPlayer,
    accentColor: Color,
    highlightSubbedIn: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (highlightSubbedIn) Color(0xFF1E1E24) else ScoreCenterColors.CardBg)
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerAvatarPortrait(
            name = player.name,
            photoUrl = player.photoUrl,
            size = 40.dp,
            jerseyNumber = player.jerseyNumber.takeIf { it.isNotBlank() },
            countryFlagUrl = player.countryFlagUrl,
            countryFlagEmoji = player.countryFlagEmoji,
            ringColor = accentColor,
            ringWidth = 1.2.dp
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = player.name,
                color = ScoreCenterColors.TextWhite,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val detailParts = buildList {
                if (player.subbedIn) {
                    val min = player.subMinute?.let { " $it" }.orEmpty()
                    val rep = player.replacedPlayerName?.let { " · $it" }.orEmpty()
                    add("Subbed In$min$rep")
                } else if (player.subbedOut) {
                    add("Subbed Out${player.subMinute?.let { " ($it)" }.orEmpty()}")
                }
                if (player.assists > 0) {
                    add("${player.assists} Assist${if (player.assists > 1) "s" else ""}")
                }
                if (!player.nationality.isNullOrBlank() && detailEmptyOrShort(this)) {
                    add(player.nationality)
                }
            }
            if (detailParts.isNotEmpty()) {
                Text(
                    text = detailParts.joinToString(" · "),
                    color = if (player.subbedIn) Color(0xFF4ADE80) else ScoreCenterColors.TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (player.goals > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ScoreCenterColors.GreenPill)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (player.goals > 1) "${player.goals}G" else "GOAL",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (!player.rating.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ScoreCenterColors.AccentBlue.copy(alpha = 0.2f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = player.rating,
                        color = ScoreCenterColors.AccentBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            if (player.yellowCards > 0) {
                Box(
                    modifier = Modifier
                        .size(width = 9.dp, height = 13.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFFFACC15))
                )
            }
            if (player.redCards > 0) {
                Box(
                    modifier = Modifier
                        .size(width = 9.dp, height = 13.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFFEF4444))
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ScoreCenterColors.StatBoxDark)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = player.position.ifBlank { "SUB" },
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun detailEmptyOrShort(parts: List<String>): Boolean = parts.size <= 1

@Composable
fun MatchTimelineEventCard(
    event: MatchTimelineEvent,
    homeTeamName: String,
    awayTeamName: String,
    onPlayerClick: ((playerId: String?, playerName: String?, photoUrl: String?, teamSide: TeamSide, nationality: String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val sideColor = when (event.teamSide) {
        TeamSide.HOME -> ScoreCenterColors.AccentBlue
        TeamSide.AWAY -> Color(0xFFF59E0B)
        TeamSide.NEUTRAL -> ScoreCenterColors.TextMuted
    }
    val sideLabel = when (event.teamSide) {
        TeamSide.HOME -> homeTeamName
        TeamSide.AWAY -> awayTeamName
        TeamSide.NEUTRAL -> "Match Official"
    }
    val displayPlayerName = event.playerName ?: event.title

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ScoreCenterColors.CardBg)
            .let { base ->
                if (onPlayerClick != null && displayPlayerName.isNotBlank()) {
                    base.clickable {
                        onPlayerClick(
                            event.playerId,
                            displayPlayerName,
                            event.playerPhotoUrl,
                            event.teamSide,
                            event.playerNationality
                        )
                    }
                } else base
            }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(sideColor.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = event.minute,
                color = sideColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        if (!event.playerName.isNullOrBlank() || !event.playerPhotoUrl.isNullOrBlank()) {
            PlayerAvatarPortrait(
                name = displayPlayerName,
                photoUrl = event.playerPhotoUrl,
                size = 34.dp,
                ringColor = sideColor,
                ringWidth = 1.2.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
        }

        when (event.type) {
            MatchEventType.GOAL -> Icon(
                imageVector = Icons.Rounded.SportsSoccer,
                contentDescription = "Goal",
                tint = Color(0xFF4ADE80),
                modifier = Modifier.size(18.dp)
            )
            MatchEventType.SUBSTITUTION -> Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = "Substitution",
                tint = ScoreCenterColors.AccentBlue,
                modifier = Modifier.size(18.dp)
            )
            MatchEventType.YELLOW_CARD -> Box(
                modifier = Modifier
                    .size(width = 11.dp, height = 15.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFFFACC15))
            )
            MatchEventType.RED_CARD -> Box(
                modifier = Modifier
                    .size(width = 11.dp, height = 15.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFFEF4444))
            )
            MatchEventType.VAR, MatchEventType.OTHER -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(sideColor)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.title,
                color = ScoreCenterColors.TextWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(sideLabel)
                    if (!event.assistPlayerName.isNullOrBlank()) {
                        append(" · Assist: ")
                        append(event.assistPlayerName)
                    } else if (!event.subtitle.isNullOrBlank()) {
                        append(" · ")
                        append(event.subtitle)
                    }
                },
                color = ScoreCenterColors.TextMuted,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!event.assistPlayerPhotoUrl.isNullOrBlank() || !event.assistPlayerName.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(6.dp))
            PlayerAvatarPortrait(
                name = event.assistPlayerName ?: "Assist",
                photoUrl = event.assistPlayerPhotoUrl,
                size = 26.dp,
                ringColor = ScoreCenterColors.TextSubtle,
                ringWidth = 1.dp,
                onClick = if (onPlayerClick != null && !event.assistPlayerName.isNullOrBlank()) {
                    {
                        onPlayerClick(
                            event.assistPlayerId,
                            event.assistPlayerName,
                            event.assistPlayerPhotoUrl,
                            event.teamSide,
                            null
                        )
                    }
                } else null
            )
        }
    }
}

@Composable
fun MatchCommentaryCard(
    commentary: List<String>,
    modifier: Modifier = Modifier
) {
    ScoreSectionCard(
        title = "Live Match Subtitles & Commentary",
        modifier = modifier.testTag("match_commentary_section"),
        trailingHeader = {
            Icon(
                imageVector = Icons.Rounded.Subtitles,
                contentDescription = "Subtitles",
                tint = ScoreCenterColors.AccentBlue,
                modifier = Modifier.size(18.dp)
            )
        }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Closed Captions (CC) are also available inside the Live TV stream player.",
                color = ScoreCenterColors.TextMuted,
                fontSize = 11.5.sp
            )
            if (commentary.isEmpty()) {
                Text(
                    text = "Minute-by-minute live commentary subtitles will stream here once kickoff begins.",
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 12.5.sp
                )
            } else {
                commentary.forEach { line ->
                    Text(
                        text = line,
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ScoreCenterColors.StatBoxDark)
                            .padding(10.dp)
                    )
                }
            }
        }
    }
}
