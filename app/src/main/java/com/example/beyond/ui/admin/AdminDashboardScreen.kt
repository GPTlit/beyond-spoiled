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

data class AdminSectionMeta(
    val index: Int,
    val permissionKey: String,
    val title: String
)

private val AllAdminSections = listOf(
    AdminSectionMeta(0, "overview", "Overview"),
    AdminSectionMeta(1, "users", "Users"),
    AdminSectionMeta(2, "subscriptions", "Subscriptions"),
    AdminSectionMeta(3, "plans", "Plans & Pricing"),
    AdminSectionMeta(4, "payments", "Payments & Bankily"),
    AdminSectionMeta(5, "referrals", "Referrals"),
    AdminSectionMeta(6, "codes", "Redeem Codes"),
    AdminSectionMeta(7, "features", "Features"),
    AdminSectionMeta(8, "notifications", "Notifications"),
    AdminSectionMeta(9, "global_config", "App Controls"),
    AdminSectionMeta(10, "app_versions", "Versions"),
    AdminSectionMeta(11, "roles", "Admin Roles"),
    AdminSectionMeta(12, "audit_logs", "Audit Logs")
)

@Composable
fun AdminDashboardScreen(
    businessViewModel: BeyondBusinessViewModel,
    initialSectionIndex: Int = 0,
    onBack: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val state by businessViewModel.state.collectAsState()
    val isBusy by businessViewModel.isAdminBusy.collectAsState()
    val access = state.adminAccess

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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background)
                .statusBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(40.dp))
                Text("Admin access required", color = cs.onBackground, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Only the Beyond Owner or authorized staff roles can view this panel.",
                    color = cs.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }
        return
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = cs.onBackground)
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Beyond Control Centre",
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
                onClick = { businessViewModel.loadAdminSection(selectedIndex) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh section", tint = cs.onBackground)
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
                        text = sec.title,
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
                7 -> AdminFeaturesSection(businessViewModel = businessViewModel)
                8 -> AdminNotificationsSection(businessViewModel = businessViewModel)
                9 -> AdminGlobalConfigSection(businessViewModel = businessViewModel)
                10 -> AdminAppVersionsSection(businessViewModel = businessViewModel)
                11 -> AdminRolesSection(businessViewModel = businessViewModel)
                12 -> AdminAuditLogsSection(businessViewModel = businessViewModel)
            }
        }
    }
}
