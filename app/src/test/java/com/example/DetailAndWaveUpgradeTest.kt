package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.manga.MangaSummary
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.prefs.ThemeMode
import com.example.ui.anime.MangaChapterReaderOverlay
import com.example.ui.anime.MangaDetailOverlay
import com.example.ui.anime.MangaUiState
import com.example.ui.components.BeyondWaveLoader
import com.example.ui.details.MediaDetailScreen
import com.example.ui.home.buildDetailMediaShelves
import com.example.ui.theme.BeyondSpoiledTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DetailAndWaveUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `BeyondWaveLoader renders with custom white tint`() {
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.LIGHT) {
                BeyondWaveLoader(
                    tint = Color.White,
                    subtitle = "Loading stream…"
                )
            }
        }
        composeRule.onNodeWithTag("beyond_infinity_loader").assertIsDisplayed()
        composeRule.onNodeWithText("beyond").assertIsDisplayed()
        composeRule.onNodeWithText("Loading stream…").assertIsDisplayed()
    }

    @Test
    fun `MangaDetailOverlay and MangaChapterReaderOverlay show BeyondWaveLoader when loading`() {
        val summary = MangaSummary(
            id = "manga-1",
            title = "Solo Leveling",
            imageUrl = "",
            latestChapter = "Chapter 200",
            views = "100M",
            description = "Arise.",
            badgeLabel = "Manhwa"
        )
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                MangaDetailOverlay(
                    summary = summary,
                    detailState = MangaUiState.Loading,
                    lastReadChapterId = null,
                    onBack = {},
                    onRetry = {},
                    onChapterClick = {}
                )
            }
        }
        composeRule.onNodeWithTag("beyond_infinity_loader").assertIsDisplayed()
        composeRule.onNodeWithText("Loading chapters…").assertIsDisplayed()
    }

    @Test
    fun `MangaChapterReaderOverlay shows BeyondWaveLoader when loading chapter pages`() {
        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                MangaChapterReaderOverlay(
                    readerState = MangaUiState.Loading,
                    chapters = emptyList(),
                    activeChapterId = "chapter-1",
                    readingMode = com.example.data.manga.MangaReadingMode.VERTICAL_WEBTOON,
                    onCycleReadingMode = {},
                    onAdjacentChapter = {},
                    onRetry = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("beyond_infinity_loader").assertIsDisplayed()
        composeRule.onNodeWithText("Loading pages…").assertIsDisplayed()
    }

    @Test
    fun `buildDetailMediaShelves creates separate similar, recommended, top-rated, and anime lists`() {
        val selected = MediaItem(
            id = "m_sel",
            title = "Inception",
            type = MediaType.MOVIE,
            category = "Sci-Fi, Thriller",
            year = "2010",
            rating = "8.8",
            overview = "Dreams inside dreams heist."
        )
        val movies = (1..16).map { i ->
            MediaItem(
                id = "m_$i",
                title = "Movie $i",
                type = MediaType.MOVIE,
                category = if (i <= 6) "Sci-Fi" else "Drama",
                year = if (i <= 6) "2012" else "2023",
                rating = String.format(java.util.Locale.US, "%.1f", 6.5 + (i % 5) * 0.6),
                posterUrl = "https://cdn.example.org/$i.jpg"
            )
        } + MediaItem(
            id = "m_top",
            title = "Top Masterpiece",
            type = MediaType.MOVIE,
            category = "Drama",
            year = "1994",
            rating = "9.3",
            posterUrl = "https://cdn.example.org/top.jpg"
        )
        val anime = listOf(
            MediaItem(
                id = "a_1",
                title = "Attack on Titan",
                type = MediaType.ANIME,
                category = "Anime",
                year = "2013",
                rating = "9.1"
            )
        )

        val shelves = buildDetailMediaShelves(
            selected = selected,
            feeds = emptyList(),
            greatMovies = movies,
            animeCatalog = anime,
            continueWatching = emptyList()
        )

        assertTrue(shelves.similarMovies.isNotEmpty())
        assertTrue(shelves.recommendedMovies.isNotEmpty())
        assertTrue(shelves.topRatedMovies.isNotEmpty())
        assertTrue(shelves.anime.isNotEmpty())

        assertFalse(shelves.similarMovies.any { it.id == selected.id })
        assertFalse(shelves.recommendedMovies.any { it.id == selected.id })
        assertEquals("Sci-Fi", shelves.similarMovies.first().category)
        assertFalse(shelves.similarMovies.take(6).map { it.id } == shelves.recommendedMovies.take(6).map { it.id })
        assertEquals("m_top", shelves.topRatedMovies.first().id)
        assertEquals("a_1", shelves.anime.first().id)
    }

    @Test
    fun `MediaDetailScreen displays Similar Movies, Recommended Movies, Top-Rated Movies, and Anime shelves`() {
        var clickedItem: MediaItem? = null
        val selected = MediaItem(
            id = "sel",
            title = "Interstellar",
            type = MediaType.MOVIE,
            category = "Sci-Fi",
            year = "2014",
            rating = "8.7"
        )
        val similar = listOf(MediaItem(id = "sim1", title = "Arrival", type = MediaType.MOVIE, category = "Sci-Fi", year = "2016", rating = "7.9"))
        val recommended = listOf(MediaItem(id = "rec1", title = "The Dark Knight", type = MediaType.MOVIE, category = "Action", year = "2008", rating = "9.0"))
        val topRated = listOf(MediaItem(id = "top1", title = "The Godfather", type = MediaType.MOVIE, category = "Crime", year = "1972", rating = "9.2"))
        val anime = listOf(MediaItem(id = "ani1", title = "Your Name", type = MediaType.ANIME, category = "Anime", year = "2016", rating = "8.4"))

        composeRule.setContent {
            BeyondSpoiledTheme(themeMode = ThemeMode.DARK) {
                MediaDetailScreen(
                    item = selected,
                    similarItems = similar,
                    recommendedItems = recommended,
                    topRatedItems = topRated,
                    animeItems = anime,
                    onBack = {},
                    onPlayClick = { _, _, _ -> },
                    onRecommendedClick = { clickedItem = it }
                )
            }
        }

        composeRule.onNodeWithTag("similar_section_title").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Similar Movies").assertIsDisplayed()

        composeRule.onNodeWithTag("recommended_section_title").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Recommended Movies").assertIsDisplayed()

        composeRule.onNodeWithTag("top_rated_section_title").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Top-Rated Movies").assertIsDisplayed()

        composeRule.onNodeWithTag("anime_section_title").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Anime").assertIsDisplayed()

        composeRule.onNodeWithTag("anime_section_list").performScrollTo()
        composeRule.onNodeWithTag("anime_card_ani1").assertIsDisplayed()
        composeRule.onNodeWithTag("anime_card_ani1").performClick()
        assertEquals("ani1", clickedItem?.id)
    }
}
