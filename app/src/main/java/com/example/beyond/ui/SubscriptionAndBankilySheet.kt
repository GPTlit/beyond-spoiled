package com.example.beyond.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.beyond.business.BankilySubmitResult
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.SubscriptionPlan
import com.example.beyond.business.WhatsAppPaymentRedirectHelper
import com.example.prefs.LocalAppStrings
import java.security.SecureRandom
import java.util.Locale

private enum class BillingSheetTab(val label: String) {
    PLANS_AND_PAY("Plans & Pay"),
    REDEEM("Redeem Code"),
    REFERRALS("Referrals")
}

@Composable
fun SubscriptionAndBankilySheet(
    state: BeyondBootstrapState,
    isSignedIn: Boolean,
    isBusy: Boolean,
    latestBankilyResult: BankilySubmitResult?,
    initialTab: Int = 0,
    onSubmitBankily: (
        planKey: String,
        paymentMethod: String,
        senderPhone: String,
        transactionReference: String,
        activationMode: String,
        screenshotUri: Uri?,
        clientReference: String
    ) -> Unit,
    onInitiateCardCheckout: (planKey: String, onUrlReady: (String) -> Unit) -> Unit,
    onRedeemCode: (String) -> Unit,
    onApplyReferralCode: (String) -> Unit,
    onSignInRequested: () -> Unit,
    onClearBankilyResult: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val isPrem = state.entitlements.effectiveIsPremium()
    val detectedCountry = state.effectiveCountryCode()
    val isMauritania = detectedCountry.equals("MR", ignoreCase = true)

    val tabs = remember(isPrem, state.globalConfig.referralsEnabled) {
        if (isPrem && state.globalConfig.referralsEnabled) {
            listOf(BillingSheetTab.PLANS_AND_PAY, BillingSheetTab.REDEEM, BillingSheetTab.REFERRALS)
        } else {
            listOf(BillingSheetTab.PLANS_AND_PAY, BillingSheetTab.REDEEM)
        }
    }
    var selectedTab by rememberSaveable(tabs) {
        mutableStateOf(
            when (initialTab) {
                1 -> BillingSheetTab.REDEEM
                2 -> if (BillingSheetTab.REFERRALS in tabs) BillingSheetTab.REFERRALS else BillingSheetTab.PLANS_AND_PAY
                else -> BillingSheetTab.PLANS_AND_PAY
            }
        )
    }

    val activePlans = remember(state.plans) { state.plans.filter { it.isActive }.sortedBy { it.sortOrder } }
    var selectedPlanKey by rememberSaveable(activePlans) {
        mutableStateOf(activePlans.firstOrNull { it.planKey == "1_month" }?.planKey ?: activePlans.firstOrNull()?.planKey ?: "1_month")
    }
    val selectedPlan: SubscriptionPlan? = activePlans.firstOrNull { it.planKey == selectedPlanKey } ?: activePlans.firstOrNull()
    var checkoutStep by rememberSaveable { mutableIntStateOf(0) }

    val enabledMethods = remember(state.globalConfig) { state.globalConfig.enabledPaymentMethods() }
    var selectedMethodKey by rememberSaveable(enabledMethods) {
        mutableStateOf(enabledMethods.firstOrNull()?.methodKey ?: "bankily")
    }
    val selectedMethod = state.globalConfig.methodOrDefault(selectedMethodKey)

    var activationMode by rememberSaveable { mutableStateOf("DIRECT") }
    var senderPhone by rememberSaveable { mutableStateOf("") }
    var bankilyTxRef by rememberSaveable { mutableStateOf("") }
    var clientReference by rememberSaveable { mutableStateOf(generateClientBankilyRef()) }
    var receiptUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var redeemInput by rememberSaveable { mutableStateOf("") }
    var friendRefInput by rememberSaveable { mutableStateOf("") }
    var autoLaunchedPaymentId by rememberSaveable { mutableStateOf<String?>(null) }

    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            receiptUriString = uri.toString()
        }
    }

    LaunchedEffect(latestBankilyResult?.payment?.id) {
        val res = latestBankilyResult ?: return@LaunchedEffect
        if (res.payment.id != autoLaunchedPaymentId) {
            autoLaunchedPaymentId = res.payment.id
            val waUrl = WhatsAppPaymentRedirectHelper.buildWhatsAppUrl(
                targetNumber = res.whatsappTargetNumber,
                messageText = res.whatsappShareText
            )
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)))
            }.onFailure {
                Toast.makeText(context, "Open WhatsApp to send your payment screenshot", Toast.LENGTH_SHORT).show()
            }
        }
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("subscription_bankily_sheet")
    ) {
        // Header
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
                    .testTag("subscription_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel, tint = cs.onBackground)
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Beyond Premium",
                    color = cs.onBackground,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isPrem) {
                        "Active: ${state.entitlements.activePlanKey ?: "Premium"} (${state.entitlements.daysRemaining}d left)"
                    } else {
                        "${strings.detectedRegionLabel}: $detectedCountry"
                    },
                    color = if (isPrem) Color(0xFF4ADE80) else cs.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(12.dp))
            }
        }

        // Sub-tab selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEach { tab ->
                val active = selectedTab == tab
                val label = when (tab) {
                    BillingSheetTab.PLANS_AND_PAY -> tab.label
                    BillingSheetTab.REDEEM -> strings.redeemCodeAction
                    BillingSheetTab.REFERRALS -> tab.label
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) cs.primary else cs.surfaceVariant)
                        .clickable { selectedTab = tab }
                        .testTag("billing_tab_${tab.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) cs.onPrimary else cs.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("billing_lazy_column"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!isSignedIn) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceVariant)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Sign in to activate & sync Premium",
                            color = cs.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Your subscription, Bankily proof history, codes, and referrals tie securely to your Google account.",
                            color = cs.onSurfaceVariant,
                            fontSize = 12.5.sp
                        )
                        Button(
                            onClick = onSignInRequested,
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text("Sign In with Google", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            when (selectedTab) {
                BillingSheetTab.PLANS_AND_PAY -> {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.surfaceVariant)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("detected_region_badge"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Public, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "${strings.detectedRegionLabel}: $detectedCountry",
                                    color = cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = if (isMauritania) "MRU · Local Banks" else "Global · Card / Code",
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (checkoutStep == 0 || selectedPlan == null) {
                        items(activePlans, key = { it.planKey }) { plan ->
                            val resolved = state.resolvePrice(plan, detectedCountry)
                            val isSelected = selectedPlan?.planKey == plan.planKey
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) cs.surfaceVariant else cs.surface)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) cs.primary else cs.outlineVariant,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        selectedPlanKey = plan.planKey
                                        checkoutStep = 1
                                    }
                                    .padding(14.dp)
                                    .testTag("plan_card_${plan.planKey}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = plan.title,
                                            color = cs.onSurface,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        plan.promoLabel?.takeIf { it.isNotBlank() }?.let { promo ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(cs.primary)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = promo,
                                                    color = cs.onPrimary,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "${plan.durationDays} days · ${resolved.formatted}",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Button(
                                    onClick = {
                                        selectedPlanKey = plan.planKey
                                        checkoutStep = 1
                                    },
                                    modifier = Modifier.testTag("plan_choose_${plan.planKey}")
                                ) {
                                    Text(strings.choosePlanAction, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        val expectedPrice = state.resolvePrice(selectedPlan, detectedCountry)
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(cs.surfaceVariant)
                                    .border(1.5.dp, cs.primary, RoundedCornerShape(14.dp))
                                    .padding(14.dp)
                                    .testTag("selected_plan_checkout_header"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${strings.checkoutTitle}: ${selectedPlan.title}",
                                        color = cs.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${expectedPrice.formatted} · ${selectedPlan.durationDays}d",
                                        color = cs.primary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                OutlinedButton(
                                    onClick = { checkoutStep = 0 },
                                    modifier = Modifier.testTag("change_plan_button")
                                ) {
                                    Text(strings.changePlanAction, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        if (isMauritania && state.globalConfig.bankilyEnabled && enabledMethods.isNotEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(cs.surfaceVariant)
                                        .padding(14.dp)
                                        .testTag("bankily_checkout_card"),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "PAY VIA MAURITANIAN BANKING",
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(enabledMethods, key = { it.methodKey }) { method ->
                                            val active = selectedMethod.methodKey == method.methodKey
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (active) cs.primary else cs.surface)
                                                    .border(
                                                        width = if (active) 1.5.dp else 1.dp,
                                                        color = if (active) cs.primary else cs.outlineVariant,
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable { selectedMethodKey = method.methodKey }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                                    .testTag("payment_method_${method.methodKey}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                BankLogoBadge(
                                                    logoUrl = method.logoUrl,
                                                    displayName = method.displayName,
                                                    sizeDp = 24
                                                )
                                                Text(
                                                    text = method.displayName,
                                                    color = if (active) cs.onPrimary else cs.onSurface,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = selectedMethod.instructions.ifBlank { state.globalConfig.bankilyInstructions },
                                        color = cs.onSurfaceVariant,
                                        fontSize = 12.5.sp
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(cs.surface)
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${selectedMethod.displayName}: ${selectedMethod.phone}",
                                                color = cs.onSurface,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            IconButton(
                                                onClick = {
                                                    copyToClipboard(context, "${selectedMethod.displayName} Number", selectedMethod.phone)
                                                }
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy payment phone", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Text(
                                            text = "${selectedMethod.accountName} · ${expectedPrice.formatted}",
                                            color = cs.onSurfaceVariant,
                                            fontSize = 12.sp
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${strings.paymentProofReferenceLabel}: $clientReference",
                                                color = Color(0xFF38BDF8),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = {
                                                    copyToClipboard(context, strings.paymentProofReferenceLabel, clientReference)
                                                }
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Reference", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(
                                            "DIRECT" to "Activate My Account",
                                            "CODE" to "Send Single-Use Code"
                                        ).forEach { (mode, label) ->
                                            val active = activationMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (active) cs.primary else cs.surface)
                                                    .clickable { activationMode = mode }
                                                    .padding(vertical = 9.dp, horizontal = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (active) cs.onPrimary else cs.onSurface,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = senderPhone,
                                        onValueChange = { senderPhone = it },
                                        label = { Text("Your ${selectedMethod.displayName} Phone (optional)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    OutlinedTextField(
                                        value = bankilyTxRef,
                                        onValueChange = { bankilyTxRef = it },
                                        label = { Text("${selectedMethod.displayName} Transaction ID (optional)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                receiptPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(46.dp)
                                                .testTag("bankily_pick_receipt_button")
                                        ) {
                                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (receiptUriString == null) "Attach Screenshot (Optional)" else "Change Screenshot",
                                                fontSize = 12.sp
                                            )
                                        }
                                        if (receiptUriString != null) {
                                            AsyncImage(
                                                model = Uri.parse(receiptUriString),
                                                contentDescription = "Receipt preview",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .border(1.dp, cs.outline, RoundedCornerShape(8.dp))
                                            )
                                        }
                                    }

                                    Button(
                                        enabled = isSignedIn && !isBusy,
                                        onClick = {
                                            val parsedUri = receiptUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
                                            onSubmitBankily(
                                                selectedPlan.planKey,
                                                selectedMethod.methodKey,
                                                senderPhone,
                                                bankilyTxRef,
                                                activationMode,
                                                parsedUri,
                                                clientReference
                                            )
                                            clientReference = generateClientBankilyRef()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("bankily_submit_button")
                                    ) {
                                        Text("${strings.submitAndWhatsAppAction} (${selectedMethod.displayName})", fontWeight = FontWeight.Bold)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val msg = WhatsAppPaymentRedirectHelper.buildFallbackMessage(
                                                methodDisplayName = selectedMethod.displayName,
                                                targetPhone = selectedMethod.phone,
                                                planTitle = selectedPlan.title,
                                                amountFormatted = expectedPrice.formatted,
                                                referenceCode = clientReference,
                                                userEmail = state.userEmail,
                                                senderPhone = senderPhone.ifBlank { null },
                                                transactionReference = bankilyTxRef.ifBlank { null }
                                            )
                                            val url = WhatsAppPaymentRedirectHelper.buildWhatsAppUrl(
                                                targetNumber = selectedMethod.whatsappNumber.ifBlank { selectedMethod.phone },
                                                messageText = msg
                                            )
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }.onFailure {
                                                Toast.makeText(context, "Unable to open WhatsApp", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .testTag("whatsapp_direct_button")
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Send Screenshot Directly on WhatsApp", fontSize = 12.5.sp)
                                    }

                                    if (latestBankilyResult != null) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(cs.surface)
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (latestBankilyResult.whatsappAutoSent) {
                                                    "Submitted (#${latestBankilyResult.payment.referenceCode}) & forwarded."
                                                } else {
                                                    "Submitted (#${latestBankilyResult.payment.referenceCode}). Attach your screenshot in WhatsApp to complete verification:"
                                                },
                                                color = Color(0xFF4ADE80),
                                                fontSize = 12.sp
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val url = WhatsAppPaymentRedirectHelper.buildWhatsAppUrl(
                                                            targetNumber = latestBankilyResult.whatsappTargetNumber,
                                                            messageText = latestBankilyResult.whatsappShareText
                                                        )
                                                        runCatching {
                                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                        }.onFailure {
                                                            Toast.makeText(context, "Unable to open WhatsApp", Toast.LENGTH_SHORT).show()
                                                        }
                                                    },
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Open WhatsApp", fontSize = 12.sp)
                                                }
                                                TextButton(onClick = onClearBankilyResult) {
                                                    Text("Dismiss", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val enabledCardProviders = state.cardProviders.filter { it.isEnabled }
                        val hasDirectCardLink = state.globalConfig.cardPaymentLink.isNotBlank()
                        if (state.globalConfig.cardPaymentsEnabled && (hasDirectCardLink || enabledCardProviders.isNotEmpty())) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(cs.surfaceVariant)
                                        .padding(14.dp)
                                        .testTag("card_checkout_card"),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "PAY BY CARD",
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (enabledCardProviders.isNotEmpty()) {
                                            "Secure card payment via ${enabledCardProviders.joinToString(" / ") { it.displayName }}"
                                        } else {
                                            "Pay securely by card for ${selectedPlan.title} (${expectedPrice.formatted})"
                                        },
                                        color = cs.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                    OutlinedButton(
                                        enabled = isSignedIn && !isBusy,
                                        onClick = {
                                            onInitiateCardCheckout(selectedPlan.planKey) { url ->
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                }.onFailure {
                                                    Toast.makeText(context, "Cannot open checkout link", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .testTag("card_checkout_button")
                                    ) {
                                        Icon(Icons.Rounded.CreditCard, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Pay by Card", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        } else if (!isMauritania) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(cs.surfaceVariant)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = strings.redeemSingleUseCodeTitle,
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${strings.detectedRegionLabel}: $detectedCountry (${expectedPrice.formatted}). Activate via single-use code or contact support on WhatsApp.",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 12.5.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { selectedTab = BillingSheetTab.REDEEM },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(strings.redeemCodeAction, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val msg = WhatsAppPaymentRedirectHelper.buildFallbackMessage(
                                                    methodDisplayName = "International",
                                                    targetPhone = state.globalConfig.whatsappNumber,
                                                    planTitle = selectedPlan.title,
                                                    amountFormatted = expectedPrice.formatted,
                                                    referenceCode = clientReference,
                                                    userEmail = state.userEmail
                                                )
                                                val url = WhatsAppPaymentRedirectHelper.buildWhatsAppUrl(
                                                    targetNumber = state.globalConfig.whatsappNumber,
                                                    messageText = msg
                                                )
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("WhatsApp", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.myPayments.isNotEmpty()) {
                        item {
                            Text(
                                text = "MY PAYMENT SUBMISSIONS",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                        }
                        items(state.myPayments, key = { it.id }) { p ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cs.surfaceVariant)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${p.paymentMethod.uppercase(Locale.US)} · ${p.planKey} · ${p.amountExpected.toInt()} ${p.currency}",
                                        color = cs.onSurface,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    StatusPill(p.status)
                                }
                                Text("Ref: ${p.referenceCode} · Mode: ${p.activationMode}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                p.adminNote?.takeIf { it.isNotBlank() }?.let { note ->
                                    Text("Note: $note", color = cs.onSurface, fontSize = 12.sp)
                                }
                                p.generatedCode?.takeIf { it.isNotBlank() }?.let { code ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(cs.surface)
                                            .clickable { copyToClipboard(context, "Beyond Code", code) }
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Generated Code: $code", color = Color(0xFF4ADE80), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                BillingSheetTab.REDEEM -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cs.surfaceVariant)
                                .padding(16.dp)
                                .testTag("redeem_code_card"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = cs.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Redeem Single-Use Code",
                                    color = cs.onSurface,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Enter a Beyond redemption code from Bankily approval or promo campaigns to activate Premium immediately.",
                                color = cs.onSurfaceVariant,
                                fontSize = 12.5.sp
                            )
                            OutlinedTextField(
                                value = redeemInput,
                                onValueChange = { redeemInput = it.uppercase(Locale.US) },
                                label = { Text("BYD-XXXX-XXXX-XXXX") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("redeem_code_input")
                            )
                            Button(
                                enabled = isSignedIn && !isBusy && redeemInput.trim().length >= 6,
                                onClick = {
                                    onRedeemCode(redeemInput.trim())
                                    redeemInput = ""
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("redeem_code_submit")
                            ) {
                                Text("Activate Code", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                BillingSheetTab.REFERRALS -> {
                    item {
                        val milestoneCount = state.countOneMonthMilestoneProgress()
                        val milestoneTarget = state.referralConfigs.firstOrNull { it.planKey == "1_month" }?.milestoneThreshold ?: 3
                        val progress = (milestoneCount.toFloat() / milestoneTarget.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cs.surfaceVariant)
                                .padding(16.dp)
                                .testTag("referrals_card"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.GroupAdd, contentDescription = null, tint = cs.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Invite Friends, Earn Premium",
                                    color = cs.onSurface,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (state.myReferralCode.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cs.surface)
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Your Referral Code", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                        Text(
                                            text = state.myReferralCode,
                                            color = cs.onSurface,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { copyToClipboard(context, "Referral Code", state.myReferralCode) }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                                        }
                                        IconButton(onClick = {
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(
                                                    Intent.EXTRA_TEXT,
                                                    "Join me on Beyond and use my referral code ${state.myReferralCode} before subscribing!"
                                                )
                                            }
                                            context.startActivity(Intent.createChooser(share, "Share Referral Code"))
                                        }) {
                                            Icon(Icons.Rounded.Share, contentDescription = "Share")
                                        }
                                    }
                                }
                            }

                            Text(
                                text = "1-Month Plan Milestone: $milestoneCount / $milestoneTarget qualifying invites for 1 Free Month",
                                color = cs.onSurface,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )

                            HorizontalDivider(color = cs.outlineVariant)
                            Text("REWARD TIERS", color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("• 1 Month Plan: Invite $milestoneTarget friends -> 1 Free Month", color = cs.onSurface, fontSize = 12.sp)
                            Text("• 3 Months Plan: Inviter earns 50% renewal discount", color = cs.onSurface, fontSize = 12.sp)
                            Text("• 6 Months Plan: Inviter earns +2 Free Months", color = cs.onSurface, fontSize = 12.sp)
                            Text("• 12 Months Plan: Inviter earns +3 Free Months", color = cs.onSurface, fontSize = 12.sp)
                        }
                    }

                    if (state.referredByUserId == null) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(cs.surfaceVariant)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Have a Friend's Referral Code?", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = friendRefInput,
                                    onValueChange = { friendRefInput = it.uppercase(Locale.US) },
                                    label = { Text("Enter Referral Code") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    enabled = isSignedIn && !isBusy && friendRefInput.trim().length >= 4,
                                    onClick = {
                                        onApplyReferralCode(friendRefInput.trim())
                                        friendRefInput = ""
                                    },
                                    modifier = Modifier.fillMaxWidth().height(46.dp)
                                ) {
                                    Text("Apply Referral Code", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    if (state.referrals.isNotEmpty() || state.referralRewards.isNotEmpty()) {
                        item {
                            Text(
                                text = "REFERRAL ACTIVITY (${state.referrals.size}) · REWARDS (${state.referralRewards.size})",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(state.referrals, key = { it.id }) { ref ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cs.surfaceVariant)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Plan: ${ref.qualifyingPlanKey ?: "Pending First Payment"}",
                                        color = cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text("Code: ${ref.referralCodeUsed}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                }
                                StatusPill(ref.status)
                            }
                        }
                        items(state.referralRewards, key = { it.id }) { rw ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cs.surfaceVariant)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Color(0xFF4ADE80), modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("${rw.rewardType} (${rw.planKey})", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Value: ${rw.rewardValue}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                    }
                                }
                                StatusPill(rw.status)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RedeemCodeQuickDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var codeInput by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Redeem Beyond Code", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter a single-use code to unlock Beyond Premium.", fontSize = 13.sp)
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it.uppercase(Locale.US) },
                    label = { Text("Redemption Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy && codeInput.trim().length >= 6,
                onClick = { onSubmit(codeInput.trim()) }
            ) {
                Text("Redeem")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun StatusPill(status: String) {
    val clean = status.uppercase(Locale.US)
    val (bg, fg) = when (clean) {
        "APPROVED", "QUALIFIED", "GRANTED", "ACTIVE", "SENT" -> Color(0xFF14532D) to Color(0xFF4ADE80)
        "PENDING", "SCHEDULED", "AVAILABLE" -> Color(0xFF422006) to Color(0xFFFBBF24)
        else -> Color(0xFF450A0A) to Color(0xFFF87171)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = clean, color = fg, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun BankLogoBadge(
    logoUrl: String,
    displayName: String,
    sizeDp: Int = 26
) {
    val cs = MaterialTheme.colorScheme
    val trimmed = logoUrl.trim()
    val decodedBitmap: ImageBitmap? = remember(trimmed) {
        if (trimmed.startsWith("data:image", ignoreCase = true) && trimmed.contains(",")) {
            runCatching {
                val b64 = trimmed.substringAfter(",")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } else null
    }

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(cs.background)
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        when {
            decodedBitmap != null -> {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            trimmed.startsWith("http", ignoreCase = true) -> {
                AsyncImage(
                    model = trimmed,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.AccountBalance,
                    contentDescription = displayName,
                    tint = cs.primary,
                    modifier = Modifier.size((sizeDp * 0.6f).dp)
                )
            }
        }
    }
}

private fun generateClientBankilyRef(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val rng = SecureRandom()
    val a = (0 until 4).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    val b = (0 until 4).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    return "BNK-$a-$b"
}
