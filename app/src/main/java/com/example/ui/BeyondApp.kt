package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.download.RealDownloadManager
import com.example.data.model.MediaItem
import com.example.live.domain.models.LiveSectionTab
import com.example.live.player.LiveTvPlayerScreen
import com.example.live.ui.LiveViewModel
import com.example.live.ui.components.ClubOverviewSheet
import com.example.live.ui.components.CompetitionOverviewSheet
import com.example.live.ui.components.PlayerProfileDialog
import com.example.live.ui.screens.LiveHubScreen
import com.example.live.ui.screens.LiveSettingsScreen
import com.example.live.ui.screens.MatchDetailScreen
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.remote.BeyondRemoteCoordinator
import com.example.remote.RemoteConnectionState
import com.example.remote.RemoteSection
import com.example.remote.TvRemoteAction
import com.example.remote.TvTouchpadInputBridge
import com.example.remote.TvTouchpadInputBridge.Companion.findHostActivity
import com.example.social.SocialUiState
import com.example.ui.addons.AddonsScreen
import com.example.ui.anime.AnimeMangaScreen
import com.example.ui.anime.MangaChapterReaderOverlay
import com.example.ui.anime.MangaDetailOverlay
import com.example.ui.anime.MangaViewModel
import com.example.ui.bluetooth.BluetoothAudioDialog
import com.example.ui.details.MediaDetailScreen
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.home.BeyondHomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.movies.MoviesScreen
import com.example.ui.navigation.BeyondBottomNavigation
import com.example.ui.navigation.BeyondTvNavigationRail
import com.example.ui.navigation.Screen
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.remote.RemoteQrScannerScreen
import com.example.ui.remote.SmartRemoteScreen
import com.example.ui.remote.TvPairingQrDialog
import com.example.ui.remote.TvQrOverlayMode
import com.example.ui.remote.TvRemoteCursorOverlay
import com.example.ui.search.UniversalSearchScreen
import com.example.BuildConfig
import com.example.beyond.business.AppUpdateRequirement
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.notifications.BeyondNotificationDeepLink
import com.example.beyond.ui.AccountSuspendedOverlay
import com.example.beyond.ui.AppVersionUpdateDialog
import com.example.beyond.ui.MaintenanceModeOverlay
import com.example.beyond.ui.NotificationPreferencesScreen
import com.example.beyond.ui.PaywallRequiredDialog
import com.example.beyond.ui.PromoAndAnnouncementsBanner
import com.example.beyond.ui.SubscriptionAndBankilySheet
import com.example.beyond.ui.admin.AdminDashboardScreen
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchHighlightClip
import com.example.prefs.LocalAppStrings
import com.example.ui.tv.isTvOrWideRailLayout
import com.example.ui.video.BeyondVideoWatchScreen
import com.example.video.BeyondVideoItem
import com.example.video.BeyondVideoRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PrimaryTabScreens = listOf(
    Screen.Home,
    Screen.Movies,
    Screen.Live,
    Screen.Anime,
    Screen.Downloads
)

data class WidgetMovieLaunchRequest(
    val id: String,
    val title: String,
    val posterUrl: String?,
    val year: String,
    val overview: String,
    val nonce: Int
)

private enum class PhoneRemoteOverlayPhase {
    NONE,
    QR_SCANNER,
    CONNECTED_REMOTE
}

private data class ActiveVideoWatchSession(
    val video: BeyondVideoItem,
    val matchTitle: String? = null,
    val matchClips: List<MatchHighlightClip> = emptyList(),
    val activeClipId: String? = null
)

@Composable
fun BeyondApp(
    viewModel: HomeViewModel = viewModel(),
    liveViewModel: LiveViewModel = viewModel(),
    mangaViewModel: MangaViewModel = viewModel(),
    businessViewModel: BeyondBusinessViewModel = viewModel(),
    isInPipMode: Boolean = false,
    requestedRoute: String? = null,
    requestedRouteNonce: Int = 0,
    widgetMovieLaunchRequest: WidgetMovieLaunchRequest? = null,
    notificationDeepLink: BeyondNotificationDeepLink? = null,
    voiceSearchTriggerNonce: Int = 0
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findHostActivity() }
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { PrimaryTabScreens.size })
    var isSearchOpen by remember { mutableStateOf(false) }
    var tvSearchQuery by remember { mutableStateOf("") }
    var phoneRemotePhase by remember { mutableStateOf(PhoneRemoteOverlayPhase.NONE) }
    var tvQrOverlayMode by remember { mutableStateOf<TvQrOverlayMode?>(null) }
    var isBluetoothAudioOpen by remember { mutableStateOf(false) }
    var isSubscriptionSheetOpen by remember { mutableStateOf(false) }
    var subscriptionInitialTab by remember { mutableStateOf(0) }
    var isNotificationSettingsOpen by remember { mutableStateOf(false) }
    var isAdminDashboardOpen by remember { mutableStateOf(false) }
    var adminInitialSection by remember { mutableStateOf(0) }
    var dismissedUpdateDialog by remember { mutableStateOf(false) }
    var dismissedAnnouncementIds by remember { mutableStateOf(emptySet<String>()) }
    var activeWatchVideoSession by remember { mutableStateOf<ActiveVideoWatchSession?>(null) }
    val touchpadBridge = remember { TvTouchpadInputBridge() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val startupPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            businessViewModel.onLocationPermissionUpdated(businessViewModel.state.value.userId != null)
        }
    }

    LaunchedEffect(Unit) {
        val runtimePrefs = context.getSharedPreferences("beyond_runtime_prefs", Context.MODE_PRIVATE)
        if (!runtimePrefs.getBoolean("did_request_startup_permissions_v1", false)) {
            val candidates = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.CAMERA)
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Manifest.permission.BLUETOOTH_SCAN)
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }.filter { perm ->
                ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
            }
            runtimePrefs.edit().putBoolean("did_request_startup_permissions_v1", true).apply()
            if (candidates.isNotEmpty()) {
                startupPermissionsLauncher.launch(candidates.toTypedArray())
            }
        }
    }

    fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotBlank()) {
            tvSearchQuery = spoken
            isSearchOpen = true
        }
    }

    fun launchHardwareVoiceSearch() {
        activeWatchVideoSession = null
        liveViewModel.dismissLivePlayer()
        viewModel.dismissPlayer()
        viewModel.dismissProfile()
        isSearchOpen = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search Beyond")
        }
        runCatching {
            voiceSearchLauncher.launch(intent)
        }.onFailure {
            Toast.makeText(
                context,
                "Voice search ready — type or use paired phone mic",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(voiceSearchTriggerNonce) {
        if (voiceSearchTriggerNonce > 0) {
            launchHardwareVoiceSearch()
        }
    }

    LaunchedEffect(requestedRoute, requestedRouteNonce) {
        if (!requestedRoute.isNullOrBlank()) {
            when {
                requestedRoute.equals("search", ignoreCase = true) -> {
                    viewModel.dismissProfile()
                    viewModel.dismissAddons()
                    viewModel.dismissDetail()
                    isSearchOpen = true
                }
                requestedRoute.equals("profile", ignoreCase = true) -> {
                    isSearchOpen = false
                    viewModel.dismissDetail()
                    viewModel.openProfile()
                }
                requestedRoute.equals("subscription", ignoreCase = true) -> {
                    isSearchOpen = false
                    viewModel.dismissDetail()
                    subscriptionInitialTab = 0
                    isSubscriptionSheetOpen = true
                }
                else -> {
                    val targetIdx = PrimaryTabScreens.indexOfFirst { it.route.equals(requestedRoute, ignoreCase = true) }
                    if (targetIdx >= 0) {
                        isSearchOpen = false
                        viewModel.dismissProfile()
                        viewModel.dismissAddons()
                        viewModel.dismissDetail()
                        pagerState.scrollToPage(targetIdx)
                    }
                }
            }
        }
    }

    LaunchedEffect(widgetMovieLaunchRequest?.nonce) {
        val req = widgetMovieLaunchRequest ?: return@LaunchedEffect
        isSearchOpen = false
        viewModel.dismissProfile()
        viewModel.dismissAddons()
        viewModel.openMovieFromWidget(
            id = req.id,
            title = req.title,
            posterUrl = req.posterUrl,
            year = req.year,
            overview = req.overview
        )
    }

    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val currentRoute = if (isSearchOpen) {
        Screen.Search.route
    } else {
        PrimaryTabScreens.getOrElse(pagerState.currentPage) { Screen.Home }.route
    }

    fun navigateToScreen(screen: Screen) {
        if (screen == Screen.Search) {
            isSearchOpen = true
            return
        }
        isSearchOpen = false
        val idx = PrimaryTabScreens.indexOf(screen)
        if (idx >= 0) {
            coroutineScope.launch {
                if (runtimeConfig.enableRichMotion && !runtimeConfig.isAndroidTv) {
                    pagerState.animateScrollToPage(idx)
                } else {
                    pagerState.scrollToPage(idx)
                }
            }
        }
    }

    val selectedMedia by viewModel.selectedMedia.collectAsState()
    val activePlayerMedia by viewModel.activePlayerMedia.collectAsState()
    val isAddonsOpen by viewModel.isAddonsOpen.collectAsState()
    val isProfileOpen by viewModel.isProfileOpen.collectAsState()

    val currentUser by viewModel.currentUser.collectAsState()
    val isAuthBusy by viewModel.isAuthBusy.collectAsState()
    val favoriteCompetitions by liveViewModel.favoriteCompetitions.collectAsState()
    val favoriteTeams by liveViewModel.favoriteTeams.collectAsState()
    val socialStatusMessage by viewModel.socialStatusMessage.collectAsState()

    val businessState by businessViewModel.state.collectAsState()
    val businessBusy by businessViewModel.isBusy.collectAsState()
    val businessStatusMsg by businessViewModel.statusMessage.collectAsState()
    val latestBankilyResult by businessViewModel.latestBankilySubmitResult.collectAsState()

    LaunchedEffect(currentUser?.uid, currentUser?.email) {
        businessViewModel.onAuthUserChanged(currentUser)
        if (currentUser != null) {
            com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueImmediate(context)
        }
    }

    LaunchedEffect(businessState.cmsChannelsState) {
        liveViewModel.applyCmsChannelsState(businessState.cmsChannelsState)
    }

    LaunchedEffect(isProfileOpen, currentUser?.uid) {
        if (isProfileOpen && currentUser != null) {
            val isOwnerEmail = com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(currentUser?.email)
            if (!businessState.isLoadedFromServer ||
                businessState.lastError != null ||
                (isOwnerEmail && !businessState.adminAccess.isAdmin)
            ) {
                businessViewModel.refreshNow(isSignedIn = true)
            }
        }
    }

    LaunchedEffect(businessStatusMsg) {
        val msg = businessStatusMsg
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            businessViewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(notificationDeepLink?.nonce) {
        val dl = notificationDeepLink ?: return@LaunchedEffect
        isSearchOpen = false
        viewModel.dismissProfile()
        viewModel.dismissAddons()
        when (dl.type.uppercase(java.util.Locale.US)) {
            "MOVIE", "TV_SHOW" -> {
                if (dl.targetId.isNotBlank()) {
                    viewModel.openMovieFromWidget(
                        id = dl.targetId,
                        title = "Beyond Title",
                        posterUrl = null,
                        year = "",
                        overview = ""
                    )
                }
            }
            "MATCH", "MATCH_LINEUPS", "MATCH_HIGHLIGHTS" -> {
                val liveIdx = PrimaryTabScreens.indexOf(Screen.Live)
                if (liveIdx >= 0) pagerState.scrollToPage(liveIdx)
                if (dl.targetId.isNotBlank()) liveViewModel.openMatchDetail(dl.targetId)
            }
            "LIVE_MATCHES" -> {
                val liveIdx = PrimaryTabScreens.indexOf(Screen.Live)
                if (liveIdx >= 0) pagerState.scrollToPage(liveIdx)
                liveViewModel.selectTab(LiveSectionTab.LIVE_MATCHES)
            }
            "PROFILE_SUBSCRIPTION" -> {
                subscriptionInitialTab = 0
                isSubscriptionSheetOpen = true
            }
            "PROFILE_REDEEM" -> {
                subscriptionInitialTab = 1
                isSubscriptionSheetOpen = true
            }
            "PROFILE_REFERRALS" -> {
                subscriptionInitialTab = 2
                isSubscriptionSheetOpen = true
            }
            "NOTIFICATIONS" -> {
                isNotificationSettingsOpen = true
            }
            "ADMIN_PAYMENTS" -> {
                if (businessState.adminAccess.isAdmin ||
                    com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(currentUser?.email)
                ) {
                    adminInitialSection = 4
                    isAdminDashboardOpen = true
                }
            }
            "ADMIN_PANEL" -> {
                if (businessState.adminAccess.isAdmin ||
                    com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(currentUser?.email)
                ) {
                    adminInitialSection = when (dl.targetId.trim().lowercase(java.util.Locale.US)) {
                        "channels_cms" -> 14
                        else -> 13
                    }
                    isAdminDashboardOpen = true
                }
            }
        }
    }

    val activeMangaChapterId by mangaViewModel.activeChapterId.collectAsState()
    val selectedMangaSummary by mangaViewModel.selectedSummary.collectAsState()
    val activeMangaTab by mangaViewModel.selectedCatalogTab.collectAsState()

    val activeLiveChannel by liveViewModel.activeLiveChannel.collectAsState()
    val isLiveSettingsOpen by liveViewModel.isLiveSettingsOpen.collectAsState()
    val selectedMatchDetail by liveViewModel.selectedMatchDetail.collectAsState()
    val competitionOverview by liveViewModel.competitionOverview.collectAsState()
    val clubOverview by liveViewModel.clubOverview.collectAsState()
    val activePlayerProfile by liveViewModel.activePlayerProfile.collectAsState()
    val liveStatusMessage by liveViewModel.statusMessage.collectAsState()
    val activeLiveTab by liveViewModel.selectedTab.collectAsState()

    val tvRemoteState by BeyondRemoteCoordinator.currentTvState.collectAsState()
    val tvConnectedClients by BeyondRemoteCoordinator.tvConnectedCountFlow(context).collectAsState()
    val phoneConnectionState by BeyondRemoteCoordinator.connectionStateFlow(context).collectAsState()
    val phoneRemoteTvState by BeyondRemoteCoordinator.phoneTvStateFlow(context).collectAsState()
    val phoneAudioBridgeActive by BeyondRemoteCoordinator.phoneAudioBridgeActive.collectAsState()

    val isPhoneClientConnected = phoneConnectionState is RemoteConnectionState.Connected
    val isAudioToPhoneActiveUi = if (isPhoneClientConnected) {
        phoneRemoteTvState.audioToPhoneActive || phoneAudioBridgeActive
    } else {
        tvRemoteState.audioToPhoneActive
    }
    val muteTvForPhoneUi = if (isPhoneClientConnected) {
        phoneRemoteTvState.muteTvSpeakersForAudioBridge
    } else {
        tvRemoteState.muteTvSpeakersForAudioBridge
    }

    fun handleToggleAudioToPhone(enabled: Boolean, muteTv: Boolean = muteTvForPhoneUi) {
        if (isPhoneClientConnected) {
            BeyondRemoteCoordinator.toggleAudioToPhoneFromPhone(
                context = context,
                enabled = enabled,
                muteTvSpeakers = muteTv
            )
        } else {
            val subs = BeyondRemoteCoordinator.setAudioToPhoneFromTv(
                context = context,
                enabled = enabled,
                muteTvSpeakers = muteTv
            )
            if (enabled && subs == 0) {
                Toast.makeText(
                    context,
                    "Sound bridge armed — open TV Remote on your phone to hear TV audio & AirPods",
                    Toast.LENGTH_LONG
                ).show()
            } else if (enabled) {
                Toast.makeText(context, "Sending TV sound to connected Phone", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "TV sound returned to TV speakers", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(runtimeConfig.isAndroidTv) {
        BeyondRemoteCoordinator.ensureInitialized(context)
        BeyondRemoteCoordinator.onTvUserSignedIn = { firebaseUser ->
            viewModel.onUserAuthenticatedFromRemoteQr(firebaseUser)
        }
        if (runtimeConfig.isAndroidTv) {
            BeyondRemoteCoordinator.ensureTvServerRunning(context)
        }
    }

    val latestActivePlayerMedia by rememberUpdatedState(activePlayerMedia)
    val latestActiveLiveChannel by rememberUpdatedState(activeLiveChannel)
    val latestActiveWatchSession by rememberUpdatedState(activeWatchVideoSession)
    val latestIsProfileOpen by rememberUpdatedState(isProfileOpen)
    val latestIsAddonsOpen by rememberUpdatedState(isAddonsOpen)
    val latestSelectedMedia by rememberUpdatedState(selectedMedia)
    val latestActiveMangaChapterId by rememberUpdatedState(activeMangaChapterId)
    val latestSelectedMangaSummary by rememberUpdatedState(selectedMangaSummary)
    val latestIsLiveSettingsOpen by rememberUpdatedState(isLiveSettingsOpen)
    val latestSelectedMatchDetail by rememberUpdatedState(selectedMatchDetail)
    val latestCompetitionOverview by rememberUpdatedState(competitionOverview)
    val latestClubOverview by rememberUpdatedState(clubOverview)

    LaunchedEffect(Unit) {
        BeyondRemoteCoordinator.tvActions.collect { action ->
            val playingMedia = latestActivePlayerMedia != null || latestActiveLiveChannel != null
            when (action) {
                TvRemoteAction.NavigateHome -> {
                    tvQrOverlayMode = null
                    isSearchOpen = false
                    activeWatchVideoSession = null
                    liveViewModel.dismissLivePlayer()
                    viewModel.dismissPlayer()
                    viewModel.dismissProfile()
                    viewModel.dismissAddons()
                    viewModel.dismissDetail()
                    mangaViewModel.dismissReader()
                    mangaViewModel.dismissDetail()
                    liveViewModel.dismissMatchDetail()
                    liveViewModel.dismissCompetitionOverview()
                    liveViewModel.dismissClubOverview()
                    liveViewModel.dismissSettings()
                    pagerState.scrollToPage(0)
                }

                is TvRemoteAction.NavigateSection -> {
                    tvQrOverlayMode = null
                    isSearchOpen = false
                    activeWatchVideoSession = null
                    liveViewModel.dismissLivePlayer()
                    viewModel.dismissPlayer()
                    if (action.section == RemoteSection.PROFILE) {
                        viewModel.dismissAddons()
                        viewModel.dismissDetail()
                        viewModel.openProfile()
                    } else {
                        viewModel.dismissProfile()
                        viewModel.dismissAddons()
                        viewModel.dismissDetail()
                        mangaViewModel.dismissReader()
                        mangaViewModel.dismissDetail()
                        liveViewModel.dismissMatchDetail()
                        liveViewModel.dismissCompetitionOverview()
                        liveViewModel.dismissClubOverview()
                        liveViewModel.dismissSettings()
                        val targetScreen = when (action.section) {
                            RemoteSection.HOME -> Screen.Home
                            RemoteSection.MOVIES -> Screen.Movies
                            RemoteSection.LIVE -> Screen.Live
                            RemoteSection.ANIME -> Screen.Anime
                            RemoteSection.DOWNLOADS -> Screen.Downloads
                            RemoteSection.PROFILE -> Screen.Home
                        }
                        val idx = PrimaryTabScreens.indexOf(targetScreen)
                        if (idx >= 0) {
                            pagerState.scrollToPage(idx)
                        }
                    }
                }

                is TvRemoteAction.SelectContextOption -> {
                    when (action.section) {
                        RemoteSection.ANIME -> {
                            pagerState.scrollToPage(PrimaryTabScreens.indexOf(Screen.Anime))
                            mangaViewModel.selectCatalogTab(if (action.optionId == "MANGA") 1 else 0)
                        }
                        RemoteSection.LIVE -> {
                            pagerState.scrollToPage(PrimaryTabScreens.indexOf(Screen.Live))
                            when (action.optionId) {
                                "ALL_CHANNELS" -> liveViewModel.selectTab(LiveSectionTab.ALL_CHANNELS)
                                "LIVE_MATCHES" -> {
                                    liveViewModel.selectTab(LiveSectionTab.LIVE_MATCHES)
                                    liveViewModel.applyChannelFilters(
                                        category = "All",
                                        region = "All Regions",
                                        language = "All Languages",
                                        liveOnly = true
                                    )
                                }
                                else -> {
                                    liveViewModel.selectTab(LiveSectionTab.LIVE_MATCHES)
                                    liveViewModel.resetChannelFilters()
                                }
                            }
                        }
                        RemoteSection.HOME -> {
                            pagerState.scrollToPage(0)
                            isSearchOpen = action.optionId == "SEARCH"
                        }
                        RemoteSection.PROFILE -> {
                            viewModel.openProfile()
                            tvQrOverlayMode = if (action.optionId == "QR_SIGN_IN") {
                                TvQrOverlayMode.SIGN_IN_WITH_PHONE
                            } else {
                                null
                            }
                        }
                        else -> Unit
                    }
                }

                is TvRemoteAction.UpdateSearchQuery -> {
                    tvSearchQuery = action.query
                    if (action.query.isNotBlank() || action.submit) {
                        activeWatchVideoSession = null
                        liveViewModel.dismissLivePlayer()
                        viewModel.dismissPlayer()
                        viewModel.dismissProfile()
                        isSearchOpen = true
                    }
                }

                TvRemoteAction.NavigateBack -> {
                    if (!playingMedia) {
                        when {
                            tvQrOverlayMode != null -> tvQrOverlayMode = null
                            latestActiveWatchSession != null -> activeWatchVideoSession = null
                            latestActiveMangaChapterId != null -> mangaViewModel.dismissReader()
                            latestSelectedMangaSummary != null -> mangaViewModel.dismissDetail()
                            latestIsLiveSettingsOpen -> liveViewModel.dismissSettings()
                            latestClubOverview != null -> liveViewModel.dismissClubOverview()
                            latestCompetitionOverview != null -> liveViewModel.dismissCompetitionOverview()
                            latestSelectedMatchDetail != null -> liveViewModel.dismissMatchDetail()
                            latestIsAddonsOpen -> viewModel.dismissAddons()
                            latestIsProfileOpen -> viewModel.dismissProfile()
                            latestSelectedMedia != null -> viewModel.dismissDetail()
                            isSearchOpen -> isSearchOpen = false
                            pagerState.currentPage != 0 -> pagerState.scrollToPage(0)
                        }
                    }
                }

                is TvRemoteAction.TouchMove -> {
                    touchpadBridge.onTouchMove(hostActivity, action.dx, action.dy)
                }

                is TvRemoteAction.TouchTap -> {
                    touchpadBridge.onTouchTap(hostActivity)
                }

                is TvRemoteAction.TwoFingerScroll -> {
                    touchpadBridge.onTwoFingerScroll(hostActivity, action.dx, action.dy, action.phase)
                }

                else -> Unit
            }
        }
    }

    // Sync current TV UI navigation state back to connected Phone remotes whenever non-video state changes
    LaunchedEffect(
        pagerState.currentPage,
        isProfileOpen,
        isSearchOpen,
        tvSearchQuery,
        activeMangaTab,
        activeLiveTab,
        activePlayerMedia,
        activeLiveChannel,
        tvQrOverlayMode,
        currentUser?.displayName,
        currentUser?.email
    ) {
        if (activePlayerMedia == null && activeLiveChannel == null) {
            val section = when {
                isProfileOpen -> RemoteSection.PROFILE
                else -> when (PrimaryTabScreens.getOrElse(pagerState.currentPage) { Screen.Home }) {
                    Screen.Home -> RemoteSection.HOME
                    Screen.Movies -> RemoteSection.MOVIES
                    Screen.Live -> RemoteSection.LIVE
                    Screen.Anime -> RemoteSection.ANIME
                    Screen.Downloads -> RemoteSection.DOWNLOADS
                    else -> RemoteSection.HOME
                }
            }
            val subTab = when (section) {
                RemoteSection.ANIME -> if (activeMangaTab == 1) "MANGA" else "ANIME"
                RemoteSection.LIVE -> activeLiveTab.name
                RemoteSection.PROFILE -> if (tvQrOverlayMode == TvQrOverlayMode.SIGN_IN_WITH_PHONE) "QR_SIGN_IN" else "ACCOUNT"
                RemoteSection.HOME -> if (isSearchOpen) "SEARCH" else "FOR_YOU"
                else -> ""
            }
            val accountLabel = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: currentUser?.email
            BeyondRemoteCoordinator.publishTvState(
                context = context,
                activeSection = section,
                activeSubTab = subTab,
                isSearchOpen = isSearchOpen,
                searchQuery = tvSearchQuery,
                isPlayingVideo = false,
                isVideoPaused = false,
                playbackSpeed = 1.0f,
                mediaTitle = "",
                signedInAccountName = accountLabel
            )
        }
    }

    LaunchedEffect(favoriteCompetitions, currentUser?.uid) {
        if (currentUser != null) {
            viewModel.syncFavoriteCompetitionsToCloud(favoriteCompetitions.map { it.name }.toSet())
        }
    }

    LaunchedEffect(liveStatusMessage) {
        val msg = liveStatusMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            liveViewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(socialStatusMessage) {
        val msg = socialStatusMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.clearSocialStatusMessage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                touchpadBridge.setViewportSize(size.width, size.height)
            }
    ) {
        val activeQrMode = tvQrOverlayMode
        val activePlayer = activePlayerProfile
        val liveChannel = activeLiveChannel
        val playerMedia = activePlayerMedia
        val club = clubOverview
        val compOverview = competitionOverview
        val matchDetail = selectedMatchDetail
        val detailMedia = selectedMedia
        val mangaSummary = selectedMangaSummary

        val hasFullPageOverlay = activePlayerMedia != null ||
            activeLiveChannel != null ||
            activeWatchVideoSession != null ||
            activeMangaChapterId != null ||
            selectedMangaSummary != null ||
            isLiveSettingsOpen ||
            clubOverview != null ||
            competitionOverview != null ||
            selectedMatchDetail != null ||
            activePlayerProfile != null ||
            isAddonsOpen ||
            isProfileOpen ||
            selectedMedia != null ||
            isBluetoothAudioOpen ||
            isAdminDashboardOpen ||
            isSubscriptionSheetOpen ||
            isNotificationSettingsOpen

        if (!hasFullPageOverlay && isSearchOpen) {
            BackHandler { isSearchOpen = false }
        } else if (!hasFullPageOverlay && pagerState.currentPage != 0) {
            BackHandler {
                coroutineScope.launch { pagerState.animateScrollToPage(0) }
            }
        }

        val strings = LocalAppStrings.current
        var paywallPromptMessage by remember { mutableStateOf<String?>(null) }
        var showSignInRequiredDialog by remember { mutableStateOf(false) }

        fun triggerGoogleSignInDirect() {
            viewModel.signInWithGoogle(context) { result ->
                if (result.isFailure) {
                    Toast.makeText(
                        context,
                        "Sign-in error: ${result.exceptionOrNull()?.message ?: "Check connection"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        fun requireSignedInForAction(onSignedIn: () -> Unit) {
            if (currentUser != null) {
                onSignedIn()
            } else {
                showSignInRequiredDialog = true
            }
        }

        LaunchedEffect(businessState.globalConfig.addonsConfig) {
            val remoteAddons = businessState.globalConfig.addonsConfig
            if (remoteAddons.isNotEmpty()) {
                viewModel.repository.addonManager.syncFromAdminConfig(remoteAddons)
            }
        }

        fun gatePlayMedia(
            media: MediaItem,
            episodes: List<com.example.data.stremio.model.StremioVideoEpisode> = emptyList(),
            episodeIndex: Int = -1
        ) {
            requireSignedInForAction {
                val mType = when (media.type) {
                    com.example.data.model.MediaType.TV_SHOW -> "SERIES"
                    com.example.data.model.MediaType.ANIME -> "ANIME"
                    else -> "MOVIE"
                }
                if (businessViewModel.isMediaPlayable(media.id, media.imdbId, media.title, mType)) {
                    viewModel.playMedia(media, episodes, episodeIndex)
                } else {
                    paywallPromptMessage = strings.paywallPlaybackBody
                }
            }
        }

        fun gateQuickPlayMedia(media: MediaItem) {
            requireSignedInForAction {
                val mType = when (media.type) {
                    com.example.data.model.MediaType.TV_SHOW -> "SERIES"
                    com.example.data.model.MediaType.ANIME -> "ANIME"
                    else -> "MOVIE"
                }
                if (businessViewModel.isMediaPlayable(media.id, media.imdbId, media.title, mType)) {
                    viewModel.quickPlayOrOpenDetails(media)
                } else {
                    paywallPromptMessage = strings.paywallPlaybackBody
                }
            }
        }

        fun gatePlayLiveChannel(channel: LiveChannel) {
            requireSignedInForAction {
                if (businessViewModel.isLiveChannelPlayable(channel.id, channel.name)) {
                    liveViewModel.playLiveChannel(channel)
                } else {
                    paywallPromptMessage = strings.paywallLiveBody
                }
            }
        }

        fun gateDownloadsOrPrompt(): Boolean {
            if (currentUser == null) {
                showSignInRequiredDialog = true
                return false
            }
            return if (businessViewModel.isDownloadsAllowed()) {
                true
            } else {
                paywallPromptMessage = strings.paywallDownloadBody
                false
            }
        }

        val canAccessAdminDashboard = businessState.adminAccess.isAdmin ||
            com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(currentUser?.email) ||
            com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(businessState.userEmail)
        val isSuspendedNonAdmin = currentUser != null &&
            businessState.accountStatus.equals("SUSPENDED", ignoreCase = true) &&
            !canAccessAdminDashboard
        val isMaintenanceNonAdmin = businessState.globalConfig.maintenanceMode && !canAccessAdminDashboard

        // Phone Smart Remote flow: ALWAYS opens Camera QR Scanner first, then auto-transitions to SmartRemoteScreen
        if (isSuspendedNonAdmin) {
            AccountSuspendedOverlay(
                reason = businessState.suspensionReason,
                onSignOutClick = { viewModel.signOut() }
            )
        } else if (isMaintenanceNonAdmin) {
            MaintenanceModeOverlay(
                config = businessState.globalConfig,
                isSignedIn = currentUser != null,
                onSignInClick = {
                    viewModel.signInWithGoogle(context) {}
                },
                onRetryRefresh = {
                    businessViewModel.refreshNow(currentUser != null)
                }
            )
        } else if (isAdminDashboardOpen && canAccessAdminDashboard) {
            AdminDashboardScreen(
                businessViewModel = businessViewModel,
                initialSectionIndex = adminInitialSection,
                isBackendConfigured = businessViewModel.repository.isBackendConfigured,
                signedInOwnerEmail = currentUser?.email ?: businessState.userEmail,
                addonManager = viewModel.repository.addonManager,
                liveViewModel = liveViewModel,
                onOpenFullAddons = {
                    isAdminDashboardOpen = false
                    viewModel.openAddons()
                },
                onRetryConnection = { businessViewModel.refreshNow(currentUser != null) },
                onBack = { isAdminDashboardOpen = false }
            )
        } else if (isSubscriptionSheetOpen) {
            SubscriptionAndBankilySheet(
                state = businessState,
                isSignedIn = currentUser != null,
                isBusy = businessBusy,
                latestBankilyResult = latestBankilyResult,
                initialTab = subscriptionInitialTab,
                onSubmitBankily = { planKey, paymentMethod, phone, txRef, mode, uri, clientRef ->
                    businessViewModel.submitBankilyPayment(planKey, paymentMethod, phone, txRef, mode, uri, clientRef)
                },
                onInitiateCardCheckout = { planKey, onUrl ->
                    businessViewModel.initiateCardCheckout(planKey, onUrl)
                },
                onRedeemCode = { code ->
                    businessViewModel.redeemCode(code) { isSubscriptionSheetOpen = false }
                },
                onApplyReferralCode = { code -> businessViewModel.applyReferralCode(code) },
                onSignInRequested = {
                    triggerGoogleSignInDirect()
                },
                onClearBankilyResult = { businessViewModel.clearLatestBankilyResult() },
                onBack = { isSubscriptionSheetOpen = false }
            )
        } else if (isNotificationSettingsOpen) {
            NotificationPreferencesScreen(
                state = businessState,
                isSignedIn = currentUser != null,
                onSavePreferences = { prefs -> businessViewModel.updateNotificationPreferences(prefs) },
                onToggleFollow = { follow ->
                    businessViewModel.toggleFollow(follow.followType, follow.entityId, follow.entityName)
                },
                onBack = { isNotificationSettingsOpen = false }
            )
        } else if (phoneRemotePhase == PhoneRemoteOverlayPhase.QR_SCANNER) {
            RemoteQrScannerScreen(
                currentUser = currentUser,
                onConnectedToRemote = {
                    phoneRemotePhase = PhoneRemoteOverlayPhase.CONNECTED_REMOTE
                },
                onSignInOnPhoneFirst = {
                    phoneRemotePhase = PhoneRemoteOverlayPhase.NONE
                    viewModel.openProfile()
                },
                onClose = {
                    phoneRemotePhase = PhoneRemoteOverlayPhase.NONE
                }
            )
        } else if (phoneRemotePhase == PhoneRemoteOverlayPhase.CONNECTED_REMOTE) {
            SmartRemoteScreen(
                onSwitchTvViaQr = {
                    phoneRemotePhase = PhoneRemoteOverlayPhase.QR_SCANNER
                },
                onClose = {
                    phoneRemotePhase = PhoneRemoteOverlayPhase.NONE
                }
            )
        } else if (activeQrMode != null) {
            TvPairingQrDialog(
                initialMode = activeQrMode,
                signedInUserEmail = currentUser?.email ?: currentUser?.displayName,
                onDismiss = { tvQrOverlayMode = null }
            )
        } else if (activeWatchVideoSession != null) {
            val watchSession = activeWatchVideoSession!!
            BeyondVideoWatchScreen(
                initialVideo = watchSession.video,
                matchTitle = watchSession.matchTitle,
                matchClips = watchSession.matchClips,
                activeClipId = watchSession.activeClipId,
                onSelectMatchClip = { nextClip ->
                    val nextId = nextClip.youtubeVideoId?.takeIf { it.isNotBlank() }
                        ?: com.example.live.data.api.YouTubeHighlightsProvider.extractYouTubeVideoId(nextClip.videoUrl)
                        ?: BeyondVideoRepository.extractVideoId(nextClip.videoUrl)
                        ?: nextClip.id
                    activeWatchVideoSession = watchSession.copy(
                        video = BeyondVideoItem(
                            videoId = nextId,
                            title = nextClip.title,
                            channelName = watchSession.matchTitle ?: watchSession.video.channelName,
                            thumbnailUrl = nextClip.thumbnailUrl.orEmpty().ifBlank { "https://i.ytimg.com/vi/$nextId/hqdefault.jpg" },
                            durationLabel = nextClip.durationLabel.orEmpty()
                        ),
                        activeClipId = nextClip.id
                    )
                },
                onBack = { activeWatchVideoSession = null },
                modifier = Modifier.fillMaxSize()
            )
        } else if (liveChannel != null) {
            val pickerChannels by liveViewModel.pickerChannels.collectAsState()
            val livePlaybackPrefs by liveViewModel.playbackPreferences.collectAsState()
            val alternateSources by liveViewModel.activeChannelAlternateSources.collectAsState()
            LiveTvPlayerScreen(
                channel = liveChannel,
                allChannels = pickerChannels,
                preferences = livePlaybackPrefs,
                isInPipMode = isInPipMode,
                alternateSources = alternateSources,
                onReportSourceSuccess = { url -> liveViewModel.reportSourceSuccess(url) },
                onReportSourceFailure = { ch, url, reason ->
                    liveViewModel.reportSourceFailure(ch, url, reason)
                },
                onSelectChannel = { next -> gatePlayLiveChannel(next) },
                onToggleFavorite = { ch -> liveViewModel.toggleFavorite(ch) },
                onSearchChannels = { q -> liveViewModel.searchLiveChannels(q) },
                onBack = { liveViewModel.dismissLivePlayer() }
            )
        } else if (playerMedia != null) {
            val bookmarkedIds by viewModel.bookmarkedIds.collectAsState()
            val activeEpisodes by viewModel.activeEpisodes.collectAsState()
            val activeEpisodeIndex by viewModel.activeEpisodeIndex.collectAsState()
            androidx.compose.runtime.key(playerMedia.id, playerMedia.episodeInfo) {
                VideoPlayerScreen(
                    item = playerMedia,
                    isBookmarked = bookmarkedIds.contains(playerMedia.id),
                    hasPreviousEpisode = activeEpisodes.isNotEmpty() && activeEpisodeIndex > 0,
                    hasNextEpisode = activeEpisodes.isNotEmpty() && activeEpisodeIndex in 0 until (activeEpisodes.size - 1),
                    onPreviousEpisode = { viewModel.playPreviousEpisode() },
                    onNextEpisode = { viewModel.playNextEpisode() },
                    onToggleBookmark = { viewModel.toggleBookmark(it) },
                    onFetchStreams = { media -> viewModel.fetchStreams(media) },
                    onFetchSubtitles = { media -> viewModel.fetchSubtitles(media) },
                    onBack = { viewModel.dismissPlayer() },
                    onUpdateProgress = { pos, dur ->
                        viewModel.updateWatchProgress(playerMedia, pos, dur)
                    }
                )
            }
        } else if (isLiveSettingsOpen) {
        val liveProviders by liveViewModel.providers.collectAsState()
        val pickerChannels by liveViewModel.pickerChannels.collectAsState()
        val liveMappings by liveViewModel.mappings.collectAsState()
        val livePlaybackPrefs by liveViewModel.playbackPreferences.collectAsState()
        val footballFreshnessInfo by liveViewModel.footballFreshnessInfo.collectAsState()
        val isLiveProviderBusy by liveViewModel.isProviderBusy.collectAsState()
        val favoriteCompetitions by liveViewModel.favoriteCompetitions.collectAsState()
        val repoDiagnostics by liveViewModel.repoDiagnostics.collectAsState()
        LiveSettingsScreen(
            providers = liveProviders,
            channels = pickerChannels,
            mappings = liveMappings,
            preferences = livePlaybackPrefs,
            isBusy = isLiveProviderBusy,
            favoriteCompetitions = favoriteCompetitions,
            footballFreshnessInfo = footballFreshnessInfo,
            repoDiagnostics = repoDiagnostics,
            isSupabaseConnected = liveViewModel.isSupabaseConnected,
            onToggleFavoriteCompetition = { liveViewModel.toggleFavoriteCompetition(it) },
            onSyncFootballDataNow = { liveViewModel.syncFootballDataNow() },
            onValidateStreamsNow = { liveViewModel.validateStreamsNow() },
            onSyncEpgNow = { liveViewModel.syncEpgNow() },
            onSearchChannels = { q -> liveViewModel.searchLiveChannels(q) },
            onAddM3uUrl = { name, url, ua, ref -> liveViewModel.addRemoteM3uProvider(name, url, ua, ref) },
            onImportLocalM3u = { name, uri -> liveViewModel.importLocalM3u(name, uri) },
            onAddXtream = { name, url, user, pass -> liveViewModel.addXtreamProvider(name, url, user, pass) },
            onAddManualChannel = { name, url, logo, cat, ua, ref ->
                liveViewModel.addManualChannel(name, url, logo, cat, ua, ref)
            },
            onRefreshProvider = { liveViewModel.refreshProvider(it) },
            onSetProviderEnabled = { id, enabled -> liveViewModel.setProviderEnabled(id, enabled) },
            onRenameProvider = { id, newName -> liveViewModel.renameProvider(id, newName) },
            onDeleteProvider = { liveViewModel.deleteProvider(it) },
            onToggleFavorite = { liveViewModel.toggleFavorite(it) },
            onSaveCompetitionMapping = { chId, cat ->
                liveViewModel.saveManualMapping(channelId = chId, competitionCategory = cat)
            },
            onDeleteMapping = { liveViewModel.deleteMapping(it) },
            onUpdatePreferences = { ua, autoRec, pip, fmt ->
                liveViewModel.updatePlaybackPreferences(ua, autoRec, pip, fmt)
            },
            onRefreshAll = { liveViewModel.refreshAll() },
            onClearCaches = { liveViewModel.clearAllCaches() },
            onRestorePublicIptv = { liveViewModel.restorePublicIptvSource() },
            isAudioToPhoneEnabled = isAudioToPhoneActiveUi,
            muteTvWhenSendingAudioToPhone = muteTvForPhoneUi,
            isRemoteConnectedToTv = isPhoneClientConnected || tvConnectedClients > 0,
            onToggleAudioToPhone = { enabled ->
                handleToggleAudioToPhone(enabled = enabled)
            },
            onToggleMuteTvSpeakersForPhone = { mute ->
                handleToggleAudioToPhone(enabled = isAudioToPhoneActiveUi, muteTv = mute)
            },
            onOpenBluetoothAudio = { isBluetoothAudioOpen = true },
            onOpenNotificationSettings = { isNotificationSettingsOpen = true },
            onBack = { liveViewModel.dismissSettings() }
        )
        } else if (club != null) {
        val isLoadingClub by liveViewModel.isLoadingClub.collectAsState()
        ClubOverviewSheet(
            bundle = club,
            isLoading = isLoadingClub,
            onPlayerClick = { player -> liveViewModel.openPlayerProfile(player) },
            onMatchClick = { m ->
                liveViewModel.dismissClubOverview()
                liveViewModel.dismissCompetitionOverview()
                liveViewModel.openMatchDetail(m)
            },
            onBack = { liveViewModel.dismissClubOverview() }
        )
        } else if (compOverview != null) {
        val isLoadingCompetition by liveViewModel.isLoadingCompetition.collectAsState()
        CompetitionOverviewSheet(
            bundle = compOverview,
            isLoading = isLoadingCompetition,
            onLeaderClick = { leader -> liveViewModel.openPlayerProfileFromLeader(leader) },
            onClubClick = { teamId, teamName, teamLogo ->
                liveViewModel.openClubOverview(
                    category = compOverview.category,
                    teamId = teamId,
                    teamName = teamName,
                    teamLogoUrl = teamLogo
                )
            },
            onMatchClick = { m ->
                liveViewModel.dismissCompetitionOverview()
                liveViewModel.openMatchDetail(m)
            },
            onBack = { liveViewModel.dismissCompetitionOverview() }
        )
        } else if (matchDetail != null) {
        val pickerChannels by liveViewModel.pickerChannels.collectAsState()
        val matchDetailBundle by liveViewModel.matchDetailBundle.collectAsState()
        val isLoadingMatchDetail by liveViewModel.isLoadingMatchDetail.collectAsState()
        val matchDetailError by liveViewModel.matchDetailError.collectAsState()
        MatchDetailScreen(
            matchWithChannels = matchDetail,
            allChannels = pickerChannels,
            detailBundle = matchDetailBundle,
            isLoadingDetails = isLoadingMatchDetail,
            detailError = matchDetailError,
            onRefreshDetails = { liveViewModel.loadMatchDetails(matchDetail.match) },
            onWatchChannel = { ch -> gatePlayLiveChannel(ch) },
            onAssignChannelToMatch = { ch ->
                liveViewModel.saveManualMapping(
                    channelId = ch.id,
                    matchId = matchDetail.match.id
                )
            },
            onOpenLiveSettings = { liveViewModel.openSettings() },
            onBack = { liveViewModel.dismissMatchDetail() },
            onPlayerClick = { player -> liveViewModel.openPlayerProfile(player) },
            onLeaderClick = { leader -> liveViewModel.openPlayerProfileFromLeader(leader) },
            onClubClick = { teamId, teamName, teamLogo, category ->
                liveViewModel.openClubOverview(
                    category = category,
                    teamId = teamId,
                    teamName = teamName,
                    teamLogoUrl = teamLogo
                )
            },
            onCompetitionClick = { category ->
                liveViewModel.openCompetitionOverview(category)
            },
            onSearchChannels = { q -> liveViewModel.searchLiveChannels(q) },
            isFollowingMatch = businessViewModel.isFollowing("MATCH", matchDetail.match.id),
            onToggleFollowMatch = { m ->
                ensureNotificationPermissionIfNeeded()
                businessViewModel.toggleFollow(
                    followType = "MATCH",
                    entityId = m.id,
                    entityName = "${m.homeTeam.name} vs ${m.awayTeam.name}"
                )
            },
            onOpenVideoWatch = { video, clips, clipId ->
                requireSignedInForAction {
                    activeWatchVideoSession = ActiveVideoWatchSession(
                        video = video,
                        matchTitle = "${matchDetail.match.homeTeam.name} vs ${matchDetail.match.awayTeam.name}",
                        matchClips = clips,
                        activeClipId = clipId
                    )
                }
            }
        )
        } else if (isAddonsOpen && canAccessAdminDashboard) {
        AddonsScreen(
            addonManager = viewModel.repository.addonManager,
            onBack = { viewModel.dismissAddons() }
        )
        } else if (isProfileOpen) {
        val bookmarks by viewModel.bookmarks.collectAsState()
        val ownProfileState by viewModel.ownProfileState.collectAsState()
        val ownLibraryState by viewModel.ownLibraryState.collectAsState()
        val userSearchResults by viewModel.userSearchResults.collectAsState()
        val selectedPublicUser by viewModel.selectedPublicUser.collectAsState()
        val themeMode by viewModel.themeMode.collectAsState()
        val appLanguage by viewModel.appLanguage.collectAsState()
        val localMediaQueue by viewModel.localMediaQueue.collectAsState()

        ProfileScreen(
            currentUser = currentUser,
            isSigningIn = isAuthBusy,
            bookmarks = bookmarks,
            onBack = { viewModel.dismissProfile() },
            onSignInClick = {
                viewModel.signInWithGoogle(context) { result ->
                    if (result.isSuccess) {
                        Toast.makeText(
                            context,
                            "Signed in as ${result.getOrNull()?.displayName ?: "Google User"}",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            "Sign-in error: ${result.exceptionOrNull()?.message ?: "Check connection"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onSignOutClick = {
                viewModel.signOut()
                Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
            },
            onBookmarkClick = { item ->
                viewModel.dismissProfile()
                viewModel.onMediaClicked(item)
            },
            onOpenAddons = { viewModel.openAddons() },
            ownProfileState = ownProfileState,
            ownLibraryState = ownLibraryState,
            userSearchResults = userSearchResults,
            selectedPublicUser = selectedPublicUser,
            themeMode = themeMode,
            appLanguage = appLanguage,
            localMediaQueue = localMediaQueue,
            favoriteCompetitions = favoriteCompetitions,
            favoriteTeams = favoriteTeams,
            onSaveCustomProfile = { displayName, handle, bio, avatarUri, discoverable, comps ->
                viewModel.updateProfileCustomization(
                    displayName = displayName,
                    handle = handle,
                    bio = bio,
                    avatarUri = avatarUri,
                    discoverable = discoverable,
                    favoriteCompetitions = comps
                )
            },
            onSearchUsers = { q -> viewModel.searchPublicUsers(q) },
            onOpenPublicUser = { uid -> viewModel.openPublicUserProfile(uid) },
            onDismissPublicUser = { viewModel.dismissPublicUserProfile() },
            onThemeModeChange = { mode -> viewModel.setThemeMode(mode) },
            onLanguageChange = { lang -> viewModel.setAppLanguage(lang) },
            onImportLocalMedia = { uris -> viewModel.importLocalMediaUris(uris) },
            onPlayLocalMedia = { entry ->
                requireSignedInForAction {
                    viewModel.dismissProfile()
                    viewModel.playLocalMediaEntry(entry)
                }
            },
            onRemoveLocalMedia = { id -> viewModel.removeLocalMediaEntry(id) },
            onToggleFavoriteCompetition = { comp -> liveViewModel.toggleFavoriteCompetition(comp) },
            onToggleFavoriteTeam = { team -> liveViewModel.toggleFavoriteTeam(team) },
            onOpenTvRemote = if (!runtimeConfig.isAndroidTv) {
                { phoneRemotePhase = PhoneRemoteOverlayPhase.QR_SCANNER }
            } else null,
            onOpenPairPhoneQr = { tvQrOverlayMode = TvQrOverlayMode.PAIR_REMOTE },
            onOpenSignInQr = { tvQrOverlayMode = TvQrOverlayMode.SIGN_IN_WITH_PHONE },
            onOpenBluetoothAudio = { isBluetoothAudioOpen = true },
            businessState = businessState,
            onOpenSubscription = { tabIdx ->
                subscriptionInitialTab = tabIdx
                isSubscriptionSheetOpen = true
            },
            onOpenNotificationSettings = { isNotificationSettingsOpen = true },
            onOpenAdminPanel = {
                adminInitialSection = 0
                isAdminDashboardOpen = true
            }
        )
        } else if (detailMedia != null) {
        val detailShelves by viewModel.detailShelves.collectAsState()
        val bookmarkedIds by viewModel.bookmarkedIds.collectAsState()
        val ownLibraryState by viewModel.ownLibraryState.collectAsState()
        val reminders by viewModel.reminders.collectAsState()
        val ownLibrary = (ownLibraryState as? SocialUiState.Success)?.data.orEmpty()
        val cloudDoc = ownLibrary.firstOrNull {
            it.mediaId == detailMedia.id || it.title.equals(detailMedia.title, ignoreCase = true)
        }
        val isReminderArmed = reminders.any { it.mediaId == detailMedia.id }
        MediaDetailScreen(
            item = detailMedia,
            similarItems = detailShelves.similarMovies,
            recommendedItems = detailShelves.recommendedMovies,
            topRatedItems = detailShelves.topRatedMovies,
            animeItems = detailShelves.anime,
            isBookmarked = bookmarkedIds.contains(detailMedia.id),
            onBack = { viewModel.dismissDetail() },
            onPlayClick = { playable, eps, idx -> gatePlayMedia(playable, eps, idx) },
            onRecommendedClick = { rec -> viewModel.onMediaClicked(rec) },
            onToggleBookmark = { viewModel.toggleBookmark(it) },
            onDownloadClick = { media, url, headers ->
                if (gateDownloadsOrPrompt()) {
                    ensureNotificationPermissionIfNeeded()
                    viewModel.startDownload(media, url, headers)
                }
            },
            onSmartDownloadClick = { media, streamList ->
                if (gateDownloadsOrPrompt()) {
                    ensureNotificationPermissionIfNeeded()
                    viewModel.startBestDownload(media, streamList)
                } else {
                    false
                }
            },
            onBatchDownload = { seriesMedia, batchReq ->
                if (gateDownloadsOrPrompt()) {
                    ensureNotificationPermissionIfNeeded()
                    viewModel.startBatchEpisodeDownloads(seriesMedia, batchReq)
                }
            },
            onFetchStreams = { media, episodeId -> viewModel.fetchStreams(media, episodeId) },
            onFetchDetails = { media -> viewModel.fetchMediaDetails(media) },
            onFetchSubtitles = { media, episodeId -> viewModel.fetchSubtitles(media, episodeId) },
            isAnticipated = cloudDoc?.anticipated == true,
            isReminderArmed = isReminderArmed,
            initialUserRating = cloudDoc?.rating,
            initialUserComment = cloudDoc?.comment,
            onToggleAnticipate = { media -> viewModel.toggleAnticipated(media) },
            onToggleRemindMe = { media ->
                ensureNotificationPermissionIfNeeded()
                viewModel.toggleReleaseReminder(media)
                if (currentUser != null) {
                    businessViewModel.toggleFollow("MEDIA", media.id, media.title)
                }
            },
            onSaveReview = { media, rating, comment ->
                viewModel.saveRatingAndComment(media, rating, comment)
            }
        )
        } else if (activeMangaChapterId != null) {
        val readerState by mangaViewModel.readerState.collectAsState()
        val readingMode by mangaViewModel.readingMode.collectAsState()
        MangaChapterReaderOverlay(
            readerState = readerState,
            chapters = mangaViewModel.availableChaptersForReader(),
            activeChapterId = activeMangaChapterId,
            readingMode = readingMode,
            onCycleReadingMode = { mangaViewModel.cycleReadingMode() },
            onAdjacentChapter = { delta -> mangaViewModel.openAdjacentChapter(delta) },
            onRetry = { mangaViewModel.retryActiveChapter() },
            onBack = { mangaViewModel.dismissReader() }
        )
        } else if (mangaSummary != null) {
        val mangaDetailState by mangaViewModel.detailState.collectAsState()
        val lastReadChapterId by mangaViewModel.lastReadChapterId.collectAsState()
        MangaDetailOverlay(
            summary = mangaSummary,
            detailState = mangaDetailState,
            lastReadChapterId = lastReadChapterId,
            onBack = { mangaViewModel.dismissDetail() },
            onRetry = { mangaViewModel.retryMangaDetail() },
            onChapterClick = { ch ->
                requireSignedInForAction {
                    mangaViewModel.openChapter(ch)
                }
            }
        )
        } else {
        BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useSideRail = isTvOrWideRailLayout(
            isAndroidTv = runtimeConfig.isAndroidTv,
            availableWidthDp = maxWidth.value
        )
        val pagerContent: @Composable (Modifier) -> Unit = { containerModifier ->
            Box(modifier = containerModifier) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 0,
                    userScrollEnabled = !runtimeConfig.isAndroidTv,
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    when (PrimaryTabScreens[pageIndex]) {
                        Screen.Home -> {
                            BeyondHomeScreen(
                                viewModel = viewModel,
                                onNavigate = ::navigateToScreen,
                                onPlayMediaRequested = { gateQuickPlayMedia(it) }
                            )
                        }
                        Screen.Movies -> {
                            val greatMovies by viewModel.greatMovies.collectAsState()
                            val continueWatching by viewModel.continueWatching.collectAsState()
                            val addonFeeds by viewModel.addonFeeds.collectAsState()
                            MoviesScreen(
                                movies = greatMovies,
                                onMovieClick = { viewModel.onMediaClicked(it) },
                                onGenreSelected = { genre -> viewModel.loadCatalogs("movie", genre) },
                                continueWatching = continueWatching,
                                addonFeeds = addonFeeds
                            )
                        }
                        Screen.Live -> {
                            LiveHubScreen(
                                viewModel = liveViewModel,
                                onWatchChannel = { ch -> gatePlayLiveChannel(ch) }
                            )
                        }
                        Screen.Anime -> {
                            val animeCatalog by viewModel.animeCatalog.collectAsState()
                            AnimeMangaScreen(
                                animeList = animeCatalog,
                                onMediaClick = { viewModel.onMediaClicked(it) },
                                mangaViewModel = mangaViewModel
                            )
                        }
                        Screen.Downloads -> {
                            val downloadedMedia by viewModel.downloadedMedia.collectAsState(initial = emptyList())
                            val storageSummary by viewModel.storageSummary.collectAsState()
                            val localMediaQueue by viewModel.localMediaQueue.collectAsState()
                            DownloadsScreen(
                                downloadItems = downloadedMedia,
                                storageSummary = storageSummary,
                                localMediaQueue = localMediaQueue,
                                onImportLocalMedia = { uris -> viewModel.importLocalMediaUris(uris) },
                                onPlayLocalMedia = { entry ->
                                    requireSignedInForAction {
                                        viewModel.playLocalMediaEntry(entry)
                                    }
                                },
                                onRemoveLocalMedia = { id -> viewModel.removeLocalMediaEntry(id) },
                                onPauseDownload = { id -> viewModel.pauseDownload(id) },
                                onResumeDownload = { entity ->
                                    if (gateDownloadsOrPrompt()) {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.resumeDownload(entity)
                                    }
                                },
                                onPlayDownload = { entity ->
                                    requireSignedInForAction {
                                        viewModel.playMedia(
                                            MediaItem(
                                                id = entity.mediaId,
                                                title = entity.title,
                                                overview = "Downloaded offline media on phone storage (${RealDownloadManager.formatFileSize(entity.fileSizeBytes)})",
                                                year = entity.year,
                                                rating = "Offline",
                                                category = entity.category,
                                                posterUrl = entity.posterUrl,
                                                landscapeUrl = entity.backdropUrl ?: entity.posterUrl,
                                                streamUrl = entity.filePath,
                                                localSubtitlePath = entity.subtitleLocalPath,
                                                provider = "Phone Storage"
                                            )
                                        )
                                    }
                                },
                                onDeleteDownload = { id -> viewModel.deleteDownload(id) },
                                onDeleteDownloads = { ids -> viewModel.deleteDownloads(ids) },
                                onDownloadSubtitle = { entity ->
                                    viewModel.downloadSubtitleForOfflineItem(entity) { ok ->
                                        Toast.makeText(
                                            context,
                                            if (ok) "Offline subtitle saved" else "No subtitle available right now",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                        else -> Unit
                    }
                }

                // Animated Search Overlay triggered from Homepage top shelf Search Bar or TV Rail
                androidx.compose.animation.AnimatedVisibility(
                    visible = isSearchOpen,
                    enter = fadeIn() + slideInVertically { it / 10 },
                    exit = fadeOut() + slideOutVertically { it / 10 }
                ) {
                    val continueWatching by viewModel.continueWatching.collectAsState()
                    val greatMovies by viewModel.greatMovies.collectAsState()
                    val topDownloads by viewModel.topDownloads.collectAsState()
                    val animeCatalog by viewModel.animeCatalog.collectAsState()
                    val addonFeeds by viewModel.addonFeeds.collectAsState()
                    val allMedia = remember(continueWatching, greatMovies, topDownloads, animeCatalog, addonFeeds) {
                        (continueWatching + greatMovies + addonFeeds.flatMap { it.items } + topDownloads + animeCatalog)
                            .distinctBy { it.id }
                    }
                    UniversalSearchScreen(
                        allItems = allMedia,
                        onItemClick = { viewModel.onMediaClicked(it) },
                        onSearchOnline = { query -> viewModel.searchOnlineStremio(query) },
                        onLiveChannelClick = { ch -> gatePlayLiveChannel(ch) },
                        onSearchLiveChannels = { query -> liveViewModel.searchLiveChannels(query, limit = 30) },
                        onSearchPlayers = { query -> liveViewModel.searchPlayers(query) },
                        onPlayerClick = { playerResult -> liveViewModel.openPlayerProfileFromSearch(playerResult) },
                        onSearchVideos = { query, token -> BeyondVideoRepository.sharedInstance.searchVideos(query, token) },
                        onLoadSuggestedVideos = {
                            BeyondVideoRepository.sharedInstance.getSuggestedVideos(strings.language.code)
                        },
                        onVideoClick = { video ->
                            requireSignedInForAction {
                                activeWatchVideoSession = ActiveVideoWatchSession(video = video)
                            }
                        },
                        externalQuery = tvSearchQuery,
                        onQueryChanged = { next -> tvSearchQuery = next },
                        onVoiceSearchClick = { launchHardwareVoiceSearch() },
                        modifier = Modifier.fillMaxSize()
                    )
                }

            }
        }

        if (useSideRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                BeyondTvNavigationRail(
                    currentRoute = currentRoute,
                    onNavigate = ::navigateToScreen,
                    onOpenProfile = { viewModel.openProfile() },
                    onOpenPairPhone = { tvQrOverlayMode = TvQrOverlayMode.PAIR_REMOTE },
                    onOpenBluetoothAudio = { isBluetoothAudioOpen = true }
                )
                pagerContent(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                pagerContent(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                BeyondBottomNavigation(
                    currentRoute = currentRoute,
                    onNavigate = ::navigateToScreen,
                    pagerPositionProvider = {
                        if (isSearchOpen) null else (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    }
                )
            }
        }
        }
        }

        if (activePlayer != null) {
            val activePlayerPortrait by liveViewModel.activePlayerPortrait.collectAsState()
            PlayerProfileDialog(
                player = activePlayer,
                resolvedPortrait = activePlayerPortrait,
                onDismiss = { liveViewModel.dismissPlayerProfile() }
            )
        }

        if (isBluetoothAudioOpen) {
            BluetoothAudioDialog(
                onDismiss = { isBluetoothAudioOpen = false },
                isAudioToPhoneActive = isAudioToPhoneActiveUi,
                onToggleAudioToPhone = {
                    handleToggleAudioToPhone(enabled = !isAudioToPhoneActiveUi)
                }
            )
        }

        val hasVisibleAnnouncement = businessState.announcements.any { it.isActive && it.id !in dismissedAnnouncementIds }
        val showUpgradePromoBanner = businessState.globalConfig.promoBannerEnabled &&
            businessState.globalConfig.freeContentConfig.strictPaywallEnabled &&
            !businessState.entitlements.effectiveIsPremium()
        if (!hasFullPageOverlay && !isSearchOpen && pagerState.currentPage == 0 &&
            (showUpgradePromoBanner || (hasVisibleAnnouncement && !businessState.entitlements.effectiveIsPremium()))
        ) {
            PromoAndAnnouncementsBanner(
                config = businessState.globalConfig,
                announcements = businessState.announcements,
                dismissedIds = dismissedAnnouncementIds,
                onDismissAnnouncement = { id -> dismissedAnnouncementIds = dismissedAnnouncementIds + id },
                onActionClick = { route ->
                    when (route) {
                        "PROFILE_REDEEM" -> {
                            subscriptionInitialTab = 1
                            isSubscriptionSheetOpen = true
                        }
                        else -> {
                            subscriptionInitialTab = 0
                            isSubscriptionSheetOpen = true
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp, start = 16.dp, end = 16.dp)
            )
        }

        // App Version Policy Update Prompt
        val updateReq = remember(businessState.versionPolicy) {
            businessState.versionPolicy.evaluate(BuildConfig.VERSION_CODE)
        }
        if (updateReq == AppUpdateRequirement.REQUIRED_UPDATE ||
            (updateReq == AppUpdateRequirement.RECOMMENDED_UPDATE && !dismissedUpdateDialog)
        ) {
            AppVersionUpdateDialog(
                policy = businessState.versionPolicy,
                requirement = updateReq,
                onDismissRecommended = { dismissedUpdateDialog = true }
            )
        }

        // Subtle monochrome OSD feedback pill isolated in its own leaf composable
        BeyondRootOsdHost(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp)
        )

        // Visible TV on-screen pointer cursor isolated in its own leaf composable
        BeyondTvCursorHost(
            touchpadBridge = touchpadBridge,
            isBlocked = phoneRemotePhase != PhoneRemoteOverlayPhase.NONE || isInPipMode
        )

        paywallPromptMessage?.let { msg ->
            PaywallRequiredDialog(
                title = strings.paywallTitle,
                message = msg,
                subscribeLabel = strings.subscribeUpgradeAction,
                redeemLabel = strings.redeemCodeAction,
                closeLabel = strings.closeAction,
                onSubscribe = {
                    paywallPromptMessage = null
                    subscriptionInitialTab = 0
                    isSubscriptionSheetOpen = true
                },
                onRedeemCode = {
                    paywallPromptMessage = null
                    subscriptionInitialTab = 1
                    isSubscriptionSheetOpen = true
                },
                onDismiss = { paywallPromptMessage = null }
            )
        }

        if (showSignInRequiredDialog) {
            AlertDialog(
                onDismissRequest = { showSignInRequiredDialog = false },
                title = {
                    Text(
                        text = strings.signInRequiredActionTitle,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(text = strings.signInRequiredActionBody)
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showSignInRequiredDialog = false
                            triggerGoogleSignInDirect()
                        },
                        modifier = Modifier.testTag("sign_in_required_confirm_button")
                    ) {
                        Text(strings.signInWithGoogle)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSignInRequiredDialog = false }) {
                        Text(strings.closeAction)
                    }
                },
                modifier = Modifier.testTag("sign_in_required_dialog")
            )
        }
    }
}

@Composable
private fun BeyondRootOsdHost(modifier: Modifier = Modifier) {
    val osdFeedback by BeyondRemoteCoordinator.osdFeedback.collectAsState()
    var visibleOsdText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(osdFeedback?.nonce) {
        val fb = osdFeedback ?: return@LaunchedEffect
        visibleOsdText = fb.text
        delay(1_600L)
        if (BeyondRemoteCoordinator.osdFeedback.value?.nonce == fb.nonce) {
            visibleOsdText = null
        }
    }

    val rootOsdText = visibleOsdText
    if (!rootOsdText.isNullOrBlank()) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xE6000000))
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .testTag("tv_remote_root_osd_pill")
        ) {
            Text(
                text = rootOsdText,
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun BeyondTvCursorHost(
    touchpadBridge: TvTouchpadInputBridge,
    isBlocked: Boolean
) {
    val tvCursorState by touchpadBridge.cursorState.collectAsState()

    LaunchedEffect(tvCursorState.visible, tvCursorState.lastInteractionMs) {
        if (tvCursorState.visible) {
            delay(8_500L)
            touchpadBridge.hideCursorIfIdle()
        }
    }

    if (tvCursorState.visible && !isBlocked) {
        TvRemoteCursorOverlay(cursorState = tvCursorState)
    }
}
