package com.example.data.model

import androidx.annotation.DrawableRes
import com.example.data.stremio.model.StremioStream

data class MediaItem(
    val id: String,
    val title: String,
    val type: MediaType = MediaType.MOVIE,
    val provider: String = "Beyond",
    val imdbId: String? = null,
    @DrawableRes val posterRes: Int? = null,
    val posterUrl: String? = null,
    @DrawableRes val landscapeRes: Int? = null,
    val landscapeUrl: String? = null,
    val category: String = "Entertainment",
    val year: String = "2024",
    val durationText: String = "",
    val episodeInfo: String? = null,
    val progressFraction: Float = 0f,
    val currentPositionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val badgeLabel: String? = null,
    val rank: Int? = null,
    val overview: String = "",
    val streamUrl: String? = null,
    val streamTitle: String? = null,
    val headers: Map<String, String>? = null,
    val rating: String = "8.8",
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val cast: List<String> = emptyList(),
    val director: List<String> = emptyList(),
    val backgroundUrl: String? = null,
    val subtitles: List<com.example.data.stremio.model.StremioSubtitle> = emptyList(),
    val localSubtitlePath: String? = null,
    val resolvedStreams: List<StremioStream> = emptyList(),
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val torrentTrackers: List<String> = emptyList()
)
