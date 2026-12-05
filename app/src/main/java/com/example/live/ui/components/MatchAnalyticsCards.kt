package com.example.live.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchMomentumPoint
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchShotEvent
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.ShotOutcome
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

@Composable
fun MatchMomentumCard(
    homeTeamName: String,
    awayTeamName: String,
    momentum: List<MatchMomentumPoint>,
    events: List<MatchTimelineEvent>,
    modifier: Modifier = Modifier
) {
    if (momentum.isEmpty()) return

    val maxMinute = max(90, momentum.maxOfOrNull { it.minute } ?: 90)
    val maxMagnitude = max(25f, momentum.maxOfOrNull { abs(it.value) } ?: 50f)
    val goalEvents = remember(events) {
        events.filter { it.type == MatchEventType.GOAL }
            .mapNotNull { ev ->
                val minNum = ev.minute.replace("'", "").split("+").firstOrNull()?.trim()?.toIntOrNull()
                    ?: return@mapNotNull null
                minNum to ev.teamSide
            }
    }

    ScoreSectionCard(
        title = "Match Momentum",
        modifier = modifier.testTag("match_momentum_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(ScoreCenterColors.AccentBlue))
                    Text(
                        text = homeTeamName,
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = awayTeamName,
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFF59E0B)))
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0E121B))
                    .padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                val w = size.width
                val h = size.height
                val midY = h / 2f

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                val htX = (45f / maxMinute.toFloat()) * w
                drawLine(
                    color = Color(0x33FFFFFF),
                    start = Offset(htX, 0f),
                    end = Offset(htX, h),
                    strokeWidth = 1.5f,
                    pathEffect = dashEffect
                )
                drawLine(
                    color = Color(0x44FFFFFF),
                    start = Offset(0f, midY),
                    end = Offset(w, midY),
                    strokeWidth = 1.5f
                )

                val slotW = max(2f, w / (maxMinute + 2).toFloat())
                momentum.forEach { pt ->
                    val x = ((pt.minute.toFloat() / maxMinute.toFloat()) * w).coerceIn(0f, w - slotW)
                    val norm = (abs(pt.value) / maxMagnitude).coerceIn(0.05f, 1f)
                    val barH = norm * (midY - 6f)
                    if (pt.value >= 0f) {
                        drawRect(
                            color = ScoreCenterColors.AccentBlue.copy(alpha = 0.88f),
                            topLeft = Offset(x, midY - barH),
                            size = Size((slotW * 0.78f).coerceAtLeast(2.2f), barH)
                        )
                    } else {
                        drawRect(
                            color = Color(0xFFF59E0B).copy(alpha = 0.88f),
                            topLeft = Offset(x, midY),
                            size = Size((slotW * 0.78f).coerceAtLeast(2.2f), barH)
                        )
                    }
                }

                goalEvents.forEach { (gMin, side) ->
                    val gx = ((gMin.toFloat() / maxMinute.toFloat()) * w).coerceIn(4f, w - 4f)
                    val gy = when (side) {
                        TeamSide.HOME -> 7f
                        TeamSide.AWAY -> h - 7f
                        TeamSide.NEUTRAL -> midY
                    }
                    drawCircle(
                        color = Color(0xFF22C55E),
                        radius = 4.5f,
                        center = Offset(gx, gy)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 4.5f,
                        center = Offset(gx, gy),
                        style = Stroke(width = 1.4f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("0'", "30'", "HT", "60'", "${maxMinute}'").forEach { lbl ->
                    Text(
                        text = lbl,
                        color = ScoreCenterColors.TextSubtle,
                        fontSize = 10.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }
    }
}

private enum class ShotFilterTab(val label: String) {
    ALL("All"),
    HOME("Home"),
    AWAY("Away")
}

@Composable
fun MatchShotMapCard(
    homeTeamName: String,
    awayTeamName: String,
    shots: List<MatchShotEvent>,
    modifier: Modifier = Modifier
) {
    if (shots.isEmpty()) return

    var filter by remember { mutableStateOf(ShotFilterTab.ALL) }
    val filteredShots = remember(shots, filter) {
        when (filter) {
            ShotFilterTab.ALL -> shots
            ShotFilterTab.HOME -> shots.filter { it.teamSide == TeamSide.HOME }
            ShotFilterTab.AWAY -> shots.filter { it.teamSide == TeamSide.AWAY }
        }
    }
    val homeShots = remember(shots) { shots.filter { it.teamSide == TeamSide.HOME } }
    val awayShots = remember(shots) { shots.filter { it.teamSide == TeamSide.AWAY } }
    val homeXg = remember(homeShots) { homeShots.sumOf { it.expectedGoals ?: 0.0 } }
    val awayXg = remember(awayShots) { awayShots.sumOf { it.expectedGoals ?: 0.0 } }
    val homeOnTarget = remember(homeShots) {
        homeShots.count { it.outcome == ShotOutcome.GOAL || it.outcome == ShotOutcome.ON_TARGET }
    }
    val awayOnTarget = remember(awayShots) {
        awayShots.count { it.outcome == ShotOutcome.GOAL || it.outcome == ShotOutcome.ON_TARGET }
    }

    ScoreSectionCard(
        title = "Shot Map",
        modifier = modifier.testTag("match_shot_map_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Team Filter Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ScoreCenterColors.StatBoxDark)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                ShotFilterTab.entries.forEach { tab ->
                    val selected = tab == filter
                    val label = when (tab) {
                        ShotFilterTab.ALL -> "All (${shots.size})"
                        ShotFilterTab.HOME -> "${homeTeamName.take(12)} (${homeShots.size})"
                        ShotFilterTab.AWAY -> "${awayTeamName.take(12)} (${awayShots.size})"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable { filter = tab }
                            .padding(vertical = 6.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.Black else ScoreCenterColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Summary Shots & xG strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$homeTeamName: ${homeShots.size} (${homeOnTarget} OT) · ${String.format(Locale.US, "%.2f", homeXg)} xG",
                    color = ScoreCenterColors.AccentBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$awayTeamName: ${awayShots.size} (${awayOnTarget} OT) · ${String.format(Locale.US, "%.2f", awayXg)} xG",
                    color = Color(0xFFF59E0B),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Horizontal Full Pitch Shot Map Canvas (Home attacks Right, Away attacks Left)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF102819))
                    .testTag("match_shot_map_canvas")
            ) {
                val w = size.width
                val h = size.height
                val pad = 10f
                val pw = w - pad * 2
                val ph = h - pad * 2
                val pitchStroke = Stroke(width = 2f)
                val lineColor = Color(0x55FFFFFF)

                // Striped grass
                val stripes = 8
                val sw = w / stripes
                for (i in 0 until stripes) {
                    drawRect(
                        color = if (i % 2 == 0) ScoreCenterColors.PitchDark else ScoreCenterColors.PitchLight,
                        topLeft = Offset(i * sw, 0f),
                        size = Size(sw + 1f, h)
                    )
                }

                // Pitch border & halfway line
                drawRect(color = lineColor, topLeft = Offset(pad, pad), size = Size(pw, ph), style = pitchStroke)
                drawLine(color = lineColor, start = Offset(w / 2f, pad), end = Offset(w / 2f, h - pad), strokeWidth = 2f)
                drawCircle(color = lineColor, radius = ph * 0.17f, center = Offset(w / 2f, h / 2f), style = pitchStroke)

                // Left penalty area & 6-yard box
                val boxW = pw * 0.16f
                val boxH = ph * 0.56f
                drawRect(
                    color = lineColor,
                    topLeft = Offset(pad, (h - boxH) / 2f),
                    size = Size(boxW, boxH),
                    style = pitchStroke
                )
                drawRect(
                    color = lineColor,
                    topLeft = Offset(pad, (h - ph * 0.28f) / 2f),
                    size = Size(pw * 0.06f, ph * 0.28f),
                    style = pitchStroke
                )

                // Right penalty area & 6-yard box
                drawRect(
                    color = lineColor,
                    topLeft = Offset(w - pad - boxW, (h - boxH) / 2f),
                    size = Size(boxW, boxH),
                    style = pitchStroke
                )
                drawRect(
                    color = lineColor,
                    topLeft = Offset(w - pad - pw * 0.06f, (h - ph * 0.28f) / 2f),
                    size = Size(pw * 0.06f, ph * 0.28f),
                    style = pitchStroke
                )

                // Draw shots
                filteredShots.forEach { shot ->
                    val drawXNorm = if (shot.teamSide == TeamSide.AWAY) (1f - shot.x) else shot.x
                    val drawYNorm = if (shot.teamSide == TeamSide.AWAY) (1f - shot.y) else shot.y
                    val cx = (pad + drawXNorm.coerceIn(0.02f, 0.99f) * pw)
                    val cy = (pad + drawYNorm.coerceIn(0.04f, 0.96f) * ph)
                    val xgRadius = (7f + ((shot.expectedGoals ?: 0.08).toFloat() * 18f)).coerceIn(6.5f, 16f)

                    val teamColor = if (shot.teamSide == TeamSide.HOME) ScoreCenterColors.AccentBlue else Color(0xFFF59E0B)
                    when (shot.outcome) {
                        ShotOutcome.GOAL -> {
                            drawCircle(color = Color(0xFF22C55E), radius = xgRadius + 1.5f, center = Offset(cx, cy))
                            drawCircle(color = Color.White, radius = xgRadius + 1.5f, center = Offset(cx, cy), style = Stroke(width = 2.2f))
                        }
                        ShotOutcome.ON_TARGET -> {
                            drawCircle(color = teamColor, radius = xgRadius, center = Offset(cx, cy))
                            drawCircle(color = Color.White.copy(alpha = 0.85f), radius = xgRadius, center = Offset(cx, cy), style = Stroke(width = 1.4f))
                        }
                        ShotOutcome.POST -> {
                            drawCircle(color = Color(0xFFFACC15).copy(alpha = 0.25f), radius = xgRadius, center = Offset(cx, cy))
                            drawCircle(color = Color(0xFFFACC15), radius = xgRadius, center = Offset(cx, cy), style = Stroke(width = 2f))
                        }
                        ShotOutcome.OFF_TARGET, ShotOutcome.BLOCKED -> {
                            drawCircle(color = teamColor.copy(alpha = 0.22f), radius = xgRadius * 0.9f, center = Offset(cx, cy))
                            drawCircle(color = teamColor.copy(alpha = 0.9f), radius = xgRadius * 0.9f, center = Offset(cx, cy), style = Stroke(width = 1.6f))
                        }
                    }
                }
            }

            // Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShotLegendChip("Goal", Color(0xFF22C55E), filled = true)
                ShotLegendChip("On Target", ScoreCenterColors.AccentBlue, filled = true)
                ShotLegendChip("Post", Color(0xFFFACC15), filled = false)
                ShotLegendChip("Off / Blocked", ScoreCenterColors.TextMuted, filled = false)
            }

            // Notable Shots Highlight List (Goals + top xG shots)
            val keyShots = remember(filteredShots) {
                filteredShots.sortedWith(
                    compareByDescending<MatchShotEvent> { it.outcome == ShotOutcome.GOAL }
                        .thenByDescending { it.expectedGoals ?: 0.0 }
                ).take(4)
            }
            if (keyShots.isNotEmpty()) {
                HorizontalDivider(color = ScoreCenterColors.Divider)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    keyShots.forEach { s ->
                        val sideColor = if (s.teamSide == TeamSide.HOME) ScoreCenterColors.AccentBlue else Color(0xFFF59E0B)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = s.minute,
                                    color = sideColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                                Text(
                                    text = s.playerName,
                                    color = ScoreCenterColors.TextWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val outcomeStr = when (s.outcome) {
                                ShotOutcome.GOAL -> "Goal"
                                ShotOutcome.ON_TARGET -> "Saved"
                                ShotOutcome.POST -> "Woodwork"
                                ShotOutcome.BLOCKED -> "Blocked"
                                ShotOutcome.OFF_TARGET -> "Wide"
                            }
                            val xgStr = s.expectedGoals?.let { " · ${String.format(Locale.US, "%.2f", it)} xG" }.orEmpty()
                            Text(
                                text = "$outcomeStr$xgStr",
                                color = if (s.outcome == ShotOutcome.GOAL) Color(0xFF4ADE80) else ScoreCenterColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShotLegendChip(label: String, color: Color, filled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .then(
                    if (filled) Modifier.background(color)
                    else Modifier.border(1.5.dp, color, CircleShape)
                )
        )
        Text(text = label, color = ScoreCenterColors.TextMuted, fontSize = 10.5.sp)
    }
}

@Composable
fun MatchPlayerRatingsCard(
    homeTeamName: String,
    awayTeamName: String,
    homeLineup: TeamLineup?,
    awayLineup: TeamLineup?,
    playerOfTheMatchId: String?,
    onPlayerClick: (MatchPlayer) -> Unit,
    modifier: Modifier = Modifier
) {
    val ratedPlayers = remember(homeLineup, awayLineup) {
        val all = buildList {
            homeLineup?.let { l ->
                addAll(l.starters.map { it to true })
                addAll(l.subbedInPlayers.map { it to true })
            }
            awayLineup?.let { l ->
                addAll(l.starters.map { it to false })
                addAll(l.subbedInPlayers.map { it to false })
            }
        }
        all.filter { (p, _) -> p.rating?.toDoubleOrNull() != null }
            .sortedByDescending { (p, _) -> p.rating?.toDoubleOrNull() ?: 0.0 }
    }
    if (ratedPlayers.isEmpty()) return

    val topId = playerOfTheMatchId ?: ratedPlayers.firstOrNull()?.first?.id

    ScoreSectionCard(
        title = "Player Ratings",
        modifier = modifier.testTag("match_player_ratings_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ratedPlayers.take(12).forEachIndexed { idx, (player, isHome) ->
                val ratingNum = player.rating?.toDoubleOrNull() ?: 0.0
                val ratingColor = when {
                    ratingNum >= 8.0 -> Color(0xFF22C55E)
                    ratingNum >= 7.0 -> ScoreCenterColors.AccentBlue
                    ratingNum >= 6.0 -> Color(0xFFF59E0B)
                    else -> Color(0xFF71717A)
                }
                val isPotm = player.id == topId && idx == 0
                val teamLabel = if (isHome) homeTeamName else awayTeamName

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { onPlayerClick(player) }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("player_rating_row_${player.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerAvatarPortrait(
                        name = player.name,
                        photoUrl = player.photoUrl,
                        size = 34.dp,
                        jerseyNumber = player.jerseyNumber.takeIf { it.isNotBlank() },
                        ringColor = if (isHome) ScoreCenterColors.AccentBlue else Color(0xFFF59E0B),
                        ringWidth = 1.2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = player.name,
                                color = ScoreCenterColors.TextWhite,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isPotm) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(0xFFFBBF24).copy(alpha = 0.2f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "POTM",
                                        color = Color(0xFFFBBF24),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                        val subParts = buildList {
                            add(teamLabel)
                            if (player.position.isNotBlank()) add(player.position)
                            player.minutesPlayed?.let { add("${it}'") }
                            if (player.goals > 0) add("${player.goals}G")
                            if (player.assists > 0) add("${player.assists}A")
                        }
                        Text(
                            text = subParts.joinToString(" · "),
                            color = ScoreCenterColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ratingColor)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = player.rating.orEmpty(),
                            color = Color.Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                if (idx < minOf(ratedPlayers.size, 12) - 1) {
                    HorizontalDivider(color = ScoreCenterColors.Divider)
                }
            }
        }
    }
}
