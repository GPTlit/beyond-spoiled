package com.example.live.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.live.data.models.MatchPlayer
import com.example.live.portraits.PortraitStatus
import com.example.live.portraits.ResolvedPortrait

@Composable
fun PlayerProfileDialog(
    player: MatchPlayer,
    resolvedPortrait: ResolvedPortrait?,
    onDismiss: () -> Unit
) {
    val displayPhoto = resolvedPortrait
        ?.takeIf { it.status == PortraitStatus.VERIFIED }
        ?.let { r -> r.localFullPath ?: r.localThumbPath ?: r.remoteUrl }
        ?: player.photoUrl

    Dialog(onDismissRequest = onDismiss) {
        val cardShape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1A1A1E), Color(0xFF0E0E10))
                    )
                )
                .padding(18.dp)
                .testTag("player_profile_dialog"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF27272C))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = player.position.ifBlank { "PLAYER" },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color(0xFF1B2330))
                        .size(34.dp)
                        .testTag("player_profile_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Player Profile",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            PlayerAvatarPortrait(
                name = player.name,
                photoUrl = displayPhoto,
                size = 110.dp,
                jerseyNumber = player.jerseyNumber.takeIf { it.isNotBlank() },
                countryFlagUrl = player.countryFlagUrl,
                countryFlagEmoji = player.countryFlagEmoji,
                ringColor = ScoreCenterColors.AccentBlue,
                ringWidth = 2.dp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = player.name,
                color = ScoreCenterColors.TextWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val metaParts = buildList {
                player.teamName?.takeIf { it.isNotBlank() }?.let { add(it) }
                player.nationality?.takeIf { it.isNotBlank() }?.let { add(it) }
                player.dateOfBirth?.takeIf { it.isNotBlank() }?.let { add("DOB $it") }
            }
            if (metaParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaParts.joinToString(" · "),
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Stats Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlayerProfileStatTile(
                    label = "Goals",
                    value = player.goals.toString(),
                    accent = Color(0xFF4ADE80),
                    modifier = Modifier.weight(1f)
                )
                PlayerProfileStatTile(
                    label = "Assists",
                    value = player.assists.toString(),
                    accent = ScoreCenterColors.AccentBlue,
                    modifier = Modifier.weight(1f)
                )
                PlayerProfileStatTile(
                    label = "Apps",
                    value = if (player.appearances > 0) player.appearances.toString() else if (player.isStarter) "1" else "-",
                    accent = Color.White,
                    modifier = Modifier.weight(1f)
                )
            }

            if (player.yellowCards > 0 || player.redCards > 0 || !player.rating.isNullOrBlank() || player.minutesPlayed != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!player.rating.isNullOrBlank()) {
                        PlayerProfileStatTile(
                            label = "Rating",
                            value = player.rating,
                            accent = Color(0xFFFBBF24),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (player.minutesPlayed != null) {
                        PlayerProfileStatTile(
                            label = "Mins",
                            value = "${player.minutesPlayed}'",
                            accent = ScoreCenterColors.TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (player.yellowCards > 0 || player.redCards > 0) {
                        PlayerProfileStatTile(
                            label = "Cards",
                            value = "${player.yellowCards}Y / ${player.redCards}R",
                            accent = if (player.redCards > 0) Color(0xFFEF4444) else Color(0xFFFACC15),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            val extraTiles = buildList {
                if (player.shots > 0) add(Triple("Shots", player.shots.toString(), ScoreCenterColors.AccentBlue))
                if (player.chancesCreated > 0) add(Triple("Chances", player.chancesCreated.toString(), Color(0xFF4ADE80)))
                if (player.passesCompleted > 0) add(Triple("Passes", player.passesCompleted.toString(), Color.White))
                if (player.tackles > 0) add(Triple("Tackles", player.tackles.toString(), ScoreCenterColors.AccentBlue))
                if (player.interceptions > 0) add(Triple("Intercept", player.interceptions.toString(), Color(0xFFF59E0B)))
                if (player.recoveries > 0) add(Triple("Recover", player.recoveries.toString(), Color(0xFF4ADE80)))
                if (player.dribbles > 0) add(Triple("Dribbles", player.dribbles.toString(), Color(0xFFFBBF24)))
                if (player.saves > 0) add(Triple("Saves", player.saves.toString(), Color(0xFF4ADE80)))
            }.take(3)
            if (extraTiles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    extraTiles.forEach { (lbl, valStr, tint) ->
                        PlayerProfileStatTile(
                            label = lbl,
                            value = valStr,
                            accent = tint,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerProfileStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1A1A1E))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = ScoreCenterColors.TextMuted,
            fontSize = 11.sp
        )
    }
}
