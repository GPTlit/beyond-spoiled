package com.example.beyond.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.beyond.business.AppAnnouncement
import com.example.beyond.business.AppUpdateRequirement
import com.example.beyond.business.AppVersionPolicy
import com.example.beyond.business.GlobalAppConfig
import com.example.prefs.LocalAppStrings

@Composable
fun MaintenanceModeOverlay(
    config: GlobalAppConfig,
    isSignedIn: Boolean,
    onSignInClick: () -> Unit,
    onRetryRefresh: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .padding(24.dp)
            .testTag("maintenance_mode_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(cs.surfaceVariant)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Build,
                contentDescription = null,
                tint = Color(0xFFFBBF24),
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = strings.maintenanceTitle,
                color = cs.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = config.maintenanceMessage.ifBlank { strings.maintenanceDefaultMsg },
                color = cs.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onRetryRefresh,
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Text(strings.checkAgainAction, fontWeight = FontWeight.Bold)
            }
            if (!isSignedIn) {
                OutlinedButton(
                    onClick = onSignInClick,
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Text(strings.ownerAdminSignInAction)
                }
            }
        }
    }
}

@Composable
fun AccountSuspendedOverlay(
    reason: String?,
    onSignOutClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(cs.surfaceVariant)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = strings.accountSuspendedTitle,
                color = Color(0xFFF87171),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = reason?.takeIf { it.isNotBlank() } ?: strings.accountSuspendedDefaultMsg,
                color = cs.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Button(onClick = onSignOutClick, modifier = Modifier.fillMaxWidth().height(46.dp)) {
                Text(strings.signOut)
            }
        }
    }
}

@Composable
fun AppVersionUpdateDialog(
    policy: AppVersionPolicy,
    requirement: AppUpdateRequirement,
    onDismissRecommended: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isRequired = requirement == AppUpdateRequirement.REQUIRED_UPDATE

    AlertDialog(
        onDismissRequest = {
            if (!isRequired) onDismissRecommended()
        },
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null) },
        title = { Text(policy.updateTitle.ifBlank { strings.updateAvailableTitle }, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "v${policy.latestVersionName} (${policy.latestVersionCode})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (policy.updateNotes.isNotBlank()) {
                    Text(policy.updateNotes, fontSize = 13.sp)
                }
                if (isRequired) {
                    Text(
                        text = strings.updateRequiredBanner,
                        color = Color(0xFFFBBF24),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val url = policy.downloadUrl?.takeIf { it.startsWith("http") }
                    if (url != null) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            Toast.makeText(context, strings.updateAvailableTitle, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, "v${policy.latestVersionName}", Toast.LENGTH_LONG).show()
                    }
                }
            ) {
                Text(strings.updateNowAction)
            }
        },
        dismissButton = if (!isRequired) {
            {
                TextButton(onClick = onDismissRecommended) {
                    Text(strings.laterAction)
                }
            }
        } else null
    )
}

@Composable
fun PromoAndAnnouncementsBanner(
    config: GlobalAppConfig,
    announcements: List<AppAnnouncement>,
    dismissedIds: Set<String>,
    onDismissAnnouncement: (String) -> Unit,
    onActionClick: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val topAnnouncement = announcements.firstOrNull { it.isActive && it.id !in dismissedIds }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (config.promoBannerEnabled && config.promoBannerTitle.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.primary.copy(alpha = 0.14f))
                    .border(1.dp, cs.primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable { onActionClick("PROFILE_SUBSCRIPTION") }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Campaign, contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(config.promoBannerTitle, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    if (config.promoBannerSubtitle.isNotBlank()) {
                        Text(config.promoBannerSubtitle, color = cs.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
        }

        if (topAnnouncement != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(topAnnouncement.title, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text(topAnnouncement.body, color = cs.onSurfaceVariant, fontSize = 12.sp)
                    topAnnouncement.ctaLabel?.let { cta ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = cta,
                            color = cs.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onActionClick(topAnnouncement.ctaRoute) }
                        )
                    }
                }
                IconButton(onClick = { onDismissAnnouncement(topAnnouncement.id) }) {
                    Icon(Icons.Rounded.Close, contentDescription = strings.dismissAction, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun PaywallRequiredDialog(
    title: String,
    message: String,
    subscribeLabel: String,
    redeemLabel: String,
    closeLabel: String,
    onSubscribe: () -> Unit,
    onRedeemCode: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("paywall_required_dialog"),
        title = {
            Text(
                text = title,
                color = cs.onSurface,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = message,
                    color = cs.onSurfaceVariant,
                    fontSize = 14.sp
                )
                OutlinedButton(
                    onClick = onRedeemCode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paywall_redeem_button")
                ) {
                    Text(redeemLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubscribe,
                modifier = Modifier.testTag("paywall_subscribe_button")
            ) {
                Text(subscribeLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("paywall_dismiss_button")
            ) {
                Text(closeLabel)
            }
        }
    )
}

