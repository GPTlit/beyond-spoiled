package com.example.ui.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.data.model.MediaItem
import com.example.live.portraits.PlayerSearchResult
import com.example.live.ui.components.PlayerAvatarPortrait
import com.example.live.ui.components.ScoreCenterColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun UniversalSearchScreen(
    allItems: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    onSearchOnline: (suspend (String) -> List<MediaItem>)? = null,
    initialQuery: String = "",
    liveChannels: List<com.example.live.data.models.LiveChannel> = emptyList(),
    onLiveChannelClick: ((com.example.live.data.models.LiveChannel) -> Unit)? = null,
    onSearchLiveChannels: (suspend (String) -> List<com.example.live.data.models.LiveChannel>)? = null,
    onSearchPlayers: (suspend (String) -> List<PlayerSearchResult>)? = null,
    onPlayerClick: ((PlayerSearchResult) -> Unit)? = null,
    externalQuery: String? = null,
    onQueryChanged: ((String) -> Unit)? = null,
    onVoiceSearchClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var query by remember(initialQuery) { mutableStateOf(externalQuery ?: initialQuery) }
    androidx.compose.runtime.LaunchedEffect(externalQuery) {
        if (externalQuery != null && externalQuery != query) {
            query = externalQuery
        }
    }
    var onlineResults by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var playerResults by remember { mutableStateOf<List<PlayerSearchResult>>(emptyList()) }
    var asyncChannelResults by remember { mutableStateOf<List<com.example.live.data.models.LiveChannel>>(emptyList()) }
    var isSearchingOnline by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length >= 2 && (onSearchOnline != null || onSearchPlayers != null)) {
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
                    onlineResults = mediaDeferred.await()
                    playerResults = playersDeferred.await()
                }
            } finally {
                isSearchingOnline = false
            }
        } else {
            onlineResults = emptyList()
            playerResults = emptyList()
            isSearchingOnline = false
        }
    }

    androidx.compose.runtime.LaunchedEffect(query, liveChannels, onSearchLiveChannels) {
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
                        compareByDescending<com.example.live.data.models.LiveChannel> {
                            it.name.startsWith(trimmed, ignoreCase = true)
                        }.thenByDescending { !it.logoUrl.isNullOrBlank() }
                            .thenBy { it.name }
                    )
                    .take(25)
                    .toList()
            }
        }
    }

    val localFiltered = remember(query, allItems) {
        if (query.isBlank()) allItems
        else allItems.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.category.contains(query, ignoreCase = true) ||
            it.provider.contains(query, ignoreCase = true)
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
                    compareByDescending<com.example.live.data.models.LiveChannel> {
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

    val strings = com.example.prefs.LocalAppStrings.current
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

        Spacer(modifier = Modifier.height(16.dp))

        val totalCount = results.size + playerResults.size + matchingChannels.size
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
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (playerResults.isNotEmpty()) {
                item(key = "players_section_header") {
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
                items(playerResults.distinctBy { it.internalPlayerId }, key = { "player_${it.internalPlayerId}" }) { player ->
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
            if (matchingChannels.isNotEmpty() && onLiveChannelClick != null) {
                items(matchingChannels.distinctBy { it.id }, key = { "live_${it.id}" }) { ch ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { onLiveChannelClick(ch) }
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
                            if (!ch.logoUrl.isNullOrBlank()) {
                                coil.compose.AsyncImage(
                                    model = ch.logoUrl,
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
            items(results, key = { it.id }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { onItemClick(item) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.posterUrl != null) {
                        coil.compose.AsyncImage(
                            model = item.posterUrl,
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
    }
}
