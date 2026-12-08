package com.example.beyond.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SwitchDefaults
import com.example.beyond.business.AdminUserDetail
import com.example.beyond.business.AdminUserSummary
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.business.RegionalPrice
import com.example.beyond.business.SubscriptionPlan
import com.example.beyond.ui.StatusPill
import com.example.prefs.LocalAppStrings
import java.util.Locale

@Composable
fun AdminOverviewSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val overview by businessViewModel.adminOverview.collectAsState()
    val state by businessViewModel.state.collectAsState()
    val freeCfg = state.globalConfig.freeContentConfig
    var lockEnabled by remember(freeCfg.strictPaywallEnabled) { mutableStateOf(freeCfg.strictPaywallEnabled) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_overview_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Prominent One-Tap Master App Lock / Free App Switch
        item(key = "master_app_lock_card") {
            val accent = if (lockEnabled) Color(0xFFF59E0B) else Color(0xFF22C55E)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.13f))
                    .padding(14.dp)
                    .testTag("admin_master_lock_card"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.masterLockTitle,
                            color = cs.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent.copy(alpha = 0.22f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (lockEnabled) strings.masterLockLockedBadge else strings.masterLockFreeBadge,
                                color = accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Switch(
                        checked = lockEnabled,
                        modifier = Modifier.testTag("admin_master_paywall_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFFF59E0B),
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF22C55E),
                            uncheckedBorderColor = Color.Transparent
                        ),
                        onCheckedChange = { next ->
                            lockEnabled = next
                            businessViewModel.adminSaveFreeContentAndAddons(
                                freeContentConfig = freeCfg.copy(strictPaywallEnabled = next),
                                addonsConfig = null
                            )
                        }
                    )
                }
                Text(
                    text = if (lockEnabled) strings.masterLockLockedDesc else strings.masterLockFreeDesc,
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }

        val ov = overview
        if (ov == null) {
            item {
                Text(strings.loadingMatchesLabel, color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
            return@LazyColumn
        }

        item {
            Text(strings.adminRevenueSectionTitle, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(strings.adminApprovedMruLabel, "${ov.confirmedRevenueMru.toInt()} MRU", Color(0xFF4ADE80), Modifier.weight(1f))
                KpiCard(strings.adminConfirmedUsdLabel, "$${String.format(Locale.US, "%.2f", ov.confirmedRevenueUsd)}", Color(0xFF4ADE80), Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(strings.adminPendingPaymentsLabel, "${ov.pendingBankilyCount} (${ov.pendingBankilyMru.toInt()} MRU)", Color(0xFFFBBF24), Modifier.weight(1f))
                KpiCard(strings.adminRedemptionsLabel, ov.totalRedemptions.toString(), Color(0xFF38BDF8), Modifier.weight(1f))
            }
        }

        item {
            Text(strings.adminUsersSectionTitle, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(strings.adminTotalUsersLabel, ov.totalUsers.toString(), cs.onSurface, Modifier.weight(1f))
                KpiCard(strings.adminActive7dLabel, ov.activeUsers7d.toString(), Color(0xFF38BDF8), Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(strings.adminActiveSubsLabel, ov.activePremiumUsers.toString(), Color(0xFF4ADE80), Modifier.weight(1f))
                KpiCard(strings.adminFreeExpiredLabel, ov.freeOrExpiredUsers.toString(), cs.onSurfaceVariant, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(strings.adminSuspendedLabel, ov.suspendedUsers.toString(), Color(0xFFF87171), Modifier.weight(1f))
                KpiCard(strings.adminReferralsQualLabel, "${ov.totalReferrals} (${ov.successfulReferrals})", cs.onSurface, Modifier.weight(1f))
            }
        }

        item {
            Text(strings.adminSystemSectionTitle, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(strings.adminPushesDeliveredLabel, ov.notificationsDelivered.toString(), cs.onSurface, Modifier.weight(1f))
                KpiCard(strings.adminActiveBannersLabel, ov.activeAnnouncements.toString(), cs.onSurface, Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun KpiCard(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceVariant)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun AdminUsersAndSubscriptionsSection(
    businessViewModel: BeyondBusinessViewModel,
    focusSubscriptions: Boolean
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val users by businessViewModel.adminUsers.collectAsState()
    val detail by businessViewModel.selectedAdminUserDetail.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var filterOnlyPremium by rememberSaveable(focusSubscriptions) { mutableStateOf(focusSubscriptions) }

    val visibleUsers = remember(users, filterOnlyPremium) {
        if (filterOnlyPremium) users.filter { it.isPremium } else users
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_users_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(strings.adminSearchUsersHint) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { businessViewModel.adminSearchUsers(query) }) {
                    Text(strings.adminFindAction)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("${strings.adminTabUsers}: ${visibleUsers.size}", color = cs.onSurfaceVariant, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(strings.adminPremiumOnlyToggle, color = cs.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = filterOnlyPremium,
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedBorderColor = Color.Transparent,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        onCheckedChange = { filterOnlyPremium = it }
                    )
                }
            }
        }

        items(visibleUsers, key = { it.userId }) { u ->
            UserSummaryCard(user = u, onClick = { businessViewModel.adminOpenUserDetail(u.userId) })
        }
    }

    detail?.let { d ->
        AdminUserDetailDialog(
            detail = d,
            onDismiss = { businessViewModel.adminDismissUserDetail() },
            onModifySub = { op, planKey, days, reason, countsAsPaid ->
                businessViewModel.adminModifyUserSubscription(d.user.userId, op, planKey, days, reason, countsAsPaid)
            },
            onSetSuspended = { suspend, reason ->
                businessViewModel.adminSetUserSuspended(d.user.userId, suspend, reason)
            },
            onSetFeatureOverride = { featKey, granted, reason ->
                businessViewModel.adminSetUserFeatureOverride(d.user.userId, featKey, granted, reason)
            }
        )
    }
}

@Composable
private fun UserSummaryCard(user: AdminUserSummary, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceVariant)
            .clickable { onClick() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = user.displayName ?: user.email ?: user.userId,
                color = cs.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            StatusPill(if (user.isPremium) "PREMIUM" else user.accountStatus)
        }
        Text(
            text = "${user.email.orEmpty()} · ${user.countryCode} · Ref: ${user.referralCode}",
            color = cs.onSurfaceVariant,
            fontSize = 12.sp
        )
        if (user.isPremium && !user.premiumExpiresAt.isNullOrBlank()) {
            Text(
                text = "Plan: ${user.activePlanKey ?: "CUSTOM"} · Expires: ${user.premiumExpiresAt.take(10)}",
                color = Color(0xFF4ADE80),
                fontSize = 11.5.sp
            )
        }
    }
}

@Composable
private fun AdminUserDetailDialog(
    detail: AdminUserDetail,
    onDismiss: () -> Unit,
    onModifySub: (op: String, planKey: String, days: Int, reason: String, countsAsPaid: Boolean) -> Unit,
    onSetSuspended: (suspend: Boolean, reason: String?) -> Unit,
    onSetFeatureOverride: (featureKey: String, granted: Boolean?, reason: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val u = detail.user
    var planKey by remember { mutableStateOf("1_month") }
    var daysText by remember { mutableStateOf("30") }
    var reason by remember { mutableStateOf("") }
    var countsAsPaid by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(u.displayName ?: u.email ?: u.userId, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${u.email.orEmpty()} | ${u.countryCode}", fontSize = 12.sp)
                Text("${if (u.isPremium) strings.statusActive else strings.statusNone} | ${u.accountStatus}", fontSize = 12.sp)
                if (!u.premiumExpiresAt.isNullOrBlank()) {
                    Text(String.format(Locale.getDefault(), strings.activePlanUntilFormat, u.premiumExpiresAt.take(10)), fontSize = 12.sp, color = Color(0xFF4ADE80))
                }

                HorizontalDivider()
                Text(strings.adminTabSubscriptions, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("1_month", "3_months", "6_months", "12_months").forEach { pk ->
                        OutlinedButton(
                            onClick = {
                                planKey = pk
                                daysText = when (pk) {
                                    "1_month" -> "30"
                                    "3_months" -> "90"
                                    "6_months" -> "180"
                                    else -> "365"
                                }
                            },
                            border = null,
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(strings.localizedPlanTitle(pk, pk), fontSize = 10.sp, fontWeight = if (planKey == pk) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { daysText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(strings.adminGrantDaysHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(strings.bioLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val parsedDays = daysText.toIntOrNull()?.coerceIn(1, 3650) ?: 30
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onModifySub("GRANT", planKey, parsedDays, reason, countsAsPaid) }, modifier = Modifier.weight(1f)) {
                        Text(strings.adminGrantAction, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { onModifySub("REVOKE", planKey, 0, reason, false) },
                        border = null,
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(strings.adminRevokeAction, fontSize = 12.sp, color = Color(0xFFF87171))
                    }
                }

                HorizontalDivider()
                val isSuspended = u.accountStatus.equals("SUSPENDED", ignoreCase = true)
                OutlinedButton(
                    onClick = { onSetSuspended(!isSuspended, reason.ifBlank { "Admin action" }) },
                    border = null,
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isSuspended) strings.adminUnbanAction else strings.adminBanAction, color = if (isSuspended) Color(0xFF4ADE80) else Color(0xFFF87171))
                }

                HorizontalDivider()
                Text(strings.adminFreeOverridesTitle, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                listOf("offline_downloads", "live_tv", "4k_hdr_streams").forEach { fKey ->
                    val currentOverride = detail.featureOverrides[fKey]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$fKey (${currentOverride?.toString() ?: "-"})", fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { onSetFeatureOverride(fKey, true, "Admin grant") }) { Text(strings.adminAddOverrideAction, fontSize = 11.sp) }
                            TextButton(onClick = { onSetFeatureOverride(fKey, false, "Admin block") }) { Text(strings.adminBanAction, fontSize = 11.sp) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.closeAction) }
        }
    )
}

@Composable
fun AdminPlansAndPricingSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val plans by businessViewModel.adminPlans.collectAsState()
    var editingPlan by remember { mutableStateOf<SubscriptionPlan?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_plans_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.adminTabPlans, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
        items(plans, key = { it.planKey }) { plan ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .clickable { editingPlan = plan }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.localizedPlanTitle(plan.planKey, plan.title), color = cs.onSurface, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "$${plan.priceUsd} USD · ${plan.priceMru.toInt()} MRU · ${String.format(Locale.getDefault(), strings.daysCountFormat, plan.durationDays)}",
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                StatusPill(if (plan.isActive) "ACTIVE" else "REVOKED")
            }
        }
    }

    editingPlan?.let { p ->
        EditPlanDialog(
            plan = p,
            onDismiss = { editingPlan = null },
            onSave = { updated ->
                businessViewModel.adminSavePlan(updated)
                editingPlan = null
            }
        )
    }
}

@Composable
private fun EditPlanDialog(
    plan: SubscriptionPlan,
    onDismiss: () -> Unit,
    onSave: (SubscriptionPlan) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf(plan.title) }
    var usd by remember { mutableStateOf(plan.priceUsd.toString()) }
    var mru by remember { mutableStateOf(plan.priceMru.toInt().toString()) }
    var discount by remember { mutableStateOf(plan.discountPercent.toInt().toString()) }
    var promo by remember { mutableStateOf(plan.promoLabel.orEmpty()) }
    var trial by remember { mutableStateOf(plan.trialDays.toString()) }
    var active by remember { mutableStateOf(plan.isActive) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.localizedPlanTitle(plan.planKey, plan.title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(strings.adminPlanNameLabel) }, singleLine = true)
                OutlinedTextField(value = usd, onValueChange = { usd = it }, label = { Text("${strings.adminPriceLabel} (USD)") }, singleLine = true)
                OutlinedTextField(value = mru, onValueChange = { mru = it }, label = { Text("${strings.adminPriceLabel} (MRU)") }, singleLine = true)
                OutlinedTextField(value = discount, onValueChange = { discount = it }, label = { Text("${strings.savePrefix} %") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(strings.statusActive)
                    Switch(
                        checked = active,
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedBorderColor = Color.Transparent,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        onCheckedChange = { active = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        plan.copy(
                            title = title.trim().ifBlank { plan.title },
                            priceUsd = usd.toDoubleOrNull() ?: plan.priceUsd,
                            priceMru = mru.toDoubleOrNull() ?: plan.priceMru,
                            discountPercent = discount.toDoubleOrNull() ?: plan.discountPercent,
                            promoLabel = promo.trim().ifBlank { null },
                            trialDays = trial.toIntOrNull() ?: plan.trialDays,
                            isActive = active
                        )
                    )
                }
            ) { Text(strings.adminSavePlanAction) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancelAction) } }
    )
}
