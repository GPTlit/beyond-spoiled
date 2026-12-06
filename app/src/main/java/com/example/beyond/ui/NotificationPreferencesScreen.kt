package com.example.beyond.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.prefs.LocalAppStrings
import kotlin.math.roundToInt

private val NotifSwitchGreen = Color(0xFF22C55E)
private val NotifSwitchGreenDark = Color(0xFF16A34A)
private val MasterPushBlue = Color(0xFF3B82F6)
private val MoviesRed = Color(0xFFEF4444)
private val MoviesYellow = Color(0xFFFACC15)
private val FootballGreen = Color(0xFF22C55E)
private val KickoffGreenDark = Color(0xFF14532D)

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
    val strings = LocalAppStrings.current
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel, tint = cs.onBackground)
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.notificationSettingsTitle,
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
            // 1. Master Push Control (Blue theme card + green ON toggle)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MasterPushBlue.copy(alpha = 0.14f))
                        .border(BorderStroke(1.2.dp, MasterPushBlue.copy(alpha = 0.7f)), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                        .testTag("notif_card_master_push"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MasterPushBlue.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MasterPushBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = strings.masterPushTitle.uppercase(),
                            color = MasterPushBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                    }
                    PrefSwitchRow(
                        title = strings.masterPushTitle,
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

            // 2. Movies & TV Shows (Red & Yellow theme card + green ON toggles)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MoviesRed.copy(alpha = 0.10f))
                        .border(BorderStroke(1.2.dp, MoviesYellow.copy(alpha = 0.75f)), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                        .testTag("notif_card_movies_shows"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MoviesRed.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = MoviesRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = strings.moviesShowsSectionTitle.uppercase(),
                            color = MoviesYellow,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(MoviesRed)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("HD", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    PrefSwitchRow(
                        title = strings.newMoviesAlertTitle,
                        subtitle = "Latest releases & trending films",
                        checked = prefs.newMovies,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(newMovies = it)) }
                    )
                    PrefSwitchRow(
                        title = strings.newTvShowsAlertTitle,
                        subtitle = "Updates for series & shows you follow",
                        checked = prefs.newTvShows,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(newTvShows = it)) }
                    )
                    PrefSwitchRow(
                        title = strings.personalizedRecsTitle,
                        subtitle = "Smart picks based on your taste",
                        checked = prefs.personalizedRecs,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(personalizedRecs = it)) }
                    )
                }
            }

            // 3. Football Alerts (Green football icon + Green title + White & Green Match Kickoff Reminders card)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(FootballGreen.copy(alpha = 0.11f))
                        .border(BorderStroke(1.2.dp, FootballGreen.copy(alpha = 0.7f)), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                        .testTag("notif_card_football_alerts"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(FootballGreen.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.SportsSoccer,
                                contentDescription = strings.footballAlertsSectionTitle,
                                tint = FootballGreen,
                                modifier = Modifier
                                    .size(20.dp)
                                    .testTag("notif_football_icon")
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = strings.footballAlertsSectionTitle,
                            color = FootballGreen,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.testTag("notif_football_title")
                        )
                    }

                    // Match Kickoff Reminders — crisp White & Green surface
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .border(BorderStroke(1.5.dp, NotifSwitchGreenDark), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("notif_match_kickoff_card"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PrefSwitchRow(
                            title = strings.matchKickoffRemindersTitle,
                            subtitle = "Alert before kickoff (${prefs.reminderMinutesBefore} min before)",
                            checked = prefs.matchReminders,
                            enabled = prefs.pushEnabled,
                            titleColor = KickoffGreenDark,
                            subtitleColor = NotifSwitchGreenDark,
                            onCheckedChange = { updatePrefs(prefs.copy(matchReminders = it)) }
                        )
                        if (prefs.matchReminders) {
                            Slider(
                                value = prefs.reminderMinutesBefore.toFloat(),
                                onValueChange = { prefs = prefs.copy(reminderMinutesBefore = (it / 15f).roundToInt() * 15) },
                                onValueChangeFinished = { onSavePreferences(prefs) },
                                valueRange = 15f..120f,
                                steps = 6,
                                colors = SliderDefaults.colors(
                                    thumbColor = NotifSwitchGreenDark,
                                    activeTrackColor = NotifSwitchGreen,
                                    inactiveTrackColor = NotifSwitchGreen.copy(alpha = 0.25f)
                                )
                            )
                        }
                    }

                    PrefSwitchRow(
                        title = strings.morningMatchScheduleTitle,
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
                            steps = 5,
                            colors = SliderDefaults.colors(
                                thumbColor = FootballGreen,
                                activeTrackColor = FootballGreen
                            )
                        )
                    }
                    PrefSwitchRow(
                        title = strings.lineupAlertsTitle,
                        subtitle = "When starting XI drops ~45-60m before kickoff",
                        checked = prefs.lineupAlerts,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(lineupAlerts = it)) }
                    )
                    PrefSwitchRow(
                        title = strings.highlightsAlertsTitle,
                        subtitle = "Verified highlights ready right after full-time",
                        checked = prefs.highlightsAlerts,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(highlightsAlerts = it)) }
                    )
                    PrefSwitchRow(
                        title = "Live Goals & Red Cards",
                        subtitle = "Instant key events for followed matches/teams",
                        checked = prefs.liveGoalsCards,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(liveGoalsCards = it)) }
                    )
                    PrefSwitchRow(
                        title = "Halftime & Full-Time Scores",
                        subtitle = "Milestone score updates",
                        checked = prefs.liveHalftimeFulltime,
                        enabled = prefs.pushEnabled,
                        onCheckedChange = { updatePrefs(prefs.copy(liveHalftimeFulltime = it)) }
                    )
                }
            }

            // 4. Quiet Hours & Daily Cap
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.surfaceVariant)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.quietHoursTitle.uppercase(),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    PrefSwitchRow(
                        title = "${strings.quietHoursTitle} (${prefs.quietStartHour}:00 - ${prefs.quietEndHour}:00)",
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
                        steps = 22,
                        colors = SliderDefaults.colors(
                            thumbColor = NotifSwitchGreen,
                            activeTrackColor = NotifSwitchGreen
                        )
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
    titleColor: Color? = null,
    subtitleColor: Color? = null,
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
            Text(
                text = title,
                color = titleColor ?: cs.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = subtitleColor ?: cs.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NotifSwitchGreen,
                checkedBorderColor = NotifSwitchGreenDark
            )
        )
    }
}
