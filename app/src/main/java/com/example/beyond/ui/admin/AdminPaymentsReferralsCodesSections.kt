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
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun AdminPaymentsAndBankilySection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val isAr = strings.language == AppLanguage.AR
    val isFr = strings.language == AppLanguage.FR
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

    fun localizedQueueFilterLabel(st: String): String = when (st) {
        "PENDING" -> strings.statusPending
        "NEEDS_MORE_PROOF" -> when {
            isAr -> "يحتاج إثباتاً أوضح"
            isFr -> "Preuve requise"
            else -> "Needs Proof"
        }
        "APPROVED" -> strings.statusApproved
        "REJECTED" -> strings.statusRejected
        "ALL" -> strings.compAll
        else -> st
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_payments_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = strings.adminPendingSubmissionsTitle.uppercase(Locale.US),
                color = cs.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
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
                        Text(
                            text = localizedQueueFilterLabel(st),
                            color = if (active) cs.onPrimary else cs.onSurface,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    text = when {
                        isAr -> "لا توجد مدفوعات في حالة: ${localizedQueueFilterLabel(statusFilter)}"
                        isFr -> "Aucun paiement (${localizedQueueFilterLabel(statusFilter)})"
                        else -> "No payments in ${localizedQueueFilterLabel(statusFilter)} status."
                    },
                    color = cs.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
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
                            text = "${p.userDisplayName ?: p.userEmail ?: p.userId} · ${strings.localizedPlanTitle(p.planKey, p.planKey)}",
                            color = cs.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(p.status)
                    }
                    Text(
                        text = "${p.paymentMethod.uppercase(Locale.US)} · ${p.amountExpected.toInt()} ${p.currency} · #${p.referenceCode} · ${p.activationMode}",
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    if (!p.targetPhone.isNullOrBlank()) {
                        Text(
                            text = "${strings.adminPaymentReceiverLabel}: ${p.targetPhone} · WhatsApp: ${p.targetWhatsapp ?: globalCfg.whatsappNumber}",
                            color = cs.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                    if (!p.senderPhone.isNullOrBlank() || !p.transactionReference.isNullOrBlank()) {
                        Text(
                            text = "${strings.senderPhoneLabel}: ${p.senderPhone.orEmpty()} · ${strings.txIdLabel}: ${p.transactionReference.orEmpty()}",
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
                        Text(
                            text = "${strings.promoCodeInputLabel}: ${p.generatedCode}",
                            color = Color(0xFF4ADE80),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item {
            HorizontalDivider(color = cs.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = strings.payViaInternationalCardTitle.uppercase(Locale.US),
                color = cs.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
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
                    Text(strings.payViaInternationalCardTitle, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Switch(
                        checked = cardEnabled,
                        colors = SwitchDefaults.colors(
                            checkedBorderColor = Color.Transparent,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        onCheckedChange = { cardEnabled = it }
                    )
                }
                OutlinedTextField(
                    value = cardPaymentLink,
                    onValueChange = { cardPaymentLink = it },
                    label = {
                        Text(
                            when {
                                isAr -> "رابط الدفع بالبطاقة (https://...)"
                                isFr -> "Lien paiement par carte (https://...)"
                                else -> "Card Payment Link (https://...)"
                            }
                        )
                    },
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
                    Text(strings.adminSavePaymentSettingsAction, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            val coroutineScope = rememberCoroutineScope()
            var logoUploadIdx by remember { mutableStateOf<Int?>(null) }
            val latestMethods by androidx.compose.runtime.rememberUpdatedState(localMethods)
            val latestGlobalCfg by androidx.compose.runtime.rememberUpdatedState(globalCfg)
            val latestCardEnabled by androidx.compose.runtime.rememberUpdatedState(cardEnabled)
            val latestCardLink by androidx.compose.runtime.rememberUpdatedState(cardPaymentLink)
            val logoPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                val targetIdx = logoUploadIdx
                logoUploadIdx = null
                val currentMethods = latestMethods
                if (uri != null && targetIdx != null && targetIdx in currentMethods.indices) {
                    coroutineScope.launch {
                        businessViewModel.repository.encodeBankLogoUriToBase64(uri).onSuccess { encoded ->
                            val updatedMethods = latestMethods.toMutableList().apply {
                                if (targetIdx in indices) {
                                    this[targetIdx] = this[targetIdx].copy(logoUrl = encoded)
                                }
                            }
                            localMethods = updatedMethods
                            businessViewModel.adminSavePaymentSettings(
                                bankilyEnabled = latestGlobalCfg.bankilyEnabled,
                                cardPaymentsEnabled = latestCardEnabled,
                                cardPaymentLink = latestCardLink,
                                whatsappNumber = latestGlobalCfg.whatsappNumber,
                                paymentMethods = updatedMethods
                            )
                        }.onFailure { err ->
                            businessViewModel.postStatusMessage(
                                err.message ?: "Unable to read selected bank logo."
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = strings.adminBankMethodsTitle.uppercase(Locale.US),
                color = cs.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = strings.adminAutoSavedHint,
                color = Color(0xFF4ADE80),
                fontSize = 11.sp
            )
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
                                    sizeDp = 42
                                )
                                Text(m.displayName, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Switch(
                                checked = m.isEnabled,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF22C55E),
                                    checkedBorderColor = Color.Transparent,
                                    uncheckedBorderColor = Color.Transparent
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
                                label = { Text(strings.adminPaymentReceiverLabel) },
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
                                label = { Text("WhatsApp") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = if (m.logoUrl.startsWith("data:image")) {
                                    when {
                                        isAr -> "(تم رفع الشعار وحفظه)"
                                        isFr -> "(Logo importé et enregistré)"
                                        else -> "(Uploaded logo saved)"
                                    }
                                } else m.logoUrl,
                                onValueChange = { v ->
                                    if (!v.startsWith("(")) {
                                        localMethods = localMethods.toMutableList().apply {
                                            this[idx] = m.copy(logoUrl = v)
                                        }
                                    }
                                },
                                label = {
                                    Text(
                                        when {
                                            isAr -> "رابط أو ملف الشعار"
                                            isFr -> "URL ou fichier logo"
                                            else -> "Bank Logo URL"
                                        }
                                    )
                                },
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
                                border = null,
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                    containerColor = cs.surfaceVariant
                                ),
                                modifier = Modifier.testTag("admin_bank_logo_upload_${m.methodKey}")
                            ) {
                                Text(strings.adminUploadLogoAction, fontSize = 11.5.sp)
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
                    Text(strings.adminSavePaymentSettingsAction, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (cardProviders.isNotEmpty()) {
            item {
                HorizontalDivider(color = cs.outlineVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.payViaInternationalCardTitle.uppercase(Locale.US),
                    color = cs.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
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
            title = {
                Text(
                    text = "${target.paymentMethod.uppercase(Locale.US)} #${target.referenceCode}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${target.userEmail ?: target.userId} · ${strings.localizedPlanTitle(target.planKey, target.planKey)} (${target.amountExpected.toInt()} ${target.currency})",
                        fontSize = 12.5.sp
                    )
                    OutlinedTextField(
                        value = adminNote,
                        onValueChange = { adminNote = it },
                        label = {
                            Text(
                                when {
                                    isAr -> "ملاحظة للمستخدم"
                                    isFr -> "Note pour l'utilisateur"
                                    else -> "Note for user / audit"
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "APPROVE_DIRECT", adminNote)
                            reviewTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                isAr -> "قبول وتفعيل الحساب مباشرة"
                                isFr -> "Approuver et activer"
                                else -> "Approve & Activate Direct"
                            }
                        )
                    }
                    Button(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "APPROVE_CODE", adminNote)
                            reviewTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                isAr -> "قبول وتوليد كود لمرة واحدة"
                                isFr -> "Approuver et générer un code"
                                else -> "Approve & Generate Code"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "REQUEST_MORE_PROOF", adminNote)
                            reviewTarget = null
                        },
                        border = null,
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = cs.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                isAr -> "طلب صورة إيصال أوضح"
                                isFr -> "Demander une capture plus claire"
                                else -> "Request Clearer Screenshot"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            businessViewModel.adminReviewBankilyPayment(target.id, "REJECT", adminNote)
                            reviewTarget = null
                        },
                        border = null,
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = cs.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.adminRejectAction, color = Color(0xFFF87171))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reviewTarget = null }) { Text(strings.closeAction) }
            }
        )
    }

    previewUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { previewUrl = null },
            title = { Text(strings.attachScreenshotLabel) },
            text = {
                AsyncImage(
                    model = url,
                    contentDescription = "Full screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(360.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = { previewUrl = null }) { Text(strings.closeAction) }
            }
        )
    }
}

@Composable
private fun CardProviderEditorRow(provider: CardProviderConfig, onSave: (CardProviderConfig) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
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
            Switch(
                checked = enabled,
                colors = SwitchDefaults.colors(
                    checkedBorderColor = Color.Transparent,
                    uncheckedBorderColor = Color.Transparent
                ),
                onCheckedChange = { enabled = it }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("TEST", "LIVE").forEach { m ->
                OutlinedButton(
                    onClick = { mode = m },
                    border = null,
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = cs.surface)
                ) {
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
            Text("${strings.saveAction} ${provider.displayName}")
        }
    }
}

@Composable
fun AdminReferralsSection(businessViewModel: BeyondBusinessViewModel) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val isAr = strings.language == AppLanguage.AR
    val isFr = strings.language == AppLanguage.FR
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
            Text(
                text = strings.rewardTiersTitle.uppercase(Locale.US),
                color = cs.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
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
                    Text("${strings.localizedPlanTitle(rule.planKey, rule.planKey)} · ${rule.inviterRewardType}", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = when {
                            isAr -> "المكافأة: ${rule.inviterRewardValue} · المطلوب: ${rule.milestoneThreshold} · هدية المدعو: ${rule.invitedBonusDays} يوم"
                            isFr -> "Valeur: ${rule.inviterRewardValue} · Seuil: ${rule.milestoneThreshold} · Bonus invité: ${rule.invitedBonusDays}j"
                            else -> "Value: ${rule.inviterRewardValue} · Threshold: ${rule.milestoneThreshold} · Invited Bonus: ${rule.invitedBonusDays}d"
                        },
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                StatusPill(if (rule.isActive) "ACTIVE" else "EXPIRED")
            }
        }

        item {
            HorizontalDivider(color = cs.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${strings.referralActivityTitle} (${referrals.size} · ${rewards.size})",
                color = cs.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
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
                    Text("${ref.referralCodeUsed} · ${ref.qualifyingPlanKey ?: strings.statusPending}", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    StatusPill(ref.status)
                }
                Text("${ref.inviterUserId} -> ${ref.invitedUserId}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                if (ref.status != "FRAUD_BLOCKED" && ref.status != "REVERSED") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { businessViewModel.adminReverseReferral(ref.id, false, "Admin reversal") },
                            border = null,
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = cs.surface)
                        ) {
                            Text(
                                text = when {
                                    isAr -> "إرجاع المكافأة"
                                    isFr -> "Annuler"
                                    else -> "Reverse"
                                },
                                fontSize = 11.5.sp
                            )
                        }
                        OutlinedButton(
                            onClick = { businessViewModel.adminReverseReferral(ref.id, true, "Suspicious referral fraud") },
                            border = null,
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = cs.surface)
                        ) {
                            Text(
                                text = when {
                                    isAr -> "تحديد كاحتيال"
                                    isFr -> "Fraude"
                                    else -> "Flag Fraud"
                                },
                                fontSize = 11.5.sp,
                                color = Color(0xFFF87171)
                            )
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
            title = { Text("${strings.localizedPlanTitle(r.planKey, r.planKey)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = {
                            Text(
                                when {
                                    isAr -> "قيمة المكافأة"
                                    isFr -> "Valeur de récompense"
                                    else -> "Reward Value"
                                }
                            )
                        },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = threshold,
                        onValueChange = { threshold = it },
                        label = {
                            Text(
                                when {
                                    isAr -> "عدد الأصدقاء المطلوب"
                                    isFr -> "Nombre d'amis requis"
                                    else -> "Milestone Threshold"
                                }
                            )
                        },
                        singleLine = true
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.statusActive)
                        Switch(
                            checked = active,
                            colors = SwitchDefaults.colors(
                                checkedBorderColor = Color.Transparent,
                                uncheckedBorderColor = Color.Transparent
                            ),
                            onCheckedChange = { active = it }
                        )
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
                }) { Text(strings.saveAction) }
            },
            dismissButton = { TextButton(onClick = { editingRule = null }) { Text(strings.cancelAction) } }
        )
    }
}

@Composable
fun AdminCodesSection(businessViewModel: BeyondBusinessViewModel) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val isAr = strings.language == AppLanguage.AR
    val isFr = strings.language == AppLanguage.FR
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
                Text(strings.adminCreateCodeTitle, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(strings.adminCodeSingleUseNotice, color = cs.onSurfaceVariant, fontSize = 11.5.sp)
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
                            Text(
                                text = strings.localizedPlanTitle(pk, pk),
                                color = if (active) cs.onPrimary else cs.onSurface,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = countStr,
                        onValueChange = { countStr = it.filter { c -> c.isDigit() } },
                        label = {
                            Text(
                                when {
                                    isAr -> "العدد (1-50)"
                                    isFr -> "Qté (1-50)"
                                    else -> "Qty (1-50)"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = codeType,
                        onValueChange = { codeType = it },
                        label = {
                            Text(
                                when {
                                    isAr -> "النوع"
                                    isFr -> "Type"
                                    else -> "Type"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = campaignName,
                    onValueChange = { campaignName = it },
                    label = {
                        Text(
                            when {
                                isAr -> "اسم الحملة أو الملاحظة (اختياري)"
                                isFr -> "Nom de campagne (optionnel)"
                                else -> "Campaign / Label (optional)"
                            }
                        )
                    },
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
                    Text(strings.adminGenerateSingleUseCode, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("${strings.searchTitle} (${filtered.size})") },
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
                        text = "${strings.localizedPlanTitle(entry.planKey, entry.planKey)} · ${String.format(Locale.US, strings.daysCountFormat, entry.durationDays)} · ${entry.usesCount}/1 · ${entry.campaignName ?: entry.codeType}",
                        color = cs.onSurfaceVariant,
                        fontSize = 11.5.sp
                    )
                }
                IconButton(onClick = { copyToClipboard(context, strings.promoCodeInputLabel, entry.code) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = strings.copyNumberAction, modifier = Modifier.size(18.dp))
                }
                if (!entry.isRevoked && entry.usesCount < entry.maxUses) {
                    TextButton(
                        onClick = { businessViewModel.adminRevokeCode(entry.code) },
                        modifier = Modifier.testTag("admin_revoke_code_${entry.code}")
                    ) {
                        Text(strings.adminRevokeAction, color = Color(0xFFF87171), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    StatusPill(if (entry.isRevoked) "REVOKED" else "APPROVED")
                }
            }
        }
    }
}
