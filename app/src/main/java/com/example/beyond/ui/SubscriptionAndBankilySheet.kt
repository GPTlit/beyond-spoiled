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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.beyond.business.BankilySubmitResult
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.SubscriptionPlan
import com.example.beyond.business.WhatsAppPaymentRedirectHelper
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.util.Locale

private enum class BillingSheetTab {
    PLANS_AND_PAY,
    REDEEM,
    REFERRALS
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
    val isAr = strings.language == AppLanguage.AR
    val isFr = strings.language == AppLanguage.FR
    val scope = rememberCoroutineScope()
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
                Toast.makeText(
                    context,
                    when {
                        isAr -> "افتح واتساب لإرسال صورة إيصال الدفع"
                        isFr -> "Ouvrez WhatsApp pour envoyer votre capture de paiement"
                        else -> "Open WhatsApp to send your payment screenshot"
                    },
                    Toast.LENGTH_SHORT
                ).show()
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
                    text = strings.subscriptionHeaderTitle,
                    color = cs.onBackground,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isPrem) {
                        val activePlanLabel = state.entitlements.activePlanKey?.let {
                            strings.localizedPlanTitle(it, it)
                        } ?: "Premium"
                        when {
                            isAr -> "${strings.statusActive}: $activePlanLabel (${String.format(Locale.US, strings.daysCountFormat, state.entitlements.daysRemaining)})"
                            isFr -> "${strings.statusActive}: $activePlanLabel (${String.format(Locale.US, strings.daysCountFormat, state.entitlements.daysRemaining)})"
                            else -> "Active: $activePlanLabel (${state.entitlements.daysRemaining}d left)"
                        }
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
                    BillingSheetTab.PLANS_AND_PAY -> strings.plansAndPayTab
                    BillingSheetTab.REDEEM -> strings.redeemCodeAction
                    BillingSheetTab.REFERRALS -> strings.referralsTab
                }
                val bg by animateColorAsState(
                    targetValue = if (active) cs.primary else cs.surfaceVariant,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "billing_tab_bg"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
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
                            text = strings.signInNeededTitle,
                            color = cs.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = strings.signInToSubscribeMsg,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.5.sp
                        )
                        Button(
                            onClick = onSignInRequested,
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text(strings.signInWithGoogle, fontWeight = FontWeight.Bold)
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
                                text = if (isMauritania) {
                                    when {
                                        isAr -> "أوقية · بنوك موريتانيا"
                                        isFr -> "MRU · Banques locales"
                                        else -> "MRU · Local Banks"
                                    }
                                } else {
                                    when {
                                        isAr -> "عالمي · بطاقة / كود"
                                        isFr -> "Global · Carte / Code"
                                        else -> "Global · Card / Code"
                                    }
                                },
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (checkoutStep == 0 || selectedPlan == null) {
                        if (activePlans.isNotEmpty()) {
                            item {
                                val initialIdx = remember(activePlans, selectedPlanKey) {
                                    activePlans.indexOfFirst { it.planKey == selectedPlanKey }.coerceAtLeast(0)
                                }
                                val pagerState = rememberPagerState(
                                    initialPage = initialIdx,
                                    pageCount = { activePlans.size }
                                )

                                LaunchedEffect(pagerState.currentPage) {
                                    activePlans.getOrNull(pagerState.currentPage)?.let { p ->
                                        if (selectedPlanKey != p.planKey) {
                                            selectedPlanKey = p.planKey
                                        }
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    // Compact 4-plan price overview strip synced two-way with HorizontalPager
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("plan_quick_compare_strip"),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        activePlans.forEachIndexed { idx, plan ->
                                            val resolved = state.resolvePrice(plan, detectedCountry)
                                            val isSelected = pagerState.currentPage == idx
                                            val pillBg by animateColorAsState(
                                                targetValue = if (isSelected) cs.primary else cs.surfaceVariant,
                                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                                label = "strip_bg"
                                            )
                                             Column(
                                                 modifier = Modifier
                                                     .weight(1f)
                                                     .clip(RoundedCornerShape(12.dp))
                                                     .background(pillBg)
                                                     .clickable {
                                                         selectedPlanKey = plan.planKey
                                                         scope.launch {
                                                             pagerState.animateScrollToPage(idx)
                                                         }
                                                     }
                                                     .padding(horizontal = 6.dp, vertical = 8.dp)
                                                     .testTag("plan_strip_${plan.planKey}"),
                                                 horizontalAlignment = Alignment.CenterHorizontally,
                                                 verticalArrangement = Arrangement.spacedBy(2.dp)
                                             ) {
                                                 Text(
                                                     text = String.format(Locale.US, strings.daysCountFormat, plan.durationDays),
                                                     color = if (isSelected) cs.onPrimary.copy(alpha = 0.85f) else cs.onSurfaceVariant,
                                                     fontSize = 10.5.sp,
                                                     fontWeight = FontWeight.Medium,
                                                     maxLines = 1
                                                 )
                                                 Text(
                                                     text = resolved.formatted,
                                                     color = if (isSelected) cs.onPrimary else cs.onSurface,
                                                     fontSize = 12.sp,
                                                     fontWeight = FontWeight.ExtraBold,
                                                     maxLines = 1,
                                                     overflow = TextOverflow.Ellipsis
                                                 )
                                             }
                                         }
                                     }

                                     // Swipe hint
                                     Row(
                                         modifier = Modifier.fillMaxWidth(),
                                         horizontalArrangement = Arrangement.Center,
                                         verticalAlignment = Alignment.CenterVertically
                                     ) {
                                         Icon(Icons.Rounded.Swipe, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                                         Spacer(modifier = Modifier.width(6.dp))
                                         Text(
                                             text = strings.swipePlansHint,
                                             color = cs.onSurfaceVariant,
                                             fontSize = 12.sp,
                                             fontWeight = FontWeight.Medium
                                         )
                                     }

                                     // Atmospheric Glow Borderless Plan Card Carousel (inspired by stacked dark/light card)
                                     HorizontalPager(
                                         state = pagerState,
                                         contentPadding = PaddingValues(horizontal = 10.dp),
                                         pageSpacing = 12.dp,
                                         modifier = Modifier
                                             .fillMaxWidth()
                                             .testTag("plans_horizontal_pager")
                                     ) { pageIdx ->
                                         val plan = activePlans[pageIdx]
                                         val resolved = state.resolvePrice(plan, detectedCountry)
                                         val benefits = strings.localizedPlanBenefits(emptyList())
                                         val planTitle = strings.localizedPlanTitle(plan.planKey, plan.title)
                                         val isDarkSurface = cs.background.luminance() < 0.5f
                                         val glowAccent = when (pageIdx % 4) {
                                             0 -> Color(0xFF4F7FFF)
                                             1 -> Color(0xFF22C55E)
                                             2 -> Color(0xFFA855F7)
                                             else -> Color(0xFFF59E0B)
                                         }
                                         val cardBaseColor = if (isDarkSurface) Color(0xFF12151C) else Color(0xFFFFFFFF)
                                         val innerSurfaceColor = if (isDarkSurface) Color(0xFF171B24) else Color(0xFFF6F8FC)
                                         val localizedPromo = plan.promoLabel?.takeIf { it.isNotBlank() }?.let { raw ->
                                             when {
                                                 isAr && plan.discountPercent > 0 -> "${strings.savePrefix} ${plan.discountPercent.toInt()}%"
                                                 isFr && plan.discountPercent > 0 -> "${strings.savePrefix} ${plan.discountPercent.toInt()}%"
                                                 isAr && raw.equals("Popular", ignoreCase = true) -> "الأكثر طلباً"
                                                 isAr && raw.equals("Best Value", ignoreCase = true) -> "أفضل قيمة"
                                                 isFr && raw.equals("Popular", ignoreCase = true) -> "Populaire"
                                                 isFr && raw.equals("Best Value", ignoreCase = true) -> "Meilleur choix"
                                                 else -> raw
                                             }
                                         }

                                         Column(
                                             modifier = Modifier
                                                 .fillMaxWidth()
                                                 .clip(RoundedCornerShape(24.dp))
                                                 .background(
                                                     Brush.verticalGradient(
                                                         colors = listOf(
                                                             glowAccent.copy(alpha = if (isDarkSurface) 0.34f else 0.16f),
                                                             cardBaseColor,
                                                             cardBaseColor
                                                         )
                                                     )
                                                 )
                                                 .padding(20.dp)
                                                 .testTag("plan_card_${plan.planKey}"),
                                             verticalArrangement = Arrangement.spacedBy(14.dp)
                                         ) {
                                             Row(
                                                 modifier = Modifier.fillMaxWidth(),
                                                 horizontalArrangement = Arrangement.SpaceBetween,
                                                 verticalAlignment = Alignment.CenterVertically
                                             ) {
                                                 Column(modifier = Modifier.weight(1f)) {
                                                     Text(
                                                         text = planTitle,
                                                         color = cs.onSurface,
                                                         fontSize = 21.sp,
                                                         fontWeight = FontWeight.ExtraBold
                                                     )
                                                     Text(
                                                         text = String.format(Locale.US, strings.daysCountFormat, plan.durationDays),
                                                         color = cs.onSurfaceVariant,
                                                         fontSize = 13.sp,
                                                         fontWeight = FontWeight.Medium
                                                     )
                                                 }
                                                 if (!localizedPromo.isNullOrBlank()) {
                                                     Box(
                                                         modifier = Modifier
                                                             .clip(RoundedCornerShape(999.dp))
                                                             .background(Color(0xFF16A34A))
                                                             .padding(horizontal = 11.dp, vertical = 5.dp)
                                                     ) {
                                                         Text(
                                                             text = localizedPromo,
                                                             color = Color.White,
                                                             fontSize = 11.5.sp,
                                                             fontWeight = FontWeight.Bold
                                                         )
                                                     }
                                                 }
                                             }

                                             Text(
                                                 text = resolved.formatted,
                                                 color = glowAccent,
                                                 fontSize = 32.sp,
                                                 fontWeight = FontWeight.Black
                                             )

                                             Column(
                                                 modifier = Modifier
                                                     .fillMaxWidth()
                                                     .clip(RoundedCornerShape(16.dp))
                                                     .background(innerSurfaceColor)
                                                     .padding(horizontal = 14.dp, vertical = 12.dp),
                                                 verticalArrangement = Arrangement.spacedBy(10.dp)
                                             ) {
                                                 Text(
                                                     text = strings.includedInPlanTitle,
                                                     color = cs.onSurfaceVariant,
                                                     fontSize = 11.sp,
                                                     fontWeight = FontWeight.Bold,
                                                     letterSpacing = 0.8.sp
                                                 )
                                                 benefits.forEachIndexed { bIdx, benefit ->
                                                     Row(
                                                         modifier = Modifier.fillMaxWidth(),
                                                         verticalAlignment = Alignment.CenterVertically,
                                                         horizontalArrangement = Arrangement.SpaceBetween
                                                     ) {
                                                         Text(
                                                             text = benefit,
                                                             color = cs.onSurface,
                                                             fontSize = 13.5.sp,
                                                             fontWeight = FontWeight.Medium,
                                                             modifier = Modifier.weight(1f).padding(end = 10.dp)
                                                         )
                                                         Icon(
                                                             imageVector = Icons.Rounded.CheckCircle,
                                                             contentDescription = null,
                                                             tint = if (isDarkSurface) Color.White else glowAccent,
                                                             modifier = Modifier.size(19.dp)
                                                         )
                                                     }
                                                     if (bIdx < benefits.lastIndex) {
                                                         HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                                                     }
                                                 }
                                             }

                                             Button(
                                                 onClick = {
                                                     if (!isSignedIn) {
                                                         Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                                         onSignInRequested()
                                                     } else {
                                                         selectedPlanKey = plan.planKey
                                                         checkoutStep = 1
                                                     }
                                                 },
                                                 shape = RoundedCornerShape(999.dp),
                                                 colors = ButtonDefaults.buttonColors(
                                                     containerColor = glowAccent,
                                                     contentColor = Color.White
                                                 ),
                                                 modifier = Modifier
                                                     .fillMaxWidth()
                                                     .height(52.dp)
                                                     .testTag("plan_choose_${plan.planKey}")
                                             ) {
                                                 Text(
                                                     text = "${strings.choosePlanPrefix} · $planTitle · ${resolved.formatted}",
                                                     fontSize = 14.5.sp,
                                                     fontWeight = FontWeight.Bold,
                                                     maxLines = 1,
                                                     overflow = TextOverflow.Ellipsis
                                                 )
                                             }
                                         }
                                     }

                                    // Pager dot indicator
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        activePlans.indices.forEach { dotIdx ->
                                            val isCurrent = pagerState.currentPage == dotIdx
                                            Box(
                                                modifier = Modifier
                                                    .padding(horizontal = 4.dp)
                                                    .height(7.dp)
                                                    .width(if (isCurrent) 22.dp else 7.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isCurrent) cs.primary else cs.outlineVariant)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val expectedPrice = state.resolvePrice(selectedPlan, detectedCountry)
                        val selectedPlanLocalizedTitle = strings.localizedPlanTitle(selectedPlan.planKey, selectedPlan.title)
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(cs.surfaceVariant)
                                    .padding(14.dp)
                                    .testTag("selected_plan_checkout_header"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${strings.checkoutTitle}: $selectedPlanLocalizedTitle",
                                        color = cs.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${expectedPrice.formatted} · ${String.format(Locale.US, strings.daysCountFormat, selectedPlan.durationDays)}",
                                        color = cs.primary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                OutlinedButton(
                                    onClick = { checkoutStep = 0 },
                                    border = null,
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surface),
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
                                        text = strings.payViaMauritanianBankTitle,
                                        color = cs.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(enabledMethods, key = { it.methodKey }) { method ->
                                            val active = selectedMethod.methodKey == method.methodKey
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (active) cs.primary else cs.surface)
                                                    .clickable { selectedMethodKey = method.methodKey }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                                    .testTag("payment_method_${method.methodKey}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                BankLogoBadge(
                                                    logoUrl = method.logoUrl,
                                                    displayName = method.displayName,
                                                    sizeDp = 36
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
                                        text = if (strings.language == AppLanguage.EN) {
                                            selectedMethod.instructions.ifBlank { strings.mauritanianBankDefaultInstructions }
                                        } else {
                                            strings.mauritanianBankDefaultInstructions
                                        },
                                        color = cs.onSurfaceVariant,
                                        fontSize = 12.5.sp
                                    )

                                    // Crisp WHITE box with BOLD BLACK phone number — tap anywhere to copy (no Payment Proof Reference!)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.White)
                                            .clickable {
                                                copyToClipboard(
                                                    context = context,
                                                    label = selectedMethod.displayName,
                                                    text = selectedMethod.phone,
                                                    copiedSuffix = strings.numberCopiedToast
                                                )
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp)
                                            .testTag("bank_phone_copy_box"),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${selectedMethod.displayName} · ${strings.receiverNumberBoxLabel}",
                                            color = Color(0xFF475569),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = selectedMethod.phone,
                                                color = Color.Black,
                                                fontSize = 21.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = strings.copyNumberAction,
                                                    color = Color.Black,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = strings.copyNumberAction,
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${selectedMethod.accountName} · ${expectedPrice.formatted}",
                                            color = Color(0xFF334155),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(
                                            "DIRECT" to strings.activateMyAccountLabel,
                                            "CODE" to strings.sendSingleUseCodeLabel
                                        ).forEach { (mode, label) ->
                                            val active = activationMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (active) cs.primary else cs.surface)
                                                    .clickable { activationMode = mode }
                                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (active) cs.onPrimary else cs.onSurface,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = senderPhone,
                                        onValueChange = { senderPhone = it },
                                        label = { Text("${strings.senderPhoneLabel} (${selectedMethod.displayName})") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    OutlinedTextField(
                                        value = bankilyTxRef,
                                        onValueChange = { bankilyTxRef = it },
                                        label = { Text("${selectedMethod.displayName} · ${strings.txIdLabel}") },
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
                                            border = null,
                                            colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surface),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(46.dp)
                                                .testTag("bankily_pick_receipt_button")
                                        ) {
                                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (receiptUriString == null) strings.attachScreenshotLabel else strings.changeScreenshotLabel,
                                                fontSize = 12.sp
                                            )
                                        }
                                        if (receiptUriString != null) {
                                            AsyncImage(
                                                model = Uri.parse(receiptUriString),
                                                contentDescription = strings.attachScreenshotLabel,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                    }

                                    Button(
                                        enabled = !isBusy,
                                        onClick = {
                                            if (!isSignedIn) {
                                                Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                                onSignInRequested()
                                            } else {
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
                                            }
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
                                            if (!isSignedIn) {
                                                Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                                onSignInRequested()
                                                return@OutlinedButton
                                            }
                                            val msg = WhatsAppPaymentRedirectHelper.buildFallbackMessage(
                                                methodDisplayName = selectedMethod.displayName,
                                                targetPhone = selectedMethod.phone,
                                                planTitle = selectedPlanLocalizedTitle,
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
                                                Toast.makeText(
                                                    context,
                                                    when {
                                                        isAr -> "تعذّر فتح واتساب"
                                                        isFr -> "Impossible d'ouvrir WhatsApp"
                                                        else -> "Unable to open WhatsApp"
                                                    },
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        border = null,
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surface),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .testTag("whatsapp_direct_button")
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.sendWhatsappDirectLabel, fontSize = 12.5.sp)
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
                                                text = when {
                                                    isAr -> "تم إرسال طلبك بنجاح (#${latestBankilyResult.payment.referenceCode})."
                                                    isFr -> "Demande envoyée (#${latestBankilyResult.payment.referenceCode})."
                                                    else -> "Submitted (#${latestBankilyResult.payment.referenceCode}). Attach your screenshot in WhatsApp to complete verification:"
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
                                                            Toast.makeText(context, "WhatsApp", Toast.LENGTH_SHORT).show()
                                                        }
                                                    },
                                                    border = null,
                                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surfaceVariant),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("WhatsApp", fontSize = 12.sp)
                                                }
                                                TextButton(onClick = onClearBankilyResult) {
                                                    Text(strings.dismissAction, fontSize = 12.sp)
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
                                        text = strings.payViaInternationalCardTitle,
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = strings.cardPayDesc,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                    OutlinedButton(
                                        enabled = !isBusy,
                                        onClick = {
                                            if (!isSignedIn) {
                                                Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                                onSignInRequested()
                                            } else {
                                                onInitiateCardCheckout(selectedPlan.planKey) { url ->
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                    }.onFailure {
                                                        Toast.makeText(context, strings.cardPayUnavailableMsg, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        },
                                        border = null,
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surface),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .testTag("card_checkout_button")
                                    ) {
                                        Icon(Icons.Rounded.CreditCard, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(strings.cardPayButtonLabel, fontWeight = FontWeight.SemiBold)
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
                                        text = "${strings.detectedRegionLabel}: $detectedCountry (${expectedPrice.formatted}). ${strings.promoCodeTabDesc}",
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
                                                if (!isSignedIn) {
                                                    Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                                    onSignInRequested()
                                                    return@OutlinedButton
                                                }
                                                val msg = WhatsAppPaymentRedirectHelper.buildFallbackMessage(
                                                    methodDisplayName = "International",
                                                    targetPhone = state.globalConfig.whatsappNumber,
                                                    planTitle = selectedPlanLocalizedTitle,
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
                                            border = null,
                                            colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surface),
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
                                text = strings.myPaymentSubmissionsLabel.uppercase(Locale.US),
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
                                        text = "${p.paymentMethod.uppercase(Locale.US)} · ${strings.localizedPlanTitle(p.planKey, p.planKey)} · ${p.amountExpected.toInt()} ${p.currency}",
                                        color = cs.onSurface,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    StatusPill(p.status)
                                }
                                Text("#${p.referenceCode} · ${p.activationMode}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                p.adminNote?.takeIf { it.isNotBlank() }?.let { note ->
                                    Text(note, color = cs.onSurface, fontSize = 12.sp)
                                }
                                p.generatedCode?.takeIf { it.isNotBlank() }?.let { code ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(cs.surface)
                                            .clickable { copyToClipboard(context, strings.promoCodeInputLabel, code, strings.numberCopiedToast) }
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${strings.promoCodeInputLabel}: $code", color = Color(0xFF4ADE80), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = strings.copyNumberAction, modifier = Modifier.size(16.dp))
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
                                    text = strings.redeemSingleUseCodeTitle,
                                    color = cs.onSurface,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = strings.promoCodeTabDesc,
                                color = cs.onSurfaceVariant,
                                fontSize = 12.5.sp
                            )
                            Text(
                                text = strings.promoCodeSingleUseHint,
                                color = cs.primary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedTextField(
                                value = redeemInput,
                                onValueChange = { redeemInput = it.uppercase(Locale.US) },
                                label = { Text(strings.promoCodeInputLabel) },
                                placeholder = { Text("BYD-XXXX-XXXX-XXXX") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("redeem_code_input")
                            )
                            Button(
                                enabled = !isBusy && (!isSignedIn || redeemInput.trim().length >= 6),
                                onClick = {
                                    if (!isSignedIn) {
                                        Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                        onSignInRequested()
                                    } else {
                                        onRedeemCode(redeemInput.trim())
                                        redeemInput = ""
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("redeem_code_submit")
                            ) {
                                Text(strings.redeemNowAction, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                BillingSheetTab.REFERRALS -> {
                    item {
                        val milestoneCount = state.countOneMonthMilestoneProgress()
                        val milestoneTarget = state.referralConfigs.firstOrNull { it.planKey == "1_month" }?.milestoneThreshold ?: 3
                        val progress = (milestoneCount.toFloat() / milestoneTarget.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        val qualifiedTotal = state.referrals.count { it.status.equals("QUALIFIED", ignoreCase = true) || it.status.equals("REWARDED", ignoreCase = true) }
                        val rewardDaysTotal = state.referralRewards.size * 30
                        var showRewardTiers by rememberSaveable { mutableStateOf(false) }
                        val isDarkSurface = cs.background.luminance() < 0.5f
                        val displayCode = if (!isSignedIn) {
                            "—"
                        } else {
                            com.example.beyond.business.BeyondBusinessRepository
                                .resolveUniqueUserReferralCode(state.userId, state.myReferralCode)
                                .ifBlank { "—" }
                        }

                        fun shareInviteNow() {
                            if (!isSignedIn || displayCode == "—") {
                                Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                onSignInRequested()
                                return
                            }
                            val shareText = when {
                                isAr -> "انضم إليّ في تطبيق Beyond واستخدم كود الدعوة الخاص بي $displayCode قبل الاشتراك!"
                                isFr -> "Rejoins-moi sur Beyond et utilise mon code de parrainage $displayCode avant de t'abonner !"
                                else -> "Join me on Beyond and use my referral code $displayCode before subscribing!"
                            }
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(share, strings.inviteFriendsAction))
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("referrals_card"),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = strings.referralInviteHeadline,
                                    color = cs.onBackground,
                                    fontSize = 26.sp,
                                    lineHeight = 32.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(cs.surfaceVariant)
                                        .clickable { showRewardTiers = !showRewardTiers }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = strings.rewardsBadgeLabel,
                                        color = cs.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            // Brushed Metallic Silver Referral Code Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                Color(0xFFF3F4F6),
                                                Color(0xFFD1D5DB),
                                                Color(0xFFECEFF1),
                                                Color(0xFF9CA3AF)
                                            )
                                        )
                                    )
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = strings.yourInviteCodeLabel,
                                    color = Color(0xFF6B7280),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.1.sp,
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                )

                                Text(
                                    text = displayCode,
                                    color = Color(0xFF1F2937),
                                    fontSize = 28.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 2.sp,
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.White)
                                            .clickable {
                                                if (!isSignedIn || displayCode == "—") {
                                                    Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                                    onSignInRequested()
                                                } else {
                                                    copyToClipboard(context, strings.yourInviteCodeLabel, displayCode, strings.numberCopiedToast)
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = strings.copyNumberAction,
                                            color = Color.Black,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = "${qualifiedTotal} / ${state.referrals.size} · ${String.format(Locale.US, strings.daysCountFormat, rewardDaysTotal)}",
                                        color = Color(0xFF4B5563),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // 3-Step Vertical Referral Timeline Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (isDarkSurface) Color(0xFF13161C) else cs.surfaceVariant)
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                listOf(
                                    Triple(Icons.Rounded.Share, strings.referralStep1Title, strings.referralStep1Sub),
                                    Triple(Icons.Rounded.GroupAdd, strings.referralStep2Title, strings.referralStep2Sub),
                                    Triple(Icons.Rounded.CardGiftcard, strings.referralStep3Title, strings.referralStep3Sub)
                                ).forEachIndexed { sIdx, (iconVec, titleTxt, subTxt) ->
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isDarkSurface) Color(0xFF1F242D) else cs.surface),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = iconVec,
                                                    contentDescription = null,
                                                    tint = cs.onSurface,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                            if (sIdx < 2) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(1.5.dp)
                                                        .height(20.dp)
                                                        .background(cs.outlineVariant)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(titleTxt, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Text(subTxt, color = cs.onSurfaceVariant, fontSize = 12.sp)
                                        }
                                    }
                                }

                                val remaining = (milestoneTarget - milestoneCount).coerceAtLeast(0)
                                Text(
                                    text = String.format(Locale.US, strings.nextMilestoneFormat, remaining, 30),
                                    color = cs.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Start
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (isDarkSurface) Color(0xFF232730) else cs.surface)
                                            .clickable { showRewardTiers = !showRewardTiers }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = strings.viewRewardsAction,
                                            color = cs.onSurface,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (showRewardTiers) {
                                    HorizontalDivider(color = cs.outlineVariant)
                                    Text(strings.rewardTiersTitle, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    listOf(
                                        "${strings.planOneMonthTitle}: ${String.format(Locale.US, strings.friendsNeededFormat, milestoneTarget)} -> ${String.format(Locale.US, strings.daysRewardFormat, 30)}",
                                        "${strings.planThreeMonthsTitle}: ${String.format(Locale.US, strings.daysRewardFormat, 45)}",
                                        "${strings.planSixMonthsTitle}: ${String.format(Locale.US, strings.daysRewardFormat, 60)}",
                                        "${strings.planOneYearTitle}: ${String.format(Locale.US, strings.daysRewardFormat, 90)}"
                                    ).forEach { tierLine ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Color(0xFF4ADE80), modifier = Modifier.size(16.dp))
                                            Text(tierLine, color = cs.onSurface, fontSize = 12.sp)
                                        }
                                    }
                                    HorizontalDivider(color = cs.outlineVariant)
                                    Text(strings.referralRulesTitle, color = cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    Text("• ${strings.referralRule1}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                    Text("• ${strings.referralRule2}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                    Text("• ${strings.referralRule3}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                                }
                            }

                            Button(
                                onClick = { shareInviteNow() },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isDarkSurface) Color.White else cs.primary,
                                    contentColor = if (isDarkSurface) Color.Black else cs.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("referral_invite_friends_cta")
                            ) {
                                Text(
                                    text = strings.inviteFriendsAction,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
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
                                Text(strings.applyFriendReferralTitle, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = friendRefInput,
                                    onValueChange = { friendRefInput = it.uppercase(Locale.US) },
                                    label = { Text(strings.enterReferralCodeHint) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    enabled = !isBusy && (!isSignedIn || friendRefInput.trim().length >= 4),
                                    onClick = {
                                        if (!isSignedIn) {
                                            Toast.makeText(context, strings.signInRequiredPromoBody, Toast.LENGTH_SHORT).show()
                                            onSignInRequested()
                                        } else {
                                            onApplyReferralCode(friendRefInput.trim())
                                            friendRefInput = ""
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                        .testTag("referral_apply_button")
                                ) {
                                    Text(strings.applyCodeAction, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "${strings.referralActivityTitle} (${state.referrals.size})",
                            color = cs.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (state.referrals.isEmpty() && state.referralRewards.isEmpty()) {
                        item {
                            Text(
                                text = strings.noReferralsYetMsg,
                                color = cs.onSurfaceVariant,
                                fontSize = 12.5.sp
                            )
                        }
                    } else {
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
                                        text = "${strings.referralFriendLabel}: ${ref.qualifyingPlanKey?.let { strings.localizedPlanTitle(it, it) } ?: strings.referralPendingMsg}",
                                        color = cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text("${strings.yourInviteCodeLabel}: ${ref.referralCodeUsed}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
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
                                        Text("${strings.referralRewardedMsg} (${strings.localizedPlanTitle(rw.planKey, rw.planKey)})", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text("${rw.rewardValue}", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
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
    val strings = LocalAppStrings.current
    var codeInput by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.redeemSingleUseCodeTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.promoCodeSingleUseHint, fontSize = 13.sp)
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it.uppercase(Locale.US) },
                    label = { Text(strings.promoCodeInputLabel) },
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
                Text(strings.redeemCodeAction)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancelAction) }
        }
    )
}

@Composable
internal fun StatusPill(status: String) {
    val strings = LocalAppStrings.current
    val clean = status.uppercase(Locale.US)
    val display = strings.localizedPaymentStatus(status)
    val (bg, fg) = when (clean) {
        "APPROVED", "QUALIFIED", "GRANTED", "ACTIVE", "SENT", "REWARDED" -> Color(0xFF14532D) to Color(0xFF4ADE80)
        "PENDING", "SCHEDULED", "AVAILABLE", "NEEDS_MORE_PROOF" -> Color(0xFF422006) to Color(0xFFFBBF24)
        else -> Color(0xFF450A0A) to Color(0xFFF87171)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = display, color = fg, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String, copiedSuffix: String? = null) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
    val msg = copiedSuffix?.takeIf { it.isNotBlank() } ?: "$label copied"
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun BankLogoBadge(
    logoUrl: String,
    displayName: String,
    sizeDp: Int = 34
) {
    val cs = MaterialTheme.colorScheme
    val trimmed = logoUrl.trim()
    val decodedBitmap: ImageBitmap? = remember(trimmed) {
        if (trimmed.startsWith("data:image", ignoreCase = true) && trimmed.contains(",")) {
            runCatching {
                val b64 = trimmed.substringAfter(",").trim()
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } else null
    }
    val bundledDrawableRes: Int? = remember(displayName, trimmed) {
        val hint = "$displayName $trimmed".lowercase(Locale.US)
        when {
            "bankily" in hint -> R.drawable.img_bank_bankily_1796722678094
            "sedad" in hint -> R.drawable.img_bank_sedad_1796722678721
            "masrivi" in hint -> R.drawable.img_bank_masrivi_1796722680587
            "bimbank" in hint || "bim" in hint -> R.drawable.img_bank_bimbank_1796722679533
            else -> null
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .padding(3.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            decodedBitmap != null -> {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            trimmed.startsWith("http", ignoreCase = true) -> {
                AsyncImage(
                    model = trimmed,
                    contentDescription = displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            bundledDrawableRes != null -> {
                Image(
                    painter = painterResource(bundledDrawableRes),
                    contentDescription = displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.AccountBalance,
                    contentDescription = displayName,
                    tint = cs.primary,
                    modifier = Modifier.size((sizeDp * 0.62f).dp)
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
