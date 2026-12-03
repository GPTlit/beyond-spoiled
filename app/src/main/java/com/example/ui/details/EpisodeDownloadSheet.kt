package com.example.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.stremio.model.StremioMetaDetail
import com.example.data.stremio.model.StremioVideoEpisode

data class BatchDownloadRequest(
    val episodes: List<StremioVideoEpisode>,
    val qualityTier: String,
    val audioLanguage: String,
    val subtitleLanguage: String?
)

fun inferOriginalAudioLanguage(item: MediaItem, meta: StremioMetaDetail?): String {
    val combined = listOfNotNull(
        item.title,
        meta?.name,
        item.category,
        item.provider,
        meta?.genres?.joinToString(" "),
        meta?.description,
        item.overview
    ).joinToString(" ").lowercase()

    return when {
        item.type == MediaType.ANIME || combined.contains("anime") || combined.contains("japan") ->
            "Japanese (Original)"
        combined.contains("korea") || combined.contains("k-drama") ->
            "Korean (Original)"
        combined.contains("spain") || combined.contains("spanish") || combined.contains("mexico") ->
            "Spanish (Original)"
        combined.contains("france") || combined.contains("french") ->
            "French (Original)"
        combined.contains("germany") || combined.contains("german") ->
            "German (Original)"
        combined.contains("turkey") || combined.contains("turkish") ->
            "Turkish (Original)"
        combined.contains("arab") || combined.contains("egypt") ->
            "Arabic (Original)"
        else -> "English (Original)"
    }
}

@Composable
fun EpisodeDownloadSheet(
    item: MediaItem,
    meta: StremioMetaDetail?,
    episodes: List<StremioVideoEpisode>,
    initialSeason: Int,
    onDismiss: () -> Unit,
    onConfirmDownload: (BatchDownloadRequest) -> Unit
) {
    val seasonsMap = remember(episodes) {
        episodes.groupBy { it.season ?: 1 }.toSortedMap()
    }
    val seasonKeys = remember(seasonsMap) { seasonsMap.keys.toList() }
    var activeSeason by remember(initialSeason, seasonKeys) {
        mutableIntStateOf(if (seasonKeys.contains(initialSeason)) initialSeason else (seasonKeys.firstOrNull() ?: 1))
    }
    val seasonEpisodes = seasonsMap[activeSeason] ?: emptyList()

    var selectedIds by remember(episodes) {
        mutableStateOf(
            seasonEpisodes.firstOrNull()?.id?.let { setOf(it) } ?: emptySet()
        )
    }

    val originalAudio = remember(item, meta) { inferOriginalAudioLanguage(item, meta) }
    val qualityOptions = remember { listOf("Auto", "1080p", "720p", "480p") }
    val audioOptions = remember(originalAudio) {
        listOf(originalAudio, "English", "Arabic").distinct()
    }
    val subtitleOptions = remember { listOf("Arabic" to "ara", "English" to "eng", "Off" to null) }

    var selectedQuality by remember { mutableStateOf("1080p") }
    var selectedAudio by remember(originalAudio) { mutableStateOf(originalAudio) }
    var selectedSubtitleIdx by remember { mutableIntStateOf(0) } // Arabic default

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF141418))
                .padding(16.dp)
                .testTag("episode_download_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Download Episodes",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = item.title,
                        color = Color(0xFF9CA3AF),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            if (seasonKeys.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(seasonKeys) { sNum ->
                        val active = sNum == activeSeason
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) Color.White else Color(0xFF222229))
                                .clickable { activeSeason = sNum }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("dl_season_tab_$sNum")
                        ) {
                            Text(
                                text = "Season $sNum",
                                color = if (active) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SEASON $activeSeason EPISODES (${seasonEpisodes.size})",
                    color = Color(0xFF9CA3AF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                val allSeasonSelected = seasonEpisodes.isNotEmpty() && seasonEpisodes.all { selectedIds.contains(it.id) }
                Text(
                    text = if (allSeasonSelected) "Unselect All" else "Select All",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF24242B))
                        .clickable {
                            selectedIds = if (allSeasonSelected) {
                                selectedIds - seasonEpisodes.map { it.id }.toSet()
                            } else {
                                selectedIds + seasonEpisodes.map { it.id }.toSet()
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                        .testTag("dl_select_all_season")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 210.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(seasonEpisodes, key = { it.id }) { ep ->
                    val checked = selectedIds.contains(ep.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (checked) Color(0xFF25252E) else Color(0xFF1B1B20))
                            .clickable {
                                selectedIds = if (checked) selectedIds - ep.id else selectedIds + ep.id
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                            .testTag("ep_select_box_${ep.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (checked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (checked) Color.White else Color(0xFF6B7280),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "E${"%02d".format(ep.episode ?: 1)} · ${ep.title ?: "Episode ${ep.episode ?: 1}"}",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("Quality", color = Color(0xFF9CA3AF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(qualityOptions) { q ->
                    val active = q == selectedQuality
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color.White else Color(0xFF222229))
                            .clickable { selectedQuality = q }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = q,
                            color = if (active) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Audio / Voice", color = Color(0xFF9CA3AF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(audioOptions) { audio ->
                    val active = audio == selectedAudio
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color.White else Color(0xFF222229))
                            .clickable { selectedAudio = audio }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("dl_audio_${audio.lowercase().take(4)}")
                    ) {
                        Text(
                            text = audio,
                            color = if (active) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Subtitles", color = Color(0xFF9CA3AF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(subtitleOptions.indices.toList()) { idx ->
                    val (label, _) = subtitleOptions[idx]
                    val active = idx == selectedSubtitleIdx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color.White else Color(0xFF222229))
                            .clickable { selectedSubtitleIdx = idx }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            val selectedEpisodes = episodes.filter { selectedIds.contains(it.id) }
            Button(
                enabled = selectedEpisodes.isNotEmpty(),
                onClick = {
                    onConfirmDownload(
                        BatchDownloadRequest(
                            episodes = selectedEpisodes,
                            qualityTier = selectedQuality,
                            audioLanguage = selectedAudio,
                            subtitleLanguage = subtitleOptions[selectedSubtitleIdx].second
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                    disabledContainerColor = Color(0xFF2C2C32),
                    disabledContentColor = Color(0xFF71717A)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .testTag("confirm_batch_download_button")
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (selectedEpisodes.isEmpty()) "Select Episodes" else "Download (${selectedEpisodes.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}
