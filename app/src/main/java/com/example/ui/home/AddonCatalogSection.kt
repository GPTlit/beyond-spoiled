package com.example.ui.home

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.MediaItem
import com.example.data.stremio.model.AddonCatalogFeed
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.ui.tv.tvFocusable

@Composable
fun HeroSpotlightBanner(
    item: MediaItem?,
    onPlayClick: (MediaItem) -> Unit,
    onDetailsClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (item == null) return
    val strings = com.example.prefs.LocalAppStrings.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val horizontalPad = if (runtimeConfig.isAndroidTv) 28.dp else 16.dp
    val bannerHeight = if (runtimeConfig.isAndroidTv) 340.dp else 300.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(bannerHeight)
            .padding(horizontal = horizontalPad, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF141416))
            .tvFocusable(shape = RoundedCornerShape(18.dp), focusBorderColor = Color.White, focusScale = 1.01f)
            .clickable { onDetailsClick(item) }
            .testTag("hero_spotlight_banner")
    ) {
        // High-res Backdrop / Poster (sized adaptively for tier & thermal headroom)
        val imageUrl = item.landscapeUrl ?: item.posterUrl
        if (imageUrl != null) {
            val ctx = LocalContext.current
            val req = remember(
                imageUrl,
                runtimeConfig.heroDecodeWidth,
                runtimeConfig.heroDecodeHeight,
                runtimeConfig.useRgb565Images,
                runtimeConfig.imageCrossfadeMs
            ) {
                ImageRequest.Builder(ctx)
                    .data(imageUrl)
                    .size(runtimeConfig.heroDecodeWidth, runtimeConfig.heroDecodeHeight)
                    .bitmapConfig(if (runtimeConfig.useRgb565Images) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                    .allowHardware(!runtimeConfig.useRgb565Images)
                    .crossfade(runtimeConfig.imageCrossfadeMs)
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Gradient dark overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x33000000),
                            Color(0x99000000),
                            Color(0xF00D0D11)
                        )
                    )
                )
        )

        // Content
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
        ) {
            // Provider Badge
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC242429))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = item.provider.uppercase(),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                if (item.rating.isNotEmpty() && item.rating != "0.0") {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = Color(0xFFFFD60A),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = item.rating,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${item.year} · ${item.category}",
                    color = Color(0xFFD1D1D6),
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.title,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (item.overview.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.overview,
                    color = Color(0xFFB0B0B8),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onPlayClick(item) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .tvFocusable(shape = RoundedCornerShape(8.dp), focusBorderColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.watchNow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                Button(
                    onClick = { onDetailsClick(item) },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xCC222228),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .height(38.dp)
                        .tvFocusable(shape = RoundedCornerShape(8.dp), focusBorderColor = Color.White)
                ) {
                    Text(strings.detailsLabel, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun AddonCatalogSection(
    feed: AddonCatalogFeed,
    onItemClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (feed.items.isEmpty()) return
    val strings = com.example.prefs.LocalAppStrings.current

    Column(modifier = modifier.fillMaxWidth()) {
        // Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.localizedCatalogTitle(feed.catalogName),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = String.format(strings.titlesCountFormat, feed.items.size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Horizontal Carousel of Real Posters
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("catalog_carousel_${feed.catalogId}")
        ) {
            items(
                items = feed.items,
                key = { it.id },
                contentType = { "movie_poster" }
            ) { item ->
                RealMoviePosterCard(
                    item = item,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}

@Composable
fun RealMoviePosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val cardWidth = if (runtimeConfig.isAndroidTv) 136.dp else 116.dp
    val cardHeight = if (runtimeConfig.isAndroidTv) 202.dp else 172.dp

    Column(
        modifier = modifier
            .width(cardWidth)
            .tvFocusable(shape = RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag("movie_card_${item.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            // Real Poster Image (downsampled to exact tier-appropriate dimensions)
            if (item.posterUrl != null) {
                val ctx = LocalContext.current
                val req = remember(
                    item.posterUrl,
                    runtimeConfig.posterDecodeWidth,
                    runtimeConfig.posterDecodeHeight,
                    runtimeConfig.useRgb565Images,
                    runtimeConfig.imageCrossfadeMs
                ) {
                    ImageRequest.Builder(ctx)
                        .data(item.posterUrl)
                        .size(runtimeConfig.posterDecodeWidth, runtimeConfig.posterDecodeHeight)
                        .bitmapConfig(if (runtimeConfig.useRgb565Images) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                        .allowHardware(!runtimeConfig.useRgb565Images)
                        .crossfade(runtimeConfig.imageCrossfadeMs)
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Top Rating Badge
            if (item.rating.isNotEmpty() && item.rating != "0.0") {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xDD000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFD60A),
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = item.rating,
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Bottom gradient overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xDD000000))
                        )
                    )
            )

            // Year and type badge
            if (item.year.isNotEmpty()) {
                Text(
                    text = item.year,
                    color = Color(0xFFE5E7EB),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 6.dp, bottom = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Title below poster for readability
        Text(
            text = item.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = item.category.ifEmpty { item.provider },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
