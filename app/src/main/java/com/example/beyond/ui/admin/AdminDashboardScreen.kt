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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Paid
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.prefs.AppStrings
import com.example.prefs.LocalAppStrings

data class AdminSectionMeta(
    val index: Int,
    val permissionKey: String,
    val icon: ImageVector,
    val accentColor: Color,
    val subtitle: String,
    val isFeaturedHero: Boolean = false,
    val titleFor: (AppStrings) -> String
)

private val AllAdminSections = listOf(
    AdminSectionMeta(
        index = 14,
        permissionKey = "channels_cms",
        icon = Icons.Rounded.LiveTv,
        accentColor = Color(0xFF10B981),
        subtitle = "Categories, pictures, sources & ordering",
        isFeaturedHero = true,
        titleFor = { "Channels & Categories" }
    ),
    AdminSectionMeta(
        index = 13,
        permissionKey = "ai_assistant",
        icon = Icons.Rounded.AutoAwesome,
        accentColor = Color(0xFF8B5CF6),
        subtitle = "AI chat, API keys & smart tools",
        isFeaturedHero = true,
        titleFor = { "AI Assistant" }
    ),
    AdminSectionMeta(
        index = 0,
        permissionKey = "overview",
        icon = Icons.Rounded.Dashboard,
        accentColor = Color(0xFF06B6D4),
        subtitle = "Stats & revenue",
        titleFor = { it.adminTabOverview }
    ),
    AdminSectionMeta(
        index = 4,
        permissionKey = "payments",
        icon = Icons.Rounded.AccountBalance,
        accentColor = Color(0xFF22C55E),
        subtitle = "Bankily & approvals",
        titleFor = { it.adminTabPayments }
    ),
    AdminSectionMeta(
        index = 1,
        permissionKey = "users",
        icon = Icons.Rounded.Group,
        accentColor = Color(0xFF3B82F6),
        subtitle = "Accounts & status",
        titleFor = { it.adminTabUsers }
    ),
    AdminSectionMeta(
        index = 2,
        permissionKey = "subscriptions",
        icon = Icons.Rounded.WorkspacePremium,
        accentColor = Color(0xFFF59E0B),
        subtitle = "Active & expired plans",
        titleFor = { it.adminTabSubscriptions }
    ),
    AdminSectionMeta(
        index = 3,
        permissionKey = "plans",
        icon = Icons.Rounded.Paid,
        accentColor = Color(0xFFEAB308),
        subtitle = "MRU / USD pricing",
        titleFor = { it.adminTabPlans }
    ),
    AdminSectionMeta(
        index = 6,
        permissionKey = "codes",
        icon = Icons.Rounded.ConfirmationNumber,
        accentColor = Color(0xFFEC4899),
        subtitle = "Vouchers & promo codes",
        titleFor = { it.adminTabCodes }
    ),
    AdminSectionMeta(
        index = 5,
        permissionKey = "referrals",
        icon = Icons.Rounded.PersonAdd,
        accentColor = Color(0xFFF97316),
        subtitle = "Invites & rewards",
        titleFor = { it.adminTabReferrals }
    ),
    AdminSectionMeta(
        index = 7,
        permissionKey = "features",
        icon = Icons.Rounded.Extension,
        accentColor = Color(0xFFF43F5E),
        subtitle = "Paywall & add-ons",
        titleFor = { it.adminTabPaywall }
    ),
    AdminSectionMeta(
        index = 8,
        permissionKey = "notifications",
        icon = Icons.Rounded.NotificationsActive,
        accentColor = Color(0xFF0EA5E9),
        subtitle = "Push campaigns",
        titleFor = { it.adminTabAlerts }
    ),
    AdminSectionMeta(
        index = 9,
        permissionKey = "global_config",
        icon = Icons.Rounded.Settings,
        accentColor = Color(0xFF6366F1),
        subtitle = "App config & maintenance",
        titleFor = { it.adminTabConfig }
    ),
    AdminSectionMeta(
        index = 10,
        permissionKey = "app_versions",
        icon = Icons.Rounded.SystemUpdate,
        accentColor = Color(0xFFA855F7),
        subtitle = "Updates & min build",
        titleFor = { it.adminTabVersions }
    ),
    AdminSectionMeta(
        index = 11,
        permissionKey = "roles",
        icon = Icons.Rounded.AdminPanelSettings,
        accentColor = Color(0xFFEF4444),
        subtitle = "Team permissions",
        titleFor = { it.adminTabRoles }
    ),
    AdminSectionMeta(
        index = 12,
        permissionKey = "audit_logs",
        icon = Icons.Rounded.History,
        accentColor = Color(0xFF64748B),
        subtitle = "Admin action history",
        titleFor = { it.adminTabLogs }
    )
)

@Composable
fun AdminDashboardScreen(
    businessViewModel: BeyondBusinessViewModel,
    initialSectionIndex: Int = 0,
    isBackendConfigured: Boolean = businessViewModel.repository.isBackendConfigured,
    signedInOwnerEmail: String? = null,
    addonManager: com.example.data.stremio.AddonManager? = null,
    aiViewModelOverride: com.example.beyond.ai.BeyondAiViewModel? = null,
    liveViewModel: com.example.live.ui.LiveViewModel? = null,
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

    var activeSectionIndex by rememberSaveable(permittedSections, initialSectionIndex) {
        val directTarget = if (initialSectionIndex > 0) {
            permittedSections.firstOrNull { it.index == initialSectionIndex }?.index
        } else {
            null
        }
        mutableStateOf<Int?>(directTarget)
    }

    LaunchedEffect(activeSectionIndex, access.isAdmin) {
        if (access.isAdmin) {
            val sectionToLoad = activeSectionIndex ?: 0
            businessViewModel.loadAdminSection(sectionToLoad)
        }
    }

    BackHandler(enabled = true) {
        if (activeSectionIndex != null) {
            activeSectionIndex = null
        } else {
            onBack()
        }
    }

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

                        Button(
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

    val activeMeta = remember(activeSectionIndex, permittedSections) {
        activeSectionIndex?.let { idx -> permittedSections.firstOrNull { it.index == idx } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("admin_dashboard_screen")
    ) {
        // Clean Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (activeSectionIndex != null) {
                        activeSectionIndex = null
                    } else {
                        onBack()
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("admin_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel, tint = cs.onBackground)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeMeta?.titleFor(strings) ?: strings.controlCentreTitle,
                    color = cs.onBackground,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = activeMeta?.subtitle ?: "${access.roleName} · ${state.userEmail.orEmpty()}",
                    color = activeMeta?.accentColor ?: Color(0xFF4ADE80),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
            }
            IconButton(
                onClick = {
                    val idx = activeSectionIndex ?: 0
                    when (idx) {
                        13, 14 -> aiViewModel.loadWorkspace(force = true)
                        else -> businessViewModel.loadAdminSection(idx)
                    }
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = strings.adminRefreshAction, tint = cs.onBackground)
            }
        }

        if (activeSectionIndex == null) {
            // Spacious Visual Section Hub
            val heroSections = remember(permittedSections) { permittedSections.filter { it.isFeaturedHero } }
            val standardSections = remember(permittedSections) { permittedSections.filterNot { it.isFeaturedHero } }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("admin_section_tabs"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (heroSections.isNotEmpty()) {
                    items(
                        items = heroSections,
                        key = { "hero_${it.index}" },
                        span = { GridItemSpan(maxLineSpan) }
                    ) { sec ->
                        AdminHubHeroCard(
                            title = sec.titleFor(strings),
                            subtitle = sec.subtitle,
                            icon = sec.icon,
                            accent = sec.accentColor,
                            onClick = { activeSectionIndex = sec.index },
                            modifier = Modifier.testTag("admin_tab_${sec.permissionKey}")
                        )
                    }
                }

                items(
                    items = standardSections,
                    key = { "card_${it.index}" }
                ) { sec ->
                    AdminHubTileCard(
                        title = sec.titleFor(strings),
                        subtitle = sec.subtitle,
                        icon = sec.icon,
                        accent = sec.accentColor,
                        onClick = { activeSectionIndex = sec.index },
                        modifier = Modifier.testTag("admin_tab_${sec.permissionKey}")
                    )
                }
            }
        } else {
            // Dedicated Full-Page Screen for the Selected Section
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (activeSectionIndex) {
                    0 -> AdminOverviewSection(businessViewModel = businessViewModel)
                    1, 2 -> AdminUsersAndSubscriptionsSection(
                        businessViewModel = businessViewModel,
                        focusSubscriptions = activeSectionIndex == 2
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
                    14 -> com.example.beyond.ui.admin.ai.AdminChannelsCmsSection(
                        aiViewModel = aiViewModel,
                        liveViewModel = liveViewModel
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminHubHeroCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = accent.copy(alpha = 0.14f),
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    color = cs.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = cs.onSurfaceVariant,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AdminHubTileCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(114.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = cs.onSurface,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
