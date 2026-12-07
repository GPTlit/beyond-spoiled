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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.LiveChannel
import com.example.live.domain.models.MatchWithChannels
import com.example.live.ui.components.FootballMatchCard
import com.example.prefs.LocalAppStrings
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.components.BeyondWaveLoader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

fun LazyListScope.continuousFootballFixturesItems(
    matches: List<MatchWithChannels>,
    favoriteCompetitions: Set<CompetitionCategory>,
    isLoading: Boolean,
    errorMessage: String?,
    onMatchClick: (MatchWithChannels) -> Unit,
    onWatchChannel: (LiveChannel) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCompetitionOverview: (CompetitionCategory) -> Unit,
    onOpenClubOverview: (Int, String, String?, CompetitionCategory) -> Unit,
    isLoadingOlder: Boolean = false,
    hasMoreOlder: Boolean = false,
    onLoadOlder: () -> Unit = {}
) {
    @Suppress("UNUSED_VARIABLE")
    val unusedFavorites = favoriteCompetitions
    @Suppress("UNUSED_VARIABLE")
    val unusedOpenSettings = onOpenSettings

    if (!errorMessage.isNullOrBlank() && matches.isNotEmpty()) {
        item(key = "fixtures_error_banner") {
            val strings = LocalAppStrings.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.connectionBeyondError,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = strings.retryLabel,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onRefresh)
                )
            }
        }
    }

    if (matches.isEmpty()) {
        item(key = "fixtures_researching_state") {
            val strings = LocalAppStrings.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 48.dp)
                    .testTag("fixtures_researching_state"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                BeyondInfinityLoader(
                    subtitle = strings.searchingFixtures
                )
                if (!isLoading && !errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = strings.connectionBeyondError,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("fixtures_connection_error_text")
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("fixtures_retry_button")
                    ) {
                        Text(strings.retryLabel, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    } else {
        val groupedByDate = linkedMapOf<String, MutableList<MatchWithChannels>>()
        matches.forEach { mwc ->
            val key = mwc.match.dateKey.ifBlank { "Upcoming" }
            groupedByDate.getOrPut(key) { mutableListOf() }.add(mwc)
        }

        if (isLoadingOlder) {
            item(key = "fixtures_loading_older_footer", contentType = "loading_footer") {
                val strings = LocalAppStrings.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("fixtures_loading_older_footer"),
                    contentAlignment = Alignment.Center
                ) {
                    BeyondWaveLoader(subtitle = strings.loadEarlierMatchdays)
                }
            }
        } else if (hasMoreOlder) {
            item(key = "fixtures_load_older_button", contentType = "load_more_footer") {
                val strings = LocalAppStrings.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    OutlinedButton(
                        onClick = onLoadOlder,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("fixtures_load_older_button")
                    ) {
                        Text(
                            text = strings.loadEarlierMatchdays,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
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
                items = dayMatches.distinctBy { it.match.id },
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

@Composable
private fun FixtureDateDividerHeader(
    dateKey: String,
    matchCount: Int,
    sampleEpochSec: Long
) {
    val strings = LocalAppStrings.current
    val rawLabel = formatFixtureDateHeaderLabel(dateKey, sampleEpochSec)
    val label = when (rawLabel) {
        "Today" -> strings.todayLabel
        "Yesterday" -> strings.yesterdayLabel
        "Tomorrow" -> strings.tomorrowLabel
        "2 Days Ago" -> strings.twoDaysAgoLabel
        "3 Days Ago" -> strings.threeDaysAgoLabel
        else -> rawLabel
    }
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
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$matchCount",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
    }
}

fun formatFixtureDateHeaderLabel(dateKey: String, kickoffEpochSeconds: Long): String {
    val tz = TimeZone.getDefault()
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }
    val todayCal = Calendar.getInstance(tz)
    val todayKey = keyFmt.format(todayCal.time)
    val tomorrowKey = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }.let { keyFmt.format(it.time) }
    val yesterdayKey = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.let { keyFmt.format(it.time) }
    val twoDaysAgoKey = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -2) }.let { keyFmt.format(it.time) }
    val threeDaysAgoKey = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -3) }.let { keyFmt.format(it.time) }

    return when (dateKey) {
        todayKey -> "Today"
        tomorrowKey -> "Tomorrow"
        yesterdayKey -> "Yesterday"
        twoDaysAgoKey -> "2 Days Ago"
        threeDaysAgoKey -> "3 Days Ago"
        else -> {
            val parsedDate = runCatching { keyFmt.parse(dateKey) }.getOrNull()
                ?: if (kickoffEpochSeconds > 0L) java.util.Date(kickoffEpochSeconds * 1000L) else null
            if (parsedDate != null) {
                val parsedCal = Calendar.getInstance(tz).apply { time = parsedDate }
                val pattern = if (parsedCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR)) {
                    "EEE, d MMM"
                } else {
                    "EEE, d MMM yyyy"
                }
                SimpleDateFormat(pattern, Locale.getDefault()).apply { timeZone = tz }.format(parsedDate)
            } else {
                dateKey
            }
        }
    }
}
