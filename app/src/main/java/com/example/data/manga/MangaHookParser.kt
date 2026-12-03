package com.example.data.manga

import org.json.JSONArray
import org.json.JSONObject

object MangaHookParser {

    fun parseMangaListResponse(jsonString: String, requestedPage: Int, sourceLabel: String = "mangahook-api"): MangaListResult {
        val root = JSONObject(jsonString)
        val rawList = root.optJSONArray("mangaList")
            ?: root.optJSONArray("results")
            ?: root.optJSONArray("data")
            ?: JSONArray()

        val items = buildList {
            for (i in 0 until rawList.length()) {
                val obj = rawList.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { obj.optString("slug") }.trim()
                val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
                if (id.isBlank() || title.isBlank()) continue

                val imageUrl = normalizeImageUrl(
                    obj.optString("image").ifBlank { obj.optString("imageUrl") }
                )
                val chapter = obj.optString("chapter").ifBlank { obj.optString("latestChapter") }.trim()
                val view = obj.optString("view").ifBlank { obj.optString("views") }.trim()
                val description = obj.optString("description").ifBlank { obj.optString("summary") }.trim()
                val badge = inferFormatBadge(title = title, genresOrDesc = description)

                add(
                    MangaSummary(
                        id = id,
                        title = title,
                        imageUrl = imageUrl,
                        latestChapter = chapter,
                        views = view,
                        description = description,
                        badgeLabel = badge
                    )
                )
            }
        }

        val metaObj = root.optJSONObject("metaData")
        val metaData = if (metaObj != null) {
            MangaMetaData(
                totalStories = metaObj.optInt("totalStories", items.size),
                totalPages = metaObj.optInt("totalPages", 1).coerceAtLeast(1),
                types = parseFilterOptions(metaObj.optJSONArray("type")),
                states = parseFilterOptions(metaObj.optJSONArray("state")),
                categories = parseFilterOptions(metaObj.optJSONArray("category"))
            )
        } else {
            MangaMetaData(totalStories = items.size, totalPages = 1)
        }

        return MangaListResult(
            items = items,
            metaData = metaData,
            page = requestedPage,
            sourceLabel = sourceLabel
        )
    }

    fun parseMangaDetailResponse(jsonString: String, fallbackId: String): MangaDetail {
        val root = JSONObject(jsonString)
        val id = root.optString("id").ifBlank { fallbackId }.trim()
        val title = root.optString("title").ifBlank { root.optString("name") }.trim().ifBlank { "Untitled" }
        val imageUrl = normalizeImageUrl(
            root.optString("imageUrl").ifBlank { root.optString("image") }
        )

        val author = when {
            root.optString("author").isNotBlank() -> root.optString("author").trim()
            root.optJSONArray("authors") != null -> jsonArrayToStrings(root.optJSONArray("authors")).joinToString(", ")
            else -> ""
        }.ifBlank { "Unknown" }

        val status = root.optString("status").trim().ifBlank { "Ongoing" }
        val views = root.optString("view").ifBlank { root.optString("views") }.trim()
        val updated = root.optString("updated").ifBlank { root.optString("lastUpdated") }.trim()
        val description = root.optString("description").ifBlank { root.optString("summary") }.trim()

        val altNames = jsonArrayToStrings(root.optJSONArray("altNames"))
        val genres = jsonArrayToStrings(root.optJSONArray("genres"))

        val chaptersRaw = root.optJSONArray("chapterList")
            ?: root.optJSONArray("chapters")
            ?: JSONArray()
        val chapters = parseChapterList(chaptersRaw)

        return MangaDetail(
            id = id,
            title = title,
            altNames = altNames,
            imageUrl = imageUrl,
            author = author,
            status = status,
            genres = genres,
            views = views,
            updated = updated,
            description = description,
            chapters = chapters
        )
    }

    fun parseChapterPagesResponse(
        jsonString: String,
        mangaId: String,
        chapterId: String
    ): MangaChapterPages {
        val root = JSONObject(jsonString)
        val title = root.optString("title").trim()
        val chapterTitle = root.optString("chapter")
            .ifBlank { root.optString("chapterTitle") }
            .ifBlank { root.optString("currentChapter") }
            .ifBlank { chapterId.replace('-', ' ').replaceFirstChar { it.uppercase() } }
            .trim()

        val imageUrls = buildList {
            val urlsArr = root.optJSONArray("imageUrls")
            if (urlsArr != null) {
                for (i in 0 until urlsArr.length()) {
                    val item = urlsArr.opt(i)
                    val url = when (item) {
                        is String -> item
                        is JSONObject -> item.optString("image_url")
                            .ifBlank { item.optString("image") }
                            .ifBlank { item.optString("url") }
                            .ifBlank { item.optString("src") }
                        else -> ""
                    }
                    val normalized = normalizeImageUrl(url)
                    if (normalized.isNotBlank()) add(normalized)
                }
            }
            if (isEmpty()) {
                val imagesArr = root.optJSONArray("images")
                if (imagesArr != null) {
                    for (i in 0 until imagesArr.length()) {
                        val item = imagesArr.opt(i)
                        val url = when (item) {
                            is String -> item
                            is JSONObject -> item.optString("image")
                                .ifBlank { item.optString("image_url") }
                                .ifBlank { item.optString("url") }
                                .ifBlank { item.optString("src") }
                            else -> ""
                        }
                        val normalized = normalizeImageUrl(url)
                        if (normalized.isNotBlank()) add(normalized)
                    }
                }
            }
        }.distinct()

        val chapterIdsArr = root.optJSONArray("chapterListIds") ?: root.optJSONArray("chapterList")
        val chapterListIds = if (chapterIdsArr != null) parseChapterList(chapterIdsArr) else emptyList()

        return MangaChapterPages(
            mangaId = mangaId,
            chapterId = chapterId,
            title = title,
            chapterTitle = chapterTitle,
            imageUrls = imageUrls,
            chapterListIds = chapterListIds
        )
    }

    private fun parseChapterList(arr: JSONArray): List<MangaChapterSummary> {
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                    .ifBlank { obj.optString("chapterId") }
                    .ifBlank { obj.optString("path").substringAfterLast('/') }
                    .trim()
                val name = obj.optString("name")
                    .ifBlank { obj.optString("chapterTitle") }
                    .ifBlank { obj.optString("title") }
                    .ifBlank { id }
                    .trim()
                if (id.isBlank()) continue
                add(
                    MangaChapterSummary(
                        id = id,
                        name = name,
                        views = obj.optString("view").ifBlank { obj.optString("views") }.trim(),
                        uploadedAt = obj.optString("createdAt")
                            .ifBlank { obj.optString("uploadDate") }
                            .ifBlank { obj.optString("updated") }
                            .trim()
                    )
                )
            }
        }
    }

    private fun parseFilterOptions(arr: JSONArray?): List<MangaFilterOption> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val label = obj.optString("type").ifBlank { obj.optString("name") }.trim()
                if (id.isNotBlank() && label.isNotBlank()) {
                    add(MangaFilterOption(id = id, label = label))
                }
            }
        }
    }

    private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.opt(i)
                val text = when (v) {
                    is String -> v
                    is JSONObject -> v.optString("name").ifBlank { v.optString("type") }.ifBlank { v.optString("title") }
                    else -> ""
                }.trim()
                if (text.isNotBlank()) add(text)
            }
        }
    }

    fun normalizeImageUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") -> trimmed.replaceFirst("http://", "https://")
            else -> trimmed
        }
    }

    fun inferFormatBadge(title: String, genresOrDesc: String): String {
        val combined = "$title $genresOrDesc".lowercase()
        return when {
            "manhwa" in combined || "webtoon" in combined || "solo leveling" in combined || "tower of god" in combined -> "Manhwa"
            "manhua" in combined -> "Manhua"
            "comic" in combined || "batman" in combined || "spider-man" in combined || "marvel" in combined || "dc" in combined -> "Comic"
            else -> "Manga"
        }
    }
}
