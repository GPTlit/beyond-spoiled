package com.example.live.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.performance.rememberBoundedImageRequest
import com.example.ui.tv.tvFocusable
import coil.compose.AsyncImage
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchStatus
import com.example.live.data.repositories.BroadcastMatchConfidence
import com.example.live.data.repositories.NowNextEpg
import com.example.live.domain.models.MatchWithChannels
import com.example.prefs.LocalAppStrings
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.ButtonDarkGray
import com.example.ui.theme.DarkDivider
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LiveBadgePill(
    text: String = "LIVE",
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Color.Black)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = text,
            color = Color.Black,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
fun ChannelLogoBadge(
    channel: LiveChannel,
    sizeDp: Int = 34,
    modifier: Modifier = Modifier
) {
    val monogram = remember(channel.name) { ArabicSportsCatalog.buildChannelMonogram(channel.name) }
    val accentColor = remember(channel.id, channel.name) { Color(ArabicSportsCatalog.channelBrandAccentArgb(channel)) }
    val logoReq = rememberBoundedImageRequest(
        url = channel.logoUrl,
        widthPx = (sizeDp * 3).coerceIn(72, 220),
        heightPx = (sizeDp * 3).coerceIn(72, 220),
        crossfadeMs = 0
    )
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape((sizeDp / 4).coerceAtLeast(6).dp))
            .background(if (logoReq != null) Color(0xFF141418) else accentColor.copy(alpha = 0.22f))
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape((sizeDp / 4).coerceAtLeast(6).dp)),
        contentAlignment = Alignment.Center
    ) {
        if (logoReq != null) {
            AsyncImage(
                model = logoReq,
                contentDescription = channel.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size((sizeDp - 4).coerceAtLeast(16).dp)
                    .padding(2.dp)
            )
        } else {
            Text(
                text = monogram,
                color = Color.White,
                fontSize = (sizeDp / 3.2f).coerceIn(8f, 12f).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
fun LiveChannelCard(
    channel: LiveChannel,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("live_channel_card_${channel.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val cardLogoReq = rememberBoundedImageRequest(
            url = channel.logoUrl,
            widthPx = 144,
            heightPx = 144,
            crossfadeMs = 0
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF141418)),
            contentAlignment = Alignment.Center
        ) {
            if (cardLogoReq != null) {
                AsyncImage(
                    model = cardLogoReq,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(42.dp)
                        .padding(3.dp)
                )
            } else {
                Icon(
                    imageVector = if (channel.isSports || channel.isFootball) {
                        Icons.Rounded.SportsSoccer
                    } else {
                        Icons.Rounded.LiveTv
                    },
                    contentDescription = channel.name,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = channel.category,
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(
                imageVector = if (channel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = "Favorite ${channel.name}",
                tint = if (channel.isFavorite) Color.White else TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color(0xFF28282E)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Watch ${channel.name}",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiveChannelGridButton(
    channel: LiveChannel,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    nowNextEpg: NowNextEpg? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val monogram = remember(channel.name) {
        ArabicSportsCatalog.buildChannelMonogram(channel.name)
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val logoRequest = remember(
        channel.logoUrl,
        context,
        runtimeConfig.useRgb565Images,
        runtimeConfig.coolDownMode
    ) {
        channel.logoUrl?.takeIf { it.isNotBlank() }?.let { url ->
            coil.request.ImageRequest.Builder(context)
                .data(url)
                .size(
                    if (runtimeConfig.coolDownMode) 180 else 280,
                    if (runtimeConfig.coolDownMode) 120 else 180
                )
                .bitmapConfig(
                    if (runtimeConfig.useRgb565Images) android.graphics.Bitmap.Config.RGB_565
                    else android.graphics.Bitmap.Config.ARGB_8888
                )
                .allowHardware(!runtimeConfig.useRgb565Images)
                .crossfade(false)
                .build()
        }
    }
    val isWorking = channel.playbackStatus == ArabicSportsCatalog.STATUS_WORKING
    val isUnavailable = channel.playbackStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE ||
        channel.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED ||
        !channel.isPlayableInApp
    val unavailableBadgeLabel = when (strings.language) {
        com.example.prefs.AppLanguage.AR -> "غير متاحة"
        com.example.prefs.AppLanguage.FR -> "Indisponible"
        com.example.prefs.AppLanguage.EN -> "Unavailable"
    }
    val isHevcStream = remember(channel.streamUrl, channel.name) {
        channel.streamUrl.contains("hevc", ignoreCase = true) || channel.name.contains("hevc", ignoreCase = true)
    }
    val subtitleText = remember(channel.countryCode, channel.streamFormat, isHevcStream) {
        listOfNotNull(
            channel.countryCode?.takeIf { it.isNotBlank() },
            channel.streamFormat.takeIf { it.isNotBlank() && it != "OFFICIAL_LINK" },
            if (isHevcStream) "HEVC" else null
        ).joinToString(" · ")
    }
    val cardHeight = when {
        runtimeConfig.isAndroidTv && subtitleText.isNotBlank() -> 148.dp
        runtimeConfig.isAndroidTv -> 138.dp
        subtitleText.isNotBlank() -> 136.dp
        else -> 126.dp
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeight)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (channel.isFavorite) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surface
            )
            .tvFocusable(shape = RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(10.dp)
            .testTag("live_channel_card_${channel.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (logoRequest != null) {
                AsyncImage(
                    model = logoRequest,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            } else {
                Text(
                    text = monogram,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            if (isWorking) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4ADE80))
                )
            } else if (isUnavailable) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xCC141418))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = unavailableBadgeLabel,
                        color = Color(0xFFA1A1AA),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0x990D0D10))
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (channel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite ${channel.name}",
                    tint = if (channel.isFavorite) Color.White else Color(0xFF8E8E93),
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = channel.name,
            color = if (isUnavailable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

        if (subtitleText.isNotBlank()) {
            Text(
                text = subtitleText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ChannelDetailsSheetDialog(
    channel: LiveChannel,
    nowNextEpg: NowNextEpg?,
    alternateSources: List<ChannelSourceEntity>,
    onPlayPrimary: () -> Unit,
    onPlayMirror: (ChannelSourceEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val playableMirrors = remember(alternateSources) {
        alternateSources.filter {
            it.sourceType != "OFFICIAL_LINK" &&
                it.sourceType != "UNSUPPORTED" &&
                it.validationStatus != ArabicSportsCatalog.STATUS_UNSUPPORTED &&
                !it.streamUrl.startsWith("official://", ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Column {
                Text(
                    text = channel.name,
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!channel.originalName.isNullOrBlank() &&
                    !channel.originalName.equals(channel.name, ignoreCase = true)
                ) {
                    Text(
                        text = channel.originalName,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    val metaLine = listOfNotNull(
                        channel.countryName ?: channel.countryCode,
                        channel.languageName ?: channel.languageCode?.uppercase(),
                        channel.category,
                        channel.streamFormat.takeIf { it != "OFFICIAL_LINK" }
                    ).joinToString(" · ")
                    Text(
                        text = metaLine,
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }

                item {
                    val statusLabel = when (channel.playbackStatus) {
                        ArabicSportsCatalog.STATUS_WORKING -> when (strings.language) {
                            com.example.prefs.AppLanguage.AR -> "بث مباشر موثّق ويعمل داخل التطبيق"
                            com.example.prefs.AppLanguage.FR -> "Flux vérifié fonctionnel dans l'app"
                            com.example.prefs.AppLanguage.EN -> "Verified Working In-App Stream"
                        }
                        ArabicSportsCatalog.STATUS_UNVERIFIED -> when (strings.language) {
                            com.example.prefs.AppLanguage.AR -> "بث غير مؤكّد (اضغط للمشاهدة والتجربة)"
                            com.example.prefs.AppLanguage.FR -> "Flux non vérifié (appuyez pour tester)"
                            com.example.prefs.AppLanguage.EN -> "Unverified In-App Stream (tap Watch to test)"
                        }
                        ArabicSportsCatalog.STATUS_UNSUPPORTED -> when (strings.language) {
                            com.example.prefs.AppLanguage.AR -> "رابط خارجي غير مدعوم"
                            com.example.prefs.AppLanguage.FR -> "Lien externe non pris en charge"
                            com.example.prefs.AppLanguage.EN -> "Unsupported external link (blocked from player)"
                        }
                        else -> when (strings.language) {
                            com.example.prefs.AppLanguage.AR -> "البث غير متاح حالياً"
                            com.example.prefs.AppLanguage.FR -> "Flux actuellement indisponible"
                            com.example.prefs.AppLanguage.EN -> "Stream Currently Unavailable (no direct working feed)"
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceCard)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = statusLabel,
                            color = if (channel.playbackStatus == ArabicSportsCatalog.STATUS_WORKING) {
                                Color(0xFF4ADE80)
                            } else {
                                Color.White
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (channel.latencyMs > 1L) {
                            Text(
                                text = "${channel.latencyMs}ms",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                if (playableMirrors.isNotEmpty()) {
                    item {
                        val mirrorsHdr = when (strings.language) {
                            com.example.prefs.AppLanguage.AR -> "سيرفرات البث الاحتياطية (${playableMirrors.size})"
                            com.example.prefs.AppLanguage.FR -> "SOURCES MIROIRS (${playableMirrors.size})"
                            com.example.prefs.AppLanguage.EN -> "IN-APP STREAM MIRRORS (${playableMirrors.size})"
                        }
                        Text(
                            text = mirrorsHdr,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(playableMirrors.distinctBy { it.sourceId }.take(6), key = { it.sourceId }) { src ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceCard)
                                .clickable { onPlayMirror(src) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${src.sourceType}",
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = src.validationStatus,
                                    color = if (src.validationStatus == ArabicSportsCatalog.STATUS_WORKING) {
                                        Color(0xFF4ADE80)
                                    } else {
                                        TextSecondary
                                    },
                                    fontSize = 10.5.sp
                                )
                            }
                            Text(
                                text = strings.playLabel,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (channel.isPlayableInApp && channel.playbackStatus != ArabicSportsCatalog.STATUS_UNAVAILABLE) {
                Button(
                    onClick = onPlayPrimary,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                ) {
                    Text(strings.watchChannelAction, fontWeight = FontWeight.Bold)
                }
            } else if (playableMirrors.isNotEmpty()) {
                Button(
                    onClick = { onPlayMirror(playableMirrors.first()) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                ) {
                    Text(strings.playLabel, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.closeAction, color = TextSecondary)
            }
        }
    )
}

@Composable
fun FootballMatchCard(
    item: MatchWithChannels,
    onMatchClick: () -> Unit,
    onWatchClick: ((LiveChannel) -> Unit)? = null,
    showDateBadge: Boolean = false,
    onTeamClick: ((teamId: Int, teamName: String, teamLogoUrl: String?, CompetitionCategory) -> Unit)? = null,
    onCompetitionClick: ((CompetitionCategory) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val match = item.match
    val primaryMatched = item.matchedChannels.firstOrNull()
    val primaryChannel = primaryMatched?.channel
    val cardShape = RoundedCornerShape(18.dp)
    val tnum = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
    val countdownText = remember(match.kickoffEpochSeconds, match.status, strings.language) {
        formatMatchCountdownLabel(
            kickoffEpochSeconds = match.kickoffEpochSeconds,
            status = match.status,
            language = strings.language
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(if (match.isLive) Color(0xFF1D1D22) else ScoreCenterColors.CardBg)
            .tvFocusable(shape = cardShape)
            .clickable(onClick = onMatchClick)
            .padding(14.dp)
            .testTag("match_card_${match.id}")
    ) {
        // Competition header + live / delayed / date + time / countdown badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .let { base ->
                        if (onCompetitionClick != null &&
                            match.competitionCategory != CompetitionCategory.ALL &&
                            match.competitionCategory != CompetitionCategory.OTHER
                        ) {
                            base.clickable { onCompetitionClick(match.competitionCategory) }
                        } else base
                    }
            ) {
                if (!match.competitionLogoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = match.competitionLogoUrl,
                        contentDescription = match.competitionName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.SportsSoccer,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = match.competitionName,
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (match.isLive) {
                LiveBadgePill(text = "${strings.liveBadge} ${match.liveTimeOrKickoffLabel}")
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${match.localDateDisplayFormatted} · ${match.localKickoffTimeFormatted}",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = tnum
                    )
                    val isDelayed = match.status == MatchStatus.POSTPONED
                    val badgeLabel = when {
                        match.status == MatchStatus.FINISHED -> strings.fullTimeLabel
                        isDelayed -> strings.delayedLabel
                        !countdownText.isNullOrBlank() -> countdownText
                        else -> match.localKickoffTimeFormatted
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDelayed) Color(0xFF3B2A0C) else Color(0xFF242429))
                            .then(
                                if (isDelayed) {
                                    Modifier
                                        .border(1.dp, Color(0x66FBBF24), RoundedCornerShape(8.dp))
                                        .testTag("match_delayed_badge_${match.id}")
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            color = if (isDelayed) Color(0xFFFBBF24) else Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            style = tnum
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Teams + Score Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Home Team
            Column(
                modifier = Modifier
                    .weight(1f)
                    .let { base ->
                        if (onTeamClick != null) {
                            base.clickable {
                                onTeamClick(
                                    match.homeTeam.id,
                                    match.homeTeam.name,
                                    match.homeTeam.logoUrl,
                                    match.competitionCategory
                                )
                            }
                        } else base
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TeamBadge(logoUrl = match.homeTeam.logoUrl, teamName = match.homeTeam.name, sizeDp = 42)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = match.homeTeam.name,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Score or VS
            Column(
                modifier = Modifier.padding(horizontal = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (match.homeScore != null && match.awayScore != null) {
                    Text(
                        text = "${match.homeScore}  -  ${match.awayScore}",
                        color = if (match.isLive) Color.White else TextPrimary,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = tnum
                    )
                } else {
                    Text(
                        text = match.localKickoffTimeFormatted,
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        style = tnum
                    )
                    Text(
                        text = "VS",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Away Team
            Column(
                modifier = Modifier
                    .weight(1f)
                    .let { base ->
                        if (onTeamClick != null) {
                            base.clickable {
                                onTeamClick(
                                    match.awayTeam.id,
                                    match.awayTeam.name,
                                    match.awayTeam.logoUrl,
                                    match.competitionCategory
                                )
                            }
                        } else base
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TeamBadge(logoUrl = match.awayTeam.logoUrl, teamName = match.awayTeam.name, sizeDp = 42)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = match.awayTeam.name,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Broadcast availability footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0A0D13))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (primaryChannel != null) {
                val isChannelPlayable = primaryChannel.isPlayableInApp &&
                    primaryChannel.playbackStatus != ArabicSportsCatalog.STATUS_UNAVAILABLE
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ChannelLogoBadge(channel = primaryChannel, sizeDp = 24)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = primaryChannel.name,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (primaryMatched?.isRecommended == true) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(AccentCyan.copy(alpha = 0.2f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                        .testTag("recommended_channel_badge_${match.id}")
                                ) {
                                    Text(
                                        text = strings.recommendedBadge,
                                        color = AccentCyan,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        val noteText = when {
                            !isChannelPlayable -> when (strings.language) {
                                com.example.prefs.AppLanguage.AR -> "البث غير متاح"
                                com.example.prefs.AppLanguage.FR -> "Flux indisponible"
                                com.example.prefs.AppLanguage.EN -> "Stream unavailable"
                            }
                            primaryMatched?.confidence == BroadcastMatchConfidence.UNCERTAIN_EPG -> when (strings.language) {
                                com.example.prefs.AppLanguage.AR -> "ناقل محتمل"
                                com.example.prefs.AppLanguage.FR -> "Diffuseur probable"
                                com.example.prefs.AppLanguage.EN -> "Possible match"
                            }
                            else -> null
                        }
                        if (noteText != null) {
                            Text(
                                text = noteText,
                                color = TextSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (onWatchClick != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isChannelPlayable) Color.White else Color(0xFF27272F))
                            .clickable { onWatchClick(primaryChannel) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("match_card_watch_button_${match.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = strings.watchChannelAction,
                            tint = if (isChannelPlayable) Color.Black else Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isChannelPlayable) strings.watchChannelAction else strings.detailsLabel,
                            color = if (isChannelPlayable) Color.Black else Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                val noChannelMsg = when (strings.language) {
                    com.example.prefs.AppLanguage.AR -> "لا توجد قناة مؤكدة بعد · اضغط للتفاصيل"
                    com.example.prefs.AppLanguage.FR -> "Aucune chaîne confirmée · Voir détails"
                    com.example.prefs.AppLanguage.EN -> "No confirmed channel available · Tap for details"
                }
                Text(
                    text = noChannelMsg,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TeamBadge(
    logoUrl: String?,
    teamName: String,
    sizeDp: Int = 38
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color(0xFF1C1C21)),
        contentAlignment = Alignment.Center
    ) {
        if (!logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = teamName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size((sizeDp - 8).dp)
                    .padding(2.dp)
            )
        } else {
            Text(
                text = teamName.take(2).uppercase(),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun CompetitionFilterRow(
    selected: CompetitionCategory,
    onSelect: (CompetitionCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(CompetitionCategory.entries, key = { it.name }) { cat ->
            val isSelected = cat == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (isSelected) Color.White else ButtonDarkGray)
                    .clickable { onSelect(cat) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = strings.localizedCompetition(cat.shortName),
                    color = if (isSelected) Color.Black else Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun LiveEmptySetupCard(
    title: String,
    message: String,
    actionLabel: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.LiveTv,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(34.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onActionClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(actionLabel, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun AddM3uUrlDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String, userAgent: String?, referer: String?) -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var userAgent by remember { mutableStateOf("") }
    var referer by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Add Remote M3U Playlist", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("M3U / M3U8 URL") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = { Text("Custom User-Agent (optional)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = referer,
                    onValueChange = { referer = it },
                    label = { Text("Referer Header (optional)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onAdd(name, url, userAgent.ifBlank { null }, referer.ifBlank { null })
                        onDismiss()
                    }
                },
                enabled = url.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
            ) {
                Text("Add Playlist", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelAction, color = TextSecondary)
            }
        }
    )
}

@Composable
fun AddXtreamDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, serverUrl: String, username: String, password: String) -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Connect Xtream Codes", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Provider Name") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Server URL (http://host:port)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (serverUrl.isNotBlank() && username.isNotBlank()) {
                        onAdd(name, serverUrl, username, password)
                        onDismiss()
                    }
                },
                enabled = serverUrl.isNotBlank() && username.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
            ) {
                Text("Connect", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelAction, color = TextSecondary)
            }
        }
    )
}

@Composable
fun AddManualChannelDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, streamUrl: String, logoUrl: String?, category: String, userAgent: String?, referer: String?) -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    var streamUrl by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Football") }
    var logoUrl by remember { mutableStateOf("") }
    var userAgent by remember { mutableStateOf("") }
    var referer by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Add Manual Stream Channel", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Channel Name") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it },
                    label = { Text("Stream URL (.m3u8, .mpd, .ts)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category (e.g. Football, Sports)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = logoUrl,
                    onValueChange = { logoUrl = it },
                    label = { Text("Logo URL (optional)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = { Text("User-Agent (optional)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = referer,
                    onValueChange = { referer = it },
                    label = { Text("Referer (optional)") },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && streamUrl.isNotBlank()) {
                        onAdd(
                            name,
                            streamUrl,
                            logoUrl.ifBlank { null },
                            category,
                            userAgent.ifBlank { null },
                            referer.ifBlank { null }
                        )
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && streamUrl.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
            ) {
                Text("Add Channel", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelAction, color = TextSecondary)
            }
        }
    )
}

@Composable
fun ChannelPickerMappingDialog(
    title: String,
    channels: List<LiveChannel>,
    onSelectChannel: (LiveChannel) -> Unit,
    onDismiss: () -> Unit,
    onSearchChannels: (suspend (String) -> List<LiveChannel>)? = null
) {
    val strings = LocalAppStrings.current
    var query by remember { mutableStateOf("") }
    var asyncFiltered by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(query, onSearchChannels) {
        val trimmed = query.trim()
        if (trimmed.isNotBlank() && onSearchChannels != null) {
            kotlinx.coroutines.delay(100)
            asyncFiltered = runCatching { onSearchChannels(trimmed) }.getOrDefault(emptyList())
        } else {
            asyncFiltered = emptyList()
        }
    }
    val filtered = remember(channels, query, asyncFiltered, onSearchChannels) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            channels
        } else if (onSearchChannels != null) {
            asyncFiltered
        } else {
            channels.filter {
                it.name.contains(trimmed, ignoreCase = true) ||
                    it.category.contains(trimmed, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(strings.searchLiveChannels) },
                    singleLine = true,
                    colors = liveDialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (filtered.isEmpty()) {
                    Text(
                        text = strings.noMatchingChannelsMsg,
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered.distinctBy { it.id }, key = { it.id }) { ch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceCard)
                                    .clickable {
                                        onSelectChannel(ch)
                                        onDismiss()
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ch.name,
                                    color = TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = ch.category,
                                    color = Color.White,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(strings.closeAction, color = TextPrimary)
            }
        }
    )
}

@Composable
fun liveDialogTextFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = SurfaceCard,
    unfocusedContainerColor = SurfaceCard,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = Color.White,
    unfocusedLabelColor = TextSecondary
)

fun formatMatchCountdownLabel(
    kickoffEpochSeconds: Long,
    status: MatchStatus,
    nowMs: Long = System.currentTimeMillis(),
    language: com.example.prefs.AppLanguage = com.example.prefs.AppLanguage.EN
): String? {
    if (status != MatchStatus.UPCOMING || kickoffEpochSeconds <= 0L) return null
    val diffMs = kickoffEpochSeconds * 1000L - nowMs
    if (diffMs <= 0L) {
        return when (language) {
            com.example.prefs.AppLanguage.AR -> "تبدأ قريباً"
            com.example.prefs.AppLanguage.FR -> "Bientôt"
            com.example.prefs.AppLanguage.EN -> "Starting soon"
        }
    }
    val totalMinutes = diffMs / 60_000L
    return when {
        totalMinutes < 60L -> {
            val m = totalMinutes.coerceAtLeast(1L)
            when (language) {
                com.example.prefs.AppLanguage.AR -> "بعد $m د"
                com.example.prefs.AppLanguage.FR -> "Dans ${m}m"
                com.example.prefs.AppLanguage.EN -> "In $m min"
            }
        }
        totalMinutes < 24L * 60L -> {
            val hrs = totalMinutes / 60L
            val mins = totalMinutes % 60L
            when (language) {
                com.example.prefs.AppLanguage.AR -> if (mins > 0L) "بعد ${hrs}س ${mins}د" else "بعد ${hrs} ساعة"
                com.example.prefs.AppLanguage.FR -> if (mins > 0L) "Dans ${hrs}h ${mins}m" else "Dans ${hrs}h"
                com.example.prefs.AppLanguage.EN -> if (mins > 0L) "In ${hrs}h ${mins}m" else "In ${hrs} hrs"
            }
        }
        else -> {
            val days = totalMinutes / (24L * 60L)
            when (language) {
                com.example.prefs.AppLanguage.AR -> if (days == 1L) "بعد يوم" else "بعد $days أيام"
                com.example.prefs.AppLanguage.FR -> if (days == 1L) "Dans 1 jour" else "Dans $days jours"
                com.example.prefs.AppLanguage.EN -> if (days == 1L) "In 1 day" else "In $days days"
            }
        }
    }
}
