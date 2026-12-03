package com.example.live.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.LiveChannel
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.components.FootballMatchCard
import com.example.live.ui.components.LiveEmptySetupCard
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

fun LazyListScope.continuousFootballFixturesItems(
    matches: List<MatchWithChannels>,
    hasFootballApiKey: Boolean,
    favoriteCompetitions: Set<CompetitionCategory>,
    isLoading: Boolean,
    errorMessage: String?,
    onMatchClick: (MatchWithChannels) -> Unit,
    onWatchChannel: (LiveChannel) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCompetitionOverview: (CompetitionCategory) -> Unit,
    onOpenClubOverview: (Int, String, String?, CompetitionCategory) -> Unit
) {
    if (!errorMessage.isNullOrBlank()) {
        item(key = "fixtures_error_banner") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceCard)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = errorMessage,
                    color = Color(0xFFD4D4D8),
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Retry",
                    tint = Color.White,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onRefresh)
                )
            }
        }
    }

    @Suppress("UNUSED_VARIABLE")
    val unusedFavorites = favoriteCompetitions

    when {
        isLoading && matches.isEmpty() -> {
            item(key = "fixtures_loading_state") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BeyondInfinityLoader(
                        subtitle = "Loading live & upcoming matches..."
                    )
                }
            }
        }
        matches.isEmpty() -> {
            item(key = "fixtures_empty_state") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LiveEmptySetupCard(
                        title = "No Fixtures Available",
                        message = if (!hasFootballApiKey) {
                            "Tap Refresh to fetch today's & upcoming matches, or configure favorite tournaments and keys in Live Settings."
                        } else {
                            "No matches found right now. Tap Refresh to sync schedules."
                        },
                        actionLabel = if (!hasFootballApiKey) "Live Settings" else "Refresh Fixtures",
                        onActionClick = if (!hasFootballApiKey) onOpenSettings else onRefresh
                    )
                }
            }
        }
        else -> {
            val groupedByDate = linkedMapOf<String, MutableList<MatchWithChannels>>()
            matches.forEach { mwc ->
                val key = mwc.match.dateKey.ifBlank { "Upcoming" }
                groupedByDate.getOrPut(key) { mutableListOf() }.add(mwc)
            }

            groupedByDate.forEach { (dateKey, dayMatches) ->
                item(key = "fixture_date_hdr_$dateKey", contentType = "date_header") {
                    FixtureDateDividerHeader(
                        dateKey = dateKey,
                        matchCount = dayMatches.size,
                        sampleEpochSec = dayMatches.firstOrNull()?.match?.kickoffEpochSeconds ?: 0L
                    )
                }
                items(
                    items = dayMatches,
                    key = { it.match.id },
                    contentType = { "match_card" }
                ) { item ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        FootballMatchCard(
                            item = item,
                            onMatchClick = { onMatchClick(item) },
                            onWatchClick = onWatchChannel,
                            onTeamClick = onOpenClubOverview,
                            onCompetitionClick = onOpenCompetitionOverview
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FixtureDateDividerHeader(
    dateKey: String,
    matchCount: Int,
    sampleEpochSec: Long
) {
    val label = formatFixtureDateHeaderLabel(dateKey, sampleEpochSec)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp)
            .testTag("fixture_date_header_$dateKey")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$matchCount ${if (matchCount == 1) "match" else "matches"}",
                color = TextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = Color(0xFF232329), thickness = 1.dp)
    }
}

fun formatFixtureDateHeaderLabel(dateKey: String, kickoffEpochSeconds: Long): String {
    val tz = TimeZone.getDefault()
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }
    val todayCal = Calendar.getInstance(tz)
    val todayKey = keyFmt.format(todayCal.time)
    val tomorrowCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
    val tomorrowKey = keyFmt.format(tomorrowCal.time)

    return when (dateKey) {
        todayKey -> "Today"
        tomorrowKey -> "Tomorrow"
        else -> {
            val parsedDate = runCatching { keyFmt.parse(dateKey) }.getOrNull()
                ?: if (kickoffEpochSeconds > 0L) java.util.Date(kickoffEpochSeconds * 1000L) else null
            if (parsedDate != null) {
                SimpleDateFormat("EEE, d MMM", Locale.getDefault()).apply { timeZone = tz }.format(parsedDate)
            } else {
                dateKey
            }
        }
    }
}
