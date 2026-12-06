package com.example.live.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.LiveChannel
import com.example.live.domain.models.LiveSectionTab
import com.example.live.ui.LiveViewModel
import com.example.live.ui.components.ChannelDetailsSheetDialog
import com.example.live.ui.components.LiveChannelGridButton
import com.example.live.ui.components.LiveEmptySetupCard
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.LocalAppStrings
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.tv.tvFocusable

private val FILTER_SPORT_OPTIONS = listOf("Arabic Sports", "International Sports", "Football", "Sports")
private val FILTER_DEFAULT_FEATURES = listOf(
    "Working", "Movies", "Entertainment", "Kids", "News", "Documentary", "Favorites", "Recent", "Unavailable"
)
private val FILTER_LANGUAGE_OPTIONS = listOf("Arabic", "English", "French", "Spanish")

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveHubScreen(
    viewModel: LiveViewModel,
    onWatchChannel: (LiveChannel) -> Unit = { viewModel.playLiveChannel(it) },
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val sidePadding = if (runtimeConfig.isAndroidTv) 28.dp else 16.dp
    val selectedTab by viewModel.selectedTab.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedChannelCategory by viewModel.selectedChannelCategory.collectAsState()
    val selectedCountryRegion by viewModel.selectedCountryRegion.collectAsState()
    val selectedLanguageFilter by viewModel.selectedLanguageFilter.collectAsState()
    val liveOnlyFilter by viewModel.liveOnlyFilter.collectAsState()
    val availableLanguageFilters by viewModel.availableLanguageFilters.collectAsState()
    val favoriteCompetitions by viewModel.favoriteCompetitions.collectAsState()

    val displayedChannels by viewModel.displayedLiveChannels.collectAsState()
    val totalChannelCount by viewModel.totalChannelCount.collectAsState()
    val channelCategories by viewModel.channelCategories.collectAsState()
    val inspectedChannel by viewModel.inspectedChannel.collectAsState()
    val alternateSources by viewModel.activeChannelAlternateSources.collectAsState()
    val continuousFixtures by viewModel.continuousFixtures.collectAsState()
    val liveMatches by viewModel.liveMatchesWithChannels.collectAsState()
    val isLoadingFixtures by viewModel.isLoadingFixtures.collectAsState()
    val fixtureError by viewModel.fixtureError.collectAsState()
    val isProviderBusy by viewModel.isProviderBusy.collectAsState()
    val hasMoreRemoteChannels by viewModel.hasMoreRemoteChannels.collectAsState()
    val isLoadingMoreChannels by viewModel.isLoadingMoreChannels.collectAsState()
    val isLoadingOlderFixtures by viewModel.isLoadingOlderFixtures.collectAsState()
    val hasMoreOlderFixtures by viewModel.hasMoreOlderFixtures.collectAsState()

    var showFilterSheet by remember { mutableStateOf(false) }

    val activeFilterCount = remember(
        selectedChannelCategory,
        selectedCountryRegion,
        selectedLanguageFilter,
        liveOnlyFilter
    ) {
        var count = 0
        if (!selectedChannelCategory.equals("All", ignoreCase = true)) count++
        if (!selectedCountryRegion.equals("All Regions", ignoreCase = true)) count++
        if (!selectedLanguageFilter.equals("All Languages", ignoreCase = true)) count++
        if (liveOnlyFilter) count++
        count
    }

    LaunchedEffect(Unit) {
        viewModel.onLiveHubOpened()
    }

    val channelRows = remember(displayedChannels) { displayedChannels.chunked(2) }
    val listState = rememberLazyListState()

    LaunchedEffect(listState, selectedTab, channelRows.size, hasMoreRemoteChannels, isLoadingMoreChannels) {
        if (selectedTab != LiveSectionTab.ALL_CHANNELS || !hasMoreRemoteChannels || isLoadingMoreChannels) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to layout.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (totalItems > 4 && lastVisible >= totalItems - 6 && hasMoreRemoteChannels && !isLoadingMoreChannels) {
                viewModel.loadMoreRemoteChannels()
            }
        }
    }

    var hasAutoScrolledToToday by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(selectedTab, continuousFixtures) {
        if (selectedTab != LiveSectionTab.LIVE_MATCHES || hasAutoScrolledToToday || continuousFixtures.isEmpty()) {
            return@LaunchedEffect
        }
        val todayKey = viewModel.todayDateKey()
        val distinctKeys = continuousFixtures.map { it.match.dateKey.ifBlank { "Upcoming" } }.distinct()
        val targetDateKey = distinctKeys.firstOrNull { it >= todayKey } ?: distinctKeys.lastOrNull()
        if (targetDateKey != null) {
            val targetItemKey = "fixture_date_hdr_$targetDateKey"
            val idx = listState.layoutInfo.totalItemsCount.takeIf { it > 0 }?.let {
                // Header items occupy: 0 = live_top_header, 1 = live_two_step_switcher, 2 = stickyHeader, 3 = LoadEarlier?, then date groups
                val keysBeforeTarget = distinctKeys.indexOf(targetDateKey)
                val matchesBeforeTarget = continuousFixtures.count { (it.match.dateKey.ifBlank { "Upcoming" }) < targetDateKey }
                val loadEarlierOffset = if (hasMoreOlderFixtures || isLoadingOlderFixtures) 1 else 0
                val estimatedIdx = 3 + loadEarlierOffset + keysBeforeTarget + matchesBeforeTarget
                estimatedIdx.coerceAtLeast(3)
            }
            hasAutoScrolledToToday = true
            if (idx != null && distinctKeys.indexOf(targetDateKey) > 0) {
                runCatching { listState.scrollToItem(index = idx) }
            }
        }
    }

    LaunchedEffect(
        listState,
        selectedTab,
        continuousFixtures.size,
        hasMoreOlderFixtures,
        isLoadingOlderFixtures,
        searchQuery
    ) {
        if (selectedTab != LiveSectionTab.LIVE_MATCHES ||
            searchQuery.isNotBlank() ||
            !hasMoreOlderFixtures ||
            isLoadingOlderFixtures
        ) {
            return@LaunchedEffect
        }
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.visibleItemsInfo.firstOrNull()?.index ?: Int.MAX_VALUE
        }.collect { firstVisible ->
            if (continuousFixtures.isNotEmpty() && firstVisible <= 3 && hasMoreOlderFixtures && !isLoadingOlderFixtures) {
                viewModel.loadOlderFixtures()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("live_hub_screen")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag(
                    if (selectedTab == LiveSectionTab.LIVE_MATCHES) {
                        "football_matches_section"
                    } else {
                        "live_channels_grid"
                    }
                ),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Scrollable Top Header: scrolls up when swiping down
            item(key = "live_top_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePadding, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Beyond",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isProviderBusy || isLoadingFixtures) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(20.dp)
                            )
                        } else {
                            IconButton(
                                onClick = { viewModel.refreshAll() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .tvFocusable(shape = CircleShape)
                                    .testTag("live_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh Live Feeds",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Clean 2-Step Monochrome Switcher: [ Fixtures ] | [ Live Channels ]
            item(key = "live_two_step_switcher") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePadding)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp)
                        .testTag("live_two_step_switcher"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LiveSectionTab.entries.forEach { tab ->
                        val isSelected = tab == selectedTab
                        val bgColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            animationSpec = if (runtimeConfig.enableRichMotion) {
                                spring(stiffness = Spring.StiffnessMediumLow)
                            } else {
                                snap()
                            },
                            label = "liveStepBg_${tab.name}"
                        )
                        val popScale by animateFloatAsState(
                            targetValue = if (isSelected && runtimeConfig.enableRichMotion) 1.02f else 1f,
                            animationSpec = if (runtimeConfig.enableRichMotion) spring() else snap(),
                            label = "liveStepScale_${tab.name}"
                        )
                        val tabTitle = when (tab) {
                            LiveSectionTab.LIVE_MATCHES -> strings.liveMatchesTab
                            LiveSectionTab.ALL_CHANNELS -> strings.liveChannelsTab
                        }
                        val labelText = if (tab == LiveSectionTab.ALL_CHANNELS && totalChannelCount > 0) {
                            "$tabTitle ($totalChannelCount)"
                        } else {
                            tabTitle
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .graphicsLayer {
                                    scaleX = popScale
                                    scaleY = popScale
                                }
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgColor)
                                .tvFocusable(shape = RoundedCornerShape(10.dp))
                                .clickable { viewModel.selectTab(tab) }
                                .testTag("live_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = labelText,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Sticky Thin Search Bar + Right-Side YouTube-style Filter Button
            stickyHeader(key = "live_sticky_search") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = sidePadding, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = strings.searchLiveChannels,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 13.5.sp,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.updateSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.5.sp
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("live_search_field")
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { viewModel.updateSearchQuery("") },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear Search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Box(contentAlignment = Alignment.TopEnd) {
                            IconButton(
                                onClick = { showFilterSheet = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (activeFilterCount > 0) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .tvFocusable(shape = RoundedCornerShape(12.dp))
                                    .testTag("live_filter_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = strings.filterTitle,
                                    tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (activeFilterCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .padding(2.dp)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$activeFilterCount",
                                        color = MaterialTheme.colorScheme.onSecondary,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedTab == LiveSectionTab.LIVE_MATCHES) {
                continuousFootballFixturesItems(
                    matches = continuousFixtures,
                    favoriteCompetitions = favoriteCompetitions,
                    isLoading = isLoadingFixtures,
                    errorMessage = fixtureError,
                    onMatchClick = { viewModel.openMatchDetail(it.match) },
                    onWatchChannel = { onWatchChannel(it) },
                    onRefresh = { viewModel.refreshAll() },
                    onOpenSettings = { viewModel.openSettings() },
                    onOpenCompetitionOverview = { viewModel.openCompetitionOverview(it) },
                    onOpenClubOverview = { id, name, logo, comp ->
                        viewModel.openClubOverview(comp, id, name, logo)
                    },
                    isLoadingOlder = isLoadingOlderFixtures,
                    hasMoreOlder = hasMoreOlderFixtures,
                    onLoadOlder = { viewModel.loadOlderFixtures() }
                )
                if (searchQuery.isNotBlank() && (displayedChannels.isNotEmpty() || isLoadingMoreChannels)) {
                    item(key = "live_matches_search_channels_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding, vertical = 6.dp)
                                .testTag("live_matches_search_channels_section"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Matching Live Channels (${displayedChannels.size})",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (isLoadingMoreChannels) {
                                BeyondWaveLoader(
                                    width = 48.dp,
                                    height = 10.dp,
                                    fontSizeSp = 9f
                                )
                            }
                        }
                    }
                    items(
                        items = channelRows,
                        key = { pair -> "fixture_search_ch_${pair.joinToString("_") { it.id }}" }
                    ) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiveChannelGridButton(
                                channel = pair[0],
                                onClick = { onWatchChannel(pair[0]) },
                                onToggleFavorite = { viewModel.toggleFavorite(pair[0]) },
                                onLongClick = { viewModel.inspectChannel(pair[0]) },
                                modifier = Modifier.weight(1f)
                            )
                            if (pair.size > 1) {
                                LiveChannelGridButton(
                                    channel = pair[1],
                                    onClick = { onWatchChannel(pair[1]) },
                                    onToggleFavorite = { viewModel.toggleFavorite(pair[1]) },
                                    onLongClick = { viewModel.inspectChannel(pair[1]) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                if (displayedChannels.isEmpty()) {
                    item(key = "live_channels_empty") {
                        when {
                            isLoadingMoreChannels || isProviderBusy -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BeyondInfinityLoader(
                                        subtitle = if (searchQuery.isNotBlank()) {
                                            "Searching live channels…"
                                        } else {
                                            "Loading Live TV channels…"
                                        }
                                    )
                                }
                            }
                            searchQuery.isNotBlank() && totalChannelCount > 0 -> {
                                LiveEmptySetupCard(
                                    title = "No Matching Channels",
                                    message = "No live channels matched \"${searchQuery.trim()}\" in $selectedChannelCategory ($selectedCountryRegion).",
                                    actionLabel = "Clear Search",
                                    onActionClick = { viewModel.updateSearchQuery("") }
                                )
                            }
                            activeFilterCount > 0 && totalChannelCount > 0 -> {
                                LiveEmptySetupCard(
                                    title = "No Matching Channels",
                                    message = "Try adjusting or resetting your channel filters ($selectedChannelCategory · $selectedCountryRegion · $selectedLanguageFilter).",
                                    actionLabel = strings.filterReset,
                                    onActionClick = { viewModel.resetChannelFilters() }
                                )
                            }
                            else -> {
                                LiveEmptySetupCard(
                                    title = "Syncing Live TV Channels",
                                    message = "Tap Refresh to sync priority Arabic & international Live TV streams.",
                                    actionLabel = "Refresh Channels",
                                    onActionClick = { viewModel.refreshAll() }
                                )
                            }
                        }
                    }
                } else {
                    if (totalChannelCount > displayedChannels.size || searchQuery.isNotBlank()) {
                        item(key = "live_channels_scope_hint") {
                            val hintText = if (searchQuery.isBlank()) {
                                "Showing ${displayedChannels.size} of $totalChannelCount channels · Search finds all $totalChannelCount"
                            } else {
                                "Showing ${displayedChannels.size} matches across $totalChannelCount channels"
                            }
                            Text(
                                text = hintText,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 2.dp)
                                    .testTag("live_channels_scope_hint")
                            )
                        }
                    }
                    items(
                        items = channelRows,
                        key = { pair -> pair.joinToString("_") { it.id } },
                        contentType = { "channel_row" }
                    ) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiveChannelGridButton(
                                channel = pair[0],
                                onClick = { onWatchChannel(pair[0]) },
                                onToggleFavorite = { viewModel.toggleFavorite(pair[0]) },
                                onLongClick = { viewModel.inspectChannel(pair[0]) },
                                modifier = Modifier.weight(1f)
                            )
                            if (pair.size > 1) {
                                LiveChannelGridButton(
                                    channel = pair[1],
                                    onClick = { onWatchChannel(pair[1]) },
                                    onToggleFavorite = { viewModel.toggleFavorite(pair[1]) },
                                    onLongClick = { viewModel.inspectChannel(pair[1]) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    if (hasMoreRemoteChannels || isLoadingMoreChannels) {
                        item(key = "live_channels_load_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = sidePadding, vertical = 6.dp)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .tvFocusable(shape = RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isLoadingMoreChannels) {
                                        viewModel.loadMoreRemoteChannels()
                                    }
                                    .testTag("load_more_channels_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMoreChannels) {
                                    BeyondWaveLoader(
                                        width = 56.dp,
                                        height = 12.dp,
                                        fontSizeSp = 10f
                                    )
                                } else {
                                    Text(
                                        text = "Load More Channels",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showFilterSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            var draftCategory by remember(selectedChannelCategory) { mutableStateOf(selectedChannelCategory) }
            var draftRegion by remember(selectedCountryRegion) { mutableStateOf(selectedCountryRegion) }
            var draftLanguage by remember(selectedLanguageFilter) { mutableStateOf(selectedLanguageFilter) }
            var draftLiveOnly by remember(liveOnlyFilter) { mutableStateOf(liveOnlyFilter) }

            val featureCategoryOptions = remember(channelCategories) {
                (FILTER_DEFAULT_FEATURES + channelCategories)
                    .filterNot { cat ->
                        cat.equals("All", ignoreCase = true) ||
                            FILTER_SPORT_OPTIONS.any { it.equals(cat, ignoreCase = true) }
                    }
                    .distinctBy { it.lowercase() }
            }
            val regionOptions = remember {
                ArabicSportsCatalog.COUNTRY_REGION_FILTERS.filterNot {
                    it.equals("All Regions", ignoreCase = true)
                }
            }
            val languageOptions = remember(availableLanguageFilters) {
                (FILTER_LANGUAGE_OPTIONS + availableLanguageFilters)
                    .filterNot { it.equals("All Languages", ignoreCase = true) }
                    .distinctBy { it.lowercase() }
            }

            ModalBottomSheet(
                onDismissRequest = { showFilterSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("live_filter_sheet")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.filterTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { showFilterSheet = false },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .testTag("live_filter_scroll"),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Live Status Toggle (replaces visible LIVE badge/button on main screen)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = strings.filterLiveNow,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            val liveLabel = if (liveMatches.isNotEmpty()) {
                                "Live Now (${liveMatches.size})"
                            } else {
                                "Live Now"
                            }
                            FilterChip(
                                selected = draftLiveOnly,
                                onClick = { draftLiveOnly = !draftLiveOnly },
                                label = {
                                    Text(
                                        text = liveLabel,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (draftLiveOnly) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                leadingIcon = if (draftLiveOnly) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.testTag("filter_live_only")
                            )
                        }

                        // Sports Section
                        FilterGroupSection(
                            title = strings.filterSports,
                            options = FILTER_SPORT_OPTIONS,
                            selectedOption = draftCategory,
                            tagPrefix = "filter_sport_",
                            onSelect = { option ->
                                draftCategory = if (draftCategory.equals(option, ignoreCase = true)) "All" else option
                            }
                        )

                        // Categories & Channel Features Section (Working, Movies, Kids, Favorites, Recent, etc.)
                        FilterGroupSection(
                            title = strings.filterCategories,
                            options = featureCategoryOptions,
                            selectedOption = draftCategory,
                            tagPrefix = "filter_category_",
                            onSelect = { option ->
                                draftCategory = if (draftCategory.equals(option, ignoreCase = true)) "All" else option
                            }
                        )

                        // Region Section (All Regions)
                        FilterGroupSection(
                            title = strings.filterRegion,
                            options = regionOptions,
                            selectedOption = draftRegion,
                            tagPrefix = "filter_region_",
                            onSelect = { option ->
                                draftRegion = if (draftRegion.equals(option, ignoreCase = true)) "All Regions" else option
                            }
                        )

                        // Languages Section (All Languages)
                        FilterGroupSection(
                            title = strings.filterLanguages,
                            options = languageOptions,
                            selectedOption = draftLanguage,
                            tagPrefix = "filter_language_",
                            onSelect = { option ->
                                draftLanguage = if (draftLanguage.equals(option, ignoreCase = true)) "All Languages" else option
                            }
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                draftCategory = "All"
                                draftRegion = "All Regions"
                                draftLanguage = "All Languages"
                                draftLiveOnly = false
                                viewModel.resetChannelFilters()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("live_filter_reset")
                        ) {
                            Text(
                                text = strings.filterReset,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Button(
                            onClick = {
                                viewModel.applyChannelFilters(
                                    category = draftCategory,
                                    region = draftRegion,
                                    language = draftLanguage,
                                    liveOnly = draftLiveOnly
                                )
                                val hasChannelFilter = !draftCategory.equals("All", true) ||
                                    !draftRegion.equals("All Regions", true) ||
                                    !draftLanguage.equals("All Languages", true)
                                if (selectedTab == LiveSectionTab.LIVE_MATCHES && hasChannelFilter) {
                                    viewModel.selectTab(LiveSectionTab.ALL_CHANNELS)
                                } else if (selectedTab == LiveSectionTab.ALL_CHANNELS && !hasChannelFilter && draftLiveOnly) {
                                    viewModel.selectTab(LiveSectionTab.LIVE_MATCHES)
                                }
                                showFilterSheet = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("live_filter_apply")
                        ) {
                            Text(
                                text = strings.filterApply,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        val inspected = inspectedChannel
        if (inspected != null) {
            ChannelDetailsSheetDialog(
                channel = inspected,
                nowNextEpg = null,
                alternateSources = alternateSources,
                onPlayPrimary = { onWatchChannel(inspected) },
                onPlayMirror = { src -> viewModel.playVerifiedMirrorUrl(inspected, src) },
                onDismiss = { viewModel.dismissChannelInspection() }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroupSection(
    title: String,
    options: List<String>,
    selectedOption: String,
    tagPrefix: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                val selected = selectedOption.equals(option, ignoreCase = true)
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(option) },
                    label = {
                        Text(
                            text = option,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    leadingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.testTag("$tagPrefix${option.lowercase().replace(' ', '_')}")
                )
            }
        }
    }
}
