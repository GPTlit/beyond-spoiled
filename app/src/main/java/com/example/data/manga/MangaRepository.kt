package com.example.data.manga

import android.content.Context
import com.example.prefs.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class MangaRepository(
    context: Context,
    private val httpClient: OkHttpClient = defaultOkHttpClient()
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun preferredLanguageCode(): String {
        val raw = appContext.getSharedPreferences("beyond_user_preferences", Context.MODE_PRIVATE)
            .getString("app_language", AppLanguage.EN.name)
        return (AppLanguage.entries.firstOrNull { it.name == raw } ?: AppLanguage.EN).code
    }

    private fun pickLocalizedJsonText(obj: JSONObject?, langCode: String): String {
        if (obj == null) return ""
        val candidates = listOf(langCode, "en", "ja-ro").distinct()
        for (k in candidates) {
            val v = obj.optString(k).trim()
            if (v.isNotBlank() && v != "null") return v
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k).trim()
            if (v.isNotBlank() && v != "null") return v
        }
        return ""
    }

    fun getBaseUrl(): String {
        return normalizeBaseUrl(prefs.getString(KEY_BASE_URL, DEFAULT_MANGAHOOK_URL) ?: DEFAULT_MANGAHOOK_URL)
    }

    fun setBaseUrl(rawUrl: String): String {
        val clean = normalizeBaseUrl(rawUrl.ifBlank { DEFAULT_MANGAHOOK_URL })
        prefs.edit().putString(KEY_BASE_URL, clean).apply()
        return clean
    }

    fun getReadingMode(): MangaReadingMode {
        val raw = prefs.getString(KEY_READING_MODE, MangaReadingMode.VERTICAL_WEBTOON.name)
        return MangaReadingMode.entries.firstOrNull { it.name == raw } ?: MangaReadingMode.VERTICAL_WEBTOON
    }

    fun setReadingMode(mode: MangaReadingMode) {
        prefs.edit().putString(KEY_READING_MODE, mode.name).apply()
    }

    fun saveLastReadChapter(mangaId: String, chapterId: String, chapterName: String) {
        if (mangaId.isBlank() || chapterId.isBlank()) return
        prefs.edit()
            .putString("last_ch_id_$mangaId", chapterId)
            .putString("last_ch_name_$mangaId", chapterName)
            .apply()
    }

    fun getLastReadChapter(mangaId: String): Pair<String, String>? {
        val id = prefs.getString("last_ch_id_$mangaId", null) ?: return null
        val name = prefs.getString("last_ch_name_$mangaId", id) ?: id
        return id to name
    }

    suspend fun fetchMangaList(
        type: String = "newest",
        state: String = "all",
        category: String = "all",
        page: Int = 1
    ): Result<MangaListResult> = withContext(Dispatchers.IO) {
        val baseUrl = getBaseUrl()
        val primaryUrl = buildString {
            append(baseUrl)
            append("/api/mangaList?type=").append(encode(type))
            append("&state=").append(encode(state))
            append("&category=").append(encode(category))
            append("&page=").append(page.coerceAtLeast(1))
        }

        val primaryAttempt = runCatching {
            val body = executeGet(primaryUrl)
            val parsed = MangaHookParser.parseMangaListResponse(body, page, sourceLabel = hostLabel(baseUrl))
            if (parsed.items.isEmpty()) error("Empty manga catalog returned")
            parsed
        }
        if (primaryAttempt.isSuccess) return@withContext primaryAttempt

        // Secondary direct mangahook-api query without filter params if custom filter returned empty/error
        val unfilteredUrl = "$baseUrl/api/mangaList?page=${page.coerceAtLeast(1)}"
        val unfilteredAttempt = runCatching {
            val body = executeGet(unfilteredUrl)
            val parsed = MangaHookParser.parseMangaListResponse(body, page, sourceLabel = hostLabel(baseUrl))
            if (parsed.items.isEmpty()) error("Empty manga catalog returned")
            parsed
        }
        if (unfilteredAttempt.isSuccess) return@withContext unfilteredAttempt

        // Fallback backup catalog via MangaDex public API if user's mangahook-api instance is temporarily offline
        val backupAttempt = runCatching {
            fetchMangaDexCatalogFallback(query = null, category = category, type = type, page = page)
        }
        if (backupAttempt.isSuccess) return@withContext backupAttempt

        primaryAttempt
    }

    suspend fun searchManga(
        query: String,
        page: Int = 1
    ): Result<MangaListResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return@withContext fetchMangaList(page = page)
        }
        val baseUrl = getBaseUrl()
        val encoded = encode(cleanQuery.replace(" ", "_"))
        val encodedPlain = encode(cleanQuery)
        val candidates = listOf(
            "$baseUrl/api/search/$encoded?page=${page.coerceAtLeast(1)}",
            "$baseUrl/api/search/$encodedPlain",
            "$baseUrl/api/search?q=$encodedPlain&page=${page.coerceAtLeast(1)}"
        )

        var lastError: Throwable? = null
        for (url in candidates) {
            val res = runCatching {
                val body = executeGet(url)
                MangaHookParser.parseMangaListResponse(body, page, sourceLabel = hostLabel(baseUrl))
            }
            if (res.isSuccess) {
                val parsed = res.getOrThrow()
                if (parsed.items.isNotEmpty()) return@withContext Result.success(parsed)
            } else {
                lastError = res.exceptionOrNull()
            }
        }

        val backup = runCatching {
            fetchMangaDexCatalogFallback(query = cleanQuery, category = "all", type = "newest", page = page)
        }
        if (backup.isSuccess) return@withContext backup

        Result.failure(lastError ?: IllegalStateException("No matching manga, comic, or manhwa found."))
    }

    suspend fun fetchMangaDetail(mangaId: String): Result<MangaDetail> = withContext(Dispatchers.IO) {
        if (mangaId.startsWith(MANGADEX_PREFIX)) {
            return@withContext runCatching {
                fetchMangaDexDetail(mangaId.removePrefix(MANGADEX_PREFIX))
            }
        }
        val baseUrl = getBaseUrl()
        val url = "$baseUrl/api/manga/${encode(mangaId)}"
        runCatching {
            val body = executeGet(url)
            MangaHookParser.parseMangaDetailResponse(body, mangaId)
        }
    }

    suspend fun fetchChapterPages(
        mangaId: String,
        chapterId: String
    ): Result<MangaChapterPages> = withContext(Dispatchers.IO) {
        if (chapterId.startsWith(MANGADEX_CHAPTER_PREFIX)) {
            return@withContext runCatching {
                fetchMangaDexChapterPages(
                    mangaId = mangaId,
                    rawChapterId = chapterId.removePrefix(MANGADEX_CHAPTER_PREFIX)
                )
            }
        }
        val baseUrl = getBaseUrl()
        val url = "$baseUrl/api/manga/${encode(mangaId)}/${encode(chapterId)}"
        runCatching {
            val body = executeGet(url)
            val parsed = MangaHookParser.parseChapterPagesResponse(body, mangaId, chapterId)
            if (parsed.imageUrls.isEmpty()) error("No readable pages found in this chapter.")
            parsed
        }
    }

    private fun executeGet(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "BeyondAndroid/1.0")
            .build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} from $url")
            }
            if (body.isBlank()) {
                throw IllegalStateException("Empty response from $url")
            }
            return body
        }
    }

    private fun fetchMangaDexCatalogFallback(
        query: String?,
        category: String,
        type: String,
        page: Int
    ): MangaListResult {
        val langCode = preferredLanguageCode()
        val limit = 24
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val orderParam = when {
            type.equals("topview", ignoreCase = true) -> "order[followedCount]=desc"
            else -> "order[latestUploadedChapter]=desc"
        }
        val url = buildString {
            append("https://api.mangadex.org/manga?limit=").append(limit)
            append("&offset=").append(offset)
            append("&includes[]=cover_art&contentRating[]=safe&contentRating[]=suggestive")
            append("&hasAvailableChapters=true")
            if (langCode != "en") {
                append("&availableTranslatedLanguage[]=").append(langCode)
            }
            append("&availableTranslatedLanguage[]=en")
            append("&").append(orderParam)
            if (!query.isNullOrBlank()) {
                append("&title=").append(encode(query))
            } else if (category.equals("Manhwa", ignoreCase = true)) {
                append("&originalLanguage[]=ko")
            } else if (category.equals("Manhua", ignoreCase = true)) {
                append("&originalLanguage[]=zh")
            }
        }
        val root = JSONObject(executeGet(url))
        val data = root.optJSONArray("data") ?: JSONArray()
        val total = root.optInt("total", data.length())
        val items = buildList {
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val attrs = obj.optJSONObject("attributes") ?: continue
                val title = pickLocalizedJsonText(attrs.optJSONObject("title"), langCode).ifBlank { continue }
                val desc = pickLocalizedJsonText(attrs.optJSONObject("description"), langCode)
                val origLang = attrs.optString("originalLanguage")
                val lastCh = attrs.optString("lastChapter").takeIf { it.isNotBlank() }?.let { "Ch. $it" } ?: "Chapters"

                var coverFile = ""
                val rels = obj.optJSONArray("relationships") ?: JSONArray()
                for (j in 0 until rels.length()) {
                    val rel = rels.optJSONObject(j) ?: continue
                    if (rel.optString("type") == "cover_art") {
                        coverFile = rel.optJSONObject("attributes")?.optString("fileName").orEmpty()
                        break
                    }
                }
                val coverUrl = if (coverFile.isNotBlank()) {
                    "https://uploads.mangadex.org/covers/$id/$coverFile.512.jpg"
                } else {
                    ""
                }
                val badge = when (origLang) {
                    "ko" -> "Manhwa"
                    "zh", "zh-hk" -> "Manhua"
                    else -> MangaHookParser.inferFormatBadge(title, desc)
                }

                add(
                    MangaSummary(
                        id = "$MANGADEX_PREFIX$id",
                        title = title,
                        imageUrl = coverUrl,
                        latestChapter = lastCh,
                        views = origLang.uppercase(),
                        description = desc,
                        badgeLabel = badge
                    )
                )
            }
        }

        val totalPages = ((total + limit - 1) / limit).coerceAtLeast(1)
        return MangaListResult(
            items = items,
            metaData = MangaMetaData(totalStories = total, totalPages = totalPages),
            page = page,
            sourceLabel = "mangahook-api (Mirror)"
        )
    }

    private fun fetchMangaDexDetail(rawId: String): MangaDetail {
        val langCode = preferredLanguageCode()
        val mangaJson = JSONObject(
            executeGet("https://api.mangadex.org/manga/$rawId?includes[]=cover_art&includes[]=author")
        ).getJSONObject("data")
        val attrs = mangaJson.getJSONObject("attributes")
        val title = pickLocalizedJsonText(attrs.optJSONObject("title"), langCode).ifBlank { "Untitled" }
        val description = pickLocalizedJsonText(attrs.optJSONObject("description"), langCode)
        val status = attrs.optString("status").replaceFirstChar { it.uppercase() }.ifBlank { "Ongoing" }

        val genres = buildList {
            val tags = attrs.optJSONArray("tags") ?: JSONArray()
            for (i in 0 until tags.length()) {
                val tagName = tags.optJSONObject(i)
                    ?.optJSONObject("attributes")
                    ?.optJSONObject("name")
                    ?.optString("en")
                    .orEmpty()
                if (tagName.isNotBlank()) add(tagName)
            }
        }

        var coverFile = ""
        var author = ""
        val rels = mangaJson.optJSONArray("relationships") ?: JSONArray()
        for (i in 0 until rels.length()) {
            val rel = rels.optJSONObject(i) ?: continue
            when (rel.optString("type")) {
                "cover_art" -> coverFile = rel.optJSONObject("attributes")?.optString("fileName").orEmpty()
                "author" -> if (author.isBlank()) {
                    author = rel.optJSONObject("attributes")?.optString("name").orEmpty()
                }
            }
        }
        val coverUrl = if (coverFile.isNotBlank()) "https://uploads.mangadex.org/covers/$rawId/$coverFile.512.jpg" else ""

        val feedUrl = buildString {
            append("https://api.mangadex.org/manga/").append(rawId)
            append("/feed?limit=100")
            if (langCode != "en") {
                append("&translatedLanguage[]=").append(langCode)
            }
            append("&translatedLanguage[]=en&order[chapter]=desc&contentRating[]=safe&contentRating[]=suggestive")
        }
        val feedJson = JSONObject(executeGet(feedUrl))
        val chData = feedJson.optJSONArray("data") ?: JSONArray()
        val chapters = buildList {
            for (i in 0 until chData.length()) {
                val chObj = chData.optJSONObject(i) ?: continue
                val chId = chObj.optString("id")
                val chAttrs = chObj.optJSONObject("attributes") ?: continue
                val chNum = chAttrs.optString("chapter").takeIf { it.isNotBlank() }
                val chTitle = chAttrs.optString("title").takeIf { it.isNotBlank() }
                val external = chAttrs.optString("externalUrl")
                if (external.isNotBlank() && chAttrs.optInt("pages", 0) == 0) continue
                val displayName = buildString {
                    if (chNum != null) append("Chapter $chNum") else append("Chapter")
                    if (chTitle != null) append(" · $chTitle")
                }
                add(
                    MangaChapterSummary(
                        id = "$MANGADEX_CHAPTER_PREFIX$chId",
                        name = displayName,
                        uploadedAt = chAttrs.optString("publishAt").take(10)
                    )
                )
            }
        }

        return MangaDetail(
            id = "$MANGADEX_PREFIX$rawId",
            title = title,
            imageUrl = coverUrl,
            author = author.ifBlank { "Unknown" },
            status = status,
            genres = genres,
            description = description,
            chapters = chapters
        )
    }

    private fun fetchMangaDexChapterPages(mangaId: String, rawChapterId: String): MangaChapterPages {
        val root = JSONObject(executeGet("https://api.mangadex.org/at-home/server/$rawChapterId"))
        val baseUrl = root.getString("baseUrl")
        val chapterObj = root.getJSONObject("chapter")
        val hash = chapterObj.getString("hash")
        val dataArr = chapterObj.optJSONArray("dataSaver")?.takeIf { it.length() > 0 }
            ?: chapterObj.getJSONArray("data")
        val folder = if (chapterObj.has("dataSaver") && chapterObj.getJSONArray("dataSaver").length() > 0) "data-saver" else "data"

        val urls = buildList {
            for (i in 0 until dataArr.length()) {
                val file = dataArr.optString(i)
                if (file.isNotBlank()) add("$baseUrl/$folder/$hash/$file")
            }
        }
        return MangaChapterPages(
            mangaId = mangaId,
            chapterId = "$MANGADEX_CHAPTER_PREFIX$rawChapterId",
            title = "",
            chapterTitle = "",
            imageUrls = urls
        )
    }

    companion object {
        const val DEFAULT_MANGAHOOK_URL = "https://mangahook-api.vercel.app"
        private const val PREFS_NAME = "beyond_manga_prefs"
        private const val KEY_BASE_URL = "mangahook_base_url"
        private const val KEY_READING_MODE = "manga_reading_mode"
        private const val MANGADEX_PREFIX = "mdex:"
        private const val MANGADEX_CHAPTER_PREFIX = "mdexch:"

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        fun normalizeBaseUrl(raw: String): String {
            var clean = raw.trim().trimEnd('/')
            if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
                clean = "https://$clean"
            }
            return clean
        }

        fun resolveImageReferer(url: String): String? {
            val lower = url.lowercase()
            return when {
                "mangadex.org" in lower -> null
                "mangakakalot" in lower || "manganato" in lower || "2xstorage" in lower || "mkklcdn" in lower || "mangatwn" in lower ->
                    "https://mangakakalot.com/"
                else -> "https://mangahook-api.vercel.app/"
            }
        }

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

        private fun hostLabel(baseUrl: String): String {
            return baseUrl.removePrefix("https://").removePrefix("http://").substringBefore("/")
        }
    }
}
