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
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import com.example.prefs.LocalAppStrings
import com.example.prefs.rememberLocalizedDescription
import kotlinx.coroutines.launch

import com.example.data.model.MediaType

@Composable
fun MediaDetailScreen(
    item: MediaItem,
    similarItems: List<MediaItem> = emptyList(),
    recommendedItems: List<MediaItem> = emptyList(),
    topRatedItems: List<MediaItem> = emptyList(),
    animeItems: List<MediaItem> = emptyList(),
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
    onFetchSubtitles: (suspend (MediaItem, String?) -> List<StremioSubtitle>)? = null,
    isAnticipated: Boolean = false,
    isReminderArmed: Boolean = false,
    initialUserRating: Double? = null,
    initialUserComment: String? = null,
    onToggleAnticipate: ((MediaItem) -> Unit)? = null,
    onToggleRemindMe: ((MediaItem) -> Unit)? = null,
    onSaveReview: ((MediaItem, Double?, String) -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current

    var metaDetail by remember(item.id) { mutableStateOf<StremioMetaDetail?>(null) }
    var selectedEpisode by remember(item.id) { mutableStateOf<StremioVideoEpisode?>(null) }
    var selectedSeason by remember(item.id) { mutableIntStateOf(1) }

    var streams by remember(item.id) { mutableStateOf<List<StremioStream>>(item.resolvedStreams) }
    var isPreparingDownload by remember(item.id) { mutableStateOf(false) }
    var showEpisodeDownloadSheet by remember(item.id) { mutableStateOf(false) }

    var userRatingInput by remember(item.id, initialUserRating) {
        mutableDoubleStateOf(initialUserRating ?: 0.0)
    }
    var userCommentInput by remember(item.id, initialUserComment) {
        mutableStateOf(initialUserComment.orEmpty())
    }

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
            .background(colorScheme.background)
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
                    .background(colorScheme.surfaceVariant)
            ) {
                if (!backdropUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = backdropUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Vertical gradient scrim into background
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xBB000000),
                                    Color(0x44000000),
                                    colorScheme.background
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
                            .background(colorScheme.surfaceVariant)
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
                            color = colorScheme.onBackground,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val displayYear = metaDetail?.year ?: metaDetail?.releaseInfo ?: item.year
                        val displayCategory = metaDetail?.genres?.joinToString(", ") ?: item.category
                        Text(
                            text = listOf(displayYear, displayCategory).filter { it.isNotBlank() }.joinToString(" · "),
                            color = colorScheme.onSurfaceVariant,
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
                                    color = colorScheme.onBackground,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Text(
                                text = item.provider,
                                color = colorScheme.tertiary,
                                fontSize = 12.sp
                            )
                        }
                        if (!metaDetail?.runtime.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = metaDetail?.runtime ?: "",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                        if (selectedEpisode != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "S${selectedEpisode?.season ?: 1} E${selectedEpisode?.episode ?: 1} · ${selectedEpisode?.title ?: "Episode"}",
                                color = colorScheme.tertiary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val rawDescription = metaDetail?.description ?: item.overview
                val description = rememberLocalizedDescription(rawDescription, strings.language)
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        color = colorScheme.onBackground.copy(alpha = 0.88f),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }

                if (!metaDetail?.cast.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "${strings.castPrefix}: " + metaDetail!!.cast!!.take(4).joinToString(", "),
                        color = colorScheme.onSurfaceVariant,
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
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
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
                            text = if (item.progressFraction > 0f) strings.resumeLabel else strings.playLabel,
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
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = colorScheme.onSurface
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("detail_download_button")
                    ) {
                        if (isPreparingDownload) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = colorScheme.onSurface,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(imageVector = Icons.Default.Download, contentDescription = "Download", tint = colorScheme.onSurface)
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
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = colorScheme.onSurface
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("detail_bookmark_button")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Bookmark",
                            tint = if (isBookmarked) colorScheme.tertiary else colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Anticipation + Auto-Clearing Release Reminder Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onToggleAnticipate?.invoke(canonicalTargetItem) },
                        border = null,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("detail_anticipate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = if (isAnticipated) colorScheme.tertiary else colorScheme.onBackground,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAnticipated) strings.anticipatedLabel else strings.anticipateAction,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isAnticipated) colorScheme.tertiary else colorScheme.onBackground
                        )
                    }

                    OutlinedButton(
                        onClick = { onToggleRemindMe?.invoke(canonicalTargetItem) },
                        border = null,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("detail_remind_button")
                    ) {
                        Icon(
                            imageVector = if (isReminderArmed) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                            contentDescription = null,
                            tint = if (isReminderArmed) Color(0xFF30D158) else colorScheme.onBackground,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isReminderArmed) strings.reminderArmedLabel else strings.remindMeAction,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isReminderArmed) Color(0xFF30D158) else colorScheme.onBackground
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // User Rating (0-10) & Comment Box synced to Profile
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colorScheme.surfaceVariant)
                        .padding(14.dp)
                        .testTag("detail_review_card"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.rateAndReviewTitle,
                        color = colorScheme.onSurface,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items((1..10).toList(), key = { it }) { score ->
                            val selected = userRatingInput.toInt() == score
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colorScheme.primary else colorScheme.surface)
                                    .clickable { userRatingInput = score.toDouble() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$score",
                                    color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = userCommentInput,
                        onValueChange = { userCommentInput = it.take(300) },
                        placeholder = { Text(strings.writeReviewPlaceholder, fontSize = 13.sp) },
                        maxLines = 3,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_review_comment_input")
                    )
                    Button(
                        onClick = {
                            onSaveReview?.invoke(
                                canonicalTargetItem,
                                userRatingInput.takeIf { it > 0.0 },
                                userCommentInput.trim()
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .testTag("detail_review_save_button")
                    ) {
                        Text(strings.saveReviewAction, fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                        text = strings.seasonsAndEpisodes,
                        color = colorScheme.onSurfaceVariant,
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
                            contentColor = colorScheme.onBackground,
                            edgePadding = 0.dp,
                            divider = {}
                        ) {
                            seasonKeys.forEach { seasonNum ->
                                Tab(
                                    selected = selectedSeason == seasonNum,
                                    onClick = { selectedSeason = seasonNum },
                                    text = {
                                        Text(
                                            text = "${strings.seasonWord} $seasonNum",
                                            color = if (selectedSeason == seasonNum) colorScheme.onBackground else colorScheme.onSurfaceVariant,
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
                                    .background(if (isSelected) Color(0xFF1E3A8A) else colorScheme.surfaceVariant)
                                    .clickable { selectedEpisode = ep }
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "${strings.episodeWord} ${ep.episode ?: 1}",
                                    color = if (isSelected) Color(0xFF93C5FD) else colorScheme.tertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = ep.title ?: "${strings.episodeWord} ${ep.episode ?: 1}",
                                    color = if (isSelected) Color.White else colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                val loadedGenres = remember(metaDetail) {
                    metaDetail?.genres.orEmpty().map { it.trim().lowercase() }.filter { it.isNotBlank() }
                }
                val refinedSimilarItems = remember(similarItems, loadedGenres) {
                    if (loadedGenres.isEmpty()) {
                        similarItems
                    } else {
                        similarItems.sortedByDescending { candidate ->
                            val cat = candidate.category.lowercase()
                            val desc = candidate.overview.lowercase()
                            val genreHits = loadedGenres.count { g -> cat.contains(g) || desc.contains(g) }
                            genreHits * 10.0 + (candidate.rating.toDoubleOrNull() ?: 0.0)
                        }
                    }
                }

                val similarTitle = when (item.type) {
                    MediaType.TV_SHOW -> strings.similarShows
                    MediaType.ANIME -> strings.similarAnime
                    else -> strings.similarMovies
                }

                if (refinedSimilarItems.isNotEmpty()) {
                    MediaRecommendationShelf(
                        title = similarTitle,
                        items = refinedSimilarItems,
                        titleTestTag = "similar_section_title",
                        listTestTag = "similar_section_list",
                        cardTagPrefix = "similar_card_",
                        onItemClick = onRecommendedClick
                    )
                }

                if (recommendedItems.isNotEmpty()) {
                    MediaRecommendationShelf(
                        title = strings.recommendedMovies,
                        items = recommendedItems,
                        titleTestTag = "recommended_section_title",
                        listTestTag = "recommended_section_list",
                        cardTagPrefix = "recommended_card_",
                        onItemClick = onRecommendedClick
                    )
                }

                if (topRatedItems.isNotEmpty()) {
                    MediaRecommendationShelf(
                        title = strings.topRatedMovies,
                        items = topRatedItems,
                        titleTestTag = "top_rated_section_title",
                        listTestTag = "top_rated_section_list",
                        cardTagPrefix = "top_rated_card_",
                        onItemClick = onRecommendedClick
                    )
                }

                if (animeItems.isNotEmpty()) {
                    MediaRecommendationShelf(
                        title = strings.tabAnime,
                        items = animeItems,
                        titleTestTag = "anime_section_title",
                        listTestTag = "anime_section_list",
                        cardTagPrefix = "anime_card_",
                        onItemClick = onRecommendedClick
                    )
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

@Composable
private fun MediaRecommendationShelf(
    title: String,
    items: List<MediaItem>,
    titleTestTag: String,
    listTestTag: String,
    cardTagPrefix: String,
    onItemClick: (MediaItem) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Spacer(modifier = Modifier.height(24.dp))
    Text(
        text = title,
        color = colorScheme.onBackground,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.testTag(titleTestTag)
    )
    Spacer(modifier = Modifier.height(12.dp))

    LazyRow(
        contentPadding = PaddingValues(end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(listTestTag)
    ) {
        items(items, key = { "${cardTagPrefix}${it.id}" }) { rec ->
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .clickable { onItemClick(rec) }
                    .testTag("$cardTagPrefix${rec.id}")
            ) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(176.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colorScheme.surfaceVariant)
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
                    if (rec.rating.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xCC000000))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFD60A),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = rec.rating,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = rec.title,
                    color = colorScheme.onBackground,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOfNotNull(
                    rec.year.takeIf { it.isNotBlank() },
                    rec.category.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

