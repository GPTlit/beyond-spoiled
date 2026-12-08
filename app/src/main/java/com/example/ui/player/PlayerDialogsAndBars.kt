package com.example.ui.player

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.compose.ui.text.style.TextAlign
import com.example.data.stremio.model.StremioStream
import com.example.data.stremio.model.StremioSubtitle
import com.example.data.torrent.CachedSegment
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.LocalAppStrings
import com.example.ui.tv.tvFocusable
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SUBTITLE_PREFS_NAME = "beyond_subtitle_prefs"
private const val KEY_STROKE = "stroke_enabled"
private const val KEY_BG_MODE = "bg_mode"
private const val KEY_TEXT_COLOR = "text_color"
private const val KEY_TEXT_SIZE = "text_size_sp"

enum class SubtitleBackgroundMode(val label: String, val argb: Int) {
    NONE("None", AndroidColor.TRANSPARENT),
    DIM("Translucent", 0x88000000.toInt()),
    SOLID("Solid Box", 0xEE000000.toInt())
}

data class SubtitleAppearanceConfig(
    val strokeEnabled: Boolean = true,
    val backgroundMode: SubtitleBackgroundMode = SubtitleBackgroundMode.NONE,
    val textColorArgb: Int = AndroidColor.WHITE,
    val textSizeSp: Float = 18f
)

enum class StreamQualityTier(val label: String, val subtitle: String, val maxHeight: Int?) {
    AUTO("Auto (Best Quality)", "1080p Full HD preferred", null),
    Q_1080P("1080p", "Full HD crisp stream", 1080),
    Q_720P("720p", "Balanced HD & faster load", 720),
    Q_480P("480p", "Lower data & fast buffer", 480)
}

fun loadSubtitleStyle(context: Context): SubtitleAppearanceConfig {
    val prefs = context.getSharedPreferences(SUBTITLE_PREFS_NAME, Context.MODE_PRIVATE)
    val bgOrdinal = prefs.getInt(KEY_BG_MODE, SubtitleBackgroundMode.NONE.ordinal)
        .coerceIn(0, SubtitleBackgroundMode.entries.lastIndex)
    return SubtitleAppearanceConfig(
        strokeEnabled = prefs.getBoolean(KEY_STROKE, true),
        backgroundMode = SubtitleBackgroundMode.entries[bgOrdinal],
        textColorArgb = prefs.getInt(KEY_TEXT_COLOR, AndroidColor.WHITE),
        textSizeSp = prefs.getFloat(KEY_TEXT_SIZE, 18f).coerceIn(13f, 30f)
    )
}

fun saveSubtitleStyle(context: Context, config: SubtitleAppearanceConfig) {
    context.getSharedPreferences(SUBTITLE_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_STROKE, config.strokeEnabled)
        .putInt(KEY_BG_MODE, config.backgroundMode.ordinal)
        .putInt(KEY_TEXT_COLOR, config.textColorArgb)
        .putFloat(KEY_TEXT_SIZE, config.textSizeSp)
        .apply()
}

fun findCandidateIndexForQuality(
    candidates: List<StremioStream>,
    tier: StreamQualityTier
): Int? {
    if (candidates.isEmpty()) return null
    if (tier == StreamQualityTier.AUTO) return 0

    fun StremioStream.combinedText(): String =
        listOfNotNull(name, title, description).joinToString(" ").lowercase(Locale.US)

    val pattern = when (tier) {
        StreamQualityTier.Q_1080P -> Regex("""(1080p|1080i|\bfhd\b)""")
        StreamQualityTier.Q_720P -> Regex("""(720p|\bhd\b)""")
        StreamQualityTier.Q_480P -> Regex("""(480p|360p|\bsd\b)""")
        StreamQualityTier.AUTO -> null
    }
    val exactIdx = pattern?.let { regex ->
        candidates.indexOfFirst { regex.containsMatchIn(it.combinedText()) }
    } ?: -1
    if (exactIdx >= 0) return exactIdx

    // When stepping down to 480p/720p and explicit label isn't tagged, try a non-4K/lower-ranked stream
    if (tier == StreamQualityTier.Q_480P || tier == StreamQualityTier.Q_720P) {
        val fallbackLower = candidates.indexOfFirst {
            val txt = it.combinedText()
            !txt.contains("2160p") && !txt.contains("4k") && !txt.contains("remux")
        }
        if (fallbackLower >= 0) return fallbackLower
    }
    return null
}

@Composable
fun SkinnyCachedSeekBar(
    currentPositionMs: Long,
    durationMs: Long,
    cachedSegments: List<CachedSegment>,
    isScrubbing: Boolean,
    scrubPositionMs: Long,
    onScrubChange: (Long) -> Unit,
    onScrubFinish: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val displayPos = if (isScrubbing) scrubPositionMs else currentPositionMs
    val playedFraction = (displayPos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val barHeight by animateDpAsState(
        targetValue = if (isScrubbing) 5.dp else 3.dp,
        animationSpec = tween(120),
        label = "seek_bar_height"
    )
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                    val target = (safeDuration.toDouble() * frac.toDouble()).toLong()
                    onScrubFinish(target)
                }
            }
            .pointerInput(safeDuration) {
                var dragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        dragX = startOffset.x
                        val frac = (dragX / trackWidthPx).coerceIn(0f, 1f)
                        onScrubChange((safeDuration.toDouble() * frac.toDouble()).toLong())
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        dragX = (dragX + dragAmount).coerceIn(0f, trackWidthPx)
                        val frac = (dragX / trackWidthPx).coerceIn(0f, 1f)
                        onScrubChange((safeDuration.toDouble() * frac.toDouble()).toLong())
                    },
                    onDragEnd = {
                        val frac = (dragX / trackWidthPx).coerceIn(0f, 1f)
                        onScrubFinish((safeDuration.toDouble() * frac.toDouble()).toLong())
                    },
                    onDragCancel = {
                        val frac = (dragX / trackWidthPx).coerceIn(0f, 1f)
                        onScrubFinish((safeDuration.toDouble() * frac.toDouble()).toLong())
                    }
                )
            }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = playedFraction,
                    range = 0f..1f
                )
            }
            .testTag("player_seek_slider"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeH = barHeight.toPx()
            val yTop = (size.height - strokeH) / 2f
            val corner = CornerRadius(strokeH / 2f, strokeH / 2f)

            // 1. Base skinny track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, yTop),
                size = Size(size.width, strokeH),
                cornerRadius = corner
            )

            // 2. Highlighted cached segments (both ahead of & behind jumps)
            cachedSegments.forEach { seg ->
                val startX = (seg.startFraction.coerceIn(0f, 1f) * size.width)
                val endX = (seg.endFraction.coerceIn(0f, 1f) * size.width)
                val segW = (endX - startX).coerceAtLeast(strokeH)
                if (endX > startX) {
                    drawRoundRect(
                        color = Color(0x9993C5FD),
                        topLeft = Offset(startX, yTop),
                        size = Size(segW.coerceAtMost(size.width - startX), strokeH),
                        cornerRadius = corner
                    )
                }
            }

            // 3. Played progress
            val playedW = (playedFraction * size.width).coerceIn(0f, size.width)
            if (playedW > 0f) {
                drawRoundRect(
                    color = Color(0xFF38BDF8),
                    topLeft = Offset(0f, yTop),
                    size = Size(playedW, strokeH),
                    cornerRadius = corner
                )
            }

            // 4. Compact thumb dot
            val thumbRadius = if (isScrubbing) 7.dp.toPx() else 5.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(playedW.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius)), size.height / 2f)
            )
        }
    }
}

@Composable
fun VerticalGestureMeter(
    icon: ImageVector,
    fraction: Float,
    label: String,
    modifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x99121216))
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "${(clamped * 100f).roundToInt()}%",
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .width(6.dp)
                .height(126.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.18f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(clamped)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xCC38BDF8))
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun PlayerUtilityChip(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isActive) Color(0x4438BDF8) else Color(0x551C1C1E))
            .tvFocusable(shape = RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isActive) Color(0xFF38BDF8) else Color.White,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = if (isActive) Color(0xFF38BDF8) else Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
fun SubtitleMenuDialog(
    tracks: Tracks,
    subtitlesEnabled: Boolean,
    subtitleStyle: SubtitleAppearanceConfig,
    onSubtitleStyleChange: (SubtitleAppearanceConfig) -> Unit,
    onDisableSubtitles: () -> Unit,
    onSelectSubtitleTrack: (Tracks.Group, Int) -> Unit,
    onDismiss: () -> Unit,
    onlineSubtitles: List<StremioSubtitle> = emptyList(),
    selectedOnlineSubUrl: String? = null,
    onSelectOnlineSubtitle: ((StremioSubtitle) -> Unit)? = null
) {
    val textGroups = remember(tracks) {
        tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    }
    val colorOptions = remember {
        listOf(
            "White" to AndroidColor.WHITE,
            "Yellow" to 0xFFFFD60A.toInt(),
            "Cyan" to 0xFF38BDF8.toInt(),
            "Green" to 0xFF30D158.toInt()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C1E),
        title = {
            Text("Subtitles & Style", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // Live Subtitle Preview Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0A0A0D))
                        .padding(vertical = 14.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val previewBg = Color(subtitleStyle.backgroundMode.argb)
                    val previewColor = Color(subtitleStyle.textColorArgb)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(previewBg)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Beyond Subtitle Preview · الترجمة",
                            style = TextStyle(
                                color = previewColor,
                                fontSize = subtitleStyle.textSizeSp.sp,
                                fontWeight = FontWeight.SemiBold,
                                shadow = if (subtitleStyle.strokeEnabled) {
                                    Shadow(color = Color.Black, offset = Offset(1.5f, 1.5f), blurRadius = 3f)
                                } else null
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "APPEARANCE",
                    color = Color(0xFF8E8E93),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Stroke On/Off Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Text Outline / Stroke", color = Color.White, fontSize = 14.sp)
                    Switch(
                        checked = subtitleStyle.strokeEnabled,
                        onCheckedChange = { enabled ->
                            onSubtitleStyleChange(subtitleStyle.copy(strokeEnabled = enabled))
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF38BDF8),
                            checkedBorderColor = Color.Transparent,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.testTag("subtitle_stroke_switch")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Background Mode Chips
                Text("Background Box", color = Color(0xFFD1D1D6), fontSize = 12.5.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SubtitleBackgroundMode.entries.forEach { mode ->
                        val selected = subtitleStyle.backgroundMode == mode
                        val chipScale by androidx.compose.animation.core.animateFloatAsState(
                            targetValue = if (selected) 1.04f else 1f,
                            label = "sub_bg_scale"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    scaleX = chipScale
                                    scaleY = chipScale
                                }
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) Color.White else Color(0xFF2C2C2E))
                                .clickable {
                                    onSubtitleStyleChange(subtitleStyle.copy(backgroundMode = mode))
                                }
                                .padding(vertical = 8.dp)
                                .testTag("subtitle_bg_${mode.name.lowercase(Locale.US)}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                color = if (selected) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Text Color Swatches
                Text("Text Color", color = Color(0xFFD1D1D6), fontSize = 12.5.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    colorOptions.forEach { (label, argb) ->
                        val isSelected = subtitleStyle.textColorArgb == argb
                        val swatchScale by androidx.compose.animation.core.animateFloatAsState(
                            targetValue = if (isSelected) 1.15f else 1f,
                            label = "swatch_scale"
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .graphicsLayer {
                                    scaleX = swatchScale
                                    scaleY = swatchScale
                                }
                                .clip(CircleShape)
                                .background(Color(argb))
                                .clickable {
                                    onSubtitleStyleChange(subtitleStyle.copy(textColorArgb = argb))
                                }
                                .testTag("subtitle_color_${label.lowercase(Locale.US)}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "$label selected",
                                    tint = Color.Black,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Text Size Slider + Step Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Text Size · ${subtitleStyle.textSizeSp.roundToInt()}sp",
                        color = Color(0xFFD1D1D6),
                        fontSize = 12.5.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val next = (subtitleStyle.textSizeSp - 2f).coerceAtLeast(13f)
                                onSubtitleStyleChange(subtitleStyle.copy(textSizeSp = next))
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("subtitle_size_decrease")
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease size", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                val next = (subtitleStyle.textSizeSp + 2f).coerceAtMost(30f)
                                onSubtitleStyleChange(subtitleStyle.copy(textSizeSp = next))
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("subtitle_size_increase")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase size", tint = Color.White)
                        }
                    }
                }
                Slider(
                    value = subtitleStyle.textSizeSp,
                    onValueChange = { newSize ->
                        onSubtitleStyleChange(subtitleStyle.copy(textSizeSp = newSize.coerceIn(13f, 30f)))
                    },
                    valueRange = 13f..30f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color(0xFF38BDF8),
                        inactiveTrackColor = Color(0x44FFFFFF)
                    ),
                    modifier = Modifier.testTag("subtitle_size_slider")
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "TRACKS",
                    color = Color(0xFF8E8E93),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))

                TrackChoiceRow(
                    label = "Off",
                    selected = !subtitlesEnabled,
                    onClick = onDisableSubtitles
                )
                if (textGroups.isEmpty() && onlineSubtitles.isEmpty()) {
                    Text(
                        text = "No subtitle tracks available for this stream.",
                        color = Color(0xFF8E8E93),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                } else {
                    textGroups.forEach { group ->
                        for (i in 0 until group.length) {
                            val format = group.getTrackFormat(i)
                            val label = listOfNotNull(
                                format.label?.takeIf { it.isNotBlank() },
                                format.language?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
                            ).distinct().joinToString(" · ").ifBlank { "Subtitle Track ${i + 1}" }
                            val isSelected = subtitlesEnabled && group.isTrackSelected(i)
                            TrackChoiceRow(
                                label = label,
                                selected = isSelected,
                                onClick = { onSelectSubtitleTrack(group, i) }
                            )
                        }
                    }

                    if (onlineSubtitles.isNotEmpty() && onSelectOnlineSubtitle != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "STANDALONE ONLINE SUBTITLES",
                            color = Color(0xFF8E8E93),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        onlineSubtitles.take(12).forEachIndexed { idx, sub ->
                            val cleanLang = sub.lang.uppercase(Locale.US)
                            val cleanLabel = sub.label?.takeIf { it.isNotBlank() } ?: cleanLang
                            val display = if (cleanLabel.contains(cleanLang, ignoreCase = true)) {
                                cleanLabel
                            } else {
                                "$cleanLang · $cleanLabel"
                            }
                            TrackChoiceRow(
                                label = "$display (#${idx + 1})",
                                selected = subtitlesEnabled && selectedOnlineSubUrl == sub.url,
                                onClick = { onSelectOnlineSubtitle(sub) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = Color(0xFF38BDF8))
            }
        }
    )
}

@Composable
fun SpeedMenuDialog(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C1E),
        title = {
            Text("Playback Speed", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                speeds.forEach { speed ->
                    val label = if (speed == 1.0f) "1x (Normal)" else "${speed}x"
                    TrackChoiceRow(
                        label = label,
                        selected = currentSpeed == speed,
                        onClick = { onSelectSpeed(speed) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color(0xFF38BDF8))
            }
        }
    )
}

@OptIn(UnstableApi::class)
@Composable
fun AudioQualityDialog(
    tracks: Tracks,
    selectedQualityTier: StreamQualityTier,
    candidateStreams: List<StremioStream>,
    onSelectQualityTier: (StreamQualityTier) -> Unit,
    onSelectAudioTrack: (Tracks.Group, Int) -> Unit,
    onSelectVideoTrack: (Tracks.Group, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val audioGroups = remember(tracks) { tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO } }
    val videoGroups = remember(tracks) { tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO } }
    val hasAdaptiveTracks = remember(videoGroups) {
        videoGroups.sumOf { it.length } > 1
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C1E),
        title = {
            Text("Quality & Audio", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "VIDEO QUALITY",
                    color = Color(0xFF8E8E93),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))

                StreamQualityTier.entries.forEach { tier ->
                    val hasMatchingCandidate = tier == StreamQualityTier.AUTO ||
                        hasAdaptiveTracks ||
                        findCandidateIndexForQuality(candidateStreams, tier) != null
                    if (hasMatchingCandidate) {
                        TrackChoiceRow(
                            label = "${tier.label} · ${tier.subtitle}",
                            selected = selectedQualityTier == tier,
                            onClick = { onSelectQualityTier(tier) }
                        )
                    }
                }

                if (hasAdaptiveTracks) {
                    Spacer(modifier = Modifier.height(8.dp))
                    videoGroups.forEach { group ->
                        for (i in 0 until group.length) {
                            val format = group.getTrackFormat(i)
                            if (format.height > 0) {
                                val bitrateMbps = if (format.bitrate > 0) {
                                    String.format(Locale.US, " · %.1f Mbps", format.bitrate / 1_000_000f)
                                } else {
                                    ""
                                }
                                TrackChoiceRow(
                                    label = "${format.height}p$bitrateMbps",
                                    selected = group.isTrackSelected(i) && selectedQualityTier == StreamQualityTier.AUTO,
                                    onClick = { onSelectVideoTrack(group, i) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "AUDIO TRACKS",
                    color = Color(0xFF8E8E93),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (audioGroups.isEmpty()) {
                    Text(
                        text = "Default audio track",
                        color = Color(0xFFD1D1D6),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                } else {
                    audioGroups.forEach { group ->
                        for (i in 0 until group.length) {
                            val format = group.getTrackFormat(i)
                            val label = listOfNotNull(
                                format.label?.takeIf { it.isNotBlank() },
                                format.language?.uppercase(Locale.US)?.takeIf { it.isNotBlank() },
                                if (format.channelCount > 0) "${format.channelCount}ch" else null
                            ).distinct().joinToString(" · ").ifBlank { "Audio ${i + 1}" }
                            TrackChoiceRow(
                                label = label,
                                selected = group.isTrackSelected(i),
                                onClick = { onSelectAudioTrack(group, i) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color(0xFF38BDF8))
            }
        }
    )
}

@Composable
fun TrackChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Color(0x3338BDF8) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF38BDF8) else Color.White,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = Color(0xFF38BDF8),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun BeyondCircularLoader(
    modifier: Modifier = Modifier,
    diameter: Dp = 104.dp,
    fontSizeSp: Float = 16f
) {
    val strings = LocalAppStrings.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    if (!runtimeConfig.enableInfiniteAnimations) {
        Box(
            modifier = modifier
                .size(diameter)
                .testTag("beyond_circular_loader"),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.CircularProgressIndicator(
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.16f),
                strokeWidth = 3.dp,
                modifier = Modifier.fillMaxSize()
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "beyond",
                    color = Color.White,
                    fontSize = fontSizeSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.7.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("player_loader_beyond_text")
                )
                Spacer(modifier = Modifier.height(if (diameter >= 80.dp) 3.dp else 1.dp))
                Text(
                    text = strings.playerLowCapacity,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = (fontSizeSp * 0.56f).coerceAtLeast(6.5f).sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.testTag("player_loader_low_capacity_text")
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(
        label = "beyond_circular_ring"
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1050,
                easing = LinearEasing
            )
        ),
        label = "circular_rotation"
    )
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1800,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "beyond_text_orbit_phase"
    )
    val glowAlpha by transition.animateFloat(
        initialValue = 0.70f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 900,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beyond_text_glow_alpha"
    )

    Box(
        modifier = modifier
            .size(diameter)
            .testTag("beyond_circular_loader"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = (size.minDimension * 0.055f).coerceIn(2.5.dp.toPx(), 4.5.dp.toPx())
            val inset = strokePx / 2f
            val arcSize = Size(
                size.width - strokePx,
                size.height - strokePx
            )
            drawArc(
                color = Color.White.copy(alpha = 0.16f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round
                )
            )
            drawArc(
                color = Color.White,
                startAngle = rotation,
                sweepAngle = 105f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round
                )
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "beyond",
                color = Color.White.copy(alpha = glowAlpha),
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .graphicsLayer {
                        translationX = sin(phase) * (diameter.toPx() * 0.045f)
                        translationY = cos(phase * 2f) * (diameter.toPx() * 0.025f)
                    }
                    .testTag("player_loader_beyond_text")
            )
            Spacer(modifier = Modifier.height(if (diameter >= 80.dp) 3.dp else 1.dp))
            Text(
                text = strings.playerLowCapacity,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = (fontSizeSp * 0.56f).coerceAtLeast(6.5f).sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.testTag("player_loader_low_capacity_text")
            )
        }
    }
}

fun formatTimeMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
