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

import androidx.compose.material3.SwitchDefaults
import com.example.beyond.business.FreeContentConfig
import com.example.data.stremio.AddonManager

@Composable
fun AdminFeaturesSection(
    businessViewModel: BeyondBusinessViewModel,
    addonManager: AddonManager? = null,
    onOpenFullAddons: () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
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
                Text(
                    text = "ADMIN PAYWALL & FREE EXCEPTIONS",
                    color = cs.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Strict Admin Paywall", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Lock playback, live TV, and downloads unless user has Premium or matches a free exception below.",
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = strictPaywall,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF22C55E),
                            checkedBorderColor = Color(0xFF16A34A)
                        ),
                        onCheckedChange = { strictPaywall = it }
                    )
                }

                Text("FREE SECTIONS (NO SUBSCRIPTION NEEDED)", color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("movies", "series", "anime", "live_tv", "downloads")) { sec ->
                        val active = freeSections.any { it.equals(sec, ignoreCase = true) }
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
                                text = sec.replace("_", " ").uppercase(Locale.US),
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
                    label = { Text("Free Movies / Series (comma-separated titles or IMDb IDs)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_free_movies_input")
                )
                OutlinedTextField(
                    value = freeChannelsText,
                    onValueChange = { freeChannelsText = it },
                    label = { Text("Free Live Channels (comma-separated channel names or IDs)") },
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
                    Text("Save Paywall & Free Rules", fontWeight = FontWeight.Bold)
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
                            Text("ADMIN ADD-ONS MANAGER", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Managed exclusively by admins (${installedAddons.size} installed)",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenFullAddons,
                            modifier = Modifier.testTag("admin_open_full_addons_button")
                        ) {
                            Text("Manage All")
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
                                    checkedBorderColor = Color(0xFF16A34A)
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
                        Text("Sync Add-ons to All Users", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Text("GLOBAL FEATURE ACCESS TIERS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                            checkedBorderColor = Color(0xFF16A34A)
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
    val campaigns by businessViewModel.adminCampaigns.collectAsState()
    val automations by businessViewModel.adminAutomationConfigs.collectAsState()
    val history by businessViewModel.adminNotifHistory.collectAsState()

    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var audience by rememberSaveable { mutableStateOf("ALL") }
    var targetUserId by rememberSaveable { mutableStateOf("") }
    var deepLinkType by rememberSaveable { mutableStateOf("HOME") }
    var deepLinkId by rememberSaveable { mutableStateOf("") }
    var scheduledForIso by rememberSaveable { mutableStateOf("") }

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
                Text("SEND OR SCHEDULE PUSH CAMPAIGN", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Notification Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message Body") }, modifier = Modifier.fillMaxWidth())
                Text("Target Audience", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL", "PREMIUM", "FREE", "SPECIFIC_USER")) { aud ->
                        val active = audience == aud
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) cs.primary else cs.surface)
                                .clickable { audience = aud }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(aud, color = if (active) cs.onPrimary else cs.onSurface, fontSize = 11.5.sp)
                        }
                    }
                }
                if (audience == "SPECIFIC_USER") {
                    OutlinedTextField(value = targetUserId, onValueChange = { targetUserId = it }, label = { Text("Target User ID (Firebase UID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = deepLinkType, onValueChange = { deepLinkType = it.uppercase(Locale.US) }, label = { Text("Route Type") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = deepLinkId, onValueChange = { deepLinkId = it }, label = { Text("Target ID") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = scheduledForIso,
                    onValueChange = { scheduledForIso = it },
                    label = { Text("Optional Schedule ISO (e.g. 2026-12-06T18:00:00Z)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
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
                        modifier = Modifier.weight(1f)
                    ) { Text("Send Now") }
                    OutlinedButton(
                        enabled = title.isNotBlank() && body.isNotBlank() && scheduledForIso.isNotBlank(),
                        onClick = {
                            businessViewModel.adminCreateAndSendCampaign(
                                title, body, audience, targetUserId.ifBlank { null }, deepLinkType, deepLinkId.ifBlank { null }, false, scheduledForIso.trim()
                            )
                            title = ""
                            body = ""
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Schedule") }
                }
            }
        }

        item {
            Text("AUTOMATED NOTIFICATION RULES", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                    Text("Lead: ${cfg.defaultLeadMinutes}m · Cap: ${cfg.maxPerDay}/day · Cooldown: ${cfg.cooldownMinutes}m", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                }
                Switch(checked = cfg.isEnabled, onCheckedChange = { businessViewModel.adminUpdateNotifAutomation(cfg.copy(isEnabled = it)) })
            }
        }

        if (campaigns.isNotEmpty()) {
            item {
                HorizontalDivider(color = cs.outlineVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Text("CAMPAIGNS (${campaigns.size}) · DELIVERIES (${history.size})", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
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
                        Text("${c.targetAudience} · Sent: ${c.sentCount} · Failed: ${c.failedCount}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                    }
                    if (c.status == "SCHEDULED" || c.status == "DRAFT") {
                        TextButton(onClick = { businessViewModel.adminCancelCampaign(c.id) }) {
                            Text("Cancel", color = Color(0xFFF87171))
                        }
                    } else {
                        StatusPill(c.status)
                    }
                }
            }
        }
    }
}

