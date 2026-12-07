package com.example.ui.downloads

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.download.DeviceStorageSummary
import com.example.data.download.RealDownloadManager
import com.example.data.local.DownloadedMediaEntity
import com.example.media.LocalMediaEntry
import com.example.prefs.LocalAppStrings
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextSecondary
import java.io.File

private val PhoneOccupiedColor = Color(0xFF71717A)
private val BeyondDownloadColor = Color(0xFF38BDF8)

private data class ShowFolderGroup(
    val key: String,
    val title: String,
    val backdropUrl: String?,
    val posterUrl: String?,
    val items: List<DownloadedMediaEntity>
)

private data class SeasonFolderGroup(
    val seasonNumber: Int,
    val items: List<DownloadedMediaEntity>
)

@Composable
fun DownloadsScreen(
    downloadItems: List<DownloadedMediaEntity>,
    onPlayDownload: (DownloadedMediaEntity) -> Unit,
    onDeleteDownload: (String) -> Unit,
    modifier: Modifier = Modifier,
    storageSummary: DeviceStorageSummary = DeviceStorageSummary(),
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (DownloadedMediaEntity) -> Unit = {},
    onDeleteDownloads: (List<String>) -> Unit = { ids -> ids.forEach(onDeleteDownload) },
    onDownloadSubtitle: (DownloadedMediaEntity) -> Unit = {},
    localMediaQueue: List<LocalMediaEntry> = emptyList(),
    onImportLocalMedia: (List<Uri>) -> Unit = {},
    onPlayLocalMedia: (LocalMediaEntry) -> Unit = {},
    onRemoveLocalMedia: (String) -> Unit = {},
    // Preserved optional compatibility parameters (no cache UI shown)
    cacheSizeBytes: Long = 0L,
    onClearCache: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val strings = LocalAppStrings.current
    var openShowKey by remember { mutableStateOf<String?>(null) }
    var openSeasonNumber by remember { mutableStateOf<Int?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportLocalMedia(uris)
        }
    }

    val groupedRoot = remember(downloadItems) {
        val showBuckets = linkedMapOf<String, MutableList<DownloadedMediaEntity>>()
        val standaloneMovies = mutableListOf<DownloadedMediaEntity>()
        downloadItems.forEach { entity ->
            val sKey = entity.seriesId?.takeIf { it.isNotBlank() }
                ?: entity.seriesTitle?.takeIf { it.isNotBlank() }
            if (sKey != null) {
                showBuckets.getOrPut(sKey) { mutableListOf() }.add(entity)
            } else {
                standaloneMovies.add(entity)
            }
        }
        val showFolders = showBuckets.map { (key, list) ->
            ShowFolderGroup(
                key = key,
                title = list.firstNotNullOfOrNull { it.seriesTitle?.takeIf { s -> s.isNotBlank() } }
                    ?: list.first().title.substringBefore(" · "),
                backdropUrl = list.firstNotNullOfOrNull { it.backdropUrl },
                posterUrl = list.firstNotNullOfOrNull { it.posterUrl },
                items = list.sortedWith(
                    compareBy<DownloadedMediaEntity> { it.seasonNumber ?: 1 }
                        .thenBy { it.episodeNumber ?: 1 }
                )
            )
        }
        showFolders to standaloneMovies
    }

    val activeShowFolder = remember(groupedRoot, openShowKey) {
        groupedRoot.first.firstOrNull { it.key == openShowKey }
    }
    if (openShowKey != null && activeShowFolder == null) {
        openShowKey = null
        openSeasonNumber = null
    }

    val seasonsInShow = remember(activeShowFolder) {
        activeShowFolder?.items
            ?.groupBy { it.seasonNumber ?: 1 }
            ?.toSortedMap()
            ?.map { (season, eps) -> SeasonFolderGroup(season, eps) }
            ?: emptyList()
    }

    val episodesInSeason = remember(seasonsInShow, openSeasonNumber) {
        seasonsInShow.firstOrNull { it.seasonNumber == openSeasonNumber }?.items ?: emptyList()
    }

    BackHandler(enabled = selectedIds.isNotEmpty() || openSeasonNumber != null || openShowKey != null) {
        when {
            selectedIds.isNotEmpty() -> selectedIds = emptySet()
            openSeasonNumber != null && seasonsInShow.size <= 1 -> {
                openSeasonNumber = null
                openShowKey = null
            }
            openSeasonNumber != null -> openSeasonNumber = null
            openShowKey != null -> openShowKey = null
        }
    }

    val totalBeyondBytes = remember(downloadItems, storageSummary.beyondUsedBytes) {
        val listBytes = downloadItems.sumOf { entity ->
            val file = File(entity.filePath)
            if (file.exists()) file.length() else entity.fileSizeBytes
        }
        maxOf(listBytes, storageSummary.beyondUsedBytes)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("downloads_screen")
    ) {
        // Header or Multi-select Bar
        if (selectedIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colorScheme.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("selection_action_bar"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { selectedIds = emptySet() },
                        modifier = Modifier.testTag("selection_cancel_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel selection", tint = colorScheme.onSurface)
                    }
                    Text(
                        text = "${selectedIds.size} ${strings.selectedWord}",
                        color = colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFE11D48))
                        .clickable {
                            val toDelete = selectedIds.toList()
                            selectedIds = emptySet()
                            onDeleteDownloads(toDelete)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("selection_delete_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = strings.deleteWord,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.deleteWord, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else if (activeShowFolder != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (openSeasonNumber != null && seasonsInShow.size <= 1) {
                            openSeasonNumber = null
                            openShowKey = null
                        } else if (openSeasonNumber != null) {
                            openSeasonNumber = null
                        } else {
                            openShowKey = null
                        }
                    },
                    modifier = Modifier.testTag("downloads_folder_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.backLabel,
                        tint = colorScheme.onBackground
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeShowFolder.title,
                        color = colorScheme.onBackground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (openSeasonNumber != null) {
                        Text(
                            text = "Season $openSeasonNumber · ${episodesInSeason.size} episodes",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    } else {
                        Text(
                            text = "${seasonsInShow.size} season${if (seasonsInShow.size == 1) "" else "s"} · ${activeShowFolder.items.size} episodes",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            Text(
                text = strings.navDownloads,
                color = colorScheme.onBackground,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }

        // Slim single-line Phone + Beyond Storage Bar
        CompactStorageBar(
            phoneUsedBytes = storageSummary.phoneUsedBytes,
            phoneTotalBytes = storageSummary.phoneTotalBytes,
            beyondBytes = totalBeyondBytes
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Zero-Permission Device Media Import Button
        Button(
            onClick = { mediaPickerLauncher.launch(arrayOf("video/*", "audio/*")) },
            colors = ButtonDefaults.buttonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .testTag("downloads_import_local_media_button")
        ) {
            Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(strings.importDeviceMedia, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (downloadItems.isEmpty() && localMediaQueue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 60.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = strings.noDownloadsYet,
                        color = colorScheme.onBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = strings.noDownloadsDesc,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("downloads_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (localMediaQueue.isNotEmpty() && activeShowFolder == null) {
                    item(key = "local_media_queue_header") {
                        Text(
                            text = strings.openDeviceMediaQueue.uppercase(),
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.testTag("downloads_local_media_section")
                        )
                    }
                    items(localMediaQueue, key = { "local_${it.id}" }) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.surfaceVariant)
                                .clickable { onPlayLocalMedia(entry) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("local_media_item_${entry.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (entry.isAudio) Icons.Default.AudioFile else Icons.Default.VideoFile,
                                contentDescription = null,
                                tint = BeyondDownloadColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    color = colorScheme.onSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (entry.isAudio) strings.deviceAudioLabel else strings.deviceVideoLabel,
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                            }
                            IconButton(onClick = { onPlayLocalMedia(entry) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = colorScheme.onSurface)
                            }
                            IconButton(onClick = { onRemoveLocalMedia(entry.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                when {
                    activeShowFolder != null && openSeasonNumber != null -> {
                        items(episodesInSeason, key = { it.id }) { ep ->
                            SlimDownloadBannerCard(
                                item = ep,
                                isSelected = selectedIds.contains(ep.id),
                                inSelectionMode = selectedIds.isNotEmpty(),
                                onToggleSelect = {
                                    selectedIds = if (selectedIds.contains(ep.id)) {
                                        selectedIds - ep.id
                                    } else {
                                        selectedIds + ep.id
                                    }
                                },
                                onPlayDownload = onPlayDownload,
                                onPauseDownload = onPauseDownload,
                                onResumeDownload = onResumeDownload,
                                onDeleteDownload = onDeleteDownload,
                                onDownloadSubtitle = onDownloadSubtitle
                            )
                        }
                    }

                    activeShowFolder != null -> {
                        items(seasonsInShow, key = { "season_${it.seasonNumber}" }) { seasonGroup ->
                            val seasonIds = seasonGroup.items.map { it.id }
                            val allSelected = seasonIds.isNotEmpty() && seasonIds.all { selectedIds.contains(it) }
                            val totalBytes = seasonGroup.items.sumOf { File(it.filePath).takeIf { f -> f.exists() }?.length() ?: it.fileSizeBytes }
                            val seasonPoster = seasonGroup.items.firstNotNullOfOrNull { it.posterUrl ?: it.backdropUrl }
                                ?: activeShowFolder.posterUrl
                                ?: activeShowFolder.backdropUrl
                            FolderBannerRow(
                                title = "Season ${seasonGroup.seasonNumber}",
                                subtitle = "${seasonGroup.items.size} episodes · ${RealDownloadManager.formatFileSize(totalBytes)}",
                                coverUrl = seasonPoster,
                                backdropUrl = activeShowFolder.backdropUrl ?: seasonPoster,
                                isSelected = allSelected,
                                onClick = {
                                    if (selectedIds.isNotEmpty()) {
                                        selectedIds = if (allSelected) selectedIds - seasonIds.toSet() else selectedIds + seasonIds.toSet()
                                    } else {
                                        openSeasonNumber = seasonGroup.seasonNumber
                                    }
                                },
                                onLongClick = {
                                    selectedIds = if (allSelected) selectedIds - seasonIds.toSet() else selectedIds + seasonIds.toSet()
                                },
                                testTag = "season_folder_${seasonGroup.seasonNumber}"
                            )
                        }
                    }

                    else -> {
                        items(groupedRoot.first, key = { "show_${it.key}" }) { show ->
                            val showIds = show.items.map { it.id }
                            val allSelected = showIds.isNotEmpty() && showIds.all { selectedIds.contains(it) }
                            val distinctSeasons = show.items.map { it.seasonNumber ?: 1 }.distinct().sorted()
                            val seasonCount = distinctSeasons.size
                            val totalBytes = show.items.sumOf { File(it.filePath).takeIf { f -> f.exists() }?.length() ?: it.fileSizeBytes }
                            val showCover = show.posterUrl ?: show.backdropUrl
                            FolderBannerRow(
                                title = show.title,
                                subtitle = "$seasonCount season${if (seasonCount == 1) "" else "s"} · ${show.items.size} episodes · ${RealDownloadManager.formatFileSize(totalBytes)}",
                                coverUrl = showCover,
                                backdropUrl = show.backdropUrl ?: showCover,
                                isSelected = allSelected,
                                onClick = {
                                    if (selectedIds.isNotEmpty()) {
                                        selectedIds = if (allSelected) selectedIds - showIds.toSet() else selectedIds + showIds.toSet()
                                    } else {
                                        openShowKey = show.key
                                        openSeasonNumber = if (seasonCount <= 1) distinctSeasons.firstOrNull() ?: 1 else null
                                    }
                                },
                                onLongClick = {
                                    selectedIds = if (allSelected) selectedIds - showIds.toSet() else selectedIds + showIds.toSet()
                                },
                                testTag = "show_folder_${show.key}"
                            )
                        }

                        items(groupedRoot.second, key = { it.id }) { movie ->
                            SlimDownloadBannerCard(
                                item = movie,
                                isSelected = selectedIds.contains(movie.id),
                                inSelectionMode = selectedIds.isNotEmpty(),
                                onToggleSelect = {
                                    selectedIds = if (selectedIds.contains(movie.id)) {
                                        selectedIds - movie.id
                                    } else {
                                        selectedIds + movie.id
                                    }
                                },
                                onPlayDownload = onPlayDownload,
                                onPauseDownload = onPauseDownload,
                                onResumeDownload = onResumeDownload,
                                onDeleteDownload = onDeleteDownload,
                                onDownloadSubtitle = onDownloadSubtitle
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactStorageBar(
    phoneUsedBytes: Long,
    phoneTotalBytes: Long,
    beyondBytes: Long
) {
    val strings = LocalAppStrings.current
    val total = phoneTotalBytes.coerceAtLeast(phoneUsedBytes + beyondBytes).coerceAtLeast(1L)
    val phoneFraction = (phoneUsedBytes.toFloat() / total.toFloat()).coerceIn(0f, 0.96f)
    val beyondFraction = (beyondBytes.toFloat() / total.toFloat()).coerceIn(
        if (beyondBytes > 0L) 0.02f else 0f,
        (1f - phoneFraction).coerceAtLeast(0f)
    )
    val freeBytes = (total - phoneUsedBytes - beyondBytes).coerceAtLeast(0L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_storage_bar")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF1E1F24))
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (phoneFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(phoneFraction)
                            .background(PhoneOccupiedColor)
                    )
                }
                if (beyondFraction > 0f) {
                    val remainingWidth = (1f - phoneFraction).coerceAtLeast(0.01f)
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((beyondFraction / remainingWidth).coerceIn(0f, 1f))
                            .background(BeyondDownloadColor)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(PhoneOccupiedColor)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${strings.phoneLabel} ${RealDownloadManager.formatFileSize(phoneUsedBytes)}",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(BeyondDownloadColor)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Beyond ${RealDownloadManager.formatFileSize(beyondBytes)}",
                    color = BeyondDownloadColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (phoneTotalBytes > 0L) {
                Text(
                    text = "${RealDownloadManager.formatFileSize(freeBytes)} ${strings.freeSpaceLabel}",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderBannerRow(
    title: String,
    subtitle: String,
    coverUrl: String?,
    backdropUrl: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    testTag: String
) {
    val context = LocalContext.current
    val popScale by animateFloatAsState(if (isSelected) 1.025f else 1f, label = "folder_pop")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .graphicsLayer {
                scaleX = popScale
                scaleY = popScale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) Color(0xFF282832) else SurfaceCard)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag(testTag)
    ) {
        if (!backdropUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(backdropUrl)
                    .size(640, 200)
                    .allowHardware(true)
                    .crossfade(120)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.24f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xCC121216), Color(0x77121216), Color(0xDD121216))
                        )
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(coverUrl)
                        .size(160, 220)
                        .allowHardware(true)
                        .crossfade(100)
                        .build(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(44.dp)
                        .height(62.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF26262E))
                        .testTag("${testTag}_cover")
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(62.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF26262E)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlimDownloadBannerCard(
    item: DownloadedMediaEntity,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    onToggleSelect: () -> Unit,
    onPlayDownload: (DownloadedMediaEntity) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (DownloadedMediaEntity) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDownloadSubtitle: (DownloadedMediaEntity) -> Unit
) {
    val context = LocalContext.current
    val isCompleted = item.status == "COMPLETED"
    val isDownloading = item.status == "DOWNLOADING"
    val isPaused = item.status == "PAUSED"
    val isFailed = item.status == "FAILED"
    val localFile = remember(item.filePath) { File(item.filePath) }
    val localBytesOnDisk = if (localFile.exists()) localFile.length() else 0L
    val progressPct = (item.downloadProgress * 100f).toInt()
    val canPlayPartially = !isCompleted && (localBytesOnDisk > 64 * 1024L && progressPct >= 5)
    val canPlayNow = isCompleted || canPlayPartially
    val popScale by animateFloatAsState(if (isSelected) 1.025f else 1f, label = "dl_card_pop")
    val bannerUrl = item.backdropUrl ?: item.posterUrl

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .graphicsLayer {
                scaleX = popScale
                scaleY = popScale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) Color(0xFF282832) else SurfaceCard)
            .combinedClickable(
                onClick = {
                    if (inSelectionMode) {
                        onToggleSelect()
                    } else if (canPlayNow) {
                        onPlayDownload(item)
                    } else if (isPaused || isFailed) {
                        onResumeDownload(item)
                    }
                },
                onLongClick = onToggleSelect
            )
            .testTag("download_card_${item.id}")
    ) {
        if (!bannerUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(bannerUrl)
                    .size(640, 200)
                    .allowHardware(true)
                    .crossfade(120)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.22f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xD8121216), Color(0x88121216), Color(0xE0121216))
                        )
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.posterUrl)
                        .size(140, 190)
                        .allowHardware(true)
                        .crossfade(100)
                        .build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(42.dp)
                        .height(60.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF26262C))
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(60.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF26262C)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = Color.Gray,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))

                when {
                    isCompleted -> {
                        val subLabel = item.subtitleLocalPath?.let {
                            " · CC ${(item.subtitleLanguage ?: "ARA").uppercase()}"
                        }.orEmpty()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = BeyondDownloadColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${RealDownloadManager.formatFileSize(item.fileSizeBytes)} · Offline Ready$subLabel",
                                color = Color(0xFFD4D4D8),
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    isDownloading -> {
                        val speedText = RealDownloadManager.formatSpeed(item.downloadSpeedBps)
                        val sizePart = if (item.totalBytes > 0L) {
                            "${RealDownloadManager.formatFileSize(item.fileSizeBytes)} / ${RealDownloadManager.formatFileSize(item.totalBytes)}"
                        } else {
                            RealDownloadManager.formatFileSize(item.fileSizeBytes)
                        }
                        val statusLine = listOfNotNull(
                            "${(item.downloadProgress * 100).toInt()}%",
                            sizePart.takeIf { item.fileSizeBytes > 0L },
                            speedText.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        Text(
                            text = statusLine.ifBlank { "Downloading..." },
                            color = BeyondDownloadColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        LinearProgressIndicator(
                            progress = { item.downloadProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = BeyondDownloadColor,
                            trackColor = Color(0xFF3A3A3C)
                        )
                    }

                    isPaused -> {
                        val sizePart = if (item.totalBytes > 0L) {
                            "${RealDownloadManager.formatFileSize(item.fileSizeBytes)} / ${RealDownloadManager.formatFileSize(item.totalBytes)}"
                        } else {
                            RealDownloadManager.formatFileSize(item.fileSizeBytes)
                        }
                        Text(
                            text = "Paused · $sizePart",
                            color = Color(0xFFD4D4D8),
                            fontSize = 11.5.sp,
                            maxLines = 1
                        )
                    }

                    isFailed -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                tint = Color(0xFFFF453A),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Failed · Tap resume",
                                color = Color(0xFFFF453A),
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            if (isCompleted) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF26262E))
                        .clickable { onDownloadSubtitle(item) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("download_sub_btn_${item.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ClosedCaption,
                        contentDescription = "Download Subtitles",
                        tint = if (item.subtitleLocalPath != null) BeyondDownloadColor else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable { onPlayDownload(item) }
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                            .border(1.dp, Color(0xFF343642), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play Offline",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            } else if (isDownloading) {
                if (canPlayPartially) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { onPlayDownload(item) }
                            .padding(6.dp)
                            .testTag("play_partial_download_${item.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black)
                                .border(1.dp, Color(0xFF343642), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play Downloaded Part",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable { onPauseDownload(item.id) }
                        .padding(6.dp)
                        .testTag("pause_download_${item.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                            .border(1.dp, Color(0xFF343642), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop Download",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            } else if (isPaused || isFailed) {
                if (canPlayPartially) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { onPlayDownload(item) }
                            .padding(6.dp)
                            .testTag("play_partial_download_${item.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black)
                                .border(1.dp, Color(0xFF343642), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play Downloaded Part",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable { onResumeDownload(item) }
                        .padding(6.dp)
                        .testTag("resume_download_${item.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                            .border(1.dp, Color(0xFF343642), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "Pause or Resume Download",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
