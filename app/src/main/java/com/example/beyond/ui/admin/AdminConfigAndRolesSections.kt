package com.example.beyond.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.beyond.business.LocalBankMethodConfig
import com.example.beyond.ui.StatusPill
import com.example.prefs.LocalAppStrings
import java.util.Locale

@Composable
fun AdminGlobalConfigSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val state by businessViewModel.state.collectAsState()
    var cfg by remember(state.globalConfig) {
        val baseMethods = state.globalConfig.paymentMethods.ifEmpty {
            LocalBankMethodConfig.defaultMauritanianMethods(
                state.globalConfig.bankilyPhone,
                state.globalConfig.whatsappNumber,
                state.globalConfig.bankilyAccountName
            )
        }
        mutableStateOf(state.globalConfig.copy(paymentMethods = baseMethods))
    }

    var annTitle by rememberSaveable { mutableStateOf("") }
    var annBody by rememberSaveable { mutableStateOf("") }
    var annCta by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_global_config_section"),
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
                Text(strings.adminTabConfig, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                ConfigToggle(strings.adminMaintenanceModeLabel, cfg.maintenanceMode) { cfg = cfg.copy(maintenanceMode = it) }
                OutlinedTextField(value = cfg.maintenanceMessage, onValueChange = { cfg = cfg.copy(maintenanceMessage = it) }, label = { Text(strings.maintenanceTitle) }, modifier = Modifier.fillMaxWidth())

                HorizontalDivider(color = cs.outlineVariant)
                ConfigToggle(strings.payViaMauritanianBankTitle, cfg.bankilyEnabled) { cfg = cfg.copy(bankilyEnabled = it) }
                OutlinedTextField(value = cfg.bankilyPhone, onValueChange = { cfg = cfg.copy(bankilyPhone = it) }, label = { Text(strings.adminPaymentReceiverLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cfg.bankilyInstructions, onValueChange = { cfg = cfg.copy(bankilyInstructions = it) }, label = { Text(strings.paymentInstructionsPrefix) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cfg.whatsappNumber, onValueChange = { cfg = cfg.copy(whatsappNumber = it) }, label = { Text("WhatsApp") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                HorizontalDivider(color = cs.outlineVariant)
                ConfigToggle(strings.payViaInternationalCardTitle, cfg.cardPaymentsEnabled) { cfg = cfg.copy(cardPaymentsEnabled = it) }
                OutlinedTextField(
                    value = cfg.cardPaymentLink,
                    onValueChange = { cfg = cfg.copy(cardPaymentLink = it) },
                    label = { Text("HTTPS URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ConfigToggle(strings.adminTabReferrals, cfg.referralsEnabled) { cfg = cfg.copy(referralsEnabled = it) }

                HorizontalDivider(color = cs.outlineVariant)
                ConfigToggle(strings.subscribeUpgradeAction, cfg.promoBannerEnabled) { cfg = cfg.copy(promoBannerEnabled = it) }
                OutlinedTextField(value = cfg.promoBannerTitle, onValueChange = { cfg = cfg.copy(promoBannerTitle = it) }, label = { Text(strings.adminBroadcastTitle) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cfg.promoBannerSubtitle, onValueChange = { cfg = cfg.copy(promoBannerSubtitle = it) }, label = { Text(strings.adminBroadcastBody) }, singleLine = true, modifier = Modifier.fillMaxWidth())

                HorizontalDivider(color = cs.outlineVariant)
                listOf("live_tv", "football", "movies", "anime", "manga", "downloads", "smart_remote").forEach { secKey ->
                    val on = cfg.sectionsConfig[secKey] != false
                    val secTitle = when (secKey) {
                        "live_tv" -> strings.navLive
                        "football" -> strings.sportFootballLabel
                        "movies" -> strings.navMovies
                        "anime" -> strings.navAnime
                        "manga" -> strings.mangaTab
                        "downloads" -> strings.navDownloads
                        else -> strings.tvRemoteTitle
                    }
                    ConfigToggle(secTitle, on) { next ->
                        cfg = cfg.copy(sectionsConfig = cfg.sectionsConfig + (secKey to next))
                    }
                }

                Button(
                    onClick = {
                        businessViewModel.adminSaveGlobalConfig(
                            cfg.copy(
                                freeContentConfig = state.globalConfig.freeContentConfig,
                                addonsConfig = state.globalConfig.addonsConfig,
                                appIconUrl = state.globalConfig.appIconUrl,
                                storeLinksConfig = state.globalConfig.storeLinksConfig,
                                channelsPatchConfig = state.globalConfig.channelsPatchConfig
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.adminSaveConfigAction, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(strings.adminBroadcastTitle, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = annTitle, onValueChange = { annTitle = it }, label = { Text(strings.adminBroadcastTitle) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = annBody, onValueChange = { annBody = it }, label = { Text(strings.adminBroadcastBody) }, modifier = Modifier.fillMaxWidth())
                Button(
                    enabled = annTitle.isNotBlank() && annBody.isNotBlank(),
                    onClick = {
                        businessViewModel.adminPublishAnnouncement(annTitle.trim(), annBody.trim(), "ALL", annCta.ifBlank { null })
                        annTitle = ""
                        annBody = ""
                        annCta = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(strings.adminSendNotificationAction) }
            }
        }
    }
}

@Composable
internal fun ConfigToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedBorderColor = Color.Transparent,
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
fun AdminAppVersionsSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val state by businessViewModel.state.collectAsState()
    val policy = state.versionPolicy

    var minCode by remember(policy) { mutableStateOf(policy.minSupportedVersionCode.toString()) }
    var minName by remember(policy) { mutableStateOf(policy.minSupportedVersionName) }
    var latestCode by remember(policy) { mutableStateOf(policy.latestVersionCode.toString()) }
    var latestName by remember(policy) { mutableStateOf(policy.latestVersionName) }
    var title by remember(policy) { mutableStateOf(policy.updateTitle) }
    var notes by remember(policy) { mutableStateOf(policy.updateNotes) }
    var dlUrl by remember(policy) { mutableStateOf(policy.downloadUrl.orEmpty()) }
    var force by remember(policy) { mutableStateOf(policy.forceUpdate) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_versions_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                Text(strings.adminTabVersions, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = minCode, onValueChange = { minCode = it.filter { c -> c.isDigit() } }, label = { Text("Min Code") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = minName, onValueChange = { minName = it }, label = { Text("Min Version") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = latestCode, onValueChange = { latestCode = it.filter { c -> c.isDigit() } }, label = { Text("Latest Code") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = latestName, onValueChange = { latestName = it }, label = { Text("Latest Version") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(strings.updateAvailableTitle) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(strings.adminBroadcastBody) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = dlUrl, onValueChange = { dlUrl = it }, label = { Text("APK URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                ConfigToggle(strings.updateRequiredBanner, force) { force = it }
                Button(
                    onClick = {
                        businessViewModel.adminSaveVersionPolicy(
                            policy.copy(
                                minSupportedVersionCode = minCode.toIntOrNull() ?: policy.minSupportedVersionCode,
                                minSupportedVersionName = minName,
                                latestVersionCode = latestCode.toIntOrNull() ?: policy.latestVersionCode,
                                latestVersionName = latestName,
                                updateTitle = title,
                                updateNotes = notes,
                                downloadUrl = dlUrl.ifBlank { null },
                                forceUpdate = force
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.adminSaveVersionAction, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun AdminRolesSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val roles by businessViewModel.adminRoles.collectAsState()

    var staffEmail by rememberSaveable { mutableStateOf("") }
    var staffName by rememberSaveable { mutableStateOf("") }
    var staffWhatsapp by rememberSaveable { mutableStateOf("") }
    var staffNotes by rememberSaveable { mutableStateOf("") }
    var roleName by rememberSaveable { mutableStateOf("PAYMENT_REVIEWER") }
    val permKeys = listOf(
        "overview",
        "users",
        "subscriptions",
        "plans",
        "payments",
        "referrals",
        "codes",
        "features",
        "notifications",
        "global_config",
        "app_versions",
        "audit_logs",
        "ai_assistant",
        "channels_cms"
    )
    var selectedPerms by remember { mutableStateOf(mapOf("overview" to true, "payments" to true)) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_roles_section"),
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
                Text(strings.adminTabRoles, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = staffEmail, onValueChange = { staffEmail = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = staffName, onValueChange = { staffName = it }, label = { Text(strings.displayNameLabel) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = staffWhatsapp, onValueChange = { staffWhatsapp = it }, label = { Text("WhatsApp") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = roleName, onValueChange = { roleName = it.uppercase(Locale.US) }, label = { Text(strings.adminTabRoles) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                permKeys.forEach { pk ->
                    val granted = selectedPerms[pk] == true
                    val permLabel = when (pk) {
                        "overview" -> strings.adminTabOverview
                        "users" -> strings.adminTabUsers
                        "subscriptions" -> strings.adminTabSubscriptions
                        "plans" -> strings.adminTabPlans
                        "payments" -> strings.adminTabPayments
                        "referrals" -> strings.adminTabReferrals
                        "codes" -> strings.adminTabCodes
                        "features" -> strings.adminTabPaywall
                        "notifications" -> strings.adminTabAlerts
                        "global_config" -> strings.adminTabConfig
                        "app_versions" -> strings.adminTabVersions
                        "audit_logs" -> strings.adminTabLogs
                        "ai_assistant" -> "AI Assistant"
                        "channels_cms" -> "Channels & Categories CMS"
                        else -> pk
                    }
                    ConfigToggle(permLabel, granted) { next ->
                        selectedPerms = selectedPerms + (pk to next)
                    }
                }
                Button(
                    enabled = staffEmail.contains("@"),
                    onClick = {
                        businessViewModel.adminSaveStaffRole(
                            email = staffEmail,
                            roleName = roleName,
                            permissions = selectedPerms,
                            isActive = true,
                            displayName = staffName,
                            whatsappNumber = staffWhatsapp,
                            notes = staffNotes
                        )
                        staffEmail = ""
                        staffName = ""
                        staffWhatsapp = ""
                        staffNotes = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(strings.adminGrantRoleAction) }
            }
        }

        items(roles, key = { it.email }) { r ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceVariant)
                    .clickable(enabled = !r.roleName.equals("OWNER", ignoreCase = true)) {
                        staffEmail = r.email
                        staffName = r.displayName.orEmpty()
                        staffWhatsapp = r.whatsappNumber.orEmpty()
                        staffNotes = r.notes.orEmpty()
                        roleName = r.roleName
                        selectedPerms = r.permissions
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = listOfNotNull(r.displayName?.takeIf { it.isNotBlank() }, r.email).joinToString(" · "),
                        color = cs.onSurface,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!r.whatsappNumber.isNullOrBlank()) {
                        Text("WhatsApp: ${r.whatsappNumber}", color = Color(0xFF38BDF8), fontSize = 11.5.sp)
                    }
                    Text("${r.roleName} · ${r.permissions.filterValues { it }.keys.joinToString(", ")}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                }
                if (!r.roleName.equals("OWNER", ignoreCase = true)) {
                    TextButton(onClick = { businessViewModel.adminRemoveStaffRole(r.email) }) {
                        Text(strings.adminRevokeAction, color = Color(0xFFF87171))
                    }
                } else {
                    StatusPill("OWNER")
                }
            }
        }
    }
}

@Composable
fun AdminAuditLogsSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val logs by businessViewModel.adminAuditLogs.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_audit_logs_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (logs.isEmpty()) {
            item { Text(strings.adminNoLogsMsg, color = cs.onSurfaceVariant, fontSize = 13.sp) }
        } else {
            items(logs, key = { it.id }) { log ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceVariant)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(log.action, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(log.createdAt.take(19).replace("T", " "), color = cs.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Text("${log.actorEmail} (${log.actorRole}) -> ${log.targetType.orEmpty()}:${log.targetId.orEmpty()}", color = Color(0xFF38BDF8), fontSize = 11.5.sp)
                    Text(log.detailsJson, color = cs.onSurfaceVariant, fontSize = 11.sp, maxLines = 2)
                }
            }
        }
    }
}
