package com.example

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.beyond.splash.BeyondSplashScreen
import com.example.data.download.DownloadForegroundService
import com.example.performance.DevicePerformanceMonitor
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.LocalAppStrings
import com.example.prefs.ThemeMode
import com.example.prefs.stringsFor
import com.example.ui.BeyondApp
import com.example.ui.WidgetMovieLaunchRequest
import com.example.ui.home.HomeViewModel
import com.example.ui.theme.BeyondSpoiledTheme
import com.example.widget.BeyondMovieWidgetProvider

class MainActivity : ComponentActivity() {
    private var isInPipModeState by mutableStateOf(false)
    private var requestedRouteState by mutableStateOf<String?>(null)
    private var requestedRouteNonce by mutableIntStateOf(0)
    private var widgetMovieRequestState by mutableStateOf<WidgetMovieLaunchRequest?>(null)
    private var notificationDeepLinkState by mutableStateOf<com.example.beyond.notifications.BeyondNotificationDeepLink?>(null)
    private var voiceSearchTriggerNonce by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DevicePerformanceMonitor.init(this)
        extractRequestedRoute(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )
        setContent {
            val homeViewModel: HomeViewModel = viewModel()
            val themeMode by homeViewModel.themeMode.collectAsState()
            val appLanguage by homeViewModel.appLanguage.collectAsState()
            val runtimeConfig by DevicePerformanceMonitor.config.collectAsState()

            val systemDark = isSystemInDarkTheme()
            val useDark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }

            DisposableEffect(useDark) {
                if (useDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.BLACK),
                        navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
                        navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE)
                    )
                }
                onDispose {}
            }

            var showSplash by remember {
                mutableStateOf(
                    requestedRouteState == null &&
                        widgetMovieRequestState == null &&
                        notificationDeepLinkState == null &&
                        !Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
                )
            }

            val strings = remember(appLanguage) { stringsFor(appLanguage) }
            val layoutDir = if (appLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalAppStrings provides strings,
                LocalLayoutDirection provides layoutDir,
                LocalAdaptiveRuntimeConfig provides runtimeConfig
            ) {
                BeyondSpoiledTheme(themeMode = themeMode) {
                    if (showSplash) {
                        BeyondSplashScreen(onFinished = { showSplash = false })
                    } else {
                        BeyondApp(
                            viewModel = homeViewModel,
                            isInPipMode = isInPipModeState,
                            requestedRoute = requestedRouteState,
                            requestedRouteNonce = requestedRouteNonce,
                            widgetMovieLaunchRequest = widgetMovieRequestState,
                            notificationDeepLink = notificationDeepLinkState,
                            voiceSearchTriggerNonce = voiceSearchTriggerNonce
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        DevicePerformanceMonitor.refreshDynamicSignals(this)
        com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueImmediate(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        DevicePerformanceMonitor.refreshDynamicSignals(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractRequestedRoute(intent)
    }

    private fun extractRequestedRoute(intent: Intent?) {
        val route = intent?.getStringExtra(DownloadForegroundService.EXTRA_START_ROUTE)
        if (!route.isNullOrBlank()) {
            requestedRouteState = route
            requestedRouteNonce += 1
        }
        val movieId = intent?.getStringExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_ID)
        val movieTitle = intent?.getStringExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_TITLE)
        if (!movieId.isNullOrBlank() && !movieTitle.isNullOrBlank()) {
            requestedRouteNonce += 1
            widgetMovieRequestState = WidgetMovieLaunchRequest(
                id = movieId,
                title = movieTitle,
                posterUrl = intent.getStringExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_POSTER),
                year = intent.getStringExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_YEAR).orEmpty(),
                overview = intent.getStringExtra(BeyondMovieWidgetProvider.EXTRA_WATCH_MOVIE_OVERVIEW).orEmpty(),
                nonce = requestedRouteNonce
            )
        }
        val notifType = intent?.getStringExtra(com.example.beyond.notifications.BeyondFirebaseMessagingService.EXTRA_NOTIF_TYPE)
        if (!notifType.isNullOrBlank()) {
            requestedRouteNonce += 1
            notificationDeepLinkState = com.example.beyond.notifications.BeyondNotificationDeepLink(
                type = notifType,
                targetId = intent.getStringExtra(com.example.beyond.notifications.BeyondFirebaseMessagingService.EXTRA_NOTIF_TARGET_ID).orEmpty(),
                category = intent.getStringExtra(com.example.beyond.notifications.BeyondFirebaseMessagingService.EXTRA_NOTIF_CATEGORY).orEmpty(),
                nonce = requestedRouteNonce
            )
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOICE_ASSIST,
                KeyEvent.KEYCODE_ASSIST -> {
                    voiceSearchTriggerNonce += 1
                    return true
                }
                KeyEvent.KEYCODE_SEARCH -> {
                    voiceSearchTriggerNonce += 1
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onSearchRequested(): Boolean {
        voiceSearchTriggerNonce += 1
        return true
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState = isInPictureInPictureMode
    }
}
