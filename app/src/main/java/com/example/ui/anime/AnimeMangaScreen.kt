package com.example.ui.anime

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.SubcomposeAsyncImage
import com.example.data.manga.MangaSummary
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.home.RealMoviePosterCard
import com.example.ui.tv.tvFocusable

private data class AnimeShelf(
    val id: String,
    val title: String,
    val items: List<MediaItem>
)

@Composable
fun AnimeMangaScreen(
    animeList: List<MediaItem>,
    onMediaClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    mangaViewModel: MangaViewModel = viewModel()
) {
    val strings = com.example.prefs.LocalAppStrings.current
    val selectedTab by mangaViewModel.selectedCatalogTab.collectAsState()
    val colorScheme = MaterialTheme.colorScheme
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val sidePadding = if (runtimeConfig.isAndroidTv) 28.dp else 16.dp

    val shelves = remember(animeList, strings) { buildAnimeShelves(animeList, strings) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .testTag("anime_screen")
    ) {
        Text(
            text = strings.animeAndMangaTitle,
            color = colorScheme.onBackground,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = sidePadding, top = 12.dp, bottom = 10.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePadding)
                .clip(RoundedCornerShape(12.dp))
                .background(colorScheme.surfaceVariant)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(strings.animeCatalogTab, strings.mangaTab).forEachIndexed { idx, label ->
                val isSelected = selectedTab == idx
                val scale by animateFloatAsState(
                    targetValue = if (isSelected && runtimeConfig.enableRichMotion) 1.02f else 1f,
                    animationSpec = if (runtimeConfig.enableRichMotion) androidx.compose.animation.core.spring() else snap(),
                    label = "anime_tab"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isSelected) colorScheme.primary else Color.Transparent)
                        .tvFocusable(shape = RoundedCornerShape(9.dp))
                        .clickable { mangaViewModel.selectCatalogTab(idx) }
                        .padding(vertical = 10.dp)
                        .testTag(if (idx == 0) "anime_catalog_tab" else "manga_tab"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                        fontSize = 13.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedTab == 0) {
            if (shelves.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = colorScheme.onBackground,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = strings.noAnimeCatalogs,
                            color = colorScheme.onBackground,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.loadingCatalogs,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("anime_shelves_list"),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(shelves, key = { it.id }) { shelf ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = sidePadding, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = shelf.title,
                                    color = colorScheme.onBackground,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colorScheme.surfaceVariant)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "${shelf.items.size}",
                                        color = colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = sidePadding),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.testTag("anime_shelf_${shelf.id}")
                            ) {
                                items(shelf.items, key = { "${shelf.id}_${it.id}" }) { anime ->
                                    RealMoviePosterCard(
                                        item = anime,
                                        onClick = { onMediaClick(anime) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            MangaCatalogSection(
                mangaViewModel = mangaViewModel,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun MangaCatalogSection(
    mangaViewModel: MangaViewModel,
    modifier: Modifier = Modifier
) {
    val strings = com.example.prefs.LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val sidePadding = if (runtimeConfig.isAndroidTv) 28.dp else 16.dp

    val mangaList by mangaViewModel.mangaList.collectAsState()
    val metaData by mangaViewModel.metaData.collectAsState()
    val isLoadingList by mangaViewModel.isLoadingList.collectAsState()
    val isLoadingMore by mangaViewModel.isLoadingMore.collectAsState()
    val listError by mangaViewModel.listError.collectAsState()
    val sourceLabel by mangaViewModel.sourceLabel.collectAsState()
    val apiBaseUrl by mangaViewModel.apiBaseUrl.collectAsState()
    val currentPage by mangaViewModel.currentPage.collectAsState()
    val totalPages by mangaViewModel.totalPages.collectAsState()
    val searchQuery by mangaViewModel.searchQuery.collectAsState()
    val selectedType by mangaViewModel.selectedType.collectAsState()
    val selectedCategory by mangaViewModel.selectedCategory.collectAsState()

    var showEndpointDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        mangaViewModel.ensureCatalogLoaded()
    }

    Column(
        modifier = modifier.testTag("manga_catalog_section")
    ) {
        // Scope pill + mangahook-api endpoint config
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.mangaSubtitleBar,
                color = colorScheme.onSurfaceVariant,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colorScheme.surfaceVariant)
                    .tvFocusable(shape = RoundedCornerShape(8.dp))
                    .clickable { showEndpointDialog = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("manga_api_settings_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Configure Manga API URL",
                    tint = colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = sourceLabel,
                    color = colorScheme.onSurface,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { mangaViewModel.onSearchQueryChanged(it) },
            placeholder = {
                Text(strings.searchMangaPlaceholder, fontSize = 13.5.sp)
            },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null)
            },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = {
                        mangaViewModel.onSearchQueryChanged("")
                        focusManager.clearFocus()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    mangaViewModel.submitSearch()
                }
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePadding)
                .testTag("manga_search_field")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Quick Sort + Category/Manhwa Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = sidePadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("manga_filter_row")
        ) {
            val typeChips = metaData.types.ifEmpty {
                listOf(
                    com.example.data.manga.MangaFilterOption("newest", strings.mangaNewest),
                    com.example.data.manga.MangaFilterOption("topview", strings.mangaPopular)
                )
            }
            items(typeChips.take(3), key = { "type_${it.id}" }) { opt ->
                val active = selectedType == opt.id && selectedCategory == "all" && searchQuery.isBlank()
                val localizedOpt = when (opt.id.lowercase()) {
                    "newest" -> strings.mangaNewest
                    "topview", "popular" -> strings.mangaPopular
                    else -> opt.label
                }
                MangaFilterChip(
                    label = localizedOpt,
                    selected = active,
                    onClick = {
                        mangaViewModel.selectCategoryFilter("all")
                        mangaViewModel.selectTypeFilter(opt.id)
                    }
                )
            }

            val categoryChips = metaData.categories
                .filter { !it.id.equals("all", ignoreCase = true) }
                .take(10)
            items(categoryChips, key = { "cat_${it.id}" }) { cat ->
                val active = selectedCategory.equals(cat.id, ignoreCase = true) && searchQuery.isBlank()
                MangaFilterChip(
                    label = cat.label,
                    selected = active,
                    onClick = { mangaViewModel.selectCategoryFilter(cat.id) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            isLoadingList && mangaList.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    BeyondWaveLoader(
                        subtitle = strings.fetchingManga
                    )
                }
            }

            listError != null && mangaList.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = listError ?: "Unable to load manga catalog",
                            color = colorScheme.onBackground,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { mangaViewModel.refreshCatalog() },
                                modifier = Modifier
                                    .tvFocusable(shape = RoundedCornerShape(10.dp))
                                    .testTag("manga_retry_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.retryLabel)
                            }
                            OutlinedButton(
                                onClick = { showEndpointDialog = true },
                                modifier = Modifier.tvFocusable(shape = RoundedCornerShape(10.dp))
                            ) {
                                Text("API Server")
                            }
                        }
                    }
                }
            }

            mangaList.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No titles matched your filter.",
                            color = colorScheme.onBackground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(onClick = {
                            mangaViewModel.selectCategoryFilter("all")
                            mangaViewModel.submitSearch("")
                        }) {
                            Text("Reset Filters")
                        }
                    }
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = if (runtimeConfig.isAndroidTv) 136.dp else 108.dp),
                    contentPadding = PaddingValues(start = sidePadding, end = sidePadding, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (runtimeConfig.isAndroidTv) 14.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("manga_grid")
                ) {
                    items(mangaList, key = { it.id }) { manga ->
                        MangaCoverCard(
                            manga = manga,
                            onClick = { mangaViewModel.openManga(manga) }
                        )
                    }

                    if (currentPage < totalPages) {
                        item(
                            key = "manga_load_more",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMore) {
                                    BeyondWaveLoader(
                                        width = 60.dp,
                                        height = 14.dp,
                                        fontSizeSp = 11f
                                    )
                                } else {
                                    OutlinedButton(
                                        onClick = { mangaViewModel.loadNextPage() },
                                        modifier = Modifier
                                            .tvFocusable(shape = RoundedCornerShape(10.dp))
                                            .testTag("manga_load_more_button")
                                    ) {
                                        Text("Load Page ${currentPage + 1} of $totalPages")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEndpointDialog) {
        var urlDraft by remember(apiBaseUrl) { mutableStateOf(apiBaseUrl) }
        AlertDialog(
            onDismissRequest = { showEndpointDialog = false },
            title = { Text("MangaHook API Endpoint", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Powered by kiraaziz/mangahook-api. Point to the hosted server or your own deployment.",
                        fontSize = 12.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    mangaViewModel.updateApiBaseUrl(urlDraft)
                    showEndpointDialog = false
                }) {
                    Text("Save & Refresh")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        mangaViewModel.resetApiBaseUrl()
                        showEndpointDialog = false
                    }) {
                        Text("Default")
                    }
                    TextButton(onClick = { showEndpointDialog = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun MangaFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colorScheme.primary else colorScheme.surfaceVariant)
            .tvFocusable(shape = RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun MangaCoverCard(
    manga: MangaSummary,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .tvFocusable(shape = RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .testTag("manga_card_${manga.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(10.dp))
                .background(colorScheme.surfaceVariant)
        ) {
            if (manga.imageUrl.isNotBlank()) {
                val coverRequest = remember(
                    manga.imageUrl,
                    runtimeConfig.posterDecodeWidth,
                    runtimeConfig.posterDecodeHeight,
                    runtimeConfig.useRgb565Images,
                    runtimeConfig.imageCrossfadeMs
                ) {
                    mangaImageRequest(context, manga.imageUrl)
                        .newBuilder()
                        .size(runtimeConfig.posterDecodeWidth, runtimeConfig.posterDecodeHeight)
                        .bitmapConfig(
                            if (runtimeConfig.useRgb565Images) android.graphics.Bitmap.Config.RGB_565
                            else android.graphics.Bitmap.Config.ARGB_8888
                        )
                        .allowHardware(!runtimeConfig.useRgb565Images)
                        .crossfade(runtimeConfig.imageCrossfadeMs)
                        .build()
                }
                SubcomposeAsyncImage(
                    model = coverRequest,
                    contentDescription = manga.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoStories,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                )
            }

            // Bottom gradient scrim for badges
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )

            // Type badge (Manga / Manhwa / Comic)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = manga.badgeLabel,
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (manga.latestChapter.isNotBlank()) {
                Text(
                    text = manga.latestChapter,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = manga.title,
            color = colorScheme.onBackground,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            lineHeight = 15.sp,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun buildAnimeShelves(
    animeList: List<MediaItem>,
    strings: com.example.prefs.AppStrings
): List<AnimeShelf> {
    val distinct = animeList.distinctBy { it.id }
    if (distinct.isEmpty()) return emptyList()

    val shelves = mutableListOf<AnimeShelf>()

    val popular = distinct.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }.take(20)
    shelves += AnimeShelf("popular", strings.popularAnime, popular)

    val dramaDark = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf(
            "attack on titan", "shingeki", "death note", "drama", "dark",
            "fantasy", "tragedy", "psychological", "berserk", "vinland", "demon slayer", "tokyo ghoul"
        ).any { txt.contains(it) }
    }
    if (dramaDark.isNotEmpty()) {
        shelves += AnimeShelf("drama_dark_fantasy", strings.dramaDarkFantasy, dramaDark.take(20))
    }

    val action = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf("action", "shonen", "shounen", "battle", "martial", "jujutsu", "naruto", "bleach", "one piece", "hero")
            .any { txt.contains(it) }
    }
    if (action.isNotEmpty()) {
        shelves += AnimeShelf("action", strings.genreAction, action.take(20))
    }

    val scifi = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf("sci-fi", "scifi", "mecha", "cyber", "space", "steins", "psycho-pass", "evangelion")
            .any { txt.contains(it) }
    }
    if (scifi.isNotEmpty()) {
        shelves += AnimeShelf("scifi", strings.genreSciFi, scifi.take(20))
    }

    val adventure = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf("adventure", "isekai", "magic", "journey", "hunter", "frieren", "fullmetal")
            .any { txt.contains(it) }
    }
    if (adventure.isNotEmpty()) {
        shelves += AnimeShelf("adventure", strings.animeAdventure, adventure.take(20))
    }

    val animeMovies = distinct.filter { item ->
        item.type == MediaType.MOVIE ||
            item.category.contains("movie", ignoreCase = true) ||
            item.title.contains("movie", ignoreCase = true)
    }
    if (animeMovies.isNotEmpty()) {
        shelves += AnimeShelf("movies", strings.animeMovies, animeMovies.take(20))
    }

    return shelves
}
