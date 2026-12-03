package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.data.manga.MangaChapterPages
import com.example.data.manga.MangaChapterSummary
import com.example.data.manga.MangaDetail
import com.example.data.manga.MangaHookParser
import com.example.data.manga.MangaReadingMode
import com.example.data.manga.MangaSummary
import com.example.ui.anime.AnimeMangaScreen
import com.example.ui.anime.MangaChapterReaderOverlay
import com.example.ui.anime.MangaDetailOverlay
import com.example.ui.anime.MangaUiState
import com.example.ui.profile.ProfileScreen
import com.example.ui.theme.BeyondSpoiledTheme
import com.example.prefs.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MangaAndAuthUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `MangaHookParser parses mangahook-api list, detail, and chapter pages`() {
        val listJson = """
            {
              "mangaList": [
                {
                  "id": "1manga-oa952283",
                  "image": "//ww6.mangakakalot.tv/mangaimage/manga-oa952283.jpg",
                  "title": "Solo Leveling",
                  "chapter": "chapter-200",
                  "view": "105.8M",
                  "description": "A popular manhwa dungeon action series."
                }
              ],
              "metaData": {
                "totalStories": 20,
                "totalPages": 100,
                "type": [{"id": "newest", "type": "Newest"}],
                "state": [{"id": "Completed", "type": "Completed"}],
                "category": [{"id": "Manhwa", "type": "Manhwa"}]
              }
            }
        """.trimIndent()

        val listResult = MangaHookParser.parseMangaListResponse(listJson, requestedPage = 1)
        assertEquals(1, listResult.items.size)
        val first = listResult.items.first()
        assertEquals("1manga-oa952283", first.id)
        assertEquals("https://ww6.mangakakalot.tv/mangaimage/manga-oa952283.jpg", first.imageUrl)
        assertEquals("Manhwa", first.badgeLabel)
        assertEquals(100, listResult.metaData.totalPages)
        assertEquals("Manhwa", listResult.metaData.categories.first().label)

        val detailJson = """
            {
              "id": "1manga-oa952283",
              "title": "Solo Leveling",
              "author": "Chu-Gong",
              "genres": ["Action", "Manhwa", "Fantasy"],
              "status": "Completed",
              "description": "E-rank hunter Jinwoo awakens.",
              "imageUrl": "https://cdn.example.org/cover.jpg",
              "chapterList": [
                {"id": "chapter-200", "name": "Chapter 200", "createdAt": "2024-01-01"},
                {"chapterId": "chapter-199", "chapterTitle": "Chapter 199", "uploadDate": "2023-12-25"}
              ]
            }
        """.trimIndent()
        val detail = MangaHookParser.parseMangaDetailResponse(detailJson, "1manga-oa952283")
        assertEquals("Chu-Gong", detail.author)
        assertEquals(2, detail.chapters.size)
        assertEquals("chapter-199", detail.chapters[1].id)

        val chapterJson = """
            {
              "title": "Solo Leveling",
              "chapter": "Chapter 200",
              "imageUrls": [
                "https://cdn.example.org/1.jpg",
                {"image_url": "https://cdn.example.org/2.jpg"}
              ]
            }
        """.trimIndent()
        val pages = MangaHookParser.parseChapterPagesResponse(chapterJson, "1manga-oa952283", "chapter-200")
        assertEquals(2, pages.imageUrls.size)
        assertTrue(pages.imageUrls[1].endsWith("/2.jpg"))
    }

    @Test
    fun `ProfileScreen renders Google Sign-In button with Google logo`() {
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                ProfileScreen(
                    currentUser = null,
                    isSigningIn = false,
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("sign_in_with_google_button").assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_logo", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `AnimeMangaScreen uses Manga tab label instead of Manga Reader`() {
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                AnimeMangaScreen(
                    animeList = emptyList(),
                    onMediaClick = {}
                )
            }
        }
        composeRule.onNodeWithTag("manga_tab").assertIsDisplayed()
        composeRule.onNodeWithText("Manga").assertIsDisplayed()
        composeRule.onNodeWithText("Manga Reader").assertDoesNotExist()

        composeRule.onNodeWithTag("manga_tab").performClick()
        composeRule.onNodeWithTag("manga_catalog_section").assertIsDisplayed()
        composeRule.onNodeWithText("Manga • Comics • Manhwa").assertIsDisplayed()
    }

    @Test
    fun `MangaDetailOverlay and MangaChapterReaderOverlay render chapters and pages`() {
        var clickedChapter: MangaChapterSummary? = null
        val summary = MangaSummary(
            id = "manga-1",
            title = "Attack On Titan",
            imageUrl = "",
            latestChapter = "Chapter 139",
            views = "105M",
            description = "Fight for survival.",
            badgeLabel = "Manga"
        )
        val chapters = listOf(
            MangaChapterSummary(id = "chapter-139", name = "Chapter 139"),
            MangaChapterSummary(id = "chapter-138", name = "Chapter 138")
        )
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                MangaDetailOverlay(
                    summary = summary,
                    detailState = MangaUiState.Success(
                        MangaDetail(
                            id = "manga-1",
                            title = "Attack On Titan",
                            imageUrl = "",
                            author = "Isayama Hajime",
                            status = "Completed",
                            genres = listOf("Action", "Drama"),
                            description = "Fight for survival.",
                            chapters = chapters
                        )
                    ),
                    lastReadChapterId = null,
                    onBack = {},
                    onRetry = {},
                    onChapterClick = { clickedChapter = it }
                )
            }
        }

        composeRule.onNodeWithTag("manga_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("manga_detail_list")
            .performScrollToNode(hasTestTag("manga_chapter_chapter-139"))
        composeRule.onNodeWithTag("manga_chapter_chapter-139").performClick()
        assertEquals("chapter-139", clickedChapter?.id)
    }

    @Test
    fun `MangaChapterReaderOverlay displays reader HUD and switches reading mode`() {
        var mode = MangaReadingMode.VERTICAL_WEBTOON
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                MangaChapterReaderOverlay(
                    readerState = MangaUiState.Success(
                        MangaChapterPages(
                            mangaId = "manga-1",
                            chapterId = "chapter-139",
                            title = "Attack On Titan",
                            chapterTitle = "Chapter 139",
                            imageUrls = listOf("https://cdn.example.org/p1.jpg")
                        )
                    ),
                    chapters = listOf(MangaChapterSummary("chapter-139", "Chapter 139")),
                    activeChapterId = "chapter-139",
                    readingMode = mode,
                    onCycleReadingMode = { mode = MangaReadingMode.RTL_MANGA },
                    onAdjacentChapter = {},
                    onRetry = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("manga_reader_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("manga_reader_vertical_list").assertIsDisplayed()
        composeRule.onNodeWithTag("manga_reader_mode_button").performClick()
        assertEquals(MangaReadingMode.RTL_MANGA, mode)
    }
}
