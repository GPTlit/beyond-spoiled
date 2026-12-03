package com.example.data.stremio.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class StremioCatalogResponse(
    val metas: List<StremioMetaItem>? = null
)

@JsonClass(generateAdapter = true)
data class StremioMetaResponse(
    val meta: StremioMetaDetail? = null
)

@JsonClass(generateAdapter = true)
data class StremioMetaItem(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val posterShape: String? = null,
    val banner: String? = null,
    val year: String? = null,
    val description: String? = null,
    val genres: List<String>? = null,
    val imdbRating: String? = null,
    val releaseInfo: String? = null,
    val imdb_id: String? = null
)

@JsonClass(generateAdapter = true)
data class StremioMetaDetail(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val year: String? = null,
    val genres: List<String>? = null,
    val cast: List<String>? = null,
    val director: List<String>? = null,
    val imdbRating: String? = null,
    val runtime: String? = null,
    val videos: List<StremioVideoEpisode>? = null,
    val imdb_id: String? = null
)

@JsonClass(generateAdapter = true)
data class StremioVideoEpisode(
    val id: String,
    val title: String? = null,
    val released: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val thumbnail: String? = null,
    val overview: String? = null
)

@JsonClass(generateAdapter = true)
data class StremioStreamResponse(
    val streams: List<StremioStream>? = null
)

@JsonClass(generateAdapter = true)
data class StremioProxyHeaders(
    val request: Map<String, String>? = null,
    val response: Map<String, String>? = null
)

@JsonClass(generateAdapter = true)
data class StremioStreamBehaviorHints(
    val notWebReady: Boolean? = null,
    val bingeGroup: String? = null,
    val headers: Map<String, String>? = null,
    val proxyHeaders: StremioProxyHeaders? = null,
    val countryWhitelist: List<String>? = null
)

@JsonClass(generateAdapter = true)
data class StremioStream(
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val url: String? = null,
    val externalUrl: String? = null,
    val ytId: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val sources: List<String>? = null,
    val behaviorHints: StremioStreamBehaviorHints? = null,
    val subtitles: List<StremioSubtitle>? = null
) {
    fun getResolvedHeaders(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        behaviorHints?.headers?.let { map.putAll(it) }
        behaviorHints?.proxyHeaders?.request?.let { map.putAll(it) }
        return map
    }
}

@JsonClass(generateAdapter = true)
data class StremioSubtitleResponse(
    val subtitles: List<StremioSubtitle>? = null
)

@JsonClass(generateAdapter = true)
data class StremioSubtitle(
    val id: String? = null,
    val url: String,
    val lang: String,
    val label: String? = null
)
