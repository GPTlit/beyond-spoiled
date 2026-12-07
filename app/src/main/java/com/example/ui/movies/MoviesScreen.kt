package com.example.ui.movies

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.stremio.model.AddonCatalogFeed
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.LocalAppStrings
import com.example.ui.components.BeyondInfinityLoader
import com.example.ui.home.RealMoviePosterCard

private data class MovieShelf(
    val id: String,
    val title: String,
    val items: List<MediaItem>
)

@Composable
fun MoviesScreen(
    movies: List<MediaItem>,
    onMovieClick: (MediaItem) -> Unit,
    onGenreSelected: ((String) -> Unit)? = null,
    continueWatching: List<MediaItem> = emptyList(),
    addonFeeds: List<AddonCatalogFeed> = emptyList(),
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (movies.isEmpty()) {
            onGenreSelected?.invoke("All Movies")
        }
    }

    val strings = LocalAppStrings.current
    val shelves = remember(movies, continueWatching, addonFeeds, strings) {
        buildMovieShelves(movies, continueWatching, addonFeeds, strings)
    }
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val sidePadding = if (runtimeConfig.isAndroidTv) 28.dp else 16.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("movies_screen")
    ) {
        Text(
            text = strings.navMovies,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = sidePadding, top = 12.dp, bottom = 10.dp)
        )

        if (shelves.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                BeyondInfinityLoader(subtitle = strings.loadingMovies)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("movies_shelves_list"),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(
                    items = shelves,
                    key = { it.id },
                    contentType = { "movie_shelf" }
                ) { shelf ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = shelf.title,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${shelf.items.size}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("movies_shelf_${shelf.id}")
                        ) {
                            items(
                                items = shelf.items,
                                key = { "${shelf.id}_${it.id}" },
                                contentType = { "movie_poster" }
                            ) { movie ->
                                RealMoviePosterCard(
                                    item = movie,
                                    onClick = { onMovieClick(movie) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildMovieShelves(
    movies: List<MediaItem>,
    continueWatching: List<MediaItem>,
    addonFeeds: List<AddonCatalogFeed>,
    strings: com.example.prefs.AppStrings
): List<MovieShelf> {
    val allMovies = (movies + addonFeeds.filter { it.type.equals("movie", ignoreCase = true) }.flatMap { it.items })
        .filter { it.type == MediaType.MOVIE || it.type != MediaType.ANIME }
        .distinctBy { it.id }

    if (allMovies.isEmpty() && continueWatching.isEmpty()) return emptyList()

    val result = mutableListOf<MovieShelf>()

    val continueMovies = continueWatching.filter { it.type == MediaType.MOVIE }
    if (continueMovies.isNotEmpty()) {
        result += MovieShelf("continue_watching", strings.continueWatchingTitle, continueMovies)
    }

    if (allMovies.isNotEmpty()) {
        val popular = allMovies.sortedByDescending {
            it.rating.toDoubleOrNull() ?: 0.0
        }.take(20)
        result += MovieShelf("popular", strings.popularMovies, popular)

        val newReleases = allMovies.sortedByDescending {
            it.year.take(4).toIntOrNull() ?: 0
        }.take(20)
        if (newReleases.isNotEmpty()) {
            result += MovieShelf("new_releases", strings.newReleases, newReleases)
        }

        val genreSpecs = listOf(
            "scifi" to (strings.genreSciFi to listOf("sci-fi", "science", "scifi", "space", "future", "cyber", "dune", "alien", "interstellar")),
            "action" to (strings.genreAction to listOf("action", "adventure", "superhero", "mission", "wick", "gladiator", "war", "fight")),
            "thriller" to (strings.genreThriller to listOf("thriller", "mystery", "crime", "suspense", "noir", "detective")),
            "drama" to (strings.genreDrama to listOf("drama", "biography", "history", "romance")),
            "comedy" to (strings.genreComedy to listOf("comedy", "family", "animation", "funny"))
        )

        genreSpecs.forEach { (id, spec) ->
            val (label, keywords) = spec
            val matched = allMovies.filter { item ->
                val text = "${item.category} ${item.overview} ${item.title}".lowercase()
                keywords.any { kw -> text.contains(kw) }
            }
            if (matched.isNotEmpty()) {
                result += MovieShelf(id, label, matched.take(20))
            }
        }
    }

    addonFeeds.filter { it.type.equals("movie", ignoreCase = true) && it.items.isNotEmpty() }.forEach { feed ->
        val locName = strings.localizedCatalogTitle(feed.catalogName)
        if (result.none { it.title.equals(locName, ignoreCase = true) }) {
            result += MovieShelf("feed_${feed.addonId}_${feed.catalogId}", locName, feed.items)
        }
    }

    return result
}
