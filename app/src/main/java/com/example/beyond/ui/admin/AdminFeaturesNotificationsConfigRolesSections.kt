package com.example.beyond.ui.admin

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.ui.StatusPill
import java.util.Locale

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.platform.LocalContext
import com.example.beyond.business.FreeContentConfig
import com.example.data.stremio.AddonManager
import com.example.prefs.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.TimeZone

@Composable
fun AdminFeaturesSection(
    businessViewModel: BeyondBusinessViewModel,
    addonManager: AddonManager? = null,
    onOpenFullAddons: () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val features by businessViewModel.adminFeatures.collectAsState()
    val state by businessViewModel.state.collectAsState()
    val remoteFreeCfg = state.globalConfig.freeContentConfig

    var strictPaywall by remember(remoteFreeCfg) { mutableStateOf(remoteFreeCfg.strictPaywallEnabled) }
    var freeSections by remember(remoteFreeCfg) { mutableStateOf(remoteFreeCfg.freeSections.toSet()) }
    var freeMoviesText by remember(remoteFreeCfg) { mutableStateOf(remoteFreeCfg.freeMovies.joinToString(", ")) }
    var freeChannelsText by remember(remoteFreeCfg) { mutableStateOf(remoteFreeCfg.freeChannels.joinToString(", ")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_features_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.masterLockTitle, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (strictPaywall) strings.masterLockLockedDesc else strings.masterLockFreeDesc,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = strictPaywall,
                        modifier = Modifier.testTag("admin_features_master_paywall_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFFF59E0B),
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF22C55E),
                            uncheckedBorderColor = Color.Transparent
                        ),
                        onCheckedChange = { next ->
                            strictPaywall = next
                            val updatedFreeCfg = FreeContentConfig(
                                strictPaywallEnabled = next,
                                freeMovies = freeMoviesText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                                freeChannels = freeChannelsText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                                freeSections = freeSections.toList().sorted()
                            )
                            businessViewModel.adminSaveFreeContentAndAddons(updatedFreeCfg, null)
                        }
                    )
                }

                Text(strings.adminFreeSectionsLabel, color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("movies", "series", "anime", "live_tv", "downloads")) { sec ->
                        val active = freeSections.any { it.equals(sec, ignoreCase = true) }
                        val localizedSec = when (sec) {
                            "movies" -> strings.tabMovies
                            "series" -> strings.tabShows
                            "anime" -> strings.tabAnime
                            "live_tv" -> strings.navLive
                            else -> strings.navDownloads
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color(0xFF16A34A) else cs.surface)
                                .clickable {
                                    freeSections = if (active) {
                                        freeSections.filterNot { it.equals(sec, ignoreCase = true) }.toSet()
                                    } else {
                                        freeSections + sec
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("admin_free_section_$sec")
                        ) {
                            Text(
                                text = localizedSec,
                                color = if (active) Color.White else cs.onSurface,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = freeMoviesText,
                    onValueChange = { freeMoviesText = it },
                    label = { Text(strings.adminFreeMoviesLabel) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_free_movies_input")
                )
                OutlinedTextField(
                    value = freeChannelsText,
                    onValueChange = { freeChannelsText = it },
                    label = { Text(strings.adminFreeChannelsLabel) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_free_channels_input")
                )

                Button(
                    onClick = {
                        val updatedFreeCfg = FreeContentConfig(
                            strictPaywallEnabled = strictPaywall,
                            freeMovies = freeMoviesText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                            freeChannels = freeChannelsText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                            freeSections = freeSections.toList().sorted()
                        )
                        businessViewModel.adminSaveFreeContentAndAddons(updatedFreeCfg, null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_save_paywall_rules_button")
                ) {
                    Text(strings.adminSavePaywallRulesAction, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (addonManager != null) {
            item {
                val installedAddons by addonManager.installedAddons.collectAsState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.surfaceVariant)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.adminAddonsManagerTitle, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${installedAddons.size}",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenFullAddons,
                            border = null,
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surface),
                            modifier = Modifier.testTag("admin_open_full_addons_button")
                        ) {
                            Text(strings.adminManageAllAction)
                        }
                    }

                    installedAddons.forEach { addon ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(cs.surface)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(addon.name, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("${addon.category} · v${addon.version}", color = cs.onSurfaceVariant, fontSize = 11.sp)
                            }
                            Switch(
                                checked = addon.isEnabled,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF22C55E),
                                    checkedBorderColor = Color.Transparent,
                                    uncheckedBorderColor = Color.Transparent
                                ),
                                onCheckedChange = {
                                    addonManager.toggleAddon(addon.id)
                                }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val currentFreeCfg = FreeContentConfig(
                                strictPaywallEnabled = strictPaywall,
                                freeMovies = freeMoviesText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                                freeChannels = freeChannelsText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                                freeSections = freeSections.toList().sorted()
                            )
                            businessViewModel.adminSaveFreeContentAndAddons(
                                freeContentConfig = currentFreeCfg,
                                addonsConfig = addonManager.exportAdminConfigs()
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_sync_addons_cloud_button")
                    ) {
                        Text(strings.adminSyncAddonsAction, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Text(strings.adminFeatureTiersTitle, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
        items(features, key = { it.featureKey }) { rule ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rule.label, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(rule.description.ifBlank { rule.featureKey }, color = cs.onSurfaceVariant, fontSize = 12.sp)
                    }
                    Switch(
                        checked = rule.isGloballyEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF22C55E),
                            checkedBorderColor = Color.Transparent,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        onCheckedChange = { businessViewModel.adminUpdateFeature(rule.copy(isGloballyEnabled = it)) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("FREE", "PREMIUM", "DISABLED", "ADMIN_ONLY").forEach { tier ->
                        val active = rule.accessTier == tier
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) cs.primary else cs.surface)
                                .clickable { businessViewModel.adminUpdateFeature(rule.copy(accessTier = tier)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(tier, color = if (active) cs.onPrimary else cs.onSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminNotificationsSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val campaigns by businessViewModel.adminCampaigns.collectAsState()
    val automations by businessViewModel.adminAutomationConfigs.collectAsState()

    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var audience by rememberSaveable { mutableStateOf("ALL") }
    var targetUserId by rememberSaveable { mutableStateOf("") }
    var deepLinkType by rememberSaveable { mutableStateOf("HOME") }
    var deepLinkId by rememberSaveable { mutableStateOf("") }
    var scheduledForIso by rememberSaveable { mutableStateOf("") }
    var scheduledPreview by rememberSaveable { mutableStateOf("") }

    fun setScheduledCalendar(cal: Calendar) {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val localFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        scheduledForIso = isoFmt.format(cal.time)
        scheduledPreview = localFmt.format(cal.time)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_notifications_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(strings.adminTabAlerts, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(strings.adminBroadcastTitle) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("admin_notif_title_input"))
                OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text(strings.adminBroadcastBody) }, modifier = Modifier.fillMaxWidth().testTag("admin_notif_body_input"))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL", "PREMIUM", "FREE", "USER")) { aud ->
                        val active = audience == aud
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) cs.primary else cs.surface)
                                .clickable { audience = aud }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("admin_notif_audience_$aud")
                        ) {
                            Text(aud, color = if (active) cs.onPrimary else cs.onSurface, fontSize = 11.5.sp)
                        }
                    }
                }
                if (audience == "USER") {
                    OutlinedTextField(value = targetUserId, onValueChange = { targetUserId = it }, label = { Text("UID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    item {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(cs.surface)
                                .clickable {
                                    val now = Calendar.getInstance()
                                    DatePickerDialog(
                                        context,
                                        { _, year, month, dayOfMonth ->
                                            val chosen = Calendar.getInstance().apply {
                                                set(Calendar.YEAR, year)
                                                set(Calendar.MONTH, month)
                                                set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                            }
                                            TimePickerDialog(
                                                context,
                                                { _, hourOfDay, minute ->
                                                    chosen.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                                    chosen.set(Calendar.MINUTE, minute)
                                                    chosen.set(Calendar.SECOND, 0)
                                                    setScheduledCalendar(chosen)
                                                },
                                                now.get(Calendar.HOUR_OF_DAY),
                                                now.get(Calendar.MINUTE),
                                                true
                                            ).show()
                                        },
                                        now.get(Calendar.YEAR),
                                        now.get(Calendar.MONTH),
                                        now.get(Calendar.DAY_OF_MONTH)
                                    ).show()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("admin_schedule_pick_datetime")
                        ) {
                            Text(strings.adminSchedulePickDateTimeAction, color = cs.primary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(cs.surface)
                                .clickable {
                                    setScheduledCalendar(Calendar.getInstance().apply { add(Calendar.MINUTE, 15) })
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("admin_schedule_preset_15m")
                        ) { Text(strings.adminScheduleIn15m, color = cs.onSurface, fontSize = 11.5.sp) }
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(cs.surface)
                                .clickable {
                                    setScheduledCalendar(Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1) })
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("admin_schedule_preset_1h")
                        ) { Text(strings.adminScheduleIn1h, color = cs.onSurface, fontSize = 11.5.sp) }
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(cs.surface)
                                .clickable {
                                    setScheduledCalendar(
                                        Calendar.getInstance().apply {
                                            add(Calendar.DAY_OF_YEAR, 1)
                                            set(Calendar.HOUR_OF_DAY, 9)
                                            set(Calendar.MINUTE, 0)
                                            set(Calendar.SECOND, 0)
                                        }
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("admin_schedule_preset_9am")
                        ) { Text(strings.adminScheduleTomorrow9am, color = cs.onSurface, fontSize = 11.5.sp) }
                    }
                    if (scheduledForIso.isNotBlank()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(cs.surface)
                                    .clickable {
                                        scheduledForIso = ""
                                        scheduledPreview = ""
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("admin_schedule_clear_button")
                            ) { Text(strings.adminScheduleClearAction, color = Color(0xFFF87171), fontSize = 11.5.sp) }
                        }
                    }
                }
                if (scheduledPreview.isNotBlank()) {
                    Text(scheduledPreview, color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = title.isNotBlank() && body.isNotBlank(),
                        onClick = {
                            businessViewModel.adminCreateAndSendCampaign(
                                title, body, audience, targetUserId.ifBlank { null }, deepLinkType, deepLinkId.ifBlank { null }, true, null
                            )
                            title = ""
                            body = ""
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_send_notification_button")
                    ) { Text(strings.adminSendNotificationAction) }
                    Button(
                        enabled = title.isNotBlank() && body.isNotBlank() && scheduledForIso.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = cs.secondaryContainer, contentColor = cs.onSecondaryContainer),
                        onClick = {
                            businessViewModel.adminCreateAndSendCampaign(
                                title, body, audience, targetUserId.ifBlank { null }, deepLinkType, deepLinkId.ifBlank { null }, false, scheduledForIso.trim()
                            )
                            title = ""
                            body = ""
                            scheduledForIso = ""
                            scheduledPreview = ""
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_schedule_notification_button")
                    ) { Text(strings.adminScheduleAction) }
                }
            }
        }

        items(automations, key = { it.categoryKey }) { cfg ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceVariant)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(cfg.label, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text("${cfg.defaultLeadMinutes}m · ${cfg.maxPerDay}/d", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                }
                Switch(
                    checked = cfg.isEnabled,
                    colors = SwitchDefaults.colors(
                        checkedBorderColor = Color.Transparent,
                        uncheckedBorderColor = Color.Transparent
                    ),
                    onCheckedChange = { businessViewModel.adminUpdateNotifAutomation(cfg.copy(isEnabled = it)) }
                )
            }
        }

        if (campaigns.isNotEmpty()) {
            item { HorizontalDivider(color = cs.outlineVariant) }
            items(campaigns, key = { it.id }) { c ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceVariant)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(c.title, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Text("${c.targetAudience} · ${c.sentCount}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                    }
                    if (c.status == "SCHEDULED" || c.status == "DRAFT") {
                        TextButton(onClick = { businessViewModel.adminCancelCampaign(c.id) }) {
                            Text(strings.cancelAction, color = Color(0xFFF87171))
                        }
                    } else {
                        StatusPill(c.status)
                    }
                }
            }
        }
    }
}

