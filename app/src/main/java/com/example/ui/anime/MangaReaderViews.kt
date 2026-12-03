package com.example.ui.anime

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.manga.MangaChapterPages
import com.example.data.manga.MangaChapterSummary
import com.example.data.manga.MangaDetail
import com.example.data.manga.MangaReadingMode
import com.example.data.manga.MangaRepository
import com.example.data.manga.MangaSummary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaDetailOverlay(
    summary: MangaSummary,
    detailState: MangaUiState<MangaDetail>,
    lastReadChapterId: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onChapterClick: (MangaChapterSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var sortOldestFirst by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    val detail = (detailState as? MangaUiState.Success)?.data
    val displayTitle = detail?.title ?: summary.title
    val displayCover = detail?.imageUrl?.takeIf { it.isNotBlank() } ?: summary.imageUrl
    val displayDesc = detail?.description?.takeIf { it.isNotBlank() } ?: summary.description
    val chaptersRaw = detail?.chapters.orEmpty()
    val displayedChapters = remember(chaptersRaw, sortOldestFirst) {
        if (sortOldestFirst) chaptersRaw.reversed() else chaptersRaw
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .navigationBarsPadding()
            .testTag("manga_detail_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
        ) {
            if (displayCover.isNotBlank()) {
                SubcomposeAsyncImage(
                    model = mangaImageRequest(context, displayCover),
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colorScheme.background.copy(alpha = 0.5f),
                                colorScheme.background.copy(alpha = 0.72f),
                                colorScheme.background
                            )
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(colorScheme.surface.copy(alpha = 0.65f))
                        .testTag("manga_detail_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(142.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colorScheme.surfaceVariant)
                ) {
                    if (displayCover.isNotBlank()) {
                        SubcomposeAsyncImage(
                            model = mangaImageRequest(context, displayCover),
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colorScheme.primary.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = summary.badgeLabel,
                            color = colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = displayTitle,
                        color = colorScheme.onBackground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (detail != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${detail.author} • ${detail.status}",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (summary.views.isNotBlank() || detail?.views?.isNotBlank() == true) {
                        Text(
                            text = "Views: ${detail?.views?.ifBlank { summary.views } ?: summary.views}",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("manga_detail_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (displayedChapters.isNotEmpty()) {
                item(key = "read_cta") {
                    val resumeTarget = displayedChapters.firstOrNull { it.id == lastReadChapterId }
                        ?: chaptersRaw.lastOrNull()
                        ?: chaptersRaw.first()
                    Button(
                        onClick = { onChapterClick(resumeTarget) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("manga_start_reading_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (lastReadChapterId != null && resumeTarget.id == lastReadChapterId) {
                                "Continue Reading · ${resumeTarget.name}"
                            } else {
                                "Start Reading · ${resumeTarget.name}"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (detail != null && detail.genres.isNotEmpty()) {
                item(key = "genres") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        detail.genres.take(10).forEach { genre ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colorScheme.surfaceVariant)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = genre,
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            if (displayDesc.isNotBlank()) {
                item(key = "synopsis") {
                    Text(
                        text = displayDesc,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                }
            }

            item(key = "chapters_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Chapters (${chaptersRaw.size})",
                        color = colorScheme.onBackground,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (chaptersRaw.size > 1) {
                        TextButton(
                            onClick = { sortOldestFirst = !sortOldestFirst },
                            modifier = Modifier.testTag("manga_chapter_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (sortOldestFirst) "Oldest First" else "Newest First",
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
                HorizontalDivider(color = colorScheme.outlineVariant)
            }

            when (detailState) {
                is MangaUiState.Loading -> {
                    item(key = "chapters_loading") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Loading chapters from mangahook-api…", color = colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
                is MangaUiState.Error -> {
                    item(key = "chapters_error") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.surfaceVariant)
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = detailState.message,
                                color = colorScheme.onSurface,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(onClick = onRetry) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                }
                is MangaUiState.Success -> {
                    if (displayedChapters.isEmpty()) {
                        item(key = "chapters_empty") {
                            Text(
                                text = "No chapters returned for this title yet.",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(displayedChapters, key = { it.id }) { chapter ->
                            val isLastRead = chapter.id == lastReadChapterId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isLastRead) colorScheme.primary.copy(alpha = 0.14f)
                                        else colorScheme.surfaceVariant
                                    )
                                    .clickable { onChapterClick(chapter) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("manga_chapter_${chapter.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = chapter.name,
                                        color = if (isLastRead) colorScheme.primary else colorScheme.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = if (isLastRead) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (chapter.uploadedAt.isNotBlank() || chapter.views.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = listOf(chapter.uploadedAt, chapter.views)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" • "),
                                            color = colorScheme.onSurfaceVariant,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Read chapter",
                                    tint = if (isLastRead) colorScheme.primary else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                MangaUiState.Idle -> Unit
            }
        }
    }
}

@Composable
fun MangaChapterReaderOverlay(
    readerState: MangaUiState<MangaChapterPages>,
    chapters: List<MangaChapterSummary>,
    activeChapterId: String?,
    readingMode: MangaReadingMode,
    onCycleReadingMode: () -> Unit,
    onAdjacentChapter: (Int) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showHud by remember { mutableStateOf(true) }

    BackHandler(onBack = onBack)

    val currentIdx = remember(chapters, activeChapterId) {
        chapters.indexOfFirst { it.id == activeChapterId }
    }
    val hasPrevChapter = currentIdx in 0 until (chapters.size - 1)
    val hasNextChapter = currentIdx > 0

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("manga_reader_screen")
    ) {
        when (readerState) {
            is MangaUiState.Loading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Loading pages…", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                }
            }

            is MangaUiState.Error -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = readerState.message,
                        color = Color.White,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(onClick = onRetry) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Chapter")
                    }
                }
            }

            is MangaUiState.Success -> {
                val pages = readerState.data
                if (readingMode == MangaReadingMode.VERTICAL_WEBTOON) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { showHud = !showHud }
                            .testTag("manga_reader_vertical_list"),
                        contentPadding = PaddingValues(top = 56.dp, bottom = 72.dp)
                    ) {
                        items(pages.imageUrls.indices.toList(), key = { idx -> "${pages.chapterId}_$idx" }) { index ->
                            MangaPageImage(
                                url = pages.imageUrls[index],
                                pageNumber = index + 1,
                                totalPages = pages.imageUrls.size,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    val pagerState = rememberPagerState(pageCount = { pages.imageUrls.size.coerceAtLeast(1) })
                    HorizontalPager(
                        state = pagerState,
                        reverseLayout = readingMode == MangaReadingMode.RTL_MANGA,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { showHud = !showHud }
                            .testTag("manga_reader_horizontal_pager")
                    ) { pageIndex ->
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            MangaPageImage(
                                url = pages.imageUrls[pageIndex],
                                pageNumber = pageIndex + 1,
                                totalPages = pages.imageUrls.size,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Floating page indicator in paged mode
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = if (showHud) 68.dp else 14.dp)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${pages.imageUrls.size}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            MangaUiState.Idle -> Unit
        }

        // Top HUD bar
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.82f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("manga_reader_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to chapters",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    val data = (readerState as? MangaUiState.Success)?.data
                    Text(
                        text = data?.title?.ifBlank { "Manga Reader" } ?: "Manga Reader",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = data?.chapterTitle?.ifBlank { activeChapterId.orEmpty() } ?: activeChapterId.orEmpty(),
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onCycleReadingMode() }
                        .testTag("manga_reader_mode_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (readingMode == MangaReadingMode.VERTICAL_WEBTOON) {
                                Icons.Default.AutoStories
                            } else {
                                Icons.Default.ViewCarousel
                            },
                            contentDescription = "Switch reading mode",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = readingMode.label,
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Bottom chapter navigation HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.84f))
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { onAdjacentChapter(-1) },
                    enabled = hasPrevChapter,
                    modifier = Modifier.testTag("manga_prev_chapter_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = if (hasPrevChapter) Color.White else Color.Gray
                    )
                    Text(
                        text = "Previous",
                        color = if (hasPrevChapter) Color.White else Color.Gray,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val pagesCount = (readerState as? MangaUiState.Success)?.data?.imageUrls?.size ?: 0
                if (pagesCount > 0) {
                    Text(
                        text = "$pagesCount pages",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 12.sp
                    )
                }

                TextButton(
                    onClick = { onAdjacentChapter(+1) },
                    enabled = hasNextChapter,
                    modifier = Modifier.testTag("manga_next_chapter_button")
                ) {
                    Text(
                        text = "Next",
                        color = if (hasNextChapter) Color.White else Color.Gray,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = if (hasNextChapter) Color.White else Color.Gray
                    )
                }
            }
        }
    }
}

@Composable
private fun MangaPageImage(
    url: String,
    pageNumber: Int,
    totalPages: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    SubcomposeAsyncImage(
        model = mangaImageRequest(context, url),
        contentDescription = "Page $pageNumber of $totalPages",
        contentScale = ContentScale.FillWidth,
        modifier = modifier,
        loading = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .background(Color(0xFF141414)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Page $pageNumber", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
                }
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(Color(0xFF1A1A1A)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Unable to load page $pageNumber",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )
            }
        }
    )
}

fun mangaImageRequest(context: android.content.Context, url: String): ImageRequest {
    val builder = ImageRequest.Builder(context)
        .data(url)
        .crossfade(true)
    val referer = MangaRepository.resolveImageReferer(url)
    if (!referer.isNullOrBlank()) {
        builder.addHeader("Referer", referer)
    }
    return builder.build()
}
