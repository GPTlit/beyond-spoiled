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
import com.example.beyond.business.AdminUserDetail
import com.example.beyond.business.AdminUserSummary
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.business.RegionalPrice
import com.example.beyond.business.SubscriptionPlan
import com.example.beyond.ui.StatusPill
import java.util.Locale

@Composable
fun AdminOverviewSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val overview by businessViewModel.adminOverview.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_overview_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val ov = overview
        if (ov == null) {
            item {
                Text("Loading overview analytics…", color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
            return@LazyColumn
        }

        item {
            Text("REVENUE (CONFIRMED VS PENDING)", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Confirmed MRU", "${ov.confirmedRevenueMru.toInt()} MRU", Color(0xFF4ADE80), Modifier.weight(1f))
                KpiCard("Confirmed USD", "$${String.format(Locale.US, "%.2f", ov.confirmedRevenueUsd)}", Color(0xFF4ADE80), Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Pending Bankily", "${ov.pendingBankilyCount} (${ov.pendingBankilyMru.toInt()} MRU)", Color(0xFFFBBF24), Modifier.weight(1f))
                KpiCard("Redemptions", ov.totalRedemptions.toString(), Color(0xFF38BDF8), Modifier.weight(1f))
            }
        }

        item {
            Text("USERS & SUBSCRIPTIONS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Total Users", ov.totalUsers.toString(), cs.onSurface, Modifier.weight(1f))
                KpiCard("Active 7d", ov.activeUsers7d.toString(), Color(0xFF38BDF8), Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Active Premium", ov.activePremiumUsers.toString(), Color(0xFF4ADE80), Modifier.weight(1f))
                KpiCard("Free / Expired", ov.freeOrExpiredUsers.toString(), cs.onSurfaceVariant, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Suspended", ov.suspendedUsers.toString(), Color(0xFFF87171), Modifier.weight(1f))
                KpiCard("Referrals (Qual)", "${ov.totalReferrals} (${ov.successfulReferrals})", cs.onSurface, Modifier.weight(1f))
            }
        }

        item {
            Text("ENGAGEMENT & SYSTEM", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Pushes Delivered", ov.notificationsDelivered.toString(), cs.onSurface, Modifier.weight(1f))
                KpiCard("Active Banners", ov.activeAnnouncements.toString(), cs.onSurface, Modifier.weight(1f))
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
                    label = { Text("Search email, name, @handle, referral") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { businessViewModel.adminSearchUsers(query) }) {
                    Text("Find")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Showing ${visibleUsers.size} user(s)", color = cs.onSurfaceVariant, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Premium only", color = cs.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(checked = filterOnlyPremium, onCheckedChange = { filterOnlyPremium = it })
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
                Text("Email: ${u.email.orEmpty()} | Country: ${u.countryCode}", fontSize = 12.sp)
                Text("Tier: ${if (u.isPremium) "PREMIUM (${u.activePlanKey ?: "custom"})" else "FREE"} | Status: ${u.accountStatus}", fontSize = 12.sp)
                if (!u.premiumExpiresAt.isNullOrBlank()) {
                    Text("Expires: ${u.premiumExpiresAt}", fontSize = 12.sp, color = Color(0xFF4ADE80))
                }

                HorizontalDivider()
                Text("SUBSCRIPTION CONTROL", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(pk.replace("_", ""), fontSize = 11.sp, fontWeight = if (planKey == pk) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { daysText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Days (+/-)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Admin reason / note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Count as confirmed paid revenue", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Switch(checked = countsAsPaid, onCheckedChange = { countsAsPaid = it })
                }
                val parsedDays = daysText.toIntOrNull()?.coerceIn(1, 3650) ?: 30
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onModifySub("GRANT", planKey, parsedDays, reason, countsAsPaid) }, modifier = Modifier.weight(1f)) {
                        Text("Grant", fontSize = 12.sp)
                    }
                    Button(onClick = { onModifySub("EXTEND", planKey, parsedDays, reason, countsAsPaid) }, modifier = Modifier.weight(1f)) {
                        Text("Extend", fontSize = 12.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onModifySub("SHORTEN", planKey, parsedDays, reason, false) }, modifier = Modifier.weight(1f)) {
                        Text("Shorten", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { onModifySub("REVOKE", planKey, 0, reason, false) }, modifier = Modifier.weight(1f)) {
                        Text("Revoke", fontSize = 12.sp, color = Color(0xFFF87171))
                    }
                }

                HorizontalDivider()
                Text("ACCOUNT ACCESS", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                val isSuspended = u.accountStatus.equals("SUSPENDED", ignoreCase = true)
                OutlinedButton(
                    onClick = { onSetSuspended(!isSuspended, reason.ifBlank { "Admin action" }) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isSuspended) "Reactivate Account" else "Suspend Account", color = if (isSuspended) Color(0xFF4ADE80) else Color(0xFFF87171))
                }

                HorizontalDivider()
                Text("PER-USER FEATURE OVERRIDES", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                listOf("offline_downloads", "batch_downloads", "4k_hdr_streams", "smart_remote", "live_tv").forEach { fKey ->
                    val currentOverride = detail.featureOverrides[fKey]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$fKey (${currentOverride?.toString() ?: "default"})", fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { onSetFeatureOverride(fKey, true, "Admin grant") }) { Text("Allow", fontSize = 11.sp) }
                            TextButton(onClick = { onSetFeatureOverride(fKey, false, "Admin block") }) { Text("Block", fontSize = 11.sp) }
                            TextButton(onClick = { onSetFeatureOverride(fKey, null, "Reset") }) { Text("Reset", fontSize = 11.sp) }
                        }
                    }
                }

                HorizontalDivider()
                Text(
                    text = "History: ${detail.payments.size} payments · ${detail.redemptions.size} redemptions · ${detail.referralsMade.size} referrals",
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun AdminPlansAndPricingSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val plans by businessViewModel.adminPlans.collectAsState()
    val regionalPricing by businessViewModel.adminRegionalPricing.collectAsState()
    var editingPlan by remember { mutableStateOf<SubscriptionPlan?>(null) }

    var regCountry by rememberSaveable { mutableStateOf("MR") }
    var regCurrency by rememberSaveable { mutableStateOf("MRU") }
    var regPlan by rememberSaveable { mutableStateOf("1_month") }
    var regAmount by rememberSaveable { mutableStateOf("150") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_plans_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("SUBSCRIPTION PLANS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                    Text("${plan.title} (${plan.planKey})", color = cs.onSurface, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "$${plan.priceUsd} USD · ${plan.priceMru.toInt()} MRU · ${plan.durationDays}d · Trial ${plan.trialDays}d",
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                StatusPill(if (plan.isActive) "ACTIVE" else "HIDDEN")
            }
        }

        item {
            HorizontalDivider(color = cs.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text("REGIONAL PRICING OVERRIDES", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = regCountry, onValueChange = { regCountry = it.uppercase(Locale.US) }, label = { Text("Country") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = regCurrency, onValueChange = { regCurrency = it.uppercase(Locale.US) }, label = { Text("Currency") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = regPlan, onValueChange = { regPlan = it }, label = { Text("Plan Key") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = regAmount, onValueChange = { regAmount = it }, label = { Text("Amount") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Button(
                    onClick = {
                        val amt = regAmount.toDoubleOrNull() ?: return@Button
                        businessViewModel.adminSaveRegionalPrice(regCountry, regCurrency, regPlan, amt)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Regional Price")
                }
            }
        }

        items(regionalPricing, key = { "${it.countryCode}:${it.planKey}" }) { rp ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(cs.surfaceVariant)
                    .clickable {
                        regCountry = rp.countryCode
                        regCurrency = rp.currencyCode
                        regPlan = rp.planKey
                        regAmount = rp.amount.toInt().toString()
                    }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${rp.countryCode} · ${rp.planKey}", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${rp.amount} ${rp.currencyCode}", color = Color(0xFF4ADE80), fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
    var title by remember { mutableStateOf(plan.title) }
    var usd by remember { mutableStateOf(plan.priceUsd.toString()) }
    var mru by remember { mutableStateOf(plan.priceMru.toInt().toString()) }
    var discount by remember { mutableStateOf(plan.discountPercent.toInt().toString()) }
    var promo by remember { mutableStateOf(plan.promoLabel.orEmpty()) }
    var trial by remember { mutableStateOf(plan.trialDays.toString()) }
    var active by remember { mutableStateOf(plan.isActive) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${plan.planKey}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = usd, onValueChange = { usd = it }, label = { Text("Price USD") }, singleLine = true)
                OutlinedTextField(value = mru, onValueChange = { mru = it }, label = { Text("Price MRU") }, singleLine = true)
                OutlinedTextField(value = discount, onValueChange = { discount = it }, label = { Text("Discount %") }, singleLine = true)
                OutlinedTextField(value = promo, onValueChange = { promo = it }, label = { Text("Promo Badge") }, singleLine = true)
                OutlinedTextField(value = trial, onValueChange = { trial = it }, label = { Text("Trial Days") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Visible to users")
                    Switch(checked = active, onCheckedChange = { active = it })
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
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
