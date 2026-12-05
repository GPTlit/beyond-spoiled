package com.example.ui.home

import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.LocalAppStrings
import com.example.ui.cast.CastDialog
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.details.OverflowActionSheet
import com.example.ui.navigation.Screen
import com.example.ui.tv.tvFocusable
import kotlinx.coroutines.delay

@Composable
fun BeyondHomeScreen(
    viewModel: HomeViewModel,
    onNavigate: (Screen) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentUser by viewModel.currentUser.collectAsState()
    val continueWatching by viewModel.continueWatching.collectAsState()
    val addonFeeds by viewModel.addonFeeds.collectAsState()
    val heroItems by viewModel.heroSpotlightItems.collectAsState()
    val isLoadingFeeds by viewModel.isLoadingFeeds.collectAsState()

    val overflowMedia by viewModel.overflowMedia.collectAsState()
    val isCastDialogOpen by viewModel.isCastDialogOpen.collectAsState()
    val listState = rememberLazyListState()
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val horizontalPad = if (runtimeConfig.isAndroidTv) 28.dp else 16.dp

    var heroIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(heroItems, runtimeConfig.enableAutoHeroRotation, lifecycleOwner) {
        heroIndex = 0
        if (runtimeConfig.enableAutoHeroRotation && heroItems.size > 1) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(runtimeConfig.heroRotationIntervalMs)
                    heroIndex = (heroIndex + 1) % heroItems.size
                }
            }
        }
    }

    val strings = LocalAppStrings.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("beyond_home_screen")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = if (runtimeConfig.isAndroidTv) 36.dp else 28.dp)
        ) {
            item(key = "home_header", contentType = "header") {
                BeyondHeader(
                    currentUser = currentUser,
                    onProfileClick = { viewModel.openProfile() }
                )
            }

            item(key = "home_search_shelf", contentType = "search") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad, vertical = 6.dp)
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .tvFocusable(shape = RoundedCornerShape(14.dp), focusScale = 1.015f)
                        .clickable { onNavigate(Screen.Search) }
                        .padding(horizontal = 14.dp)
                        .testTag("home_search_bar"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Search movies, shows, anime, live TV...",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            val activeHero = heroItems.getOrNull(heroIndex.coerceIn(0, (heroItems.size - 1).coerceAtLeast(0)))
            if (activeHero != null) {
                item(key = "hero_spotlight_slot", contentType = "hero") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (runtimeConfig.enableRichMotion) {
                            Crossfade(targetState = activeHero, label = "hero_rotate") { hero ->
                                HeroSpotlightBanner(
                                    item = hero,
                                    onPlayClick = { viewModel.quickPlayOrOpenDetails(it) },
                                    onDetailsClick = { viewModel.onMediaClicked(it) }
                                )
                            }
                        } else {
                            HeroSpotlightBanner(
                                item = activeHero,
                                onPlayClick = { viewModel.quickPlayOrOpenDetails(it) },
                                onDetailsClick = { viewModel.onMediaClicked(it) }
                            )
                        }
                        if (heroItems.size > 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("hero_rotation_dots"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                heroItems.forEachIndexed { idx, _ ->
                                    val selected = idx == heroIndex
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .height(5.dp)
                                            .width(if (selected) 18.dp else 6.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.onBackground
                                                else MaterialTheme.colorScheme.outlineVariant
                                            )
                                            .tvFocusable(shape = RoundedCornerShape(4.dp), borderWidth = 1.5.dp, focusScale = 1.15f)
                                            .clickable { heroIndex = idx }
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }
            }

            if (continueWatching.isNotEmpty()) {
                item(key = "continue_watching_section", contentType = "continue_watching") {
                    ContinueWatchingSection(
                        items = continueWatching,
                        onItemClick = { viewModel.quickPlayOrOpenDetails(it) },
                        onOverflowClick = { viewModel.openOverflow(it) }
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                }
            }

            if (addonFeeds.isNotEmpty()) {
                items(
                    items = addonFeeds,
                    key = { feed -> "${feed.addonId}_${feed.catalogId}_${feed.type}" },
                    contentType = { "catalog_row" }
                ) { feed ->
                    AddonCatalogSection(
                        feed = feed,
                        onItemClick = { viewModel.onMediaClicked(it) }
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                }
            } else if (isLoadingFeeds) {
                item(key = "home_loading", contentType = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BeyondInfinityLoader(
                            subtitle = "Loading real catalogs from your Beyond add-ons..."
                        )
                    }
                }
            } else {
                item(key = "home_empty_addons", contentType = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No Catalog Feeds Loaded",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.connectionBeyondError,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { viewModel.refreshFeeds() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(strings.retryLabel, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.openAddons() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Text("Open Add-ons")
                        }
                    }
                }
            }
        }

        OverflowActionSheet(
            item = overflowMedia,
            onDismiss = { viewModel.dismissOverflow() },
            onRemoveFromContinue = { viewModel.removeFromContinueWatching(it) },
            onViewDetails = {
                viewModel.dismissOverflow()
                viewModel.onMediaClicked(it)
            }
        )

        CastDialog(
            isOpen = isCastDialogOpen,
            onDismiss = { viewModel.dismissCastDialog() }
        )
    }
}
