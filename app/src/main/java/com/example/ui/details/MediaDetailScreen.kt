package com.example.ui.details

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.data.stremio.StreamDetector
import com.example.data.stremio.StreamFilterMode
import com.example.data.stremio.model.StremioMetaDetail
import com.example.data.stremio.model.StremioStream
import com.example.data.stremio.model.StremioSubtitle
import com.example.data.stremio.model.StremioVideoEpisode
import com.example.ui.theme.BlackBackground
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun MediaDetailScreen(
    item: MediaItem,
    recommendedItems: List<MediaItem> = emptyList(),
    isBookmarked: Boolean = false,
    onBack: () -> Unit,
    onPlayClick: (MediaItem, List<StremioVideoEpisode>, Int) -> Unit,
    onRecommendedClick: (MediaItem) -> Unit,
    onToggleBookmark: ((MediaItem) -> Unit)? = null,
    onDownloadClick: ((MediaItem, String, Map<String, String>?) -> Unit)? = null,
    onSmartDownloadClick: ((MediaItem, List<StremioStream>) -> Boolean)? = null,
    onBatchDownload: ((MediaItem, BatchDownloadRequest) -> Unit)? = null,
    onFetchStreams: (suspend (MediaItem, String?) -> List<StremioStream>)? = null,
    onFetchDetails: (suspend (MediaItem) -> StremioMetaDetail?)? = null,
    onFetchSubtitles: (suspend (MediaItem, String?) -> List<StremioSubtitle>)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var metaDetail by remember(item.id) { mutableStateOf<StremioMetaDetail?>(null) }
    var selectedEpisode by remember(item.id) { mutableStateOf<StremioVideoEpisode?>(null) }
    var selectedSeason by remember(item.id) { mutableIntStateOf(1) }

    var streams by remember(item.id) { mutableStateOf<List<StremioStream>>(item.resolvedStreams) }
    var isPreparingDownload by remember(item.id) { mutableStateOf(false) }
    var showEpisodeDownloadSheet by remember(item.id) { mutableStateOf(false) }

    BackHandler {
        onBack()
    }

    LaunchedEffect(item.id) {
        if (onFetchDetails != null) {
            val detail = onFetchDetails(item)
            metaDetail = detail
            val firstEp = detail?.videos?.firstOrNull()
            if (firstEp != null) {
                selectedEpisode = firstEp
                selectedSeason = firstEp.season ?: 1
            }
        }
    }

    LaunchedEffect(item.id, selectedEpisode?.id) {
        if (onFetchStreams != null) {
            streams = onFetchStreams(item, selectedEpisode?.id)
        }
    }

    val canonicalTargetItem = remember(item, metaDetail, selectedEpisode) {
        item.copy(
            imdbId = metaDetail?.imdb_id ?: item.imdbId,
            title = metaDetail?.name ?: item.title,
            year = metaDetail?.year ?: metaDetail?.releaseInfo ?: item.year,
            seasonNumber = selectedEpisode?.season ?: item.seasonNumber,
            episodeNumber = selectedEpisode?.episode ?: item.episodeNumber,
            episodeInfo = selectedEpisode?.let { "S${"%02d".format(it.season ?: 1)}E${"%02d".format(it.episode ?: 1)}" }
                ?: item.episodeInfo
        )
    }

    val detectedStreams = remember(streams, canonicalTargetItem) {
        StreamDetector.filterAndRank(streams, canonicalTargetItem, StreamFilterMode.RECOMMENDED)
    }

    val allRankedStreams = remember(streams, canonicalTargetItem, detectedStreams) {
        val fallbackAll = StreamDetector.filterAndRank(streams, canonicalTargetItem, StreamFilterMode.ALL)
            .map { it.stream }
        (detectedStreams.map { it.stream } + fallbackAll)
            .distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }
    }

    fun launchStreamInApp(stream: StremioStream) {
        val episodesList = metaDetail?.videos ?: emptyList()
        val selectedEpIdx = selectedEpisode?.let { ep -> episodesList.indexOfFirst { it.id == ep.id } } ?: -1
        val orderedCandidates = (listOf(stream) + allRankedStreams)
            .distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }

        val playableItem = canonicalTargetItem.copy(
            posterUrl = metaDetail?.poster ?: item.posterUrl,
            streamUrl = stream.url,
            infoHash = stream.infoHash,
            fileIdx = stream.fileIdx,
            torrentTrackers = stream.sources ?: emptyList(),
            headers = stream.getResolvedHeaders(),
            subtitles = stream.subtitles ?: emptyList(),
            resolvedStreams = orderedCandidates
        )
        onPlayClick(playableItem, episodesList, selectedEpIdx)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BlackBackground)
            .testTag("media_detail_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            // Full-bleed Backdrop Hero Header with Back Arrow safely below Status Bar
            val backdropUrl = metaDetail?.background ?: item.landscapeUrl ?: metaDetail?.poster ?: item.posterUrl
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(SurfaceCard)
            ) {
                if (!backdropUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = backdropUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Vertical gradient scrim into BlackBackground
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xBB000000),
                                    Color(0x44000000),
                                    BlackBackground
                                )
                            )
                        )
                )

                // Top Navigation Row inside safe status bar inset
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Color(0x88000000))
                            .testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = {
                            onToggleBookmark?.invoke(item)
                            Toast.makeText(
                                context,
                                if (isBookmarked) "Removed from Profile" else "Saved to Profile",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Color(0x88000000))
                            .testTag("detail_top_bookmark_button")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Bookmark",
                            tint = if (isBookmarked) Color(0xFF38BDF8) else Color.White
                        )
                    }
                }
            }

            // Main Details Content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val posterUrl = metaDetail?.poster ?: item.posterUrl
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .height(154.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceCard)
                    ) {
                        if (!posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = posterUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = metaDetail?.name ?: item.title,
                            color = TextPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val displayYear = metaDetail?.year ?: metaDetail?.releaseInfo ?: item.year
                        val displayCategory = metaDetail?.genres?.joinToString(", ") ?: item.category
                        Text(
                            text = listOf(displayYear, displayCategory).filter { it.isNotBlank() }.joinToString(" · "),
                            color = TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val ratingText = metaDetail?.imdbRating ?: item.rating
                            if (ratingText.isNotBlank()) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFFFD60A),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = ratingText,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Text(
                                text = item.provider,
                                color = Color(0xFF64D2FF),
                                fontSize = 12.sp
                            )
                        }
                        if (!metaDetail?.runtime.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = metaDetail?.runtime ?: "",
                                color = Color(0xFFA1A1A6),
                                fontSize = 12.sp
                            )
                        }
                        if (selectedEpisode != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "S${selectedEpisode?.season ?: 1} E${selectedEpisode?.episode ?: 1} · ${selectedEpisode?.title ?: "Episode"}",
                                color = Color(0xFF38BDF8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val description = metaDetail?.description ?: item.overview
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        color = Color(0xFFD1D1D6),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }

                if (!metaDetail?.cast.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Cast: " + metaDetail!!.cast!!.take(4).joinToString(", "),
                        color = Color(0xFF8E8E93),
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                val episodesList = metaDetail?.videos ?: emptyList()
                val selectedEpIdx = selectedEpisode?.let { ep -> episodesList.indexOfFirst { it.id == ep.id } } ?: -1

                // Primary Actions: Play, Download, Bookmark
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            val best = allRankedStreams.firstOrNull()
                            if (best != null) {
                                launchStreamInApp(best)
                            } else {
                                // Start player immediately so it resolves & tries all streams in background
                                onPlayClick(
                                    canonicalTargetItem.copy(
                                        posterUrl = metaDetail?.poster ?: item.posterUrl,
                                        resolvedStreams = allRankedStreams
                                    ),
                                    episodesList,
                                    selectedEpIdx
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("detail_play_button")
                    ) {
                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (item.progressFraction > 0f) "Resume" else "Play",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Button(
                        enabled = !isPreparingDownload,
                        onClick = {
                            val episodes = metaDetail?.videos.orEmpty()
                            if (episodes.isNotEmpty() && onBatchDownload != null) {
                                showEpisodeDownloadSheet = true
                                return@Button
                            }
                            coroutineScope.launch {
                                val currentList = if (allRankedStreams.isNotEmpty()) {
                                    allRankedStreams
                                } else if (onFetchStreams != null) {
                                    isPreparingDownload = true
                                    try {
                                        val fetched = onFetchStreams(canonicalTargetItem, selectedEpisode?.id)
                                        if (fetched.isNotEmpty()) streams = fetched
                                        val ranked = StreamDetector.filterAndRank(
                                            fetched,
                                            canonicalTargetItem,
                                            StreamFilterMode.RECOMMENDED
                                        ).map { it.stream }
                                        val all = StreamDetector.filterAndRank(
                                            fetched,
                                            canonicalTargetItem,
                                            StreamFilterMode.ALL
                                        ).map { it.stream }
                                        (ranked + all).distinctBy { it.url ?: it.infoHash ?: "${it.name}_${it.title}" }
                                    } finally {
                                        isPreparingDownload = false
                                    }
                                } else {
                                    emptyList()
                                }

                                val started = onSmartDownloadClick?.invoke(canonicalTargetItem, currentList) ?: run {
                                    val dlStream = currentList.firstOrNull { !it.url.isNullOrBlank() }
                                    val url = dlStream?.url ?: item.streamUrl
                                    val headers = dlStream?.getResolvedHeaders() ?: item.headers
                                    if (!url.isNullOrEmpty() && url.startsWith("http", ignoreCase = true)) {
                                        onDownloadClick?.invoke(canonicalTargetItem, url, headers)
                                        true
                                    } else {
                                        false
                                    }
                                }

                                Toast.makeText(
                                    context,
                                    if (started) "Download started — track progress in Downloads" else "No downloadable source found right now",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceCard,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("detail_download_button")
                    ) {
                        if (isPreparingDownload) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(imageVector = Icons.Default.Download, contentDescription = "Download", tint = Color.White)
                        }
                    }

                    Button(
                        onClick = {
                            onToggleBookmark?.invoke(item)
                            Toast.makeText(
                                context,
                                if (isBookmarked) "Removed from Profile" else "Saved to Profile",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceCard,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("detail_bookmark_button")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Bookmark",
                            tint = if (isBookmarked) Color(0xFF38BDF8) else Color.White
                        )
                    }
                }

                // TV Series Season & Episode Tree
                val videos = metaDetail?.videos
                if (!videos.isNullOrEmpty()) {
                    val seasonsMap = remember(videos) {
                        videos.groupBy { it.season ?: 1 }.toSortedMap()
                    }

                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "SEASONS & EPISODES",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    if (seasonsMap.size > 1) {
                        val seasonKeys = seasonsMap.keys.toList()
                        val selectedIdx = seasonKeys.indexOf(selectedSeason).coerceAtLeast(0)
                        ScrollableTabRow(
                            selectedTabIndex = selectedIdx,
                            containerColor = Color.Transparent,
                            contentColor = Color.White,
                            edgePadding = 0.dp,
                            divider = {}
                        ) {
                            seasonKeys.forEach { seasonNum ->
                                Tab(
                                    selected = selectedSeason == seasonNum,
                                    onClick = { selectedSeason = seasonNum },
                                    text = {
                                        Text(
                                            text = "Season $seasonNum",
                                            color = if (selectedSeason == seasonNum) Color.White else Color.Gray,
                                            fontWeight = if (selectedSeason == seasonNum) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    val currentSeasonEpisodes = seasonsMap[selectedSeason] ?: emptyList()
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(currentSeasonEpisodes, key = { it.id }) { ep ->
                            val isSelected = selectedEpisode?.id == ep.id
                            Column(
                                modifier = Modifier
                                    .width(150.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) Color(0xFF1E3A8A) else SurfaceCard)
                                    .clickable { selectedEpisode = ep }
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "Episode ${ep.episode ?: 1}",
                                    color = if (isSelected) Color(0xFF93C5FD) else Color(0xFF38BDF8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = ep.title ?: "Episode ${ep.episode ?: 1}",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Similar & Recommended Movies & Shows below on the full detail page
                if (recommendedItems.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(26.dp))
                    Text(
                        text = "Similar & Recommended",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("recommended_section_title")
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    LazyRow(
                        contentPadding = PaddingValues(end = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recommended_section_list")
                    ) {
                        items(recommendedItems, key = { it.id }) { rec ->
                            Column(
                                modifier = Modifier
                                    .width(120.dp)
                                    .clickable { onRecommendedClick(rec) }
                                    .testTag("recommended_card_${rec.id}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(120.dp)
                                        .height(176.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(SurfaceCard)
                                ) {
                                    val recPoster = rec.posterUrl ?: rec.landscapeUrl
                                    if (!recPoster.isNullOrBlank()) {
                                        AsyncImage(
                                            model = recPoster,
                                            contentDescription = rec.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = rec.title,
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (rec.year.isNotBlank()) {
                                    Text(
                                        text = rec.year,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(36.dp))
            }
        }

        if (showEpisodeDownloadSheet) {
            val eps = metaDetail?.videos.orEmpty()
            EpisodeDownloadSheet(
                item = canonicalTargetItem,
                meta = metaDetail,
                episodes = eps,
                initialSeason = selectedSeason,
                onDismiss = { showEpisodeDownloadSheet = false },
                onConfirmDownload = { request ->
                    showEpisodeDownloadSheet = false
                    onBatchDownload?.invoke(canonicalTargetItem, request)
                    Toast.makeText(
                        context,
                        "Downloading ${request.episodes.size} episode(s) in background",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
    }
}
