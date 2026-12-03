package com.example.data.stremio.client

import com.example.data.stremio.model.StremioCatalogResponse
import com.example.data.stremio.model.StremioManifest
import com.example.data.stremio.model.StremioMetaDetail
import com.example.data.stremio.model.StremioMetaItem
import com.example.data.stremio.model.StremioMetaResponse
import com.example.data.stremio.model.StremioStream
import com.example.data.stremio.model.StremioStreamResponse
import com.example.data.stremio.model.StremioSubtitle
import com.example.data.stremio.model.StremioSubtitleResponse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class StremioApiClient(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val manifestAdapter = moshi.adapter(StremioManifest::class.java)
    private val catalogAdapter = moshi.adapter(StremioCatalogResponse::class.java)
    private val metaAdapter = moshi.adapter(StremioMetaResponse::class.java)
    private val streamAdapter = moshi.adapter(StremioStreamResponse::class.java)
    private val subtitleAdapter = moshi.adapter(StremioSubtitleResponse::class.java)

    fun cleanBaseUrl(manifestUrl: String): String {
        var url = manifestUrl.trim()
        if (url.startsWith("stremio://")) {
            url = "https://" + url.removePrefix("stremio://")
        }
        if (url.endsWith("/manifest.json")) {
            url = url.removeSuffix("/manifest.json")
        }
        return url.trimEnd('/')
    }

    suspend fun fetchManifest(manifestUrl: String): Result<StremioManifest> = withContext(Dispatchers.IO) {
        try {
            var url = manifestUrl.trim()
            if (url.startsWith("stremio://")) {
                url = "https://" + url.removePrefix("stremio://")
            }
            if (!url.endsWith("/manifest.json")) {
                url = "${url.trimEnd('/')}/manifest.json"
            }

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}: ${response.message}"))
                }
                val body = response.body?.string() ?: return@withContext Result.failure(Exception("Empty body"))
                val manifest = manifestAdapter.fromJson(body)
                    ?: return@withContext Result.failure(Exception("Failed to parse manifest JSON"))
                Result.success(manifest)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCatalog(
        manifestUrl: String,
        type: String,
        catalogId: String,
        genre: String? = null,
        searchQuery: String? = null,
        skip: Int = 0
    ): Result<List<StremioMetaItem>> = withContext(Dispatchers.IO) {
        try {
            val base = cleanBaseUrl(manifestUrl)
            val extras = mutableListOf<String>()

            if (!searchQuery.isNullOrBlank()) {
                val encodedQuery = URLEncoder.encode(searchQuery, "UTF-8")
                extras.add("search=$encodedQuery")
            }
            if (!genre.isNullOrBlank() && !genre.startsWith("All", ignoreCase = true)) {
                val encodedGenre = URLEncoder.encode(genre, "UTF-8")
                extras.add("genre=$encodedGenre")
            }
            if (skip > 0) {
                extras.add("skip=$skip")
            }

            val url = if (extras.isNotEmpty()) {
                "$base/catalog/$type/$catalogId/${extras.joinToString("&")}.json"
            } else {
                "$base/catalog/$type/$catalogId.json"
            }

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.failure(Exception("Empty response"))
                val catalogResp = catalogAdapter.fromJson(body)
                val list = catalogResp?.metas ?: emptyList()
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchMeta(
        manifestUrl: String,
        type: String,
        id: String
    ): Result<StremioMetaDetail> = withContext(Dispatchers.IO) {
        try {
            val base = cleanBaseUrl(manifestUrl)
            val url = "$base/meta/$type/$id.json"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.failure(Exception("Empty body"))
                val metaResp = metaAdapter.fromJson(body)
                val meta = metaResp?.meta ?: return@withContext Result.failure(Exception("No meta found in response"))
                Result.success(meta)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchStreams(
        manifestUrl: String,
        type: String,
        id: String
    ): Result<List<StremioStream>> = withContext(Dispatchers.IO) {
        try {
            val base = cleanBaseUrl(manifestUrl)
            val url = "$base/stream/$type/$id.json"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.failure(Exception("Empty body"))
                val streamResp = streamAdapter.fromJson(body)
                Result.success(streamResp?.streams ?: emptyList())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchSubtitles(
        manifestUrl: String,
        type: String,
        id: String,
        extraArgs: String? = null
    ): Result<List<com.example.data.stremio.model.StremioSubtitle>> = withContext(Dispatchers.IO) {
        try {
            val base = cleanBaseUrl(manifestUrl)
            val url = if (!extraArgs.isNullOrBlank()) {
                "$base/subtitles/$type/$id/$extraArgs.json"
            } else {
                "$base/subtitles/$type/$id.json"
            }

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.failure(Exception("Empty body"))
                val subtitleResp = subtitleAdapter.fromJson(body)
                Result.success(subtitleResp?.subtitles ?: emptyList())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
