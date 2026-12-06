package com.example.beyond.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.NotificationPreferences
import com.example.beyond.business.UserFollowEntry
import kotlin.math.roundToInt

@Composable
fun NotificationPreferencesScreen(
    state: BeyondBootstrapState,
    isSignedIn: Boolean,
    onSavePreferences: (NotificationPreferences) -> Unit,
    onToggleFollow: (UserFollowEntry) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var prefs by remember(state.notificationPreferences) {
        mutableStateOf(state.notificationPreferences)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val next = prefs.copy(pushEnabled = true)
            prefs = next
            onSavePreferences(next)
        }
    }

    fun updatePrefs(next: NotificationPreferences) {
        prefs = next
        onSavePreferences(next)
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("notification_preferences_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("notification_prefs_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = cs.onBackground)
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notifications & Alerts",
                    color = cs.onBackground,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isSignedIn) "Synced across your account for background push" else "Sign in to sync push preferences",
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.surfaceVariant)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = cs.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("MASTER PUSH CONTROL", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    PrefSwitchRow(
                        title = "Enable Push Notifications",
                        subtitle = "Deliver match kickoffs, lineups, highlights & movie releases even when closed",
                        checked = prefs.pushEnabled,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                updatePrefs(prefs.copy(pushEnabled = wantEnable))
                            }
                        }
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.surfaceVariant)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Movie, contentDescription = null, tint = cs.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("MOVIES & TV SHOWS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    PrefSwitchRow(
                        title = "New Movies Added",
                        subtitle = "Latest releases & trending films",
                        checked = prefs.newMovies,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(newMovies = it)) }
                    )
                    PrefSwitchRow(
                        title = "New Episodes & TV Shows",
                        subtitle = "Updates for series & shows you follow",
                        checked = prefs.newTvShows,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(newTvShows = it)) }
                    )
                    PrefSwitchRow(
                        title = "Personalized Recommendations",
                        subtitle = "Smart picks based on your taste",
                        checked = prefs.personalizedRecs,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(personalizedRecs = it)) }
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.surfaceVariant)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SportsSoccer, contentDescription = null, tint = cs.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("FOOTBALL ALERTS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    PrefSwitchRow(
                        title = "Match Kickoff Reminders",
                        subtitle = "Alert before kickoff (${prefs.reminderMinutesBefore} min before)",
                        checked = prefs.matchReminders,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(matchReminders = it)) }
                    )
                    if (prefs.matchReminders) {
                        Slider(
                            value = prefs.reminderMinutesBefore.toFloat(),
                            onValueChange = { prefs = prefs.copy(reminderMinutesBefore = (it / 15f).roundToInt() * 15) },
                            onValueChangeFinished = { onSavePreferences(prefs) },
                            valueRange = 15f..120f,
                            steps = 6
                        )
                    }
                    PrefSwitchRow(
                        title = "Morning Matchday Schedule",
                        subtitle = "Daily fixtures summary at ${prefs.morningHourLocal}:00 local time",
                        checked = prefs.morningSchedule,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(morningSchedule = it)) }
                    )
                    if (prefs.morningSchedule) {
                        Slider(
                            value = prefs.morningHourLocal.toFloat(),
                            onValueChange = { prefs = prefs.copy(morningHourLocal = it.roundToInt()) },
                            onValueChangeFinished = { onSavePreferences(prefs) },
                            valueRange = 6f..12f,
                            steps = 5
                        )
                    }
                    PrefSwitchRow(
                        title = "Confirmed Lineups & Formations",
                        subtitle = "When starting XI drops ~45-60m before kickoff",
                        checked = prefs.lineupAlerts,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(lineupAlerts = it)) }
                    )
                    PrefSwitchRow(
                        title = "Official Match Highlights",
                        subtitle = "Verified highlights ready right after full-time",
                        checked = prefs.highlightsAlerts,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(highlightsAlerts = it)) }
                    )
                    PrefSwitchRow(
                        title = "Live Goals & Red Cards (Optional)",
                        subtitle = "Instant key events for followed matches/teams",
                        checked = prefs.liveGoalsCards,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(liveGoalsCards = it)) }
                    )
                    PrefSwitchRow(
                        title = "Halftime & Full-Time Scores (Optional)",
                        subtitle = "Milestone score updates",
                        checked = prefs.liveHalftimeFulltime,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(liveHalftimeFulltime = it)) }
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.surfaceVariant)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("QUIET HOURS & DAILY LIMITS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    PrefSwitchRow(
                        title = "Quiet Hours (${prefs.quietStartHour}:00 - ${prefs.quietEndHour}:00)",
                        subtitle = "Mute non-urgent automated pushes overnight",
                        checked = prefs.quietHoursEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(quietHoursEnabled = it)) }
                    )
                    Text(
                        text = "Max automated alerts per day: ${prefs.dailyCap}",
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Slider(
                        value = prefs.dailyCap.toFloat(),
                        onValueChange = { prefs = prefs.copy(dailyCap = it.roundToInt()) },
                        onValueChangeFinished = { onSavePreferences(prefs) },
                        valueRange = 2f..25f,
                        steps = 22
                    )
                }
            }

            item {
                Text(
                    text = "FOLLOWED TEAMS, LEAGUES, MATCHES & MEDIA (${state.follows.size})",
                    color = cs.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (state.follows.isEmpty()) {
                item {
                    Text(
                        text = "Tap the alert bell on any match, movie, TV show, or tournament to follow it here.",
                        color = cs.onSurfaceVariant,
                        fontSize = 12.5.sp
                    )
                }
            } else {
                items(state.follows, key = { "${it.followType}:${it.entityId}" }) { follow ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(follow.entityName, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(follow.followType, color = cs.onSurfaceVariant, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onToggleFollow(follow) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Unfollow", tint = cs.onSurfaceVariant)
                        }
                    }
                }
            }

            if (state.notificationHistory.isNotEmpty()) {
                item {
                    HorizontalDivider(color = cs.outlineVariant)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "RECENT NOTIFICATIONS (${state.notificationHistory.size})",
                        color = cs.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(state.notificationHistory.take(15), key = { it.id }) { h ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.surfaceVariant)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = h.title,
                                color = cs.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(h.status)
                        }
                        Text(h.body, color = cs.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrefSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}
