package com.example.beyond.ui.admin

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.prefs.AppStrings
import com.example.prefs.LocalAppStrings

data class AdminSectionMeta(
    val index: Int,
    val permissionKey: String,
    val titleFor: (AppStrings) -> String
)

private val AllAdminSections = listOf(
    AdminSectionMeta(0, "overview") { it.adminTabOverview },
    AdminSectionMeta(1, "users") { it.adminTabUsers },
    AdminSectionMeta(2, "subscriptions") { it.adminTabSubscriptions },
    AdminSectionMeta(3, "plans") { it.adminTabPlans },
    AdminSectionMeta(4, "payments") { it.adminTabPayments },
    AdminSectionMeta(5, "referrals") { it.adminTabReferrals },
    AdminSectionMeta(6, "codes") { it.adminTabCodes },
    AdminSectionMeta(7, "features") { it.adminTabPaywall },
    AdminSectionMeta(8, "notifications") { it.adminTabAlerts },
    AdminSectionMeta(9, "global_config") { it.adminTabConfig },
    AdminSectionMeta(10, "app_versions") { it.adminTabVersions },
    AdminSectionMeta(11, "roles") { it.adminTabRoles },
    AdminSectionMeta(12, "audit_logs") { it.adminTabLogs },
    AdminSectionMeta(13, "ai_assistant") { "AI Assistant" },
    AdminSectionMeta(14, "channels_cms") { "Channels CMS" }
)

@Composable
fun AdminDashboardScreen(
    businessViewModel: BeyondBusinessViewModel,
    initialSectionIndex: Int = 0,
    isBackendConfigured: Boolean = businessViewModel.repository.isBackendConfigured,
    signedInOwnerEmail: String? = null,
    addonManager: com.example.data.stremio.AddonManager? = null,
    aiViewModelOverride: com.example.beyond.ai.BeyondAiViewModel? = null,
    onOpenFullAddons: () -> Unit = {},
    onRetryConnection: () -> Unit = { businessViewModel.refreshNow(true) },
    onBack: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val state by businessViewModel.state.collectAsState()
    val isBusy by businessViewModel.isAdminBusy.collectAsState()
    val access = state.adminAccess
    val effectiveOwnerEmail = (signedInOwnerEmail ?: state.userEmail).orEmpty()
    val isSignedInOwner = com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(effectiveOwnerEmail)

    val permittedSections = remember(access) {
        AllAdminSections.filter { access.hasPermission(it.permissionKey) }
    }

    var selectedIndex by rememberSaveable(permittedSections) {
        val initialAllowed = permittedSections.firstOrNull { it.index == initialSectionIndex }?.index
            ?: permittedSections.firstOrNull()?.index
            ?: 0
        mutableIntStateOf(initialAllowed)
    }

    LaunchedEffect(selectedIndex, access.isAdmin) {
        if (access.isAdmin) {
            businessViewModel.loadAdminSection(selectedIndex)
        }
    }

    BackHandler(onBack = onBack)

    if (!access.isAdmin) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("admin_dashboard_screen")
        ) {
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
                        .testTag("admin_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel, tint = cs.onBackground)
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isSignedInOwner) "${strings.controlCentreTitle} (${strings.ownerRoleLabel})" else strings.controlCentreTitle,
                    color = cs.onBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isSignedInOwner) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cs.surfaceVariant)
                            .padding(20.dp)
                            .testTag("admin_owner_setup_diagnostics"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = strings.adminBackendConnectionNeededTitle,
                                    color = cs.onSurface,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${strings.ownerRoleLabel}: $effectiveOwnerEmail",
                                    color = Color(0xFF4ADE80),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Text(
                            text = if (!isBackendConfigured) {
                                "SUPABASE_URL / SUPABASE_ANON_KEY -> supabase db push -> beyond-client-api & beyond-admin-api"
                            } else {
                                (state.lastError ?: strings.adminBackendConnectionNeededTitle)
                            },
                            color = cs.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )

                        androidx.compose.material3.Button(
                            onClick = onRetryConnection,
                            enabled = !state.isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("admin_retry_connection_button")
                        ) {
                            if (state.isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.onPrimary)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.adminRetryConnectionAction, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(40.dp))
                        Text(strings.adminNoAccessMsg, color = cs.onBackground, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    val aiViewModel: com.example.beyond.ai.BeyondAiViewModel =
        aiViewModelOverride ?: androidx.lifecycle.viewmodel.compose.viewModel()

    LaunchedEffect(aiViewModel) {
        aiViewModel.onCmsChangedCallback = {
            businessViewModel.refreshNow(true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("admin_dashboard_screen")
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
                    .testTag("admin_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel, tint = cs.onBackground)
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.controlCentreTitle,
                    color = cs.onBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${access.roleName} · ${state.userEmail.orEmpty()}",
                    color = Color(0xFF4ADE80),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
            }
            IconButton(
                onClick = {
                    when (selectedIndex) {
                        13, 14 -> aiViewModel.loadWorkspace(force = true)
                        else -> businessViewModel.loadAdminSection(selectedIndex)
                    }
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = strings.adminRefreshAction, tint = cs.onBackground)
            }
        }

        // Section Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("admin_section_tabs")
        ) {
            items(permittedSections, key = { it.index }) { sec ->
                val active = selectedIndex == sec.index
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) cs.primary else cs.surfaceVariant)
                        .clickable { selectedIndex = sec.index }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("admin_tab_${sec.permissionKey}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sec.titleFor(strings),
                        color = if (active) cs.onPrimary else cs.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedIndex) {
                0 -> AdminOverviewSection(businessViewModel = businessViewModel)
                1, 2 -> AdminUsersAndSubscriptionsSection(
                    businessViewModel = businessViewModel,
                    focusSubscriptions = selectedIndex == 2
                )
                3 -> AdminPlansAndPricingSection(businessViewModel = businessViewModel)
                4 -> AdminPaymentsAndBankilySection(businessViewModel = businessViewModel)
                5 -> AdminReferralsSection(businessViewModel = businessViewModel)
                6 -> AdminCodesSection(businessViewModel = businessViewModel)
                7 -> AdminFeaturesSection(
                    businessViewModel = businessViewModel,
                    addonManager = addonManager,
                    onOpenFullAddons = onOpenFullAddons
                )
                8 -> AdminNotificationsSection(businessViewModel = businessViewModel)
                9 -> AdminGlobalConfigSection(businessViewModel = businessViewModel)
                10 -> AdminAppVersionsSection(businessViewModel = businessViewModel)
                11 -> AdminRolesSection(businessViewModel = businessViewModel)
                12 -> AdminAuditLogsSection(businessViewModel = businessViewModel)
                13 -> com.example.beyond.ui.admin.ai.AdminAiAssistantScreen(aiViewModel = aiViewModel)
                14 -> com.example.beyond.ui.admin.ai.AdminChannelsCmsSection(aiViewModel = aiViewModel)
            }
        }
    }
}
