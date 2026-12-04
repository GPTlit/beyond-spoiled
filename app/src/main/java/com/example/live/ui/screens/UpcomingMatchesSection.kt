package com.example.live.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.live.data.models.CalendarDaySlot
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.UpcomingRangeFilter
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.components.CompetitionFilterRow
import com.example.live.ui.components.FootballMatchCard
import com.example.live.ui.components.LiveEmptySetupCard
import com.example.live.ui.components.ScoreCenterColors
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.theme.ButtonDarkGray
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun UpcomingMatchesSection(
    matches: List<MatchWithChannels>,
    rangeFilter: UpcomingRangeFilter,
    calendarSlots: List<CalendarDaySlot>,
    selectedCalendarDateKey: String?,
    displayedMonthOffset: Int,
    displayedMonthLabel: String,
    selectedCompetition: CompetitionCategory,
    isLoadingUpcoming: Boolean,
    errorMessage: String?,
    onSelectRangeFilter: (UpcomingRangeFilter) -> Unit,
    onSelectMonthOffset: (Int) -> Unit,
    onSelectCalendarDay: (String?) -> Unit,
    onSelectCompetition: (CompetitionCategory) -> Unit,
    onOpenCompetitionOverview: (CompetitionCategory) -> Unit,
    onOpenClubOverview: (teamId: Int, teamName: String, teamLogoUrl: String?, CompetitionCategory) -> Unit,
    onMatchClick: (MatchWithChannels) -> Unit,
    onWatchChannel: (LiveChannel) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val groupedByDate = remember(matches) {
        matches.groupBy { it.match.dateKey }
            .entries
            .sortedBy { it.key }
    }
    val tnum = TextStyle(fontFeatureSettings = "tnum")

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("upcoming_matches_section")
    ) {
        // Range filter chips: Tomorrow | Next Week | This Month | Next Month
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(UpcomingRangeFilter.entries, key = { it.name }) { filter ->
                val active = selectedCalendarDateKey == null && filter == rangeFilter
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (active) Color.White else ButtonDarkGray)
                        .clickable { onSelectRangeFilter(filter) }
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                        .testTag("upcoming_filter_${filter.name.lowercase()}")
                ) {
                    Text(
                        text = filter.label,
                        color = if (active) Color.Black else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // Month Header + This Month / Next Month switcher + League Table button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = ScoreCenterColors.AccentBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = displayedMonthLabel,
                    color = TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MonthSwitchPill(
                    label = "This",
                    selected = displayedMonthOffset == 0,
                    onClick = { onSelectMonthOffset(0) },
                    testTag = "calendar_month_current"
                )
                MonthSwitchPill(
                    label = "Next",
                    selected = displayedMonthOffset == 1,
                    onClick = { onSelectMonthOffset(1) },
                    testTag = "calendar_month_next"
                )
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Sync 2-Month Schedule",
                        tint = ScoreCenterColors.AccentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 365Scores-style Horizontal Scrollable Day Calendar Strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("upcoming_calendar_strip"),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "all_days_pill") {
                val allSelected = selectedCalendarDateKey == null
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (allSelected) Color.White else ScoreCenterColors.CardBg)
                        .clickable { onSelectCalendarDay(null) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "ALL",
                        color = if (allSelected) Color.Black else ScoreCenterColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${matches.size}",
                        color = if (allSelected) Color.Black else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = tnum
                    )
                }
            }

            items(calendarSlots, key = { it.dateKey }) { slot ->
                val isSelected = selectedCalendarDateKey == slot.dateKey
                Column(
                    modifier = Modifier
                        .width(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                isSelected -> Color.White
                                slot.matchCount > 0 -> ScoreCenterColors.CardBg
                                else -> Color(0xFF0A0D12)
                            }
                        )
                        .clickable { onSelectCalendarDay(slot.dateKey) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("calendar_day_${slot.dateKey}"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (slot.isToday) "TODAY" else slot.dayOfWeekShort.uppercase(),
                        color = if (isSelected) Color.Black else ScoreCenterColors.TextMuted,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = slot.dayNumber,
                        color = if (isSelected) Color.Black else Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = tnum
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (slot.matchCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) Color.Black.copy(alpha = 0.14f)
                                    else Color(0xFF222228)
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "${slot.matchCount}",
                                color = if (isSelected) Color.Black else Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                style = tnum
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF263042))
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Priority Competition Filter + Table/Scorers quick launch
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                CompetitionFilterRow(
                    selected = selectedCompetition,
                    onSelect = onSelectCompetition
                )
            }
            if (selectedCompetition != CompetitionCategory.ALL && selectedCompetition != CompetitionCategory.OTHER) {
                Row(
                    modifier = Modifier
                        .padding(end = 14.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF222228))
                        .clickable { onOpenCompetitionOverview(selectedCompetition) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("open_competition_table_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Leaderboard,
                        contentDescription = "Table & Top Scorers",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Table",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val strings = com.example.prefs.LocalAppStrings.current
        when {
            matches.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp)
                        .testTag("upcoming_researching_state"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    BeyondInfinityLoader(
                        subtitle = strings.searchingFixtures
                    )
                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        LiveEmptySetupCard(
                            title = strings.searchingFixtures,
                            message = strings.connectionBeyondError,
                            actionLabel = strings.retryLabel,
                            onActionClick = onRefresh
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    groupedByDate.forEach { (dateKey, dayMatches) ->
                        val headerText = dayMatches.firstOrNull()?.match?.localDateDisplayFormatted ?: dateKey
                        item(key = "hdr_$dateKey") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$headerText · $dateKey",
                                    color = ScoreCenterColors.TextWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${dayMatches.size} match${if (dayMatches.size == 1) "" else "es"}",
                                    color = ScoreCenterColors.TextMuted,
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        items(dayMatches.distinctBy { it.match.id }, key = { "up_${it.match.id}" }) { item ->
                            FootballMatchCard(
                                item = item,
                                showDateBadge = true,
                                onMatchClick = { onMatchClick(item) },
                                onWatchClick = onWatchChannel,
                                onTeamClick = { id, name, logo, comp ->
                                    onOpenClubOverview(id, name, logo, comp)
                                },
                                onCompetitionClick = onOpenCompetitionOverview
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthSwitchPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White else ScoreCenterColors.CardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else ScoreCenterColors.TextMuted,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
