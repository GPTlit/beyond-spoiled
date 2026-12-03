package com.example.data.manga

enum class MangaReadingMode(val label: String) {
    VERTICAL_WEBTOON("Vertical Webtoon"),
    RTL_MANGA("RTL Manga"),
    LTR_COMIC("LTR Comic")
}

data class MangaFilterOption(
    val id: String,
    val label: String
)

data class MangaMetaData(
    val totalStories: Int = 0,
    val totalPages: Int = 1,
    val types: List<MangaFilterOption> = emptyList(),
    val states: List<MangaFilterOption> = emptyList(),
    val categories: List<MangaFilterOption> = emptyList()
)

data class MangaSummary(
    val id: String,
    val title: String,
    val imageUrl: String,
    val latestChapter: String,
    val views: String,
    val description: String,
    val badgeLabel: String = "Manga"
)

data class MangaListResult(
    val items: List<MangaSummary>,
    val metaData: MangaMetaData,
    val page: Int,
    val sourceLabel: String
)

data class MangaChapterSummary(
    val id: String,
    val name: String,
    val views: String = "",
    val uploadedAt: String = ""
)

data class MangaDetail(
    val id: String,
    val title: String,
    val altNames: List<String> = emptyList(),
    val imageUrl: String,
    val author: String,
    val status: String,
    val genres: List<String>,
    val views: String = "",
    val updated: String = "",
    val description: String,
    val chapters: List<MangaChapterSummary>
)

data class MangaChapterPages(
    val mangaId: String,
    val chapterId: String,
    val title: String,
    val chapterTitle: String,
    val imageUrls: List<String>,
    val chapterListIds: List<MangaChapterSummary> = emptyList()
)
