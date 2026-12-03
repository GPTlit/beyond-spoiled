package com.example.live.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.example.live.domain.models.LiveSectionTab
import com.example.live.ui.LiveViewModel
import com.example.live.ui.components.ChannelDetailsSheetDialog
import com.example.live.ui.components.LiveChannelGridButton
import com.example.live.ui.components.LiveEmptySetupCard
import com.example.ui.theme.BlackBackground
import com.example.ui.theme.ButtonDarkGray
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiveHubScreen(
    viewModel: LiveViewModel,
    modifier: Modifier = Modifier
) {
    val selectedTab by viewModel.selectedTab.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedChannelCategory by viewModel.selectedChannelCategory.collectAsState()
    val selectedCountryRegion by viewModel.selectedCountryRegion.collectAsState()
    val selectedLanguageFilter by viewModel.selectedLanguageFilter.collectAsState()
    val availableLanguageFilters by viewModel.availableLanguageFilters.collectAsState()
    val favoriteCompetitions by viewModel.favoriteCompetitions.collectAsState()

    val displayedChannels by viewModel.displayedLiveChannels.collectAsState()
    val totalChannelCount by viewModel.totalChannelCount.collectAsState()
    val channelCategories by viewModel.channelCategories.collectAsState()
    val channelEpgMap by viewModel.channelEpgMap.collectAsState()
    val inspectedChannel by viewModel.inspectedChannel.collectAsState()
    val alternateSources by viewModel.activeChannelAlternateSources.collectAsState()
    val continuousFixtures by viewModel.continuousFixtures.collectAsState()
    val liveMatches by viewModel.liveMatchesWithChannels.collectAsState()
    val isLoadingFixtures by viewModel.isLoadingFixtures.collectAsState()
    val fixtureError by viewModel.fixtureError.collectAsState()
    val isProviderBusy by viewModel.isProviderBusy.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.onLiveHubOpened()
    }

    val channelRows = remember(displayedChannels) { displayedChannels.chunked(2) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BlackBackground)
            .statusBarsPadding()
            .testTag("live_hub_screen")
    ) {
        LazyColumn(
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
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Beyond",
                            color = TextPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SurfaceCard)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (liveMatches.isNotEmpty()) "LIVE · ${liveMatches.size}" else "LIVE TV",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isProviderBusy || isLoadingFixtures) {
                            CircularProgressIndicator(
                                color = Color.White,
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
                                    .background(ButtonDarkGray)
                                    .testTag("live_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh Live Feeds",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        IconButton(
                            onClick = { viewModel.openSettings() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(ButtonDarkGray)
                                .testTag("live_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Live Settings",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Clean 2-Step Monochrome Switcher: [ Fixtures ] | [ Live Channels ]
            // Scrolls up cleanly when swiping down while sticky search bar remains pinned
            item(key = "live_two_step_switcher") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ButtonDarkGray)
                        .padding(4.dp)
                        .testTag("live_two_step_switcher"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LiveSectionTab.entries.forEach { tab ->
                        val isSelected = tab == selectedTab
                        val bgColor by animateColorAsState(
                            targetValue = if (isSelected) Color.White else Color.Transparent,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "liveStepBg_${tab.name}"
                        )
                        val popScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.02f else 1f,
                            label = "liveStepScale_${tab.name}"
                        )
                        val labelText = if (tab == LiveSectionTab.ALL_CHANNELS && totalChannelCount > 0) {
                            "${tab.label} ($totalChannelCount)"
                        } else {
                            tab.label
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
                                .clickable { viewModel.selectTab(tab) }
                                .testTag("live_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = labelText,
                                color = if (isSelected) Color.Black else TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Sticky Thin Search Bar: stays pinned at top as everything else scrolls up
            stickyHeader(key = "live_sticky_search") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BlackBackground)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceCard)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search live channels",
                                    color = TextSecondary,
                                    fontSize = 13.5.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { viewModel.updateSearchQuery(it) },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = TextPrimary,
                                    fontSize = 13.5.sp
                                ),
                                cursorBrush = SolidColor(Color.White),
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
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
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
                    onWatchChannel = { viewModel.playLiveChannel(it) },
                    onRefresh = { viewModel.refreshAll() },
                    onOpenSettings = { viewModel.openSettings() },
                    onOpenCompetitionOverview = { viewModel.openCompetitionOverview(it) },
                    onOpenClubOverview = { id, name, logo, comp ->
                        viewModel.openClubOverview(comp, id, name, logo)
                    }
                )
            } else {
                if (channelCategories.size > 1) {
                    item(key = "live_channel_categories") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(channelCategories, key = { it }) { cat ->
                                val active = cat.equals(selectedChannelCategory, ignoreCase = true)
                                val popScale by animateFloatAsState(
                                    targetValue = if (active) 1.04f else 1f,
                                    label = "ch_cat_scale_$cat"
                                )
                                Box(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            scaleX = popScale
                                            scaleY = popScale
                                        }
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(if (active) Color.White else ButtonDarkGray)
                                        .clickable { viewModel.selectChannelCategory(cat) }
                                        .padding(horizontal = 13.dp, vertical = 7.dp)
                                        .testTag("channel_category_${cat.lowercase()}")
                                ) {
                                    Text(
                                        text = cat,
                                        color = if (active) Color.Black else TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "live_channel_regions") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ArabicSportsCatalog.COUNTRY_REGION_FILTERS, key = { it }) { region ->
                            val active = region.equals(selectedCountryRegion, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (active) Color.White else SurfaceCard)
                                    .clickable { viewModel.selectCountryRegion(region) }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                                    .testTag("region_filter_${region.lowercase().replace(' ', '_')}")
                            ) {
                                Text(
                                    text = region,
                                    color = if (active) Color.Black else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                if (availableLanguageFilters.size > 2) {
                    item(key = "live_channel_languages") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(availableLanguageFilters, key = { it }) { lang ->
                                val active = lang.equals(selectedLanguageFilter, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (active) Color.White else SurfaceCard)
                                        .clickable { viewModel.selectLanguageFilter(lang) }
                                        .padding(horizontal = 11.dp, vertical = 5.dp)
                                        .testTag("language_filter_${lang.lowercase().replace(' ', '_')}")
                                ) {
                                    Text(
                                        text = lang,
                                        color = if (active) Color.Black else TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                if (displayedChannels.isEmpty()) {
                    item(key = "live_channels_empty") {
                        if (searchQuery.isNotBlank() && totalChannelCount > 0) {
                            LiveEmptySetupCard(
                                title = "No Matching Channels",
                                message = "No live channels matched \"${searchQuery.trim()}\" in $selectedChannelCategory ($selectedCountryRegion).",
                                actionLabel = "Clear Search",
                                onActionClick = { viewModel.updateSearchQuery("") }
                            )
                        } else {
                            LiveEmptySetupCard(
                                title = "No Live TV Channels Available",
                                message = "Tap Live Settings to connect an M3U playlist, Xtream server, or refresh public Live TV channels.",
                                actionLabel = "Open Live Settings",
                                onActionClick = { viewModel.openSettings() }
                            )
                        }
                    }
                } else {
                    if (totalChannelCount > displayedChannels.size || searchQuery.isNotBlank()) {
                        item(key = "live_channels_scope_hint") {
                            val hintText = if (searchQuery.isBlank()) {
                                "Featured ${displayedChannels.size} of $totalChannelCount channels · Long-press for EPG & mirrors"
                            } else {
                                "Showing ${displayedChannels.size} matches across $totalChannelCount channels"
                            }
                            Text(
                                text = hintText,
                                color = TextSecondary,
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
                        key = { pair -> pair.joinToString("_") { it.id } }
                    ) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiveChannelGridButton(
                                channel = pair[0],
                                onClick = { viewModel.playLiveChannel(pair[0]) },
                                onToggleFavorite = { viewModel.toggleFavorite(pair[0]) },
                                nowNextEpg = channelEpgMap[pair[0].id],
                                onLongClick = { viewModel.inspectChannel(pair[0]) },
                                modifier = Modifier.weight(1f)
                            )
                            if (pair.size > 1) {
                                LiveChannelGridButton(
                                    channel = pair[1],
                                    onClick = { viewModel.playLiveChannel(pair[1]) },
                                    onToggleFavorite = { viewModel.toggleFavorite(pair[1]) },
                                    nowNextEpg = channelEpgMap[pair[1].id],
                                    onLongClick = { viewModel.inspectChannel(pair[1]) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        val inspected = inspectedChannel
        if (inspected != null) {
            ChannelDetailsSheetDialog(
                channel = inspected,
                nowNextEpg = channelEpgMap[inspected.id],
                alternateSources = alternateSources,
                onPlayPrimary = { viewModel.playLiveChannel(inspected) },
                onPlayMirror = { src -> viewModel.playVerifiedMirrorUrl(inspected, src) },
                onDismiss = { viewModel.dismissChannelInspection() }
            )
        }
    }
}
