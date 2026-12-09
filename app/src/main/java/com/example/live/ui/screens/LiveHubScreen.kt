package com.example.live.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.LiveTv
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.LiveChannel
import com.example.live.domain.models.LiveSectionTab
import com.example.live.domain.usecases.LiveCategoryFolder
import com.example.live.ui.LiveViewModel
import com.example.live.ui.components.ChannelDetailsSheetDialog
import com.example.live.ui.components.LiveChannelGridButton
import com.example.live.ui.components.LiveEmptySetupCard
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.AppLanguage
import com.example.prefs.AppStrings
import com.example.prefs.LocalAppStrings
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.tv.tvFocusable
import kotlinx.coroutines.launch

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
    val coroutineScope = rememberCoroutineScope()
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
    val categorizedDirectory by viewModel.categorizedLiveDirectory.collectAsState()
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
    var openedCategoryFolderId by rememberSaveable { mutableStateOf<String?>(null) }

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

    val isTopLevelCategoriesMode = selectedTab == LiveSectionTab.ALL_CHANNELS &&
        searchQuery.isBlank() &&
        activeFilterCount == 0

    val openedFolder = remember(openedCategoryFolderId, categorizedDirectory.folders, isTopLevelCategoriesMode) {
        if (!isTopLevelCategoriesMode || openedCategoryFolderId.isNullOrBlank()) null
        else categorizedDirectory.folders.firstOrNull {
            it.id == openedCategoryFolderId || it.name.equals(openedCategoryFolderId, ignoreCase = true)
        }
    }

    BackHandler(enabled = selectedTab == LiveSectionTab.ALL_CHANNELS && openedFolder != null) {
        openedCategoryFolderId = null
    }

    LaunchedEffect(Unit) {
        viewModel.onLiveHubOpened()
    }

    val channelRows = remember(displayedChannels) { displayedChannels.chunked(2) }
    val folderRows = remember(categorizedDirectory.folders) { categorizedDirectory.folders.chunked(2) }
    val uncategorizedRows = remember(categorizedDirectory.uncategorizedChannels) {
        categorizedDirectory.uncategorizedChannels.chunked(2)
    }
    val openedFolderRows = remember(openedFolder) { openedFolder?.channels.orEmpty().chunked(2) }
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

    val todayKey = viewModel.todayDateKey()
    val todayAnchorIndex = remember(
        continuousFixtures,
        fixtureError,
        isLoadingOlderFixtures,
        hasMoreOlderFixtures,
        todayKey
    ) {
        if (continuousFixtures.isEmpty()) -1 else {
            val distinctCounts = linkedMapOf<String, MutableSet<String>>()
            continuousFixtures.forEach { mwc ->
                val key = mwc.match.dateKey.ifBlank { "Upcoming" }
                distinctCounts.getOrPut(key) { mutableSetOf() }.add(mwc.match.id)
            }
            val targetDateKey = distinctCounts.keys.firstOrNull { it >= todayKey } ?: distinctCounts.keys.lastOrNull()
            if (targetDateKey == null) -1 else {
                // Inline items above date groups:
                // 0: live_top_header, 1: live_two_step_switcher, 2: live_sticky_search
                var offset = 3
                if (!fixtureError.isNullOrBlank()) offset += 1
                if (isLoadingOlderFixtures || hasMoreOlderFixtures) offset += 1
                for ((k, ids) in distinctCounts) {
                    if (k == targetDateKey) break
                    offset += 1 + ids.size
                }
                offset
            }
        }
    }

    LaunchedEffect(continuousFixtures.isEmpty()) {
        if (continuousFixtures.isEmpty()) {
            hasAutoScrolledToToday = false
        }
    }

    LaunchedEffect(selectedTab, continuousFixtures, todayAnchorIndex, isLoadingFixtures) {
        if (selectedTab != LiveSectionTab.LIVE_MATCHES ||
            hasAutoScrolledToToday ||
            continuousFixtures.isEmpty() ||
            todayAnchorIndex < 0
        ) {
            return@LaunchedEffect
        }
        val hasTodayOrUpcoming = continuousFixtures.any { it.match.dateKey >= todayKey }
        if (!hasTodayOrUpcoming && isLoadingFixtures) {
            return@LaunchedEffect
        }
        if (todayAnchorIndex > 3) {
            runCatching { listState.scrollToItem(index = todayAnchorIndex) }
        }
        kotlinx.coroutines.yield()
        hasAutoScrolledToToday = true
    }

    LaunchedEffect(
        listState,
        selectedTab,
        hasAutoScrolledToToday,
        continuousFixtures.size,
        hasMoreOlderFixtures,
        isLoadingOlderFixtures,
        searchQuery
    ) {
        if (selectedTab != LiveSectionTab.LIVE_MATCHES ||
            !hasAutoScrolledToToday ||
            searchQuery.isNotBlank() ||
            !hasMoreOlderFixtures ||
            isLoadingOlderFixtures
        ) {
            return@LaunchedEffect
        }
        snapshotFlow {
            val firstVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: Int.MAX_VALUE
            firstVisible to listState.isScrollInProgress
        }.collect { (firstVisible, scrolling) ->
            if (hasAutoScrolledToToday &&
                scrolling &&
                continuousFixtures.isNotEmpty() &&
                firstVisible <= 2 &&
                hasMoreOlderFixtures &&
                !isLoadingOlderFixtures
            ) {
                viewModel.loadOlderFixtures()
            }
        }
    }

    // Track scroll direction for compact top reveal bar (shows Top Header + Switcher when slightly scrolled up)
    var revealFloatingHeader by remember { mutableStateOf(false) }
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 12f) {
                    revealFloatingHeader = true
                } else if (available.y < -12f) {
                    revealFloatingHeader = false
                }
                return Offset.Zero
            }
        }
    }
    val isScrolledPastInlineHeader by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 2 }
    }
    val showFloatingTopBar by remember {
        derivedStateOf { revealFloatingHeader && isScrolledPastInlineHeader }
    }

    val todayJumpDirection by remember(selectedTab, todayAnchorIndex) {
        derivedStateOf {
            if (selectedTab != LiveSectionTab.LIVE_MATCHES || todayAnchorIndex < 0) null
            else {
                val firstVisible = listState.firstVisibleItemIndex
                when {
                    firstVisible < todayAnchorIndex - 1 -> 1 // Today is below (↓)
                    firstVisible > todayAnchorIndex + 3 -> -1 // Today is above (↑)
                    else -> null
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .nestedScroll(nestedScrollConnection)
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
            contentPadding = PaddingValues(bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Scrollable Top Header: scrolls naturally when swiping down
            item(key = "live_top_header") {
                LiveTopHeaderBar(
                    isBusy = isProviderBusy || isLoadingFixtures,
                    sidePadding = sidePadding,
                    onRefresh = { viewModel.refreshAll() },
                    refreshTag = "live_refresh_button"
                )
            }

            // Clean 2-Step Monochrome Switcher: [ Fixtures ] | [ Live Channels ]
            item(key = "live_two_step_switcher") {
                LiveTwoStepSwitcherRow(
                    selectedTab = selectedTab,
                    totalChannelCount = totalChannelCount,
                    sidePadding = sidePadding,
                    enableRichMotion = runtimeConfig.enableRichMotion,
                    strings = strings,
                    containerTag = "live_two_step_switcher",
                    tabTagPrefix = "live_tab_",
                    onSelectTab = { tab ->
                        viewModel.selectTab(tab)
                        if (tab == LiveSectionTab.ALL_CHANNELS) {
                            coroutineScope.launch { listState.scrollToItem(0) }
                        }
                    }
                )
            }

            // Sticky Thin Search Bar + Right-Side Filter Button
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
                                        contentDescription = strings.clearSearchAction,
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
                                text = "${strings.matchingLiveChannelsHeader} (${displayedChannels.size})",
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
            } else if (isTopLevelCategoriesMode && openedFolder != null) {
                item(key = "opened_category_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePadding, vertical = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("live_opened_category_header"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(
                            onClick = { openedCategoryFolderId = null },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel)
                        }
                        if (openedFolder.imageUrl.isNotBlank()) {
                            AsyncImage(
                                model = openedFolder.imageUrl,
                                contentDescription = openedFolder.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = openedFolder.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${openedFolder.channels.size} channels",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                items(
                    items = openedFolderRows,
                    key = { pair -> "cat_ch_${pair.joinToString("_") { it.id }}" },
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
            } else if (isTopLevelCategoriesMode && (folderRows.isNotEmpty() || uncategorizedRows.isNotEmpty())) {
                if (folderRows.isNotEmpty()) {
                    item(key = "live_categories_section_title") {
                        Text(
                            text = "Categories (${categorizedDirectory.folders.size})",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = sidePadding, vertical = 4.dp)
                        )
                    }
                    items(
                        items = folderRows,
                        key = { pair -> "folder_row_${pair.joinToString("_") { it.id }}" },
                        contentType = { "folder_row" }
                    ) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiveCategoryFolderCard(
                                folder = pair[0],
                                onClick = { openedCategoryFolderId = pair[0].id },
                                modifier = Modifier.weight(1f)
                            )
                            if (pair.size > 1) {
                                LiveCategoryFolderCard(
                                    folder = pair[1],
                                    onClick = { openedCategoryFolderId = pair[1].id },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Strictly isolated: only uncategorized channels appear outside categories!
                if (uncategorizedRows.isNotEmpty()) {
                    item(key = "live_uncategorized_section_title") {
                        Text(
                            text = "Channels (${categorizedDirectory.uncategorizedChannels.size})",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = sidePadding, vertical = 4.dp)
                        )
                    }
                    items(
                        items = uncategorizedRows,
                        key = { pair -> "uncat_row_${pair.joinToString("_") { it.id }}" },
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
                                        subtitle = strings.syncingLiveChannelsTitle
                                    )
                                }
                            }
                            searchQuery.isNotBlank() && totalChannelCount > 0 -> {
                                LiveEmptySetupCard(
                                    title = strings.noMatchingChannelsMsg,
                                    message = "\"${searchQuery.trim()}\"",
                                    actionLabel = strings.clearSearchAction,
                                    onActionClick = { viewModel.updateSearchQuery("") }
                                )
                            }
                            activeFilterCount > 0 && totalChannelCount > 0 -> {
                                LiveEmptySetupCard(
                                    title = strings.noMatchingChannelsMsg,
                                    message = "$selectedChannelCategory · $selectedCountryRegion · $selectedLanguageFilter",
                                    actionLabel = strings.filterReset,
                                    onActionClick = { viewModel.resetChannelFilters() }
                                )
                            }
                            else -> {
                                LiveEmptySetupCard(
                                    title = strings.syncingLiveChannelsTitle,
                                    message = strings.connectionBeyondError,
                                    actionLabel = strings.retryLabel,
                                    onActionClick = { viewModel.refreshAll() }
                                )
                            }
                        }
                    }
                } else {
                    if (totalChannelCount > displayedChannels.size || searchQuery.isNotBlank()) {
                        item(key = "live_channels_scope_hint") {
                            val hintText = "${displayedChannels.size} / $totalChannelCount"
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
                                        text = strings.loadMoreChannelsAction,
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

        // Scroll-up reveal Header + Switcher when deeply scrolled
        AnimatedVisibility(
            visible = showFloatingTopBar,
            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + slideInVertically { -it },
            exit = fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                    .padding(bottom = 8.dp)
                    .testTag("live_floating_reveal_header")
            ) {
                LiveTopHeaderBar(
                    isBusy = isProviderBusy || isLoadingFixtures,
                    sidePadding = sidePadding,
                    onRefresh = { viewModel.refreshAll() },
                    refreshTag = "live_floating_refresh_button"
                )
                LiveTwoStepSwitcherRow(
                    selectedTab = selectedTab,
                    totalChannelCount = totalChannelCount,
                    sidePadding = sidePadding,
                    enableRichMotion = runtimeConfig.enableRichMotion,
                    strings = strings,
                    containerTag = "live_floating_two_step_switcher",
                    tabTagPrefix = "live_floating_tab_",
                    onSelectTab = { tab ->
                        viewModel.selectTab(tab)
                        revealFloatingHeader = false
                        if (tab == LiveSectionTab.ALL_CHANNELS) {
                            coroutineScope.launch { listState.scrollToItem(0) }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        // Floating "Today ↓" / "Today ↑" pill whenever user scrolls away from Today's anchor
        val jumpDir = todayJumpDirection
        AnimatedVisibility(
            visible = jumpDir != null && todayAnchorIndex >= 0,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp)
        ) {
            val pillLabel = if (jumpDir == -1) strings.todayJumpUpLabel else strings.todayJumpDownLabel
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(24.dp))
                    .clickable {
                        if (todayAnchorIndex >= 0) {
                            coroutineScope.launch {
                                listState.animateScrollToItem(todayAnchorIndex)
                            }
                        }
                    }
                    .testTag("live_today_jump_pill")
            ) {
                Text(
                    text = pillLabel,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp)
                )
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
                                contentDescription = strings.closeAction,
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
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = strings.filterLiveNow,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            val liveLabel = if (liveMatches.isNotEmpty()) {
                                "${strings.liveNowFilterOption} (${liveMatches.size})"
                            } else {
                                strings.liveNowFilterOption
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

                        FilterGroupSection(
                            title = strings.filterSports,
                            options = FILTER_SPORT_OPTIONS,
                            selectedOption = draftCategory,
                            tagPrefix = "filter_sport_",
                            labelForOption = { localizeLiveFilterLabel(it, strings) },
                            onSelect = { option ->
                                draftCategory = if (draftCategory.equals(option, ignoreCase = true)) "All" else option
                            }
                        )

                        FilterGroupSection(
                            title = strings.filterCategories,
                            options = featureCategoryOptions,
                            selectedOption = draftCategory,
                            tagPrefix = "filter_category_",
                            labelForOption = { localizeLiveFilterLabel(it, strings) },
                            onSelect = { option ->
                                draftCategory = if (draftCategory.equals(option, ignoreCase = true)) "All" else option
                            }
                        )

                        FilterGroupSection(
                            title = strings.filterRegion,
                            options = regionOptions,
                            selectedOption = draftRegion,
                            tagPrefix = "filter_region_",
                            labelForOption = { localizeLiveFilterLabel(it, strings) },
                            onSelect = { option ->
                                draftRegion = if (draftRegion.equals(option, ignoreCase = true)) "All Regions" else option
                            }
                        )

                        FilterGroupSection(
                            title = strings.filterLanguages,
                            options = languageOptions,
                            selectedOption = draftLanguage,
                            tagPrefix = "filter_language_",
                            labelForOption = { localizeLiveFilterLabel(it, strings) },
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

@Composable
private fun LiveTopHeaderBar(
    isBusy: Boolean,
    sidePadding: androidx.compose.ui.unit.Dp,
    onRefresh: () -> Unit,
    refreshTag: String
) {
    val strings = LocalAppStrings.current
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
            if (isBusy) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(20.dp)
                )
            } else {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .tvFocusable(shape = CircleShape)
                        .testTag(refreshTag)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = strings.adminRefreshAction,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveTwoStepSwitcherRow(
    selectedTab: LiveSectionTab,
    totalChannelCount: Int,
    sidePadding: androidx.compose.ui.unit.Dp,
    enableRichMotion: Boolean,
    strings: AppStrings,
    containerTag: String,
    tabTagPrefix: String,
    onSelectTab: (LiveSectionTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = sidePadding)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp)
            .testTag(containerTag),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LiveSectionTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                animationSpec = if (enableRichMotion) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                } else {
                    snap()
                },
                label = "liveStepBg_${containerTag}_${tab.name}"
            )
            val popScale by animateFloatAsState(
                targetValue = if (isSelected && enableRichMotion) 1.02f else 1f,
                animationSpec = if (enableRichMotion) spring(dampingRatio = Spring.DampingRatioNoBouncy) else snap(),
                label = "liveStepScale_${containerTag}_${tab.name}"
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
                    .clickable { onSelectTab(tab) }
                    .testTag("$tabTagPrefix${tab.name.lowercase()}"),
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

private fun localizeLiveFilterLabel(option: String, strings: AppStrings): String {
    if (strings.language == AppLanguage.EN) return option
    val ar = strings.language == AppLanguage.AR
    return when (option.lowercase()) {
        "arabic sports" -> if (ar) "رياضة عربية" else "Sports arabes"
        "international sports" -> if (ar) "رياضة عالمية" else "Sports internationaux"
        "football" -> if (ar) "كرة القدم" else "Football"
        "sports" -> if (ar) "رياضة" else "Sports"
        "working" -> if (ar) "قنوات شغالة" else "Fonctionnelles"
        "movies" -> if (ar) "أفلام" else "Films"
        "entertainment" -> if (ar) "ترفيه" else "Divertissement"
        "kids" -> if (ar) "أطفال" else "Enfants"
        "news" -> if (ar) "أخبار" else "Actualités"
        "documentary" -> if (ar) "وثائقي" else "Documentaires"
        "favorites" -> if (ar) "المفضلة" else "Favoris"
        "recent" -> if (ar) "المشاهدة مؤخراً" else "Récents"
        "unavailable" -> if (ar) "غير متاحة" else "Indisponibles"
        "arabic" -> if (ar) "العربية" else "Arabe"
        "english" -> if (ar) "الإنجليزية" else "Anglais"
        "french" -> if (ar) "الفرنسية" else "Français"
        "spanish" -> if (ar) "الإسبانية" else "Espagnol"
        "middle east", "mena" -> if (ar) "الشرق الأوسط" else "Moyen-Orient"
        "north africa" -> if (ar) "شمال أفريقيا" else "Afrique du Nord"
        "europe" -> if (ar) "أوروبا" else "Europe"
        "north america" -> if (ar) "أمريكا الشمالية" else "Amérique du Nord"
        "africa" -> if (ar) "أفريقيا" else "Afrique"
        else -> option
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroupSection(
    title: String,
    options: List<String>,
    selectedOption: String,
    tagPrefix: String,
    labelForOption: (String) -> String = { it },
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
                            text = labelForOption(option),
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

@Composable
private fun LiveCategoryFolderCard(
    folder: LiveCategoryFolder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = modifier
            .height(124.dp)
            .clip(RoundedCornerShape(16.dp))
            .tvFocusable(shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("live_category_folder_${folder.slug}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (folder.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = folder.imageUrl,
                    contentDescription = folder.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(cs.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = folder.name,
                    color = if (folder.imageUrl.isNotBlank()) Color.White else cs.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${folder.channels.size} channels",
                    color = if (folder.imageUrl.isNotBlank()) Color(0xFFE2E8F0) else cs.primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

