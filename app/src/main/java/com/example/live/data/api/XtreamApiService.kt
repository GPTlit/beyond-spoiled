package com.example.live.data.api

import com.example.live.data.database.XtreamCredentials
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.M3uParser
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class XtreamApiService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
) {
    private val categoryListType = Types.newParameterizedType(List::class.java, XtreamCategoryDto::class.java)
    private val categoryListAdapter by lazy { moshi.adapter<List<XtreamCategoryDto>>(categoryListType) }

    private val streamListType = Types.newParameterizedType(List::class.java, XtreamLiveStreamDto::class.java)
    private val streamListAdapter by lazy { moshi.adapter<List<XtreamLiveStreamDto>>(streamListType) }

    private val authAdapter by lazy { moshi.adapter(XtreamAuthResponse::class.java) }

    suspend fun fetchLiveChannels(
        providerId: String,
        credentials: XtreamCredentials,
        streamExtension: String = "m3u8"
    ): Result<List<LiveChannel>> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(credentials.serverUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid Xtream server URL"))

            // 1. Validate account login cleanly
            val authUrl = "$baseUrl/player_api.php".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("username", credentials.username)
                ?.addQueryParameter("password", credentials.password)
                ?.build()
                ?: return@withContext Result.failure(IllegalArgumentException("Malformed Xtream endpoint"))

            val authJson = executeGet(authUrl.toString())
            val authObj = runCatching { authAdapter.fromJson(authJson) }.getOrNull()
            val authFlag = authObj?.userInfo?.auth
            if (authFlag != null && authFlag == 0) {
                return@withContext Result.failure(IllegalStateException("Xtream authentication failed (${authObj.userInfo.status ?: "Unauthorized"})"))
            }

            // 2. Fetch live category names
            val catUrl = "$baseUrl/player_api.php".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("username", credentials.username)
                .addQueryParameter("password", credentials.password)
                .addQueryParameter("action", "get_live_categories")
                .build()

            val catMap: Map<String, String> = runCatching {
                val raw = executeGet(catUrl.toString())
                categoryListAdapter.fromJson(raw).orEmpty()
                    .associate { (it.categoryId ?: "") to (it.categoryName ?: "Live TV") }
            }.getOrDefault(emptyMap())

            // 3. Fetch live streams
            val streamsUrl = "$baseUrl/player_api.php".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("username", credentials.username)
                .addQueryParameter("password", credentials.password)
                .addQueryParameter("action", "get_live_streams")
                .build()

            val rawStreams = executeGet(streamsUrl.toString())
            val dtoList = streamListAdapter.fromJson(rawStreams).orEmpty()
            val cleanExt = streamExtension.trim().trimStart('.').ifBlank { "m3u8" }

            val channels = dtoList.mapNotNull { dto ->
                val sid = dto.streamId ?: return@mapNotNull null
                val title = dto.name?.trim()?.takeIf { it.isNotBlank() } ?: "Channel $sid"
                val catName = catMap[dto.categoryId ?: ""]?.takeIf { it.isNotBlank() } ?: "Live TV"
                val streamUrl = "$baseUrl/live/${credentials.username}/${credentials.password}/$sid.$cleanExt"
                val isSports = M3uParser.looksLikeSports(catName, title)
                val isFootball = M3uParser.looksLikeFootball(catName, title)

                LiveChannel(
                    id = "xt_${providerId}_$sid",
                    providerId = providerId,
                    name = title,
                    logoUrl = dto.streamIcon?.takeIf { it.isNotBlank() },
                    streamUrl = streamUrl,
                    category = catName,
                    tvgId = dto.epgChannelId?.takeIf { it.isNotBlank() },
                    isSports = isSports,
                    isFootball = isFootball
                )
            }

            Result.success(channels)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun executeGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "BeyondLive/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun normalizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return withScheme.toHttpUrlOrNull()?.let { httpUrl ->
            buildString {
                append(httpUrl.scheme).append("://").append(httpUrl.host)
                val isDefaultPort = (httpUrl.scheme == "http" && httpUrl.port == 80) ||
                    (httpUrl.scheme == "https" && httpUrl.port == 443)
                if (!isDefaultPort) {
                    append(":").append(httpUrl.port)
                }
            }
        }
    }
}

@JsonClass(generateAdapter = true)
data class XtreamAuthResponse(
    @Json(name = "user_info") val userInfo: XtreamUserInfo? = null
)

@JsonClass(generateAdapter = true)
data class XtreamUserInfo(
    val auth: Int? = null,
    val status: String? = null
)

@JsonClass(generateAdapter = true)
data class XtreamCategoryDto(
    @Json(name = "category_id") val categoryId: String? = null,
    @Json(name = "category_name") val categoryName: String? = null
)

@JsonClass(generateAdapter = true)
data class XtreamLiveStreamDto(
    @Json(name = "stream_id") val streamId: Int? = null,
    val name: String? = null,
    @Json(name = "stream_icon") val streamIcon: String? = null,
    @Json(name = "epg_channel_id") val epgChannelId: String? = null,
    @Json(name = "category_id") val categoryId: String? = null
)
