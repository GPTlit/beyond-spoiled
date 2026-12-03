package com.example

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.beyond.splash.BeyondSplashScreen
import com.example.data.download.DownloadForegroundService
import com.example.ui.BeyondApp
import com.example.ui.WidgetMovieLaunchRequest
import com.example.ui.theme.BeyondSpoiledTheme
import com.example.widget.BeyondMovieWidgetProvider

class MainActivity : ComponentActivity() {
    private var isInPipModeState by mutableStateOf(false)
    private var requestedRouteState by mutableStateOf<String?>(null)
    private var requestedRouteNonce by mutableIntStateOf(0)
    private var widgetMovieRequestState by mutableStateOf<WidgetMovieLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractRequestedRoute(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )
        setContent {
            var showSplash by remember {
                mutableStateOf(
                    requestedRouteState == null &&
                        widgetMovieRequestState == null &&
                        !Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
                )
            }
            BeyondSpoiledTheme {
                if (showSplash) {
                    BeyondSplashScreen(onFinished = { showSplash = false })
                } else {
                    BeyondApp(
                        isInPipMode = isInPipModeState,
                        requestedRoute = requestedRouteState,
                        requestedRouteNonce = requestedRouteNonce,
                        widgetMovieLaunchRequest = widgetMovieRequestState
                    )
                }
            }
        }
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
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState = isInPictureInPictureMode
    }
}
