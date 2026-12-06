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
import java.util.Locale

@Composable
fun AdminGlobalConfigSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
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
                Text("GLOBAL APP CONTROLS", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                ConfigToggle("Maintenance Mode (Locks non-admin users)", cfg.maintenanceMode) { cfg = cfg.copy(maintenanceMode = it) }
                OutlinedTextField(value = cfg.maintenanceMessage, onValueChange = { cfg = cfg.copy(maintenanceMessage = it) }, label = { Text("Maintenance Message") }, modifier = Modifier.fillMaxWidth())

                HorizontalDivider(color = cs.outlineVariant)
                ConfigToggle("Mauritanian Bank Payments Enabled", cfg.bankilyEnabled) { cfg = cfg.copy(bankilyEnabled = it) }
                OutlinedTextField(value = cfg.bankilyPhone, onValueChange = { cfg = cfg.copy(bankilyPhone = it) }, label = { Text("Default Payment Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cfg.bankilyAccountName, onValueChange = { cfg = cfg.copy(bankilyAccountName = it) }, label = { Text("Default Account Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cfg.bankilyInstructions, onValueChange = { cfg = cfg.copy(bankilyInstructions = it) }, label = { Text("Default Instructions") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cfg.whatsappNumber, onValueChange = { cfg = cfg.copy(whatsappNumber = it) }, label = { Text("Support / Review WhatsApp Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ConfigToggle("WhatsApp Business API Auto-Forward", cfg.whatsappBusinessEnabled) { cfg = cfg.copy(whatsappBusinessEnabled = it) }

                HorizontalDivider(color = cs.outlineVariant)
                Text("BANKILY, SEDAD, MASRIVI & BIMBANK NUMBERS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                cfg.paymentMethods.forEachIndexed { idx, method ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(cs.surface)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ConfigToggle("${method.displayName} Enabled", method.isEnabled) { enabled ->
                            val updated = cfg.paymentMethods.toMutableList().apply {
                                this[idx] = method.copy(isEnabled = enabled)
                            }
                            cfg = cfg.copy(paymentMethods = updated)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = method.phone,
                                onValueChange = { p ->
                                    val updated = cfg.paymentMethods.toMutableList().apply {
                                        this[idx] = method.copy(phone = p)
                                    }
                                    cfg = cfg.copy(paymentMethods = updated)
                                },
                                label = { Text("Pay Number") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = method.whatsappNumber,
                                onValueChange = { wa ->
                                    val updated = cfg.paymentMethods.toMutableList().apply {
                                        this[idx] = method.copy(whatsappNumber = wa)
                                    }
                                    cfg = cfg.copy(paymentMethods = updated)
                                },
                                label = { Text("WhatsApp") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                HorizontalDivider(color = cs.outlineVariant)
                ConfigToggle("Card Payments Enabled", cfg.cardPaymentsEnabled) { cfg = cfg.copy(cardPaymentsEnabled = it) }
                OutlinedTextField(
                    value = cfg.cardPaymentLink,
                    onValueChange = { cfg = cfg.copy(cardPaymentLink = it) },
                    label = { Text("Direct Card Payment Link (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ConfigToggle("Referrals Program Enabled", cfg.referralsEnabled) { cfg = cfg.copy(referralsEnabled = it) }

                HorizontalDivider(color = cs.outlineVariant)
                ConfigToggle("Promo Banner Enabled", cfg.promoBannerEnabled) { cfg = cfg.copy(promoBannerEnabled = it) }
                OutlinedTextField(value = cfg.promoBannerTitle, onValueChange = { cfg = cfg.copy(promoBannerTitle = it) }, label = { Text("Promo Banner Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cfg.promoBannerSubtitle, onValueChange = { cfg = cfg.copy(promoBannerSubtitle = it) }, label = { Text("Promo Banner Subtitle") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                HorizontalDivider(color = cs.outlineVariant)
                Text("SECTION VISIBILITY", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                listOf("live_tv", "football", "movies", "anime", "manga", "downloads", "smart_remote").forEach { secKey ->
                    val on = cfg.sectionsConfig[secKey] != false
                    ConfigToggle(secKey.replace("_", " ").uppercase(Locale.US), on) { next ->
                        cfg = cfg.copy(sectionsConfig = cfg.sectionsConfig + (secKey to next))
                    }
                }

                Button(onClick = { businessViewModel.adminSaveGlobalConfig(cfg) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save Global Controls", fontWeight = FontWeight.Bold)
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
                Text("PUBLISH IN-APP ANNOUNCEMENT", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = annTitle, onValueChange = { annTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = annBody, onValueChange = { annBody = it }, label = { Text("Body") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = annCta, onValueChange = { annCta = it }, label = { Text("CTA Label (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    enabled = annTitle.isNotBlank() && annBody.isNotBlank(),
                    onClick = {
                        businessViewModel.adminPublishAnnouncement(annTitle.trim(), annBody.trim(), "ALL", annCta.ifBlank { null })
                        annTitle = ""
                        annBody = ""
                        annCta = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Publish Announcement") }
            }
        }
    }
}

@Composable
internal fun ConfigToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun AdminAppVersionsSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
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
                Text("APP VERSION & UPDATE POLICY", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = minCode, onValueChange = { minCode = it.filter { c -> c.isDigit() } }, label = { Text("Min Version Code") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = minName, onValueChange = { minName = it }, label = { Text("Min Name") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = latestCode, onValueChange = { latestCode = it.filter { c -> c.isDigit() } }, label = { Text("Latest Code") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = latestName, onValueChange = { latestName = it }, label = { Text("Latest Name") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Prompt Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Release Notes") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = dlUrl, onValueChange = { dlUrl = it }, label = { Text("Update APK / Store URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                ConfigToggle("Force Update Below Latest", force) { force = it }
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
                    Text("Save Version Policy", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun AdminRolesSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val roles by businessViewModel.adminRoles.collectAsState()

    var staffEmail by rememberSaveable { mutableStateOf("") }
    var staffName by rememberSaveable { mutableStateOf("") }
    var staffWhatsapp by rememberSaveable { mutableStateOf("") }
    var staffNotes by rememberSaveable { mutableStateOf("") }
    var roleName by rememberSaveable { mutableStateOf("PAYMENT_REVIEWER") }
    val permKeys = listOf("overview", "users", "subscriptions", "payments", "codes", "notifications", "referrals")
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
                Text("DELEGATE STAFF ROLE & CONTACT (OWNER ONLY)", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = staffEmail, onValueChange = { staffEmail = it }, label = { Text("Staff Google Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = staffName, onValueChange = { staffName = it }, label = { Text("Staff Name") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = staffWhatsapp, onValueChange = { staffWhatsapp = it }, label = { Text("WhatsApp Number") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = staffNotes, onValueChange = { staffNotes = it }, label = { Text("Contact Notes (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = roleName, onValueChange = { roleName = it.uppercase(Locale.US) }, label = { Text("Role (PAYMENT_REVIEWER / CUSTOMER_SUPPORT / CUSTOM)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Allowed Control Centre Sections:", color = cs.onSurfaceVariant, fontSize = 12.sp)
                permKeys.forEach { pk ->
                    val granted = selectedPerms[pk] == true
                    ConfigToggle(pk.uppercase(Locale.US), granted) { next ->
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
                ) { Text("Assign / Update Staff Role") }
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
                    if (!r.whatsappNumber.isNullOrBlank() || !r.notes.isNullOrBlank()) {
                        Text(
                            text = listOfNotNull(
                                r.whatsappNumber?.takeIf { it.isNotBlank() }?.let { "WhatsApp: $it" },
                                r.notes?.takeIf { it.isNotBlank() }
                            ).joinToString(" · "),
                            color = Color(0xFF38BDF8),
                            fontSize = 11.5.sp
                        )
                    }
                    Text("${r.roleName} · ${r.permissions.filterValues { it }.keys.joinToString(", ")}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                }
                if (!r.roleName.equals("OWNER", ignoreCase = true)) {
                    TextButton(onClick = { businessViewModel.adminRemoveStaffRole(r.email) }) {
                        Text("Remove", color = Color(0xFFF87171))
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
    val logs by businessViewModel.adminAuditLogs.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_audit_logs_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (logs.isEmpty()) {
            item { Text("No audit events logged yet.", color = cs.onSurfaceVariant, fontSize = 13.sp) }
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
