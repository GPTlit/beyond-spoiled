package com.example.ui.search

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.live.data.models.LiveChannel
import com.example.live.portraits.PlayerSearchResult
import com.example.live.ui.components.PlayerAvatarPortrait
import com.example.live.ui.components.ScoreCenterColors
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.performance.rememberBoundedImageRequest
import com.example.prefs.LocalAppStrings
import com.example.ui.video.BeyondVideoSearchResultCard
import com.example.video.BeyondVideoItem
import com.example.video.BeyondVideoStrings
import com.example.video.VideoSearchPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SearchScopeFilter {
    ALL, VIDEOS, CATALOG, LIVE, PLAYERS
}

@Composable
fun UniversalSearchScreen(
    allItems: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    onSearchOnline: (suspend (String) -> List<MediaItem>)? = null,
    initialQuery: String = "",
    liveChannels: List<LiveChannel> = emptyList(),
    onLiveChannelClick: ((LiveChannel) -> Unit)? = null,
    onSearchLiveChannels: (suspend (String) -> List<LiveChannel>)? = null,
    onSearchPlayers: (suspend (String) -> List<PlayerSearchResult>)? = null,
    onPlayerClick: ((PlayerSearchResult) -> Unit)? = null,
    onSearchVideos: (suspend (String, String?) -> VideoSearchPage)? = null,
    onLoadSuggestedVideos: (suspend () -> List<BeyondVideoItem>)? = null,
    onVideoClick: ((BeyondVideoItem) -> Unit)? = null,
    externalQuery: String? = null,
    onQueryChanged: ((String) -> Unit)? = null,
    onVoiceSearchClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val videoStrings = remember(strings.language) {
        BeyondVideoStrings.forLanguage(strings.language)
    }
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val coroutineScope = rememberCoroutineScope()

    var query by remember(initialQuery) { mutableStateOf(externalQuery ?: initialQuery) }
    LaunchedEffect(externalQuery) {
        if (externalQuery != null && externalQuery != query) {
            query = externalQuery
        }
    }

    var scopeFilter by remember { mutableStateOf(SearchScopeFilter.ALL) }
    var onlineResults by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var playerResults by remember { mutableStateOf<List<PlayerSearchResult>>(emptyList()) }
    var videoResults by remember { mutableStateOf<List<BeyondVideoItem>>(emptyList()) }
    var videoContinuation by remember { mutableStateOf<String?>(null) }
    var suggestedVideos by remember { mutableStateOf<List<BeyondVideoItem>>(emptyList()) }
    var isLoadingMoreVideos by remember { mutableStateOf(false) }
    var asyncChannelResults by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var localFiltered by remember { mutableStateOf(allItems) }
    var isSearchingOnline by remember { mutableStateOf(false) }

    // Preload suggested videos once when search screen opens
    LaunchedEffect(onLoadSuggestedVideos) {
        if (onLoadSuggestedVideos != null && suggestedVideos.isEmpty()) {
            suggestedVideos = try {
                onLoadSuggestedVideos()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    // Offload large local filtering off Main Thread so typing stays 60/120fps on every phone
    LaunchedEffect(query, allItems) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            localFiltered = allItems
        } else if (allItems.size <= 60) {
            localFiltered = allItems.filter {
                it.title.contains(trimmed, ignoreCase = true) ||
                    it.category.contains(trimmed, ignoreCase = true) ||
                    it.provider.contains(trimmed, ignoreCase = true)
            }
        } else {
            localFiltered = withContext(Dispatchers.Default) {
                allItems.filter {
                    it.title.contains(trimmed, ignoreCase = true) ||
                        it.category.contains(trimmed, ignoreCase = true) ||
                        it.provider.contains(trimmed, ignoreCase = true)
                }
            }
        }
    }

    LaunchedEffect(query, onSearchOnline, onSearchPlayers, onSearchVideos) {
        val trimmed = query.trim()
        if (trimmed.length >= 2 && (onSearchOnline != null || onSearchPlayers != null || onSearchVideos != null)) {
            isSearchingOnline = true
            delay(350) // Debounce
            try {
                coroutineScope {
                    val mediaDeferred = async {
                        if (onSearchOnline == null) emptyList()
                        else try {
                            onSearchOnline(trimmed)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }
                    val playersDeferred = async {
                        if (onSearchPlayers == null) emptyList()
                        else try {
                            onSearchPlayers(trimmed)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }
                    val videosDeferred = async {
                        if (onSearchVideos == null) VideoSearchPage()
                        else try {
                            onSearchVideos(trimmed, null)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            VideoSearchPage()
                        }
                    }
                    onlineResults = mediaDeferred.await()
                    playerResults = playersDeferred.await()
                    val vPage = videosDeferred.await()
                    videoResults = vPage.items
                    videoContinuation = vPage.continuationToken
                }
            } finally {
                isSearchingOnline = false
            }
        } else {
            onlineResults = emptyList()
            playerResults = emptyList()
            videoResults = emptyList()
            videoContinuation = null
            isSearchingOnline = false
        }
    }

    LaunchedEffect(query, liveChannels, onSearchLiveChannels) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            asyncChannelResults = emptyList()
            return@LaunchedEffect
        }
        if (onSearchLiveChannels != null) {
            delay(100)
            asyncChannelResults = try {
                onSearchLiveChannels(trimmed)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
        } else if (liveChannels.size > 200) {
            delay(100)
            asyncChannelResults = withContext(Dispatchers.Default) {
                liveChannels.asSequence()
                    .filter {
                        it.name.contains(trimmed, ignoreCase = true) ||
                            it.category.contains(trimmed, ignoreCase = true)
                    }
                    .sortedWith(
                        compareByDescending<LiveChannel> {
                            it.name.startsWith(trimmed, ignoreCase = true)
                        }.thenByDescending { !it.logoUrl.isNullOrBlank() }
                            .thenBy { it.name }
                    )
                    .take(25)
                    .toList()
            }
        }
    }

    val syncMatchingChannels = remember(query, liveChannels, onSearchLiveChannels) {
        if (query.isBlank() || onSearchLiveChannels != null || liveChannels.size > 200) emptyList()
        else {
            val q = query.trim()
            liveChannels.asSequence()
                .filter {
                    it.name.contains(q, ignoreCase = true) ||
                        it.category.contains(q, ignoreCase = true)
                }
                .sortedWith(
                    compareByDescending<LiveChannel> {
                        it.name.startsWith(q, ignoreCase = true)
                    }.thenByDescending { !it.logoUrl.isNullOrBlank() }
                        .thenBy { it.name }
                )
                .take(25)
                .toList()
        }
    }

    val matchingChannels = if (onSearchLiveChannels != null || liveChannels.size > 200) {
        asyncChannelResults
    } else {
        syncMatchingChannels
    }

    val results = remember(localFiltered, onlineResults) {
        (onlineResults + localFiltered).distinctBy { it.id }
    }

    val visibleVideos = remember(query, videoResults, suggestedVideos) {
        if (query.trim().length >= 2) videoResults else suggestedVideos
    }

    val showVideosSection = onVideoClick != null &&
        (scopeFilter == SearchScopeFilter.ALL || scopeFilter == SearchScopeFilter.VIDEOS) &&
        visibleVideos.isNotEmpty()
    val showPlayersSection = (scopeFilter == SearchScopeFilter.ALL || scopeFilter == SearchScopeFilter.PLAYERS) &&
        playerResults.isNotEmpty()
    val showChannelsSection = onLiveChannelClick != null &&
        (scopeFilter == SearchScopeFilter.ALL || scopeFilter == SearchScopeFilter.LIVE) &&
        matchingChannels.isNotEmpty()
    val showCatalogSection = (scopeFilter == SearchScopeFilter.ALL || scopeFilter == SearchScopeFilter.CATALOG) &&
        results.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(16.dp)
            .testTag("search_screen")
    ) {
        Text(
            text = strings.searchTitle,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Search Input
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                onQueryChanged?.invoke(it)
            },
            placeholder = {
                Text(
                    strings.universalSearchPlaceholder,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = {
                            query = ""
                            onQueryChanged?.invoke("")
                        }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (onVoiceSearchClick != null) {
                        IconButton(
                            onClick = onVoiceSearchClick,
                            modifier = Modifier.testTag("search_voice_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Voice Search",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("search_text_field")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Scope filter chips: All | Videos | Movies & Shows | Live TV | Players
        val filterSpecs = remember(videoStrings, onSearchVideos) {
            buildList {
                add(SearchScopeFilter.ALL to videoStrings.allFilterLabel)
                if (onSearchVideos != null || onVideoClick != null) {
                    add(SearchScopeFilter.VIDEOS to videoStrings.videosFilterLabel)
                }
                add(SearchScopeFilter.CATALOG to videoStrings.catalogFilterLabel)
                add(SearchScopeFilter.LIVE to videoStrings.liveFilterLabel)
                add(SearchScopeFilter.PLAYERS to videoStrings.playersFilterLabel)
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("search_filter_chips")
        ) {
            items(
                items = filterSpecs,
                key = { it.first.name },
                contentType = { "filter_chip" }
            ) { (scope, label) ->
                val selected = scopeFilter == scope
                FilterChip(
                    selected = selected,
                    onClick = { scopeFilter = scope },
                    label = {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.testTag("search_chip_${scope.name.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val totalCount = (if (showCatalogSection) results.size else 0) +
            (if (showPlayersSection) playerResults.size else 0) +
            (if (showChannelsSection) matchingChannels.size else 0) +
            (if (showVideosSection) visibleVideos.size else 0)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (query.isBlank()) strings.popularAndSuggested else "${strings.resultsHeader} ($totalCount)",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            if (isSearchingOnline) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_results_list"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // Native Videos & Highlights discovery (always prioritized when Videos chip is selected, or after players when All)
            if (showVideosSection && scopeFilter == SearchScopeFilter.VIDEOS) {
                item(key = "videos_section_header_top", contentType = "section_header") {
                    Text(
                        text = if (query.isBlank()) videoStrings.recommendedVideosHeader else videoStrings.videosAndHighlightsHeader,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.testTag("search_videos_section")
                    )
                }
                items(
                    items = visibleVideos.distinctBy { it.videoId },
                    key = { "vid_${it.videoId}" },
                    contentType = { "video_card" }
                ) { vid ->
                    BeyondVideoSearchResultCard(
                        video = vid,
                        onClick = { onVideoClick?.invoke(vid) }
                    )
                }
                if (!videoContinuation.isNullOrBlank() && onSearchVideos != null && query.trim().length >= 2) {
                    item(key = "videos_load_more_top", contentType = "load_more") {
                        OutlinedButton(
                            onClick = {
                                val token = videoContinuation ?: return@OutlinedButton
                                if (!isLoadingMoreVideos) {
                                    isLoadingMoreVideos = true
                                    coroutineScope.launch {
                                        val next = try {
                                            onSearchVideos(query.trim(), token)
                                        } catch (_: Exception) {
                                            VideoSearchPage()
                                        }
                                        videoResults = (videoResults + next.items).distinctBy { it.videoId }
                                        videoContinuation = next.continuationToken
                                        isLoadingMoreVideos = false
                                    }
                                }
                            },
                            enabled = !isLoadingMoreVideos,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(videoStrings.loadMoreVideosAction)
                        }
                    }
                }
            }

            if (showPlayersSection) {
                item(key = "players_section_header", contentType = "section_header") {
                    Text(
                        text = strings.playersHeader,
                        color = ScoreCenterColors.AccentBlue,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        modifier = Modifier
                            .padding(top = 2.dp, bottom = 2.dp)
                            .testTag("search_players_section")
                    )
                }
                items(
                    items = playerResults.distinctBy { it.internalPlayerId },
                    key = { "player_${it.internalPlayerId}" },
                    contentType = { "player_card" }
                ) { player ->
                    val subtitle = listOfNotNull(
                        player.clubName?.takeIf { it.isNotBlank() },
                        player.nationality?.takeIf { it.isNotBlank() },
                        player.position.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable(enabled = onPlayerClick != null) {
                                onPlayerClick?.invoke(player)
                            }
                            .padding(12.dp)
                            .testTag("search_player_${player.internalPlayerId}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerAvatarPortrait(
                            name = player.displayName,
                            photoUrl = player.photoUrl,
                            size = 46.dp,
                            jerseyNumber = player.jerseyNumber?.takeIf { it.isNotBlank() }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = player.displayName,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = subtitle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ScoreCenterColors.AccentBlue.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = strings.profileBadge,
                                color = ScoreCenterColors.AccentBlue,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            if (showChannelsSection) {
                items(
                    items = matchingChannels.distinctBy { it.id },
                    key = { "live_${it.id}" },
                    contentType = { "live_channel_card" }
                ) { ch ->
                    val logoReq = rememberBoundedImageRequest(
                        url = ch.logoUrl,
                        widthPx = 144,
                        heightPx = 144,
                        crossfadeMs = 0
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { onLiveChannelClick?.invoke(ch) }
                            .padding(10.dp)
                            .testTag("search_live_channel_${ch.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (logoReq != null) {
                                AsyncImage(
                                    model = logoReq,
                                    contentDescription = ch.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp)
                                )
                            } else {
                                val initials = ch.name
                                    .split(" ")
                                    .filter { it.isNotBlank() }
                                    .take(2)
                                    .joinToString("") { it.first().uppercaseChar().toString() }
                                    .ifBlank { "TV" }
                                Text(
                                    text = initials,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${ch.category} · ${strings.liveBadge}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (showCatalogSection) {
                items(
                    items = results,
                    key = { "media_${it.id}" },
                    contentType = { "media_card" }
                ) { item ->
                    val posterReq = rememberBoundedImageRequest(
                        url = item.posterUrl,
                        widthPx = runtimeConfig.posterDecodeWidth,
                        heightPx = runtimeConfig.posterDecodeHeight
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { onItemClick(item) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (posterReq != null) {
                            AsyncImage(
                                model = posterReq,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(80.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            val img = item.posterRes ?: item.landscapeRes
                            if (img != null) {
                                Image(
                                    painter = painterResource(id = img),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(56.dp)
                                        .height(80.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${item.year} · ${item.category}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFFFD60A),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = item.rating,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = item.provider,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
            }

            // In ALL mode, show matching/suggested videos seamlessly alongside catalog & live results
            if (showVideosSection && scopeFilter == SearchScopeFilter.ALL) {
                item(key = "videos_section_header_all", contentType = "section_header") {
                    Text(
                        text = if (query.isBlank()) videoStrings.recommendedVideosHeader else videoStrings.videosAndHighlightsHeader,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .testTag("search_videos_section")
                    )
                }
                items(
                    items = visibleVideos.distinctBy { it.videoId },
                    key = { "vid_all_${it.videoId}" },
                    contentType = { "video_card" }
                ) { vid ->
                    BeyondVideoSearchResultCard(
                        video = vid,
                        onClick = { onVideoClick?.invoke(vid) }
                    )
                }
                if (!videoContinuation.isNullOrBlank() && onSearchVideos != null && query.trim().length >= 2) {
                    item(key = "videos_load_more_all", contentType = "load_more") {
                        OutlinedButton(
                            onClick = {
                                val token = videoContinuation ?: return@OutlinedButton
                                if (!isLoadingMoreVideos) {
                                    isLoadingMoreVideos = true
                                    coroutineScope.launch {
                                        val next = try {
                                            onSearchVideos(query.trim(), token)
                                        } catch (_: Exception) {
                                            VideoSearchPage()
                                        }
                                        videoResults = (videoResults + next.items).distinctBy { it.videoId }
                                        videoContinuation = next.continuationToken
                                        isLoadingMoreVideos = false
                                    }
                                }
                            },
                            enabled = !isLoadingMoreVideos,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(videoStrings.loadMoreVideosAction)
                        }
                    }
                }
            }
        }
    }
}
