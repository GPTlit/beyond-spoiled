package com.example.ui.profile

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.live.data.models.CompetitionCategory
import com.example.media.LocalMediaEntry
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import com.example.prefs.ThemeMode
import com.example.social.PublicLibraryItemDoc
import com.example.social.PublicProfileDoc
import com.example.social.SocialUiState
import com.example.social.UserPublicBundle
import com.example.widget.BeyondAppWidgetProvider
import com.google.firebase.auth.FirebaseUser
import java.util.Locale

private enum class ProfileLibraryTab {
    FAVORITES,
    MOVIES,
    SHOWS,
    ANIME,
    ANTICIPATION,
    RATINGS,
    TOURNAMENTS
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    currentUser: FirebaseUser? = null,
    isSigningIn: Boolean = false,
    bookmarks: List<MediaItem> = emptyList(),
    onBack: () -> Unit,
    onSignInClick: () -> Unit = {},
    onSignOutClick: () -> Unit = {},
    onBookmarkClick: (MediaItem) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onOpenFmhy: () -> Unit = {},
    onOpenAddons: () -> Unit = {},
    ownProfileState: SocialUiState<PublicProfileDoc?> = SocialUiState.Idle,
    ownLibraryState: SocialUiState<List<PublicLibraryItemDoc>> = SocialUiState.Idle,
    userSearchResults: SocialUiState<List<PublicProfileDoc>> = SocialUiState.Idle,
    selectedPublicUser: SocialUiState<UserPublicBundle>? = null,
    themeMode: ThemeMode = ThemeMode.DARK,
    appLanguage: AppLanguage = AppLanguage.EN,
    localMediaQueue: List<LocalMediaEntry> = emptyList(),
    favoriteCompetitions: Set<CompetitionCategory> = emptySet(),
    favoriteTeams: Set<String> = emptySet(),
    onSaveCustomProfile: (
        displayName: String,
        handle: String,
        bio: String,
        avatarUri: String?,
        discoverable: Boolean,
        favoriteCompetitions: List<String>
    ) -> Unit = { _, _, _, _, _, _ -> },
    onSearchUsers: (String) -> Unit = {},
    onOpenPublicUser: (String) -> Unit = {},
    onDismissPublicUser: () -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onLanguageChange: (AppLanguage) -> Unit = {},
    onImportLocalMedia: (List<Uri>) -> Unit = {},
    onPlayLocalMedia: (LocalMediaEntry) -> Unit = {},
    onRemoveLocalMedia: (String) -> Unit = {},
    onToggleFavoriteCompetition: (CompetitionCategory) -> Unit = {},
    onToggleFavoriteTeam: (String) -> Unit = {},
    onOpenTvRemote: (() -> Unit)? = null,
    onOpenPairPhoneQr: (() -> Unit)? = null,
    onOpenSignInQr: (() -> Unit)? = null,
    onOpenBluetoothAudio: (() -> Unit)? = null,
    businessState: com.example.beyond.business.BeyondBootstrapState = com.example.beyond.business.BeyondBootstrapState(),
    onOpenSubscription: ((initialTab: Int) -> Unit)? = null,
    onOpenNotificationSettings: (() -> Unit)? = null,
    onOpenAdminPanel: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    var selectedLibraryTab by rememberSaveable { mutableStateOf(ProfileLibraryTab.FAVORITES) }
    var userSearchQuery by rememberSaveable { mutableStateOf("") }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showCopyrightDialog by remember { mutableStateOf(false) }

    val ownProfile = (ownProfileState as? SocialUiState.Success)?.data
    val ownLibrary = (ownLibraryState as? SocialUiState.Success)?.data.orEmpty()

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportLocalMedia(uris)
        }
    }

    BackHandler {
        if (selectedPublicUser != null) {
            onDismissPublicUser()
        } else {
            onBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("profile_screen")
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
                    .testTag("profile_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = strings.backLabel,
                    tint = colorScheme.onBackground,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = strings.profileTitle,
                color = colorScheme.onBackground,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (currentUser != null) {
                IconButton(
                    onClick = { showEditProfileDialog = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("profile_edit_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = strings.editProfile,
                        tint = colorScheme.tertiary
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("profile_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Account / Custom Social Profile Card
            item(key = "profile_account_card") {
                if (currentUser != null) {
                    val displayName = ownProfile?.displayName?.takeIf { it.isNotBlank() }
                        ?: currentUser.displayName
                        ?: strings.memberFallbackName
                    val handleLabel = ownProfile?.handle?.takeIf { it.isNotBlank() }?.let { "@$it" }
                        ?: currentUser.email
                        ?: strings.signInWithGoogle
                    val avatarModel = ownProfile?.avatarUri?.takeIf { it.isNotBlank() }
                        ?: currentUser.photoUrl?.toString()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.surfaceVariant)
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProfileAvatarCircle(
                                name = displayName,
                                imageModel = avatarModel,
                                sizeDp = 60
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    color = colorScheme.onSurface,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = handleLabel,
                                    color = colorScheme.tertiary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val bio = ownProfile?.bio?.takeIf { it.isNotBlank() }
                                if (bio != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = bio,
                                        color = colorScheme.onSurfaceVariant,
                                        fontSize = 12.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            TextButton(
                                onClick = onSignOutClick,
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Text(strings.signOut, color = Color(0xFFFF453A), fontSize = 13.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { showEditProfileDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .testTag("edit_profile_cta"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.editProfile, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.surfaceVariant)
                            .padding(16.dp)
                    ) {
                        Text(
                            text = strings.signInWithGoogle,
                            color = colorScheme.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.signInSubtitle,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onSignInClick,
                            enabled = !isSigningIn,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF1F1F1F),
                                disabledContainerColor = Color.White.copy(alpha = 0.72f),
                                disabledContentColor = Color(0xFF1F1F1F).copy(alpha = 0.6f)
                            ),
                            border = BorderStroke(1.dp, Color(0xFFDADCE0)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sign_in_with_google_button")
                        ) {
                            if (isSigningIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF4285F4)
                                )
                            } else {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_google_logo),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .testTag("google_sign_in_logo")
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = strings.signInWithGoogle,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp
                            )
                        }

                        if (onOpenSignInQr != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onOpenSignInQr,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("tv_auth_qr_button")
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.signInPhoneQrAction,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }

            // 1a. Prominent Owner / Admin Control Centre button (strictly visible ONLY to verified admins/owners)
            val isSignedInOwner = com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(currentUser?.email) ||
                com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(businessState.userEmail)
            val showAdminButton = (businessState.adminAccess.isAdmin || isSignedInOwner) && onOpenAdminPanel != null
            if (showAdminButton) {
                item(key = "profile_admin_control_centre") {
                    val roleLabel = if (businessState.adminAccess.isAdmin) {
                        businessState.adminAccess.roleName
                    } else {
                        strings.ownerRoleLabel
                    }
                    val adminSubtitle = when {
                        businessState.adminAccess.isAdmin -> strings.adminDashboardSub
                        !businessState.lastError.isNullOrBlank() -> businessState.lastError.orEmpty()
                        else -> strings.adminDashboardSub
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF231D0F), Color(0xFF151822))
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = Color(0xFFFBBF24).copy(alpha = 0.55f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onOpenAdminPanel?.invoke() }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("profile_admin_panel_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFFBBF24).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = strings.controlCentreTitle,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = strings.controlCentreTitle,
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFFFBBF24))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = roleLabel,
                                        color = Color.Black,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            Text(
                                text = adminSubtitle,
                                color = Color(0xFFD1D5DB),
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24)
                        )
                    }
                }
            }

            // 1b. Beyond Premium, Bankily, Codes, Referrals & Notifications
            if (onOpenSubscription != null || onOpenNotificationSettings != null) {
                item(key = "profile_business_and_membership") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.surfaceVariant)
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("profile_membership_card"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isPrem = businessState.entitlements.effectiveIsPremium()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.WorkspacePremium,
                                    contentDescription = null,
                                    tint = if (isPrem) Color(0xFF4ADE80) else colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isPrem) strings.beyondPremiumActive else strings.beyondMembershipTitle,
                                    color = if (isPrem) Color(0xFF4ADE80) else colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                            }
                            if (isPrem) {
                                Text(
                                    text = String.format(Locale.getDefault(), strings.daysCountFormat, businessState.entitlements.daysRemaining),
                                    color = Color(0xFF4ADE80),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (onOpenSubscription != null) {
                            ProfileActionRow(
                                icon = Icons.Rounded.WorkspacePremium,
                                title = if (isPrem) strings.manageBillingTitle else strings.upgradeToPremiumTitle,
                                subtitle = if (isPrem) {
                                    "${strings.localizedPlanTitle(businessState.entitlements.activePlanKey ?: "1_month", strings.beyondPremiumActive)} · ${strings.detectedRegionLabel}: ${businessState.effectiveCountryCode()}"
                                } else {
                                    strings.upgradeToPremiumSub
                                },
                                onClick = { onOpenSubscription(0) },
                                modifier = Modifier.testTag("profile_subscription_button")
                            )
                            ProfileActionRow(
                                icon = Icons.Rounded.Key,
                                title = strings.redeemSingleUseCodeTitle,
                                subtitle = strings.redeemSingleUseCodeSub,
                                onClick = { onOpenSubscription(1) },
                                modifier = Modifier.testTag("profile_redeem_code_button")
                            )
                            if (businessState.globalConfig.referralsEnabled && isPrem) {
                                ProfileActionRow(
                                    icon = Icons.Rounded.CardGiftcard,
                                    title = strings.inviteFriendsGiftTitle,
                                    subtitle = if (businessState.myReferralCode.isNotBlank()) {
                                        "${businessState.myReferralCode} · ${strings.inviteFriendsGiftSub}"
                                    } else {
                                        strings.inviteFriendsGiftSub
                                    },
                                    onClick = { onOpenSubscription(2) },
                                    modifier = Modifier.testTag("profile_referrals_button")
                                )
                            }
                        }

                        if (onOpenNotificationSettings != null) {
                            ProfileActionRow(
                                icon = Icons.Rounded.NotificationsActive,
                                title = strings.notificationsAlertsTitle,
                                subtitle = if (businessState.notificationPreferences.pushEnabled) {
                                    "${businessState.notificationPreferences.reminderMinutesBefore}m · ${strings.matchKickoffRemindersTitle}"
                                } else {
                                    strings.notificationsAlertsTitle
                                },
                                onClick = onOpenNotificationSettings,
                                modifier = Modifier.testTag("profile_notifications_button")
                            )
                        }
                    }
                }
            }

            // 1b. TV Remote (Phone) & AirPods / Bluetooth Audio (TV & Mobile)
            if (onOpenTvRemote != null || onOpenBluetoothAudio != null || onOpenPairPhoneQr != null) {
                item(key = "profile_tv_remote_and_audio") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.surface)
                            .border(1.dp, colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        SectionLabel(text = strings.tvRemoteAudioSection)
                        Spacer(modifier = Modifier.height(6.dp))

                        if (onOpenTvRemote != null) {
                            ProfileActionRow(
                                icon = Icons.Default.SettingsRemote,
                                title = strings.tvRemoteTitle,
                                subtitle = strings.tvRemoteSub,
                                onClick = {
                                    onBack()
                                    onOpenTvRemote()
                                },
                                modifier = Modifier.testTag("profile_tv_remote_button")
                            )
                        }

                        if (onOpenBluetoothAudio != null) {
                            ProfileActionRow(
                                icon = Icons.Default.Headphones,
                                title = strings.bluetoothAudioTitle,
                                subtitle = strings.bluetoothAudioSub,
                                onClick = onOpenBluetoothAudio,
                                modifier = Modifier.testTag("profile_bluetooth_audio_button")
                            )
                        }

                        if (onOpenPairPhoneQr != null) {
                            ProfileActionRow(
                                icon = Icons.Default.QrCode2,
                                title = strings.pairPhoneQrTitle,
                                subtitle = strings.pairPhoneQrSub,
                                onClick = onOpenPairPhoneQr,
                                modifier = Modifier.testTag("profile_pair_phone_button")
                            )
                        }
                    }
                }
            }

            // 2. Community Profile Search
            item(key = "profile_community_search") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionLabel(text = strings.searchUsersHint.uppercase())
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = userSearchQuery,
                        onValueChange = { next ->
                            userSearchQuery = next
                            if (next.trim().length >= 2) {
                                onSearchUsers(next.trim())
                            }
                        },
                        placeholder = { Text(strings.searchUsersHint, fontSize = 13.5.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.PersonSearch, contentDescription = null)
                        },
                        trailingIcon = {
                            if (userSearchQuery.isNotBlank()) {
                                IconButton(onClick = { userSearchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_user_search_field")
                    )

                    if (userSearchQuery.trim().length >= 2) {
                        Spacer(modifier = Modifier.height(8.dp))
                        when (userSearchResults) {
                            is SocialUiState.Loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(strings.searchingUsersMsg, color = colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                }
                            }
                            is SocialUiState.Error -> {
                                Text(
                                    text = userSearchResults.message,
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                            is SocialUiState.Success -> {
                                val results = userSearchResults.data
                                if (results.isEmpty()) {
                                    Text(
                                        text = strings.noUsersFoundMsg,
                                        color = colorScheme.onSurfaceVariant,
                                        fontSize = 12.5.sp,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        results.take(8).forEach { person ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(colorScheme.surfaceVariant)
                                                    .clickable { onOpenPublicUser(person.userId) }
                                                    .padding(12.dp)
                                                    .testTag("public_user_result_${person.userId}"),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                ProfileAvatarCircle(
                                                    name = person.displayName,
                                                    imageModel = person.avatarUri,
                                                    sizeDp = 40
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = person.displayName,
                                                        color = colorScheme.onSurface,
                                                        fontSize = 14.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = "@${person.handle}",
                                                        color = colorScheme.tertiary,
                                                        fontSize = 12.sp
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                                    contentDescription = "Open profile",
                                                    tint = colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            SocialUiState.Idle -> Unit
                        }
                    }
                }
            }

            // 3. Personal Profile Library (Favorites, Movies, Shows, Anime, Anticipation, Ratings, Tournaments)
            item(key = "profile_library_tabs") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionLabel(text = strings.profileCollectionsTitle)
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("profile_library_tab_row")
                    ) {
                        val tabs = listOf(
                            ProfileLibraryTab.FAVORITES to strings.tabFavorites,
                            ProfileLibraryTab.MOVIES to strings.tabMovies,
                            ProfileLibraryTab.SHOWS to strings.tabShows,
                            ProfileLibraryTab.ANIME to strings.tabAnime,
                            ProfileLibraryTab.ANTICIPATION to strings.tabAnticipation,
                            ProfileLibraryTab.RATINGS to strings.tabRatings,
                            ProfileLibraryTab.TOURNAMENTS to strings.tabTournaments
                        )
                        items(tabs, key = { it.first.name }) { (tab, label) ->
                            val selected = selectedLibraryTab == tab
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (selected) colorScheme.primary else colorScheme.surfaceVariant)
                                    .clickable { selectedLibraryTab = tab }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                    .testTag("profile_lib_tab_${tab.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (selectedLibraryTab == ProfileLibraryTab.TOURNAMENTS) {
                        val tournamentOptions = CompetitionCategory.entries.filter {
                            it != CompetitionCategory.ALL && it != CompetitionCategory.OTHER
                        }
                        var customTeamInput by rememberSaveable { mutableStateOf("") }
                        val presetClubs = remember {
                            listOf(
                                "Real Madrid",
                                "Barcelona",
                                "Manchester City",
                                "Arsenal",
                                "Liverpool",
                                "Manchester United",
                                "Chelsea",
                                "Al Hilal",
                                "Al Nassr",
                                "Al Ittihad",
                                "Bayern Munich",
                                "Inter Milan",
                                "PSG",
                                "Ajax"
                            )
                        }
                        val allTeamChips = remember(favoriteTeams) {
                            (favoriteTeams.toList() + presetClubs)
                                .distinctBy { it.trim().lowercase(Locale.US) }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = strings.starredLeaguesTitle,
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                tournamentOptions.forEach { comp ->
                                    val starred = favoriteCompetitions.contains(comp)
                                    Row(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (starred) colorScheme.primary else colorScheme.surfaceVariant)
                                            .clickable { onToggleFavoriteCompetition(comp) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("star_league_${comp.name.lowercase(Locale.US)}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = if (starred) Color(0xFFFFD60A) else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = strings.localizedCompetition(comp.shortName),
                                            color = if (starred) colorScheme.onPrimary else colorScheme.onSurface,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            Text(
                                text = strings.starredTeamsTitle,
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customTeamInput,
                                    onValueChange = { customTeamInput = it },
                                    placeholder = { Text(strings.addTeamStarHint, fontSize = 12.5.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("star_team_input")
                                )
                                Button(
                                    onClick = {
                                        val clean = customTeamInput.trim()
                                        if (clean.isNotBlank()) {
                                            if (favoriteTeams.none { it.equals(clean, ignoreCase = true) }) {
                                                onToggleFavoriteTeam(clean)
                                            }
                                            customTeamInput = ""
                                        }
                                    },
                                    enabled = customTeamInput.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(50.dp)
                                        .testTag("star_team_add_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = strings.addTeamStarHint,
                                        tint = Color(0xFFFFD60A),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (favoriteTeams.isEmpty()) {
                                Text(
                                    text = strings.noStarredTeamsHint,
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                allTeamChips.forEach { team ->
                                    val starred = favoriteTeams.any { it.equals(team, ignoreCase = true) }
                                    Row(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (starred) colorScheme.primary else colorScheme.surfaceVariant)
                                            .clickable { onToggleFavoriteTeam(team) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("star_team_chip_${team.lowercase(Locale.US).replace(" ", "_")}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = if (starred) Color(0xFFFFD60A) else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = team,
                                            color = if (starred) colorScheme.onPrimary else colorScheme.onSurface,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val filteredItems = remember(ownLibrary, bookmarks, selectedLibraryTab) {
                            when (selectedLibraryTab) {
                                ProfileLibraryTab.FAVORITES -> {
                                    val cloudFavs = ownLibrary.filter { it.favorite }.map { it.toMediaItem() }
                                    (cloudFavs + bookmarks).distinctBy { it.id }
                                }
                                ProfileLibraryTab.MOVIES -> {
                                    val cloudMovies = ownLibrary.filter { it.resolvedMediaType() == MediaType.MOVIE && (it.favorite || it.watchlist || it.rating != null) }.map { it.toMediaItem() }
                                    val localMovies = bookmarks.filter { it.type == MediaType.MOVIE }
                                    (cloudMovies + localMovies).distinctBy { it.id }
                                }
                                ProfileLibraryTab.SHOWS -> {
                                    val cloudShows = ownLibrary.filter { it.resolvedMediaType() == MediaType.TV_SHOW && (it.favorite || it.watchlist || it.rating != null) }.map { it.toMediaItem() }
                                    val localShows = bookmarks.filter { it.type == MediaType.TV_SHOW }
                                    (cloudShows + localShows).distinctBy { it.id }
                                }
                                ProfileLibraryTab.ANIME -> {
                                    val cloudAnime = ownLibrary.filter { it.resolvedMediaType() == MediaType.ANIME }.map { it.toMediaItem() }
                                    val localAnime = bookmarks.filter { it.type == MediaType.ANIME }
                                    (cloudAnime + localAnime).distinctBy { it.id }
                                }
                                ProfileLibraryTab.ANTICIPATION -> {
                                    ownLibrary.filter { it.anticipated }.map { it.toMediaItem() }
                                }
                                ProfileLibraryTab.RATINGS -> emptyList()
                                ProfileLibraryTab.TOURNAMENTS -> emptyList()
                            }
                        }

                        if (selectedLibraryTab == ProfileLibraryTab.RATINGS) {
                            val reviewedDocs = ownLibrary.filter { it.rating != null || !it.comment.isNullOrBlank() }
                            if (reviewedDocs.isEmpty()) {
                                Text(
                                    text = String.format(Locale.getDefault(), strings.libraryEmptyFormat, strings.tabRatings),
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    reviewedDocs.forEach { doc ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(colorScheme.surfaceVariant)
                                                .clickable { onBookmarkClick(doc.toMediaItem()) }
                                                .padding(12.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = doc.title,
                                                    color = colorScheme.onSurface,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (doc.rating != null) {
                                                    Icon(
                                                        imageVector = Icons.Default.Star,
                                                        contentDescription = null,
                                                        tint = Color(0xFFFFD60A),
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = String.format(Locale.US, "%.1f/10", doc.rating),
                                                        color = colorScheme.onSurface,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            doc.comment?.takeIf { it.isNotBlank() }?.let { comment ->
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = comment,
                                                    color = colorScheme.onSurfaceVariant,
                                                    fontSize = 12.5.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (filteredItems.isEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colorScheme.surfaceVariant)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                val emptyTabLabel = when (selectedLibraryTab) {
                                    ProfileLibraryTab.FAVORITES -> strings.tabFavorites
                                    ProfileLibraryTab.MOVIES -> strings.tabMovies
                                    ProfileLibraryTab.SHOWS -> strings.tabShows
                                    ProfileLibraryTab.ANIME -> strings.tabAnime
                                    ProfileLibraryTab.ANTICIPATION -> strings.tabAnticipation
                                    ProfileLibraryTab.RATINGS -> strings.tabRatings
                                    ProfileLibraryTab.TOURNAMENTS -> strings.tabTournaments
                                }
                                Text(
                                    text = String.format(Locale.getDefault(), strings.libraryEmptyFormat, emptyTabLabel),
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp
                                )
                            }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(filteredItems, key = { it.id }) { media ->
                                    Column(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .clickable { onBookmarkClick(media) }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(96.dp)
                                                .height(140.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(colorScheme.surfaceVariant)
                                        ) {
                                            if (!media.posterUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = media.posterUrl,
                                                    contentDescription = media.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = media.title,
                                            color = colorScheme.onSurface,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Appearance & Language (Light / Dark / System + EN / AR RTL / FR)
            item(key = "profile_appearance_language") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colorScheme.surfaceVariant)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = null,
                            tint = colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.appearanceTitle,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.DARK to strings.themeDark,
                            ThemeMode.LIGHT to strings.themeLight,
                            ThemeMode.SYSTEM to strings.themeSystem
                        ).forEach { (mode, label) ->
                            val selected = themeMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colorScheme.primary else colorScheme.surface)
                                    .clickable { onThemeModeChange(mode) }
                                    .testTag("theme_mode_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outline)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.languageTitle,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = appLanguage == lang
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colorScheme.primary else colorScheme.surface)
                                    .clickable { onLanguageChange(lang) }
                                    .testTag("language_option_${lang.code}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lang.nativeLabel,
                                    color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // 5. Device Media Player (Zero-permission OpenMultipleDocuments)
            item(key = "profile_device_media") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionLabel(text = strings.deviceMediaTitle)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { mediaPickerLauncher.launch(arrayOf("video/*", "audio/*")) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = colorScheme.onSurface
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("profile_import_local_media_button")
                    ) {
                        Icon(Icons.Default.VideoFile, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.importDeviceMedia, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    }

                    if (localMediaQueue.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            localMediaQueue.forEach { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colorScheme.surfaceVariant)
                                        .clickable { onPlayLocalMedia(entry) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (entry.isAudio) Icons.Default.AudioFile else Icons.Default.VideoFile,
                                        contentDescription = null,
                                        tint = colorScheme.tertiary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = entry.title,
                                        color = colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onPlayLocalMedia(entry) }) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = colorScheme.onSurface)
                                    }
                                    IconButton(onClick = { onRemoveLocalMedia(entry.id) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Home Screen Widgets (12 Interactive Widgets Gallery)
            item(key = "profile_widgets_and_addons") {
                data class WidgetSpec(
                    val id: String,
                    val sizeBadge: String,
                    val title: String,
                    val subtitle: String,
                    val providerClass: Class<*>,
                    val accentColor: Color
                )

                val widgetSpecs = listOf(
                    WidgetSpec(
                        id = "beyond_home",
                        sizeBadge = "4×2",
                        title = strings.addBeyondHomeWidget,
                        subtitle = strings.homeWidgetSub,
                        providerClass = BeyondAppWidgetProvider::class.java,
                        accentColor = colorScheme.primary
                    ),
                    WidgetSpec(
                        id = "featured_movie",
                        sizeBadge = "4×2",
                        title = strings.addFeaturedMovieWidget,
                        subtitle = strings.featuredMovieWidgetSub,
                        providerClass = com.example.widget.BeyondMovieWidgetProvider::class.java,
                        accentColor = colorScheme.tertiary
                    ),
                    WidgetSpec(
                        id = "kickoff_tracker",
                        sizeBadge = "4×2",
                        title = stringResource(R.string.widget_kickoff_tracker_label),
                        subtitle = stringResource(R.string.widget_kickoff_tracker_desc),
                        providerClass = com.example.widget.BeyondKickoffTrackerWidgetProvider::class.java,
                        accentColor = Color(0xFF10B981)
                    ),
                    WidgetSpec(
                        id = "live_score_h2h",
                        sizeBadge = "4×2",
                        title = stringResource(R.string.widget_live_h2h_label),
                        subtitle = stringResource(R.string.widget_live_h2h_desc),
                        providerClass = com.example.widget.BeyondLiveScoreH2hWidgetProvider::class.java,
                        accentColor = Color(0xFF22C55E)
                    ),
                    WidgetSpec(
                        id = "glass_match",
                        sizeBadge = "4×2",
                        title = stringResource(R.string.widget_glass_match_label),
                        subtitle = stringResource(R.string.widget_glass_match_desc),
                        providerClass = com.example.widget.BeyondGlassMatchWidgetProvider::class.java,
                        accentColor = Color(0xFF38BDF8)
                    ),
                    WidgetSpec(
                        id = "watch_streak",
                        sizeBadge = "4×2",
                        title = stringResource(R.string.widget_watch_streak_label),
                        subtitle = stringResource(R.string.widget_watch_streak_desc),
                        providerClass = com.example.widget.BeyondWatchStreakWidgetProvider::class.java,
                        accentColor = Color(0xFFF59E0B)
                    ),
                    WidgetSpec(
                        id = "continue_watching",
                        sizeBadge = "4×2",
                        title = stringResource(R.string.widget_continue_watching_label),
                        subtitle = stringResource(R.string.widget_continue_watching_desc),
                        providerClass = com.example.widget.BeyondContinueWatchingWidgetProvider::class.java,
                        accentColor = Color(0xFFEC4899)
                    ),
                    WidgetSpec(
                        id = "starred_feed",
                        sizeBadge = "4×4",
                        title = stringResource(R.string.widget_starred_feed_label),
                        subtitle = stringResource(R.string.widget_starred_feed_desc),
                        providerClass = com.example.widget.BeyondStarredFeedWidgetProvider::class.java,
                        accentColor = Color(0xFF14B8A6)
                    ),
                    WidgetSpec(
                        id = "oled_micro",
                        sizeBadge = "2×1",
                        title = stringResource(R.string.widget_oled_micro_label),
                        subtitle = stringResource(R.string.widget_oled_micro_desc),
                        providerClass = com.example.widget.BeyondOledMicroWidgetProvider::class.java,
                        accentColor = Color(0xFFEF4444)
                    ),
                    WidgetSpec(
                        id = "square_now_playing",
                        sizeBadge = "2×2",
                        title = stringResource(R.string.widget_square_now_playing_label),
                        subtitle = stringResource(R.string.widget_square_now_playing_desc),
                        providerClass = com.example.widget.BeyondSquareNowPlayingWidgetProvider::class.java,
                        accentColor = Color(0xFF8B5CF6)
                    ),
                    WidgetSpec(
                        id = "square_membership",
                        sizeBadge = "2×2",
                        title = stringResource(R.string.widget_square_membership_label),
                        subtitle = stringResource(R.string.widget_square_membership_desc),
                        providerClass = com.example.widget.BeyondSquareMembershipWidgetProvider::class.java,
                        accentColor = Color(0xFFFBBF24)
                    ),
                    WidgetSpec(
                        id = "glass_search",
                        sizeBadge = "4×1",
                        title = stringResource(R.string.widget_glass_search_label),
                        subtitle = stringResource(R.string.widget_glass_search_desc),
                        providerClass = com.example.widget.BeyondGlassSearchWidgetProvider::class.java,
                        accentColor = Color(0xFF60A5FA)
                    )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("widgets_gallery_section")
                ) {
                    SectionLabel(text = strings.homeWidgetsTitle)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = strings.widgetsGallerySub,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("widgets_gallery_row"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(widgetSpecs, key = { it.id }) { spec ->
                            Column(
                                modifier = Modifier
                                    .width(214.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colorScheme.surfaceVariant)
                                    .border(
                                        width = 1.dp,
                                        color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(spec.accentColor.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Widgets,
                                            contentDescription = null,
                                            tint = spec.accentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colorScheme.surface)
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = spec.sizeBadge,
                                            color = spec.accentColor,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = spec.title,
                                    color = colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = spec.subtitle,
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.height(34.dp)
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                OutlinedButton(
                                    onClick = {
                                        val manager = AppWidgetManager.getInstance(context)
                                        val provider = ComponentName(context, spec.providerClass)
                                        val pinned = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported) {
                                            runCatching { manager.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
                                        } else {
                                            false
                                        }
                                        if (!pinned) {
                                            Toast.makeText(
                                                context,
                                                String.format(
                                                    Locale.getDefault(),
                                                    strings.widgetPinnedFallbackFormat,
                                                    spec.title
                                                ),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("pin_widget_${spec.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, spec.accentColor.copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = strings.pinAction,
                                        color = colorScheme.onSurface,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Legal Policies & Contact Details
            item(key = "profile_legal_and_contact") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionLabel(text = strings.contactTitle)
                    Spacer(modifier = Modifier.height(8.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colorScheme.surfaceVariant)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = strings.contactWhatsApp,
                            color = colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("contact_whatsapp")
                        )
                        Text(
                            text = strings.contactSnapchat,
                            color = colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("contact_snapchat")
                        )
                        Text(
                            text = strings.contactInstagram,
                            color = colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("contact_instagram")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    ProfileActionRow(
                        icon = Icons.Default.PrivacyTip,
                        title = strings.privacyPolicy,
                        subtitle = strings.privacyPolicySub,
                        onClick = { showPrivacyDialog = true },
                        modifier = Modifier.testTag("profile_privacy_policy_button")
                    )

                    ProfileActionRow(
                        icon = Icons.Default.Gavel,
                        title = strings.copyrightPolicy,
                        subtitle = strings.copyrightPolicySub,
                        onClick = { showCopyrightDialog = true },
                        modifier = Modifier.testTag("profile_copyright_policy_button")
                    )
                }
            }

            // 8. Required Footer Credit
            item(key = "profile_footer_credit") {
                Text(
                    text = strings.footerCredit,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .testTag("profile_footer_credit")
                )
            }
        }
    }

    if (showEditProfileDialog && currentUser != null) {
        EditProfileDialog(
            initialDisplayName = ownProfile?.displayName ?: currentUser.displayName.orEmpty(),
            initialHandle = ownProfile?.handle ?: "",
            initialBio = ownProfile?.bio.orEmpty(),
            initialAvatarUri = ownProfile?.avatarUri ?: currentUser.photoUrl?.toString(),
            initialDiscoverable = ownProfile?.discoverable ?: true,
            favoriteCompetitions = favoriteCompetitions.map { it.name },
            onDismiss = { showEditProfileDialog = false },
            onSave = { name, handle, bio, avatar, discoverable, comps ->
                onSaveCustomProfile(name, handle, bio, avatar, discoverable, comps)
                showEditProfileDialog = false
            }
        )
    }

    val publicUserState = selectedPublicUser
    if (publicUserState != null) {
        ModalBottomSheet(
            onDismissRequest = onDismissPublicUser,
            containerColor = colorScheme.surface
        ) {
            when (publicUserState) {
                is SocialUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is SocialUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(publicUserState.message, color = colorScheme.onSurface)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onDismissPublicUser) { Text(strings.closeAction) }
                    }
                }
                is SocialUiState.Success -> {
                    PublicUserProfileSheetContent(
                        bundle = publicUserState.data,
                        onOpenMedia = { doc ->
                            onDismissPublicUser()
                            onBookmarkClick(doc.toMediaItem())
                        }
                    )
                }
                SocialUiState.Idle -> Unit
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text(strings.privacyPolicy, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    strings.privacyPolicyDialogBody,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text(strings.closeAction) }
            }
        )
    }

    if (showCopyrightDialog) {
        AlertDialog(
            onDismissRequest = { showCopyrightDialog = false },
            title = { Text(strings.copyrightPolicy, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    strings.copyrightPolicyDialogBody,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showCopyrightDialog = false }) { Text(strings.closeAction) }
            }
        )
    }
}

@Composable
private fun PublicUserProfileSheetContent(
    bundle: UserPublicBundle,
    onOpenMedia: (PublicLibraryItemDoc) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    val favs = bundle.library.filter { it.favorite }
    val movies = bundle.library.filter { it.resolvedMediaType() == MediaType.MOVIE && (it.watchlist || it.favorite) }
    val shows = bundle.library.filter { it.resolvedMediaType() == MediaType.TV_SHOW && (it.watchlist || it.favorite) }
    val anime = bundle.library.filter { it.resolvedMediaType() == MediaType.ANIME }
    val anticipated = bundle.library.filter { it.anticipated }
    val reviews = bundle.library.filter { it.rating != null || !it.comment.isNullOrBlank() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("public_user_profile_sheet"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatarCircle(
                name = bundle.profile.displayName,
                imageModel = bundle.profile.avatarUri,
                sizeDp = 56
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(bundle.profile.displayName, color = colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("@${bundle.profile.handle}", color = colorScheme.tertiary, fontSize = 13.sp)
                bundle.profile.bio?.takeIf { it.isNotBlank() }?.let { bio ->
                    Text(bio, color = colorScheme.onSurfaceVariant, fontSize = 12.5.sp)
                }
            }
        }

        PublicLibraryHorizontalSection(strings.tabFavorites, favs, onOpenMedia)
        PublicLibraryHorizontalSection(strings.tabMovies, movies, onOpenMedia)
        PublicLibraryHorizontalSection(strings.tabShows, shows, onOpenMedia)
        PublicLibraryHorizontalSection(strings.tabAnime, anime, onOpenMedia)
        PublicLibraryHorizontalSection(strings.tabAnticipation, anticipated, onOpenMedia)

        if (reviews.isNotEmpty()) {
            SectionLabel(text = strings.tabRatings.uppercase())
            reviews.forEach { doc ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colorScheme.surfaceVariant)
                        .clickable { onOpenMedia(doc) }
                        .padding(10.dp)
                ) {
                    Text(
                        text = "${doc.title} ${doc.rating?.let { "· ★ ${String.format(Locale.US, "%.1f/10", it)}" }.orEmpty()}",
                        color = colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    doc.comment?.takeIf { it.isNotBlank() }?.let { comment ->
                        Text(comment, color = colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
        }

        if (bundle.profile.favoriteCompetitions.isNotEmpty()) {
            SectionLabel(text = strings.tabTournaments.uppercase())
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    items = bundle.profile.favoriteCompetitions.distinct(),
                    key = { comp -> "fav_comp_$comp" }
                ) { comp ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colorScheme.surfaceVariant)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(comp, color = colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun PublicLibraryHorizontalSection(
    title: String,
    items: List<PublicLibraryItemDoc>,
    onOpenMedia: (PublicLibraryItemDoc) -> Unit
) {
    if (items.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(text = "${title.uppercase()} (${items.size})")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { "${title}_${it.docId}" }) { doc ->
                Column(
                    modifier = Modifier
                        .width(88.dp)
                        .clickable { onOpenMedia(doc) }
                ) {
                    Box(
                        modifier = Modifier
                            .width(88.dp)
                            .height(126.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colorScheme.surfaceVariant)
                    ) {
                        if (!doc.posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = doc.posterUrl,
                                contentDescription = doc.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = doc.title,
                        color = colorScheme.onSurface,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EditProfileDialog(
    initialDisplayName: String,
    initialHandle: String,
    initialBio: String,
    initialAvatarUri: String?,
    initialDiscoverable: Boolean,
    favoriteCompetitions: List<String>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String?, Boolean, List<String>) -> Unit
) {
    val strings = LocalAppStrings.current
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var handle by remember { mutableStateOf(initialHandle) }
    var bio by remember { mutableStateOf(initialBio) }
    var avatarUri by remember { mutableStateOf(initialAvatarUri) }
    var discoverable by remember { mutableStateOf(initialDiscoverable) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            avatarUri = uri.toString()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.editProfileDialogTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ProfileAvatarCircle(name = displayName.ifBlank { "B" }, imageModel = avatarUri, sizeDp = 52)
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    ) {
                        Text(strings.changePhotoAction)
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(strings.displayNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it.replace(" ", "").lowercase(Locale.US) },
                    label = { Text(strings.handleLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(180) },
                    label = { Text(strings.bioLabel) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.discoverableInSearchLabel, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(checked = discoverable, onCheckedChange = { discoverable = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        displayName.trim(),
                        handle.trim(),
                        bio.trim(),
                        avatarUri,
                        discoverable,
                        favoriteCompetitions
                    )
                }
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.saveAction)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancelAction) }
        }
    )
}

@Composable
private fun ProfileAvatarCircle(
    name: String,
    imageModel: String?,
    sizeDp: Int
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(colorScheme.surface)
            .border(1.dp, colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!imageModel.isNullOrBlank()) {
            AsyncImage(
                model = imageModel,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val initials = name.split(" ")
                .mapNotNull { it.firstOrNull()?.toString() }
                .take(2)
                .joinToString("")
                .ifBlank { "B" }
            Text(
                text = initials.uppercase(Locale.US),
                color = colorScheme.onSurface,
                fontSize = (sizeDp / 3).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp
    )
}

@Composable
private fun ProfileActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.onBackground,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
    }
}
