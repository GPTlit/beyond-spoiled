package com.example.ui.home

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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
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
import android.graphics.Bitmap
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.MediaItem
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.LocalAppStrings
import com.example.ui.theme.ProgressPlayed
import com.example.ui.theme.ProgressRemaining
import com.example.ui.tv.tvFocusable

@Composable
fun ContinueWatchingSection(
    items: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    onOverflowClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val strings = LocalAppStrings.current

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = strings.continueWatchingTitle,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("heading_continue_watching")
        )

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("carousel_continue_watching")
        ) {
            items(
                items = items,
                key = { it.id },
                contentType = { "continue_watching_card" }
            ) { item ->
                ContinueWatchingCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onOverflowClick = { onOverflowClick(item) }
                )
            }
        }
    }
}

@Composable
fun ContinueWatchingCard(
    item: MediaItem,
    onClick: () -> Unit,
    onOverflowClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val cardW = if (runtimeConfig.isAndroidTv) 264.dp else 234.dp
    val cardH = if (runtimeConfig.isAndroidTv) 168.dp else 152.dp

    Box(
        modifier = modifier
            .width(cardW)
            .height(cardH)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF161922))
            .tvFocusable(shape = RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .testTag("card_continue_${item.id}")
    ) {
        val artwork = item.landscapeUrl ?: item.posterUrl
        if (!artwork.isNullOrBlank()) {
            val ctx = LocalContext.current
            val req = remember(
                artwork,
                runtimeConfig.continueCardWidth,
                runtimeConfig.continueCardHeight,
                runtimeConfig.useRgb565Images,
                runtimeConfig.imageCrossfadeMs
            ) {
                ImageRequest.Builder(ctx)
                    .data(artwork)
                    .size(runtimeConfig.continueCardWidth, runtimeConfig.continueCardHeight)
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xE6000000))
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(5.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(ProgressRemaining)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(item.progressFraction.coerceIn(0.05f, 1f))
                        .height(2.5.dp)
                        .background(ProgressPlayed)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume",
                        tint = Color(0xFFD1D1D6),
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 2.dp)
                    )
                    Text(
                        text = item.episodeInfo ?: "Resume",
                        color = Color(0xFFD1D1D6),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clickable { onOverflowClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Options",
                        tint = Color(0xFFD1D1D6),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
