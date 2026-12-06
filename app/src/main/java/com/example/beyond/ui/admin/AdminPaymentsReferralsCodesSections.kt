package com.example.beyond.ui.admin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.beyond.business.BankilyPaymentSubmission
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.business.CardProviderConfig
import com.example.beyond.business.LocalBankMethodConfig
import com.example.beyond.business.ReferralConfigRule
import com.example.beyond.ui.BankLogoBadge
import com.example.beyond.ui.StatusPill
import com.example.beyond.ui.copyToClipboard
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun AdminPaymentsAndBankilySection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val businessState by businessViewModel.state.collectAsState()
    val payments by businessViewModel.adminPayments.collectAsState()
    val cardProviders by businessViewModel.adminCardProviders.collectAsState()
    var statusFilter by rememberSaveable { mutableStateOf("PENDING") }
    var reviewTarget by remember { mutableStateOf<BankilyPaymentSubmission?>(null) }
    var previewUrl by remember { mutableStateOf<String?>(null) }

    val globalCfg = businessState.globalConfig
    var cardEnabled by remember(globalCfg) { mutableStateOf(globalCfg.cardPaymentsEnabled) }
    var cardPaymentLink by remember(globalCfg) { mutableStateOf(globalCfg.cardPaymentLink) }
    var localMethods by remember(globalCfg) {
        mutableStateOf(
            globalCfg.paymentMethods.ifEmpty {
                LocalBankMethodConfig.defaultMauritanianMethods(
                    globalCfg.bankilyPhone,
                    globalCfg.whatsappNumber,
                    globalCfg.bankilyAccountName
                )
            }
        )
    }

    val filtered = remember(payments, statusFilter) {
        if (statusFilter == "ALL") payments else payments.filter { it.status.equals(statusFilter, ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_payments_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("MAURITANIAN PAYMENTS VERIFICATION QUEUE", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("PENDING", "NEEDS_MORE_PROOF", "APPROVED", "REJECTED", "ALL")) { st ->
                    val active = statusFilter == st
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) cs.primary else cs.surfaceVariant)
                            .clickable { statusFilter = st }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(st, color = if (active) cs.onPrimary else cs.onSurface, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item { Text("No payments in $statusFilter status.", color = cs.onSurfaceVariant, fontSize = 13.sp) }
        } else {
            items(filtered, key = { it.id }) { p ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.surfaceVariant)
                        .clickable { reviewTarget = p }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${p.userDisplayName ?: p.userEmail ?: p.userId} · ${p.planKey}",
                            color = cs.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(p.status)
                    }
                    Text(
                        text = "${p.paymentMethod.uppercase(Locale.US)} · ${p.amountExpected.toInt()} ${p.currency} · Ref: ${p.referenceCode} · Mode: ${p.activationMode}",
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    if (!p.targetPhone.isNullOrBlank()) {
                        Text(
                            text = "Paid To: ${p.targetPhone} · WhatsApp: ${p.targetWhatsapp ?: globalCfg.whatsappNumber}",
                            color = cs.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                    if (!p.senderPhone.isNullOrBlank() || !p.transactionReference.isNullOrBlank()) {
                        Text(
                            text = "Sender: ${p.senderPhone.orEmpty()} · Tx: ${p.transactionReference.orEmpty()}",
                            color = cs.onSurface,
                            fontSize = 12.sp
                        )
                    }
                    if (!p.screenshotPreviewUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = p.screenshotPreviewUrl,
                            contentDescription = "Receipt proof",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { previewUrl = p.screenshotPreviewUrl }
                        )
                    }
                    if (!p.generatedCode.isNullOrBlank()) {
                        Text("Generated Code: ${p.generatedCode}", color = Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            HorizontalDivider(color = cs.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text("DIRECT CARD PAYMENT LINK", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Pay by Card", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = cardEnabled, onCheckedChange = { cardEnabled = it })
                }
                OutlinedTextField(
                    value = cardPaymentLink,
                    onValueChange = { cardPaymentLink = it },
                    label = { Text("Card Payment Link (https://...)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_card_payment_link_input")
                )
                Button(
                    onClick = {
                        businessViewModel.adminSavePaymentSettings(
                            bankilyEnabled = globalCfg.bankilyEnabled,
                            cardPaymentsEnabled = cardEnabled,
                            cardPaymentLink = cardPaymentLink,
                            whatsappNumber = globalCfg.whatsappNumber,
                            paymentMethods = localMethods
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_save_card_link_button")
                ) {
                    Text("Save Card Payment Link", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            val coroutineScope = rememberCoroutineScope()
            var logoUploadIdx by remember { mutableStateOf<Int?>(null) }
            val logoPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                val targetIdx = logoUploadIdx
                logoUploadIdx = null
                if (uri != null && targetIdx != null && targetIdx in localMethods.indices) {
                    coroutineScope.launch {
                        businessViewModel.repository.encodeImageUriToBase64Jpeg(uri).onSuccess { encoded ->
                            localMethods = localMethods.toMutableList().apply {
                                this[targetIdx] = this[targetIdx].copy(logoUrl = encoded)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text("BANKILY, SEDAD, MASRIVI & BIMBANK NUMBERS & LOGOS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                localMethods.forEachIndexed { idx, m ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(cs.surface)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BankLogoBadge(
                                    logoUrl = m.logoUrl,
                                    displayName = m.displayName,
                                    sizeDp = 32
                                )
                                Text(m.displayName, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Switch(
                                checked = m.isEnabled,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF22C55E),
                                    checkedBorderColor = Color(0xFF16A34A)
                                ),
                                onCheckedChange = { enabled ->
                                    localMethods = localMethods.toMutableList().apply {
                                        this[idx] = m.copy(isEnabled = enabled)
                                    }
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = m.phone,
                                onValueChange = { v ->
                                    localMethods = localMethods.toMutableList().apply {
                                        this[idx] = m.copy(phone = v)
                                    }
                                },
                                label = { Text("Payment Number") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = m.whatsappNumber,
                                onValueChange = { v ->
                                    localMethods = localMethods.toMutableList().apply {
                                        this[idx] = m.copy(whatsappNumber = v)
                                    }
                                },
                                label = { Text("WhatsApp Redirect") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = if (m.logoUrl.startsWith("data:image")) "(Uploaded logo image)" else m.logoUrl,
                                onValueChange = { v ->
                                    if (!v.startsWith("(Uploaded")) {
                                        localMethods = localMethods.toMutableList().apply {
                                            this[idx] = m.copy(logoUrl = v)
                                        }
                                    }
                                },
                                label = { Text("Bank Logo URL") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_bank_logo_input_${m.methodKey}")
                            )
                            OutlinedButton(
                                onClick = {
                                    logoUploadIdx = idx
                                    logoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("admin_bank_logo_upload_${m.methodKey}")
                            ) {
                                Text("Upload Logo", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        businessViewModel.adminSavePaymentSettings(
                            bankilyEnabled = globalCfg.bankilyEnabled,
                            cardPaymentsEnabled = cardEnabled,
                            cardPaymentLink = cardPaymentLink,
                            whatsappNumber = globalCfg.whatsappNumber,
                            paymentMethods = localMethods
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_save_bank_methods_button")
                ) {
                    Text("Save Bank Numbers & Logos", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (cardProviders.isNotEmpty()) {
            item {
                HorizontalDivider(color = cs.outlineVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Text("CARD PAYMENT PROVIDERS", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
            items(cardProviders, key = { it.providerKey }) { cp ->
                CardProviderEditorRow(
                    provider = cp,
                    onSave = { businessViewModel.adminSaveCardProvider(it) }
                )
            }
        }
    }

    reviewTarget?.let { target ->
        var adminNote by remember { mutableStateOf(target.adminNote.orEmpty()) }
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text("Review ${target.paymentMethod.uppercase(Locale.US)} #${target.referenceCode}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.userEmail ?: target.userId} · ${target.planKey} (${target.amountExpected.toInt()} ${target.currency})", fontSize = 12.5.sp)
                    OutlinedTextField(
                        value = adminNote,
                        onValueChange = { adminNote = it },
                        label = { Text("Note for user / audit") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "APPROVE_DIRECT", adminNote)
                            reviewTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Approve & Activate Direct") }
                    Button(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "APPROVE_CODE", adminNote)
                            reviewTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Approve & Generate Code") }
                    OutlinedButton(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "REQUEST_MORE_PROOF", adminNote)
                            reviewTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Request Clearer Screenshot") }
                    OutlinedButton(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "REJECT", adminNote)
                            reviewTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Reject Payment", color = Color(0xFFF87171)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { reviewTarget = null }) { Text("Close") }
            }
        )
    }

    previewUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { previewUrl = null },
            title = { Text("Bankily Receipt Screenshot") },
            text = {
                AsyncImage(
                    model = url,
                    contentDescription = "Full screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(360.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = { previewUrl = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun CardProviderEditorRow(provider: CardProviderConfig, onSave: (CardProviderConfig) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var enabled by remember(provider) { mutableStateOf(provider.isEnabled) }
    var mode by remember(provider) { mutableStateOf(provider.mode) }
    var checkoutUrl by remember(provider) { mutableStateOf(provider.checkoutUrlTemplate.orEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceVariant)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${provider.displayName} (${provider.providerKey})", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Switch(checked = enabled, onCheckedChange = { enabled = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("TEST", "LIVE").forEach { m ->
                OutlinedButton(onClick = { mode = m }) {
                    Text(m, fontWeight = if (mode == m) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        OutlinedTextField(
            value = checkoutUrl,
            onValueChange = { checkoutUrl = it },
            label = { Text("Checkout URL Template ({plan},{user_id})") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onSave(provider.copy(isEnabled = enabled, mode = mode, checkoutUrlTemplate = checkoutUrl.trim().ifBlank { null })) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Save ${provider.displayName}")
        }
    }
}

@Composable
fun AdminReferralsSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val configs by businessViewModel.adminReferralConfigs.collectAsState()
    val referrals by businessViewModel.adminReferrals.collectAsState()
    val rewards by businessViewModel.adminReferralRewards.collectAsState()
    var editingRule by remember { mutableStateOf<ReferralConfigRule?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_referrals_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("PLAN REFERRAL RULES", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
        items(configs, key = { it.planKey }) { rule ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceVariant)
                    .clickable { editingRule = rule }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${rule.planKey} · ${rule.inviterRewardType}", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Value: ${rule.inviterRewardValue} · Threshold: ${rule.milestoneThreshold} · Invited Bonus: ${rule.invitedBonusDays}d",
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                StatusPill(if (rule.isActive) "ACTIVE" else "OFF")
            }
        }

        item {
            HorizontalDivider(color = cs.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text("REFERRAL LOG (${referrals.size}) · REWARDS (${rewards.size})", color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
        items(referrals, key = { it.id }) { ref ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceVariant)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Code ${ref.referralCodeUsed} · ${ref.qualifyingPlanKey ?: "pending"}", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    StatusPill(ref.status)
                }
                Text("Inviter: ${ref.inviterUserId} -> Invited: ${ref.invitedUserId}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                if (ref.status != "FRAUD_BLOCKED" && ref.status != "REVERSED") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { businessViewModel.adminReverseReferral(ref.id, false, "Admin reversal") }) {
                            Text("Reverse", fontSize = 11.5.sp)
                        }
                        OutlinedButton(onClick = { businessViewModel.adminReverseReferral(ref.id, true, "Suspicious referral fraud") }) {
                            Text("Flag Fraud", fontSize = 11.5.sp, color = Color(0xFFF87171))
                        }
                    }
                }
            }
        }
    }

    editingRule?.let { r ->
        var value by remember { mutableStateOf(r.inviterRewardValue.toString()) }
        var threshold by remember { mutableStateOf(r.milestoneThreshold.toString()) }
        var active by remember { mutableStateOf(r.isActive) }
        AlertDialog(
            onDismissRequest = { editingRule = null },
            title = { Text("Edit Referral Rule (${r.planKey})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Reward Value (months or %)") }, singleLine = true)
                    OutlinedTextField(value = threshold, onValueChange = { threshold = it }, label = { Text("Milestone Threshold") }, singleLine = true)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Active")
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    businessViewModel.adminSaveReferralConfig(
                        r.copy(
                            inviterRewardValue = value.toDoubleOrNull() ?: r.inviterRewardValue,
                            milestoneThreshold = threshold.toIntOrNull()?.coerceAtLeast(1) ?: r.milestoneThreshold,
                            isActive = active
                        )
                    )
                    editingRule = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingRule = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminCodesSection(businessViewModel: BeyondBusinessViewModel) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val codes by businessViewModel.adminCodes.collectAsState()

    var selectedPlan by rememberSaveable { mutableStateOf("1_month") }
    var countStr by rememberSaveable { mutableStateOf("1") }
    var codeType by rememberSaveable { mutableStateOf("PROMO") }
    var campaignName by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }

    val filtered = remember(codes, search) {
        val q = search.trim()
        if (q.isBlank()) codes else codes.filter {
            it.code.contains(q, ignoreCase = true) ||
                (it.campaignName?.contains(q, ignoreCase = true) == true) ||
                it.planKey.contains(q, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_codes_section"),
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
                Text("GENERATE SINGLE-USE CODES", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("1_month", "3_months", "6_months", "12_months")) { pk ->
                        val active = selectedPlan == pk
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) cs.primary else cs.surface)
                                .clickable { selectedPlan = pk }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(pk, color = if (active) cs.onPrimary else cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = countStr,
                        onValueChange = { countStr = it.filter { c -> c.isDigit() } },
                        label = { Text("Qty (1-50)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = codeType,
                        onValueChange = { codeType = it },
                        label = { Text("Type") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = campaignName,
                    onValueChange = { campaignName = it },
                    label = { Text("Campaign / Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val qty = countStr.toIntOrNull()?.coerceIn(1, 50) ?: 1
                        businessViewModel.adminGenerateCodes(selectedPlan, qty, codeType, campaignName.ifBlank { null }, 90)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Generate Codes", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search generated codes (${filtered.size})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(filtered, key = { it.code }) { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceVariant)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.code, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = "${entry.planKey} (${entry.durationDays}d) · Uses ${entry.usesCount}/${entry.maxUses} · ${entry.campaignName ?: entry.codeType}",
                        color = cs.onSurfaceVariant,
                        fontSize = 11.5.sp
                    )
                }
                IconButton(onClick = { copyToClipboard(context, "Code", entry.code) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                }
                if (!entry.isRevoked && entry.usesCount < entry.maxUses) {
                    TextButton(onClick = { businessViewModel.adminRevokeCode(entry.code) }) {
                        Text("Revoke", color = Color(0xFFF87171), fontSize = 12.sp)
                    }
                } else {
                    StatusPill(if (entry.isRevoked) "REVOKED" else "REDEEMED")
                }
            }
        }
    }
}
