package com.example.ui.anime

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.ui.home.RealMoviePosterCard
import com.example.ui.theme.BlackBackground
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class AnimeShelf(
    val id: String,
    val title: String,
    val items: List<MediaItem>
)

@Composable
fun AnimeMangaScreen(
    animeList: List<MediaItem>,
    onMediaClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var readingMode by remember { mutableStateOf("Vertical Webtoon") }

    val shelves = remember(animeList) { buildAnimeShelves(animeList) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BlackBackground)
            .statusBarsPadding()
            .testTag("anime_screen")
    ) {
        Text(
            text = "Anime & Manga",
            color = TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 10.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceCard)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Anime Catalog", "Manga Reader").forEachIndexed { idx, label ->
                val isSelected = selectedTab == idx
                val scale by animateFloatAsState(if (isSelected) 1.02f else 1f, label = "anime_tab")
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isSelected) Color.White else Color.Transparent)
                        .clickable { selectedTab = idx }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color.Black else TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (selectedTab == 0) {
            if (shelves.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No Anime Catalogs Loaded",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Enable an Anime Beyond add-on (such as Anime Kitsu) in Add-ons to browse real anime catalogs.",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("anime_shelves_list"),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(shelves, key = { it.id }) { shelf ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = shelf.title,
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1E1E24))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "${shelf.items.size}",
                                        color = Color(0xFFA1A1AA),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.testTag("anime_shelf_${shelf.id}")
                            ) {
                                items(shelf.items, key = { "${shelf.id}_${it.id}" }) { anime ->
                                    RealMoviePosterCard(
                                        item = anime,
                                        onClick = { onMediaClick(anime) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceCard)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Reading Mode: $readingMode",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Button(
                        onClick = {
                            readingMode = if (readingMode == "Vertical Webtoon") "RTL Manga" else "Vertical Webtoon"
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Toggle Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "MANGAYOMI EXTENSION SOURCES",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                listOf(
                    "MangaDex" to "14,500+ series · English, Spanish, French",
                    "Webtoons Official" to "Original vertical scroll releases",
                    "MangaLife" to "High-quality official scans"
                ).forEach { (source, desc) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceCard)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(text = source, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(text = desc, color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun buildAnimeShelves(animeList: List<MediaItem>): List<AnimeShelf> {
    val distinct = animeList.distinctBy { it.id }
    if (distinct.isEmpty()) return emptyList()

    val shelves = mutableListOf<AnimeShelf>()

    val popular = distinct.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }.take(20)
    shelves += AnimeShelf("popular", "Popular Anime", popular)

    val dramaDark = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf(
            "attack on titan", "shingeki", "death note", "drama", "dark",
            "fantasy", "tragedy", "psychological", "berserk", "vinland", "demon slayer", "tokyo ghoul"
        ).any { txt.contains(it) }
    }
    if (dramaDark.isNotEmpty()) {
        shelves += AnimeShelf("drama_dark_fantasy", "Drama & Dark Fantasy", dramaDark.take(20))
    }

    val action = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf("action", "shonen", "shounen", "battle", "martial", "jujutsu", "naruto", "bleach", "one piece", "hero")
            .any { txt.contains(it) }
    }
    if (action.isNotEmpty()) {
        shelves += AnimeShelf("action", "Action", action.take(20))
    }

    val scifi = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf("sci-fi", "scifi", "mecha", "cyber", "space", "steins", "psycho-pass", "evangelion")
            .any { txt.contains(it) }
    }
    if (scifi.isNotEmpty()) {
        shelves += AnimeShelf("scifi", "Sci-Fi", scifi.take(20))
    }

    val adventure = distinct.filter { item ->
        val txt = "${item.title} ${item.category} ${item.overview}".lowercase()
        listOf("adventure", "isekai", "magic", "journey", "hunter", "frieren", "fullmetal")
            .any { txt.contains(it) }
    }
    if (adventure.isNotEmpty()) {
        shelves += AnimeShelf("adventure", "Adventure", adventure.take(20))
    }

    val animeMovies = distinct.filter { item ->
        item.type == MediaType.MOVIE ||
            item.category.contains("movie", ignoreCase = true) ||
            item.title.contains("movie", ignoreCase = true)
    }
    if (animeMovies.isNotEmpty()) {
        shelves += AnimeShelf("movies", "Anime Movies", animeMovies.take(20))
    }

    return shelves
}
