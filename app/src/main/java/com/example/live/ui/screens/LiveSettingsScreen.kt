package com.example.live.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VerifiedUser
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.FootballFreshnessInfo
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.models.LiveProvider
import com.example.live.data.models.ProviderType
import com.example.live.ui.components.AddManualChannelDialog
import com.example.live.ui.components.AddM3uUrlDialog
import com.example.live.ui.components.AddXtreamDialog
import com.example.live.ui.components.ChannelPickerMappingDialog
import com.example.live.ui.components.liveDialogTextFieldColors
import com.example.ui.theme.BlackBackground
import com.example.ui.theme.ButtonDarkGray
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LiveSettingsScreen(
    providers: List<LiveProvider>,
    channels: List<LiveChannel>,
    mappings: List<ChannelMapping>,
    preferences: LivePlaybackPreferences,
    isBusy: Boolean,
    onAddM3uUrl: (name: String, url: String, userAgent: String?, referer: String?) -> Unit,
    onImportLocalM3u: (name: String, uri: Uri) -> Unit,
    onAddXtream: (name: String, serverUrl: String, username: String, password: String) -> Unit,
    onAddManualChannel: (name: String, streamUrl: String, logoUrl: String?, category: String, userAgent: String?, referer: String?) -> Unit,
    onRefreshProvider: (String) -> Unit,
    onSetProviderEnabled: (String, Boolean) -> Unit,
    onRenameProvider: (String, String) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onToggleFavorite: (LiveChannel) -> Unit,
    onSaveCompetitionMapping: (channelId: String, category: CompetitionCategory) -> Unit,
    onDeleteMapping: (String) -> Unit,
    onUpdatePreferences: (userAgent: String?, autoReconnect: Boolean?, enablePip: Boolean?, xtreamFormat: String?) -> Unit,
    onRefreshAll: () -> Unit,
    onClearCaches: () -> Unit,
    onRestorePublicIptv: () -> Unit = {},
    footballFreshnessInfo: FootballFreshnessInfo = FootballFreshnessInfo(),
    onSyncFootballDataNow: () -> Unit = {},
    onValidateStreamsNow: () -> Unit = {},
    onSyncEpgNow: () -> Unit = {},
    favoriteCompetitions: Set<CompetitionCategory> = emptySet(),
    onToggleFavoriteCompetition: (CompetitionCategory) -> Unit = {},
    repoDiagnostics: List<com.example.live.data.models.RepoSyncDiagnostic> = emptyList(),
    isSupabaseConnected: Boolean = false,
    onSearchChannels: (suspend (String) -> List<LiveChannel>)? = null,
    isAudioToPhoneEnabled: Boolean = false,
    muteTvWhenSendingAudioToPhone: Boolean = true,
    isRemoteConnectedToTv: Boolean = false,
    onToggleAudioToPhone: ((Boolean) -> Unit)? = null,
    onToggleMuteTvSpeakersForPhone: ((Boolean) -> Unit)? = null,
    onOpenBluetoothAudio: (() -> Unit)? = null,
    onOpenNotificationSettings: (() -> Unit)? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showM3uDialog by remember { mutableStateOf(false) }
    var showXtreamDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showUserAgentDialog by remember { mutableStateOf(false) }
    var showBeinNoticeDialog by remember { mutableStateOf(false) }
    var renameTargetProvider by remember { mutableStateOf<LiveProvider?>(null) }
    var mappingCategoryTarget by remember { mutableStateOf<CompetitionCategory?>(null) }
    var showCompetitionSelectDialog by remember { mutableStateOf(false) }
    val favoriteChannels = remember(channels) { channels.filter { it.isFavorite } }

    val localM3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileLabel = uri.lastPathSegment?.substringAfterLast("/")?.substringBeforeLast(".")
                ?: "Local M3U"
            onImportLocalM3u(fileLabel, uri)
        }
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BlackBackground)
            .statusBarsPadding()
            .testTag("live_settings_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("live_settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Live TV & Sports Settings",
                    color = TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isBusy) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(22.dp)
                )
            } else {
                IconButton(
                    onClick = onRefreshAll,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh All", tint = Color.White)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("live_settings_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 0: Audio, Bluetooth & Send Sound to Phone (prominent top access)
            item {
                SettingsSectionHeader("AUDIO, BLUETOOTH & PHONE SOUND")
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceCard)
                            .clickable {
                                onToggleAudioToPhone?.invoke(!isAudioToPhoneEnabled)
                            }
                            .padding(14.dp)
                            .testTag("settings_send_sound_to_phone_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF28282E)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Headphones,
                                        contentDescription = null,
                                        tint = if (isAudioToPhoneEnabled) Color(0xFF4ADE80) else Color.White,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Send Sound to Phone",
                                        color = TextPrimary,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isRemoteConnectedToTv) {
                                            "Stream TV audio over local Wi-Fi straight to your phone and connected AirPods."
                                        } else {
                                            "Stream Beyond TV sound over local Wi-Fi into your phone & Bluetooth buds."
                                        },
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Switch(
                                checked = isAudioToPhoneEnabled,
                                onCheckedChange = { checked -> onToggleAudioToPhone?.invoke(checked) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = Color.White,
                                    checkedBorderColor = Color.Transparent,
                                    uncheckedBorderColor = Color.Transparent
                                ),
                                modifier = Modifier.testTag("settings_send_sound_to_phone_switch")
                            )
                        }

                        if (isAudioToPhoneEnabled && onToggleMuteTvSpeakersForPhone != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF141418))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Mute TV Speakers While Streaming",
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Hear audio only on Phone / AirPods without TV speaker echo",
                                        color = TextSecondary,
                                        fontSize = 11.5.sp
                                    )
                                }
                                Switch(
                                    checked = muteTvWhenSendingAudioToPhone,
                                    onCheckedChange = { mute -> onToggleMuteTvSpeakersForPhone(mute) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.Black,
                                        checkedTrackColor = Color.White,
                                        checkedBorderColor = Color.Transparent,
                                        uncheckedBorderColor = Color.Transparent
                                    ),
                                    modifier = Modifier.testTag("settings_mute_tv_audio_switch")
                                )
                            }
                        }
                    }

                    if (onOpenBluetoothAudio != null) {
                        SettingsActionCard(
                            icon = Icons.Rounded.Bluetooth,
                            title = "All Bluetooth Devices & Clone AirPods",
                            subtitle = "Show every nearby Classic & BLE device, pair buds forcefully, try dual audio & protect voice remotes",
                            accentTint = Color.White,
                            onClick = onOpenBluetoothAudio,
                            testTag = "settings_bluetooth_audio_card"
                        )
                    }
                    if (onOpenNotificationSettings != null) {
                        SettingsActionCard(
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Automated Match & Release Alerts",
                            subtitle = "Kickoff reminders, morning schedule, lineups, highlights & quiet hours",
                            accentTint = Color.White,
                            onClick = onOpenNotificationSettings,
                            testTag = "settings_notifications_prefs_card"
                        )
                    }
                }
            }

            // Section 0b: Star Favorite Tournaments for Fixtures Feed
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_favorite_tournaments"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsSectionHeader("FAVORITE TOURNAMENTS")
                    Text(
                        text = if (favoriteCompetitions.isEmpty()) {
                            "Star your favorite leagues to boost their matches to the top of Fixtures."
                        } else {
                            "Boosting ${favoriteCompetitions.size} starred tournament${if (favoriteCompetitions.size == 1) "" else "s"} to the top of Fixtures."
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    CompetitionCategory.entries
                        .filter { it != CompetitionCategory.ALL && it != CompetitionCategory.OTHER }
                        .forEach { cat ->
                            val starred = favoriteCompetitions.contains(cat)
                            val popScale by animateFloatAsState(
                                targetValue = if (starred) 1.02f else 1f,
                                label = "star_comp_scale_${cat.name}"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = popScale
                                        scaleY = popScale
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (starred) Color(0xFF26262C) else SurfaceCard)
                                    .clickable { onToggleFavoriteCompetition(cat) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("star_tournament_${cat.name.lowercase()}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat.displayName,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = if (starred) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = cat.shortName,
                                        color = TextSecondary,
                                        fontSize = 11.5.sp
                                    )
                                }
                                Icon(
                                    imageVector = if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = if (starred) "Unstar ${cat.shortName}" else "Star ${cat.shortName}",
                                    tint = if (starred) Color.White else TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                }
            }

            // Section 1: Football Data Source
            item {
                SettingsSectionHeader("FOOTBALL DATA SOURCE")
                Spacer(modifier = Modifier.height(6.dp))
                val syncLabel = footballFreshnessInfo.lastSuccessfulSyncAt?.takeIf { it.isNotBlank() }
                    ?: "Not synced yet"
                val intlNote = if (footballFreshnessInfo.activeInternationalCompetitions == 0) {
                    " · 0 active international cups"
                } else {
                    " · ${footballFreshnessInfo.activeInternationalCompetitions} international"
                }
                val rateNote = footballFreshnessInfo.rateLimitRemaining?.let { rem ->
                    val max = footballFreshnessInfo.rateLimitLimit ?: 120
                    " · Rate limit $rem/$max"
                } ?: ""
                val subtitleText = buildString {
                    append("Fixtures, scores, lineups, and standings synced in background")
                    if (footballFreshnessInfo.activeClubCompetitions > 0 || footballFreshnessInfo.matchesCount > 0) {
                        append(" (${footballFreshnessInfo.activeClubCompetitions} club leagues · ${footballFreshnessInfo.matchesCount} matches$intlNote).")
                    } else {
                        append(".")
                    }
                    append("\nLast upstream sync: $syncLabel$rateNote. Tap to refresh now.")
                    footballFreshnessInfo.errorNote?.takeIf { it.isNotBlank() }?.let { err ->
                        append("\nNote: $err")
                    }
                }
                SettingsActionCard(
                    icon = Icons.Rounded.SportsSoccer,
                    title = "Football Fixtures Snapshot Sync",
                    subtitle = subtitleText,
                    accentTint = Color.White,
                    onClick = onSyncFootballDataNow,
                    testTag = "settings_football_source_card"
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceCard)
                        .padding(14.dp)
                        .testTag("settings_supabase_status_card"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Cloud Directory (Supabase)",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isSupabaseConnected) "CONNECTED" else "NOT SET",
                            color = if (isSupabaseConnected) Color(0xFF4ADE80) else Color(0xFFB4B4BC),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = if (isSupabaseConnected) {
                            "Hybrid cloud channel directory & cached match snapshots are active."
                        } else {
                            "Supabase integration is ready in code, but SUPABASE_URL and SUPABASE_ANON_KEY are not configured in this workspace's Secrets. Local channels and fixtures work directly without it."
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            // Section 2: Add IPTV Sources, Matching & Stream Health
            item {
                SettingsSectionHeader("IPTV SOURCES, MATCHING & STREAM HEALTH")
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsActionCard(
                        icon = Icons.Rounded.Link,
                        title = "Add M3U / M3U8 URL",
                        subtitle = "Load remote playlist with optional custom User-Agent & Referer",
                        onClick = { showM3uDialog = true },
                        testTag = "settings_add_m3u_url"
                    )
                    SettingsActionCard(
                        icon = Icons.Rounded.Description,
                        title = "Import Local M3U File",
                        subtitle = "Pick .m3u or .m3u8 playlist from device via system picker",
                        onClick = {
                            localM3uLauncher.launch(arrayOf("*/*"))
                        },
                        testTag = "settings_import_local_m3u"
                    )
                    SettingsActionCard(
                        icon = Icons.Rounded.Dns,
                        title = "Connect Xtream Codes",
                        subtitle = "Server URL, username & password encrypted on device",
                        onClick = { showXtreamDialog = true },
                        testTag = "settings_add_xtream"
                    )
                    SettingsActionCard(
                        icon = Icons.Rounded.LiveTv,
                        title = "Add Manual Channel Stream",
                        subtitle = "Single HLS, DASH, or MPEG-TS live stream URL",
                        onClick = { showManualDialog = true },
                        testTag = "settings_add_manual_channel"
                    )
                    SettingsActionCard(
                        icon = Icons.Rounded.VerifiedUser,
                        title = "Validate Sports Stream Health Now",
                        subtitle = "Probe HLS playlists & MPEG-TS segments and update channel latency badges",
                        accentTint = Color.White,
                        onClick = onValidateStreamsNow,
                        testTag = "settings_validate_streams_now"
                    )
                    SettingsActionCard(
                        icon = Icons.Rounded.CalendarMonth,
                        title = "Sync Broadcast Matcher Listings",
                        subtitle = "Refresh background XMLTV feeds for fixture-to-channel matching",
                        accentTint = Color.White,
                        onClick = onSyncEpgNow,
                        testTag = "settings_sync_epg_now"
                    )
                    SettingsActionCard(
                        icon = Icons.Rounded.Public,
                        title = "beIN & Arabic Sports Coverage Status",
                        subtitle = ArabicSportsCatalog.MAURITANIA_ELIGIBILITY_NOTE,
                        accentTint = Color.White,
                        onClick = { showBeinNoticeDialog = true },
                        testTag = "settings_official_bein_portal"
                    )
                    if (providers.none { it.type == ProviderType.PUBLIC_API }) {
                        SettingsActionCard(
                            icon = Icons.Rounded.Refresh,
                            title = "Enable Public Live TV Directory",
                            subtitle = "Restore free-to-air live sports & TV channels",
                            accentTint = Color.White,
                            onClick = onRestorePublicIptv,
                            testTag = "settings_restore_public_iptv"
                        )
                    }
                }
            }

            if (repoDiagnostics.isNotEmpty()) {
                item {
                    SettingsSectionHeader("CHANNEL DIRECTORY SYNC STATUS (${repoDiagnostics.size})")
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repoDiagnostics.forEachIndexed { idx, diag ->
                            val cleanLabel = sanitizeDirectoryLabel(diag.repoLabel, idx)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceCard)
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = cleanLabel,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = diag.status,
                                        color = if (diag.status == "OK") Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${diag.discoveredCount} total · ${diag.arabicCount} Arabic · ${diag.sportsCount} sports · ${diag.workingCount} verified",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                if (!diag.errorMessage.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = sanitizeDiagnosticError(diag.errorMessage),
                                        color = Color(0xFFB4B4BC),
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 3: Configured Providers
            item {
                SettingsSectionHeader("CONFIGURED SOURCES (${providers.size})")
            }

            if (providers.isEmpty()) {
                item {
                    Text(
                        text = "No IPTV playlists or manual channels configured yet.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            } else {
                items(providers.distinctBy { it.id }, key = { it.id }) { provider ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceCard)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { renameTargetProvider = provider }
                        ) {
                            Text(
                                text = provider.name,
                                color = TextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${provider.type.label} · ${provider.channelCount} channels (tap to rename)",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                            if (!provider.lastError.isNullOrBlank()) {
                                Text(
                                    text = provider.lastError,
                                    color = Color(0xFFB4B4BC),
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        IconButton(onClick = { onRefreshProvider(provider.id) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = Color.White)
                        }
                        Switch(
                            checked = provider.isEnabled,
                            onCheckedChange = { onSetProviderEnabled(provider.id, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Color.White,
                                checkedBorderColor = Color.Transparent,
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                        IconButton(onClick = { onDeleteProvider(provider.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = TextSecondary)
                        }
                    }
                }
            }

            // Section 3b: Favorite Channels Management
            if (favoriteChannels.isNotEmpty()) {
                item {
                    SettingsSectionHeader("FAVORITE CHANNELS (${favoriteChannels.size})")
                }
                items(favoriteChannels.distinctBy { it.id }, key = { "fav_set_${it.id}" }) { fav ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceCard)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(fav.name, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(fav.category, color = TextSecondary, fontSize = 11.5.sp)
                        }
                        IconButton(onClick = { onToggleFavorite(fav) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove Favorite", tint = TextSecondary)
                        }
                    }
                }
            }

            // Section 4: Competition-to-Channel Mappings
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsSectionHeader("BROADCAST CHANNEL MAPPINGS (${mappings.size})")
                    TextButton(onClick = { showCompetitionSelectDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Map League", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (mappings.isNotEmpty()) {
                items(mappings.distinctBy { it.id }, key = { it.id }) { mapping ->
                    val chName = channels.firstOrNull { it.id == mapping.channelId }?.name ?: mapping.channelId
                    val targetLabel = when {
                        !mapping.matchId.isNullOrBlank() -> "Match #${mapping.matchId}"
                        mapping.competitionCategory != null -> mapping.competitionCategory.displayName
                        !mapping.competitionName.isNullOrBlank() -> mapping.competitionName
                        else -> "Custom Rule"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceCard)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.SportsSoccer, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(chName, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("Bound to: $targetLabel", color = TextSecondary, fontSize = 11.5.sp)
                        }
                        IconButton(onClick = { onDeleteMapping(mapping.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove Mapping", tint = TextSecondary)
                        }
                    }
                }
            }

            // Section 5: Playback Preferences
            item {
                SettingsSectionHeader("PLAYBACK & NETWORK PREFERENCES")
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceCard)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Reconnect Streams", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Automatically retry dropped live broadcasts", color = TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = preferences.autoReconnect,
                            onCheckedChange = { onUpdatePreferences(null, it, null, null) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Color.White,
                                checkedBorderColor = Color.Transparent,
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Picture-in-Picture (PiP)", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Allow floating mini Live TV window", color = TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = preferences.enablePip,
                            onCheckedChange = { onUpdatePreferences(null, null, it, null) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Color.White,
                                checkedBorderColor = Color.Transparent,
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Xtream Live Format", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("m3u8", "ts").forEach { fmt ->
                                val active = preferences.xtreamStreamFormat.equals(fmt, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) Color.White else ButtonDarkGray)
                                        .clickable { onUpdatePreferences(null, null, null, fmt) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = fmt.uppercase(),
                                        color = if (active) Color.Black else TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF141418))
                            .clickable { showUserAgentDialog = true }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Default Stream User-Agent", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(preferences.defaultUserAgent, color = TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("Edit", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = onClearCaches,
                        colors = ButtonDefaults.buttonColors(containerColor = ButtonDarkGray, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Cached Match Schedules")
                    }
                }
            }
        }
    }

    if (showM3uDialog) {
        AddM3uUrlDialog(
            onDismiss = { showM3uDialog = false },
            onAdd = onAddM3uUrl
        )
    }

    if (showXtreamDialog) {
        AddXtreamDialog(
            onDismiss = { showXtreamDialog = false },
            onAdd = onAddXtream
        )
    }

    if (showManualDialog) {
        AddManualChannelDialog(
            onDismiss = { showManualDialog = false },
            onAdd = onAddManualChannel
        )
    }

    if (showUserAgentDialog) {
        var uaInput by remember { mutableStateOf(preferences.defaultUserAgent) }
        AlertDialog(
            onDismissRequest = { showUserAgentDialog = false },
            containerColor = DarkSurface,
            title = { Text("Default Live User-Agent", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = uaInput,
                    onValueChange = { uaInput = it },
                    label = { Text("User-Agent") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdatePreferences(uaInput, null, null, null)
                        showUserAgentDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUserAgentDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showCompetitionSelectDialog) {
        AlertDialog(
            onDismissRequest = { showCompetitionSelectDialog = false },
            containerColor = DarkSurface,
            title = { Text("Select Competition to Map", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompetitionCategory.entries.filter { it != CompetitionCategory.ALL && it != CompetitionCategory.OTHER }
                        .forEach { cat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceCard)
                                    .clickable {
                                        showCompetitionSelectDialog = false
                                        mappingCategoryTarget = cat
                                    }
                                    .padding(12.dp)
                            ) {
                                Text(cat.displayName, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCompetitionSelectDialog = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }

    val renameTarget = renameTargetProvider
    if (renameTarget != null) {
        var newName by remember(renameTarget.id) { mutableStateOf(renameTarget.name) }
        AlertDialog(
            onDismissRequest = { renameTargetProvider = null },
            containerColor = DarkSurface,
            title = { Text("Rename Source", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Source Name") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameProvider(renameTarget.id, newName)
                        renameTargetProvider = null
                    },
                    enabled = newName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetProvider = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    val catTarget = mappingCategoryTarget
    if (catTarget != null) {
        ChannelPickerMappingDialog(
            title = "Map Channel to ${catTarget.shortName}",
            channels = channels,
            onSelectChannel = { ch -> onSaveCompetitionMapping(ch.id, catTarget) },
            onDismiss = { mappingCategoryTarget = null },
            onSearchChannels = onSearchChannels
        )
    }

    if (showBeinNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showBeinNoticeDialog = false },
            containerColor = DarkSurface,
            title = { Text("beIN & Subscription Channels Notice", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Beyond plays only verified direct HLS/DASH/TS streams inside the app. Paid subscription feeds (such as beIN SPORTS 1–9, Starzplay, Thmanyah, or Alwan Sport) are never fabricated and appear as unavailable unless you supply an authorized playlist or Xtream source.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { showBeinNoticeDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                ) {
                    Text("Close", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = TextSecondary,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun SettingsActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    accentTint: Color = Color.White
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF28282E)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accentTint, modifier = Modifier.size(21.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
    }
}

private fun sanitizeDirectoryLabel(raw: String, index: Int): String {
    val lower = raw.lowercase()
    return when {
        lower.contains("sport") || lower.contains("bein") -> "Sports Directory"
        lower.contains("ara") || lower.contains("arab") -> "Arabic TV Directory"
        lower.contains("iptv-org") || lower.contains("github") || lower.contains("/") -> "Channel Feed ${index + 1}"
        else -> raw
    }
}

private fun sanitizeDiagnosticError(raw: String): String {
    return raw
        .replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "remote host")
        .replace(Regex("(github|iptv-org|free-tv|worldcup26|livescorefootball)", RegexOption.IGNORE_CASE), "feed")
}

