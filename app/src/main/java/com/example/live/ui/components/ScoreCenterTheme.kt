package com.example.live.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import java.io.File

object ScoreCenterColors {
    val BgBlack = Color(0xFF000000)
    val CardBg = Color(0xFF141416)
    val CardHeaderBg = Color(0xFF1C1C20)
    val CardBorder = Color(0xFF28282E)
    val Divider = Color(0xFF242429)
    val AccentBlue = Color(0xFFFFFFFF)
    val PillDark = Color(0xFF1C1C20)
    val StatBoxDark = Color(0xFF0D0D0F)
    val GreenPill = Color(0xFF2A2A30)
    val WinGreen = Color(0xFF3A3A42)
    val DrawYellow = Color(0xFF6B6B74)
    val LossRed = Color(0xFF222227)
    val PitchDark = Color(0xFF1A2E1B)
    val PitchLight = Color(0xFF213A22)
    val TextWhite = Color(0xFFFFFFFF)
    val TextMuted = Color(0xFF9E9EA6)
    val TextSubtle = Color(0xFF6E6E77)
    val ZoneUcl = Color(0xFFFFFFFF)
    val ZoneEuropa = Color(0xFFA1A1AA)
    val ZoneConf = Color(0xFF71717A)
    val ZoneRelegation = Color(0xFF52525B)
}

@Composable
fun ScoreSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val cardBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF18181B), ScoreCenterColors.CardBg)
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBrush)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ScoreCenterColors.CardHeaderBg.copy(alpha = 0.9f))
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = ScoreCenterColors.TextWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.1.sp,
                modifier = Modifier.weight(1f)
            )
            if (trailingHeader != null) {
                trailingHeader()
            }
        }
        content()
    }
}

@Composable
fun PlayerAvatarPortrait(
    name: String,
    photoUrl: String?,
    size: Dp = 44.dp,
    jerseyNumber: String? = null,
    countryFlagUrl: String? = null,
    countryFlagEmoji: String? = null,
    ringColor: Color = Color.White.copy(alpha = 0.85f),
    ringWidth: Dp = 1.5.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedData: Any? = when {
        photoUrl.isNullOrBlank() -> null
        photoUrl.startsWith("/") -> File(photoUrl)
        else -> photoUrl
    }

    Box(
        modifier = modifier
            .size(size)
            .let { base ->
                if (onClick != null) base.clickable(onClick = onClick) else base
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Color(0xFF222227)),
            contentAlignment = Alignment.Center
        ) {
            if (resolvedData != null) {
                val painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(context)
                        .data(resolvedData)
                        .crossfade(true)
                        .build()
                )
                val state = painter.state
                if (state is AsyncImagePainter.State.Error || state is AsyncImagePainter.State.Empty) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = name,
                        tint = Color(0xFF9AA5B4),
                        modifier = Modifier.size(size * 0.56f)
                    )
                }
                Image(
                    painter = painter,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = name,
                    tint = Color(0xFF9AA5B4),
                    modifier = Modifier.size(size * 0.56f)
                )
            }
        }

        // Top-left crisp white jersey number badge
        if (!jerseyNumber.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-3).dp, y = (-2).dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = jerseyNumber,
                    color = Color(0xFF0A0D12),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Top-right circular nationality flag badge
        if (!countryFlagUrl.isNullOrBlank() || !countryFlagEmoji.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-2).dp)
                    .size(17.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF18181B)),
                contentAlignment = Alignment.Center
            ) {
                if (!countryFlagUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = countryFlagUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                } else {
                    Text(
                        text = countryFlagEmoji.orEmpty(),
                        fontSize = 9.5.sp
                    )
                }
            }
        }
    }
}

