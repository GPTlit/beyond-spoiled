package com.example.live.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.live.data.models.LineupConfirmationStatus
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import java.util.Locale
import kotlin.math.roundToInt

internal data class PositionedPlayer(
    val player: MatchPlayer,
    val xFraction: Float,
    val yFraction: Float
)

@Composable
fun FootballPitchView(
    homeTeamName: String,
    awayTeamName: String,
    homeLineup: TeamLineup?,
    awayLineup: TeamLineup?,
    selectedSide: TeamSide,
    onSelectSide: (TeamSide) -> Unit,
    onPlayerClick: (MatchPlayer) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeSide = if (selectedSide == TeamSide.AWAY) TeamSide.AWAY else TeamSide.HOME
    val activeLineup = if (activeSide == TeamSide.AWAY) awayLineup else homeLineup

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("football_pitch_view"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Capsule Team Switcher (Exact 365Scores pill switcher)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(ScoreCenterColors.CardBg)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PitchTeamCapsuleButton(
                    teamName = homeTeamName,
                    isSelected = activeSide == TeamSide.HOME,
                    onClick = { onSelectSide(TeamSide.HOME) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pitch_home_team_button")
                )
                PitchTeamCapsuleButton(
                    teamName = awayTeamName,
                    isSelected = activeSide == TeamSide.AWAY,
                    onClick = { onSelectSide(TeamSide.AWAY) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pitch_away_team_button")
                )
            }
        }

        // Honest Lineup Confirmation Status Badge (never label probable/historical lineups as confirmed)
        LineupStatusBadgeRow(
            lineup = activeLineup,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        // Perspective 3D-Trapezoid Turf Pitch + Player Face Circles
        val starters = activeLineup?.starters.orEmpty()
        val positionedPlayers = layoutPlayersOnPitch(
            starters = starters,
            formation = activeLineup?.formation
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.76f)
        ) {
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()
            val topInsetRatio = 0.11f

            // Perspective trapezoid turf & markings matching screenshot
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val topLeftX = w * topInsetRatio
                val topRightX = w * (1f - topInsetRatio)
                val padY = 18f
                val bottomY = h - 4f

                val turfPath = Path().apply {
                    moveTo(topLeftX, padY)
                    lineTo(topRightX, padY)
                    lineTo(w, bottomY)
                    lineTo(0f, bottomY)
                    close()
                }

                clipPath(turfPath) {
                    val stripeCount = 10
                    val stripeH = h / stripeCount
                    for (i in 0 until stripeCount) {
                        drawRect(
                            color = if (i % 2 == 0) ScoreCenterColors.PitchDark else ScoreCenterColors.PitchLight,
                            topLeft = Offset(0f, i * stripeH),
                            size = Size(w, stripeH + 1f)
                        )
                    }
                }

                val lineColor = Color(0x55FFFFFF)
                val stroke = Stroke(width = 2.5f)

                // Outer pitch touchlines (slightly inset from turf edge)
                val lineInset = 12f
                fun xAtY(y: Float, edgeFactor: Float): Float {
                    val t = ((y - padY) / (bottomY - padY)).coerceIn(0f, 1f)
                    val leftEdge = (topLeftX + lineInset) * (1f - t) + (lineInset) * t
                    val rightEdge = (topRightX - lineInset) * (1f - t) + (w - lineInset) * t
                    return leftEdge + (rightEdge - leftEdge) * edgeFactor
                }

                val outerLines = Path().apply {
                    moveTo(xAtY(padY + 6f, 0f), padY + 6f)
                    lineTo(xAtY(padY + 6f, 1f), padY + 6f)
                    lineTo(xAtY(bottomY - 6f, 1f), bottomY - 6f)
                    lineTo(xAtY(bottomY - 6f, 0f), bottomY - 6f)
                    close()
                }
                drawPath(path = outerLines, color = lineColor, style = stroke)

                // Halfway line
                val midY = (padY + bottomY) * 0.48f
                drawLine(
                    color = lineColor,
                    start = Offset(xAtY(midY, 0f), midY),
                    end = Offset(xAtY(midY, 1f), midY),
                    strokeWidth = 2.5f
                )

                // Perspective Center Ellipse & Spot
                val centerRx = w * 0.14f
                val centerRy = h * 0.085f
                drawOval(
                    color = lineColor,
                    topLeft = Offset(w / 2f - centerRx, midY - centerRy),
                    size = Size(centerRx * 2, centerRy * 2),
                    style = stroke
                )
                drawCircle(
                    color = lineColor,
                    radius = 4f,
                    center = Offset(w / 2f, midY)
                )

                // Top penalty area (trapezoid)
                val topBoxBottomY = padY + (bottomY - padY) * 0.15f
                val topBoxPath = Path().apply {
                    moveTo(xAtY(padY + 6f, 0.24f), padY + 6f)
                    lineTo(xAtY(padY + 6f, 0.76f), padY + 6f)
                    lineTo(xAtY(topBoxBottomY, 0.76f), topBoxBottomY)
                    lineTo(xAtY(topBoxBottomY, 0.24f), topBoxBottomY)
                    close()
                }
                drawPath(topBoxPath, lineColor, style = stroke)

                // Top 6-yard box
                val topSixY = padY + (bottomY - padY) * 0.06f
                val topSixPath = Path().apply {
                    moveTo(xAtY(padY + 6f, 0.37f), padY + 6f)
                    lineTo(xAtY(padY + 6f, 0.63f), padY + 6f)
                    lineTo(xAtY(topSixY, 0.63f), topSixY)
                    lineTo(xAtY(topSixY, 0.37f), topSixY)
                    close()
                }
                drawPath(topSixPath, lineColor, style = stroke)

                // Bottom penalty area (trapezoid)
                val botBoxTopY = bottomY - (bottomY - padY) * 0.18f
                val botBoxPath = Path().apply {
                    moveTo(xAtY(botBoxTopY, 0.22f), botBoxTopY)
                    lineTo(xAtY(botBoxTopY, 0.78f), botBoxTopY)
                    lineTo(xAtY(bottomY - 6f, 0.78f), bottomY - 6f)
                    lineTo(xAtY(bottomY - 6f, 0.22f), bottomY - 6f)
                    close()
                }
                drawPath(botBoxPath, lineColor, style = stroke)

                // Bottom 6-yard box
                val botSixY = bottomY - (bottomY - padY) * 0.075f
                val botSixPath = Path().apply {
                    moveTo(xAtY(botSixY, 0.36f), botSixY)
                    lineTo(xAtY(botSixY, 0.64f), botSixY)
                    lineTo(xAtY(bottomY - 6f, 0.64f), bottomY - 6f)
                    lineTo(xAtY(bottomY - 6f, 0.36f), bottomY - 6f)
                    close()
                }
                drawPath(botSixPath, lineColor, style = stroke)

                // Bottom penalty arc & spot
                drawCircle(
                    color = lineColor,
                    radius = 4f,
                    center = Offset(w / 2f, botBoxTopY + (bottomY - botBoxTopY) * 0.32f)
                )
                drawArc(
                    color = lineColor,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.40f, botBoxTopY - 18f),
                    size = Size(w * 0.20f, 36f),
                    style = stroke
                )

                // Corner arcs at bottom left & right
                drawArc(
                    color = lineColor,
                    startAngle = 270f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(xAtY(bottomY - 6f, 0f) - 18f, bottomY - 24f),
                    size = Size(36f, 36f),
                    style = stroke
                )
                drawArc(
                    color = lineColor,
                    startAngle = 180f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(xAtY(bottomY - 6f, 1f) - 18f, bottomY - 24f),
                    size = Size(36f, 36f),
                    style = stroke
                )
            }

            // Formation Badge bottom-right matching prototype screenshot
            if (!activeLineup?.formation.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xBB0D1610))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = activeLineup?.formation.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (positionedPlayers.isEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SportsSoccer,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Starting XI will appear here once published. Check back closer to kickoff.",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val nodeHalfW = with(LocalDensity.current) { 38.dp.toPx() }
                val nodeHalfH = with(LocalDensity.current) { 26.dp.toPx() }

                positionedPlayers.forEach { pos ->
                    // Perspective-scale horizontal position so forwards stay cleanly inside trapezoid
                    val leftInsetAtY = topInsetRatio * (1f - pos.yFraction) + 0.04f * pos.yFraction
                    val rightInsetAtY = 1f - leftInsetAtY
                    val mappedX = leftInsetAtY + (rightInsetAtY - leftInsetAtY) * pos.xFraction

                    val pxX = (mappedX * widthPx - nodeHalfW).roundToInt()
                    val pxY = (pos.yFraction * heightPx - nodeHalfH).roundToInt()

                    PitchPlayerNode(
                        player = pos.player,
                        onClick = { onPlayerClick(pos.player) },
                        modifier = Modifier
                            .offset { IntOffset(pxX, pxY) }
                            .width(76.dp)
                            .testTag("pitch_player_${pos.player.id}")
                    )
                }
            }
        }

        // Coaching Staff Card directly under pitch (matching screenshot)
        ScoreSectionCard(title = "Coaching Staff") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerAvatarPortrait(
                    name = activeLineup?.coachName ?: "Manager",
                    photoUrl = activeLineup?.coachPhotoUrl,
                    countryFlagUrl = activeLineup?.coachCountryFlagUrl,
                    countryFlagEmoji = activeLineup?.coachCountryEmoji,
                    size = 44.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Coach: ${activeLineup?.coachName ?: "TBA"}",
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("pitch_coach_name")
                    )
                    Text(
                        text = "Manager · ${activeLineup?.teamName ?: if (activeSide == TeamSide.AWAY) awayTeamName else homeTeamName}",
                        color = ScoreCenterColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun LineupStatusBadgeRow(
    lineup: TeamLineup?,
    modifier: Modifier = Modifier
) {
    val status = when {
        lineup == null || lineup.starters.isEmpty() -> LineupConfirmationStatus.UNAVAILABLE
        else -> lineup.confirmationStatus
    }
    val (dotColor, badgeText, textColor) = when (status) {
        LineupConfirmationStatus.CONFIRMED -> Triple(
            Color(0xFF22C55E),
            "CONFIRMED XI",
            Color(0xFF86EFAC)
        )
        LineupConfirmationStatus.HISTORICAL_REFERENCE -> Triple(
            Color(0xFFF59E0B),
            lineup?.referenceMatchDateLabel ?: "PREVIOUS MATCH XI (Unconfirmed)",
            Color(0xFFFCD34D)
        )
        LineupConfirmationStatus.PROBABLE -> Triple(
            Color(0xFFF59E0B),
            lineup?.referenceMatchDateLabel ?: "PROBABLE XI · Unconfirmed",
            Color(0xFFFCD34D)
        )
        LineupConfirmationStatus.UNAVAILABLE -> Triple(
            Color(0xFF71717A),
            "LINEUP PENDING",
            ScoreCenterColors.TextMuted
        )
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ScoreCenterColors.CardBg)
            .border(1.dp, Color(0xFF2B2C32), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("pitch_lineup_status_badge"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = badgeText,
            color = textColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PitchTeamCapsuleButton(
    teamName: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(22.dp))
            .background(if (isSelected) ScoreCenterColors.AccentBlue else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = teamName,
            color = if (isSelected) Color.White else ScoreCenterColors.AccentBlue,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PitchPlayerNode(
    player: MatchPlayer,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val shortName = rememberShortPlayerName(player.name)
    val ratingValue = player.rating?.takeIf { it.isNotBlank() }
    val ratingNumeric = ratingValue?.toDoubleOrNull()
    val ratingBg = when {
        ratingNumeric == null -> null
        ratingNumeric >= 8.0 -> Color(0xFF22C55E)
        ratingNumeric >= 7.0 -> ScoreCenterColors.AccentBlue
        ratingNumeric >= 6.0 -> Color(0xFFF59E0B)
        else -> Color(0xFF94A3B8)
    }

    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = listOfNotNull(
                    player.position.takeIf { it.isNotBlank() },
                    player.jerseyNumber.takeIf { it.isNotBlank() },
                    player.name,
                    ratingValue?.let { "rating $it" }
                ).joinToString(" ")
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            PlayerAvatarPortrait(
                name = player.name,
                photoUrl = player.photoUrl,
                size = 42.dp,
                jerseyNumber = player.jerseyNumber.takeIf { it.isNotBlank() },
                countryFlagUrl = player.countryFlagUrl,
                countryFlagEmoji = player.countryFlagEmoji,
                ringColor = Color.White,
                ringWidth = 1.5.dp
            )

            if (ratingValue != null && ratingBg != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 8.dp, y = (-4).dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ratingBg)
                        .border(1.dp, Color(0xFF0B0E14), RoundedCornerShape(6.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                        .testTag("pitch_player_rating_${player.id}")
                ) {
                    Text(
                        text = ratingValue,
                        color = Color.Black,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            if (player.goals > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = (-2).dp, y = 2.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF22C55E))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (player.goals > 1) "${player.goals}G" else "G",
                        color = Color.Black,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else if (player.redCards > 0 || player.yellowCards > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .size(width = 7.dp, height = 10.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (player.redCards > 0) Color(0xFFEF4444) else Color(0xFFFACC15))
                )
            }

            if (player.subbedOut) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444))
                        .padding(horizontal = 3.dp)
                ) {
                    Text(
                        text = "↓",
                        color = Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = shortName,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

private fun rememberShortPlayerName(fullName: String): String {
    val parts = fullName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "Player"
        parts.size == 1 -> parts[0]
        else -> parts.last()
    }
}

private fun lateralLaneRank(player: MatchPlayer): Float {
    player.layoutX?.let { lx ->
        if (lx in 0.01f..0.99f) return lx
    }
    val raw = (player.detailedPosition ?: player.position).trim().uppercase(Locale.US)
    return when {
        raw == "LB" || raw == "LWB" || raw.startsWith("LW") || raw == "LM" -> 0.10f
        raw == "LCB" || raw == "LCM" || raw == "LDM" || raw == "LAM" || raw == "LS" || raw.contains("LEFT") -> 0.32f
        raw == "RCB" || raw == "RCM" || raw == "RDM" || raw == "RAM" || raw == "RS" || raw.contains("RIGHT") -> 0.68f
        raw == "RB" || raw == "RWB" || raw.startsWith("RW") || raw == "RM" -> 0.90f
        raw == "CB" || raw == "CDM" || raw == "CM" || raw == "CAM" || raw == "CF" || raw == "ST" || raw == "GK" -> 0.50f
        else -> 0.50f
    }
}

private fun depthBucketRank(player: MatchPlayer): Int {
    val raw = (player.detailedPosition ?: player.position).trim().uppercase(Locale.US)
    return when {
        player.position == "DEF" || raw.endsWith("B") -> 0
        raw.contains("DM") -> 1
        raw.contains("AM") -> 3
        player.position == "MID" || raw.endsWith("M") -> 2
        player.position == "FWD" || raw == "ST" || raw == "CF" || raw.endsWith("W") -> 4
        else -> 2
    }
}

internal fun layoutPlayersOnPitch(
    starters: List<MatchPlayer>,
    formation: String?
): List<PositionedPlayer> {
    if (starters.isEmpty()) return emptyList()
    val sorted = starters.sortedBy { it.formationPlace ?: 99 }
    val gk = sorted.firstOrNull { it.position == "GK" || it.formationPlace == 1 } ?: sorted.first()
    val outfield = sorted.filter { it.id != gk.id }

    val result = mutableListOf(PositionedPlayer(gk, 0.5f, 0.84f))
    if (outfield.isEmpty()) return result

    val formationCounts = formation
        ?.split("-")
        ?.mapNotNull { it.trim().toIntOrNull() }
        ?.filter { it > 0 }
        .orEmpty()

    val rows: List<List<MatchPlayer>> = if (formationCounts.isNotEmpty() && formationCounts.sum() == outfield.size) {
        val byPlace = outfield.sortedWith(
            compareBy<MatchPlayer> { it.formationPlace ?: 99 }
                .thenBy { depthBucketRank(it) }
        )
        val grouped = mutableListOf<List<MatchPlayer>>()
        var cursor = 0
        for (count in formationCounts) {
            val slice = byPlace.subList(cursor, cursor + count)
                .sortedWith(
                    compareBy<MatchPlayer> { lateralLaneRank(it) }
                        .thenBy { it.formationPlace ?: 99 }
                )
            grouped.add(slice)
            cursor += count
        }
        grouped
    } else {
        val defs = outfield.filter { it.position == "DEF" }
        val mids = outfield.filter { it.position == "MID" }
        val fwds = outfield.filter { it.position == "FWD" }
        val others = outfield.filter { it.position !in listOf("DEF", "MID", "FWD") }
        val buckets = mutableListOf<List<MatchPlayer>>()
        if (defs.isNotEmpty()) buckets.add(defs)
        if (mids.isNotEmpty() || others.isNotEmpty()) buckets.add(mids + others)
        if (fwds.isNotEmpty()) buckets.add(fwds)
        val nonEmpty = if (buckets.isEmpty()) listOf(outfield) else buckets
        nonEmpty.map { row ->
            row.sortedWith(
                compareBy<MatchPlayer> { lateralLaneRank(it) }
                    .thenBy { it.formationPlace ?: 99 }
            )
        }
    }

    val minY = 0.13f
    val maxY = 0.67f
    val rowCount = rows.size
    rows.forEachIndexed { rowIdx, rowPlayers ->
        val y = if (rowCount == 1) {
            (minY + maxY) / 2f
        } else {
            maxY - (rowIdx.toFloat() / (rowCount - 1).toFloat()) * (maxY - minY)
        }
        val count = rowPlayers.size
        rowPlayers.forEachIndexed { colIdx, player ->
            val x = (colIdx + 1f) / (count + 1f)
            result.add(PositionedPlayer(player, x, y))
        }
    }
    return result
}
