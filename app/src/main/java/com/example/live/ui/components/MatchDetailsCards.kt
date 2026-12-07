package com.example.live.ui.components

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.live.data.models.FootballMatch
import com.example.live.data.models.HeadToHeadSummary
import com.example.live.data.models.KeyPlayerComparison
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.MatchEventType
import com.example.live.data.models.MatchHighlightClip
import com.example.live.data.models.MatchPlayer
import com.example.live.data.models.MatchTimelineEvent
import com.example.live.data.models.PredictionChoice
import com.example.live.data.models.TeamFormSummary
import com.example.live.data.models.TeamLineup
import com.example.live.data.models.TeamSide
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun PredictionsCard(
    match: FootballMatch,
    selectedPrediction: PredictionChoice?,
    onSelectPrediction: (PredictionChoice) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val predictionsTitle = when (strings.language) {
        AppLanguage.AR -> "التوقعات"
        AppLanguage.FR -> "Pronostics"
        AppLanguage.EN -> "Predictions"
    }
    val homeLabel = when (strings.language) {
        AppLanguage.AR -> "أصحاب الأرض"
        AppLanguage.FR -> "Domicile"
        AppLanguage.EN -> "Home"
    }
    val awayLabel = when (strings.language) {
        AppLanguage.AR -> "الضيف"
        AppLanguage.FR -> "Extérieur"
        AppLanguage.EN -> "Away"
    }
    ScoreSectionCard(
        title = predictionsTitle,
        modifier = modifier.testTag("predictions_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = strings.highlightWhoWillWinTitle,
                color = ScoreCenterColors.TextWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PredictionCircleButton(
                    label = homeLabel,
                    isSelected = selectedPrediction == PredictionChoice.HOME,
                    onClick = { onSelectPrediction(PredictionChoice.HOME) },
                    testTag = "predict_home_button"
                ) {
                    val isHomeSelected = selectedPrediction == PredictionChoice.HOME
                    if (!match.homeTeam.logoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = match.homeTeam.logoUrl,
                            contentDescription = match.homeTeam.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(30.dp)
                        )
                    } else {
                        Text(
                            text = match.homeTeam.name.take(2).uppercase(),
                            color = if (isHomeSelected) Color.Black else ScoreCenterColors.TextWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                PredictionCircleButton(
                    label = strings.highlightDrawOption,
                    isSelected = selectedPrediction == PredictionChoice.DRAW,
                    onClick = { onSelectPrediction(PredictionChoice.DRAW) },
                    testTag = "predict_draw_button"
                ) {
                    val isDrawSelected = selectedPrediction == PredictionChoice.DRAW
                    Text(
                        text = "X",
                        color = if (isDrawSelected) Color.Black else ScoreCenterColors.TextWhite,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                PredictionCircleButton(
                    label = awayLabel,
                    isSelected = selectedPrediction == PredictionChoice.AWAY,
                    onClick = { onSelectPrediction(PredictionChoice.AWAY) },
                    testTag = "predict_away_button"
                ) {
                    val isAwaySelected = selectedPrediction == PredictionChoice.AWAY
                    if (!match.awayTeam.logoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = match.awayTeam.logoUrl,
                            contentDescription = match.awayTeam.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(30.dp)
                        )
                    } else {
                        Text(
                            text = match.awayTeam.name.take(2).uppercase(),
                            color = if (isAwaySelected) Color.Black else ScoreCenterColors.TextWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            if (selectedPrediction != null) {
                Spacer(modifier = Modifier.height(12.dp))
                val homePct = if (selectedPrediction == PredictionChoice.HOME) "54%" else "48%"
                val drawPct = if (selectedPrediction == PredictionChoice.DRAW) "28%" else "22%"
                val awayPct = if (selectedPrediction == PredictionChoice.AWAY) "34%" else "30%"
                Text(
                    text = "${match.homeTeam.name} $homePct  ·  ${strings.highlightDrawOption} $drawPct  ·  ${match.awayTeam.name} $awayPct",
                    color = ScoreCenterColors.AccentBlue,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(5) { idx ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (idx == 0) ScoreCenterColors.AccentBlue else Color(0xFF475569)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun PredictionCircleButton(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    iconContent: @Composable () -> Unit
) {
    val popScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isSelected) 1.06f else 1f,
        label = "pred_scale"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .graphicsLayer {
                    scaleX = popScale
                    scaleY = popScale
                }
                .clip(CircleShape)
                .background(if (isSelected) Color.White else Color(0xFF202026)),
            contentAlignment = Alignment.Center
        ) {
            iconContent()
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = if (isSelected) Color.White else ScoreCenterColors.TextMuted,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun MatchInfoCard(
    match: FootballMatch,
    roundLabel: String?,
    venue: String?,
    referee: String? = null,
    attendance: String? = null,
    primaryChannel: LiveChannel?,
    onWatchClick: () -> Unit,
    onAddScheduleClick: () -> Unit,
    onCompetitionClick: (() -> Unit)? = null,
    isRecommended: Boolean = false,
    isConfirmedMatch: Boolean = false,
    isUncertainMatch: Boolean = false,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val fullDateFormatted = remember(match.kickoffEpochSeconds, match.dateKey) {
        if (match.kickoffEpochSeconds > 0L) {
            SimpleDateFormat("EEEE, d MMM yyyy", Locale.getDefault()).apply {
                timeZone = TimeZone.getDefault()
            }.format(Date(match.kickoffEpochSeconds * 1000L))
        } else {
            match.dateKey
        }
    }
    val infoTitle = when (strings.language) {
        AppLanguage.AR -> "معلومات المباراة"
        AppLanguage.FR -> "Infos du match"
        AppLanguage.EN -> "Match Information"
    }
    val addScheduleLabel = when (strings.language) {
        AppLanguage.AR -> "أضف للجدول"
        AppLanguage.FR -> "Ajouter au calendrier"
        AppLanguage.EN -> "Add to Schedule"
    }

    ScoreSectionCard(
        title = infoTitle,
        modifier = modifier.testTag("match_info_card")
    ) {
        // Row 1: Date & Time + Add to Schedule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = infoTitle,
                tint = ScoreCenterColors.AccentBlue,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fullDateFormatted,
                    color = ScoreCenterColors.TextWhite,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = match.localKickoffTimeFormatted,
                    color = ScoreCenterColors.TextMuted,
                    fontSize = 12.sp
                )
            }
            Text(
                text = addScheduleLabel,
                color = ScoreCenterColors.AccentBlue,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable(onClick = onAddScheduleClick)
                    .padding(4.dp)
            )
        }

        HorizontalDivider(color = ScoreCenterColors.Divider)

        // Row 2: Competition & Round
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .let { base ->
                    if (onCompetitionClick != null) base.clickable(onClick = onCompetitionClick) else base
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!match.competitionLogoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = match.competitionLogoUrl,
                    contentDescription = match.competitionName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.SportsSoccer,
                    contentDescription = match.competitionName,
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = roundLabel ?: match.competitionName,
                    color = ScoreCenterColors.TextWhite,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = listOfNotNull(
                        match.competitionName,
                        match.competitionCountry.takeIf { it.isNotBlank() }
                    ).joinToString(", "),
                    color = if (onCompetitionClick != null) ScoreCenterColors.AccentBlue else ScoreCenterColors.TextMuted,
                    fontSize = 12.sp
                )
            }
        }

        if (!venue.isNullOrBlank()) {
            HorizontalDivider(color = ScoreCenterColors.Divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = "Stadium",
                    tint = ScoreCenterColors.AccentBlue,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = venue,
                    color = ScoreCenterColors.TextWhite,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!referee.isNullOrBlank()) {
            HorizontalDivider(color = ScoreCenterColors.Divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = "Referee",
                    tint = ScoreCenterColors.AccentBlue,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = referee,
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (strings.language) {
                            AppLanguage.AR -> "الحكم"
                            AppLanguage.FR -> "Arbitre"
                            AppLanguage.EN -> "Referee"
                        },
                        color = ScoreCenterColors.TextMuted,
                        fontSize = 11.5.sp
                    )
                }
            }
        }

        if (!attendance.isNullOrBlank()) {
            HorizontalDivider(color = ScoreCenterColors.Divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = "Attendance",
                    tint = ScoreCenterColors.AccentBlue,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attendance,
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (strings.language) {
                            AppLanguage.AR -> "الحضور الجماهيري"
                            AppLanguage.FR -> "Affluence"
                            AppLanguage.EN -> "Attendance"
                        },
                        color = ScoreCenterColors.TextMuted,
                        fontSize = 11.5.sp
                    )
                }
            }
        }

        HorizontalDivider(color = ScoreCenterColors.Divider)

        // Row 4: Watch Match Now (confirmed/matched live channel)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onWatchClick)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("match_info_watch_row"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (primaryChannel != null) {
                ChannelLogoBadge(channel = primaryChannel, sizeDp = 28)
            } else {
                Icon(
                    imageVector = Icons.Rounded.Tv,
                    contentDescription = strings.watchNow,
                    tint = ScoreCenterColors.AccentBlue,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when (strings.language) {
                            AppLanguage.AR -> "شاهد المباراة الآن"
                            AppLanguage.FR -> "Regarder le match"
                            AppLanguage.EN -> "Watch Match Now"
                        },
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (primaryChannel != null && isRecommended) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(ScoreCenterColors.AccentBlue.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("match_info_recommended_badge")
                        ) {
                            Text(
                                text = strings.recommendedBadge,
                                color = ScoreCenterColors.AccentBlue,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                val channelSubtitle = when {
                    primaryChannel == null -> when (strings.language) {
                        AppLanguage.AR -> "لا توجد قناة مؤكدة بعد · اضغط للاختيار"
                        AppLanguage.FR -> "Aucune chaîne confirmée · Appuyer pour lier"
                        AppLanguage.EN -> "No confirmed channel available · Tap to assign"
                    }
                    !primaryChannel.isPlayableInApp || primaryChannel.playbackStatus == com.example.live.data.api.ArabicSportsCatalog.STATUS_UNAVAILABLE ->
                        "${primaryChannel.name} · " + when (strings.language) {
                            AppLanguage.AR -> "البث غير متاح"
                            AppLanguage.FR -> "Flux indisponible"
                            AppLanguage.EN -> "Stream unavailable"
                        }
                    isConfirmedMatch -> "${primaryChannel.name} · " + when (strings.language) {
                        AppLanguage.AR -> "بث مؤكّد"
                        AppLanguage.FR -> "Diffusion confirmée"
                        AppLanguage.EN -> "Confirmed broadcast"
                    }
                    isUncertainMatch -> "${primaryChannel.name} · " + when (strings.language) {
                        AppLanguage.AR -> "ناقل محتمل"
                        AppLanguage.FR -> "Diffuseur probable"
                        AppLanguage.EN -> "Possible match"
                    }
                    else -> primaryChannel.name
                }
                Text(
                    text = channelSubtitle,
                    color = if (primaryChannel != null) ScoreCenterColors.AccentBlue else ScoreCenterColors.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun KeyPlayersCard(
    comparisons: List<KeyPlayerComparison>,
    onPlayerClick: ((com.example.live.data.models.KeyPlayerSpotlight, Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf("Attack") }
    val active = comparisons.firstOrNull { it.category.equals(selectedCategory, ignoreCase = true) }
        ?: comparisons.firstOrNull()

    ScoreSectionCard(
        title = "Key Players",
        modifier = modifier.testTag("key_players_card")
    ) {
        // 3 sub-tabs: Attack | Midfield | Defense
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("Attack", "Midfield", "Defense").forEach { cat ->
                val isSelected = cat.equals(selectedCategory, ignoreCase = true)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedCategory = cat }
                        .padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = cat,
                        color = if (isSelected) ScoreCenterColors.TextWhite else ScoreCenterColors.TextMuted,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (isSelected) ScoreCenterColors.AccentBlue else ScoreCenterColors.Divider)
                    )
                }
            }
        }

        if (active == null || (active.homePlayer == null && active.awayPlayer == null)) {
            Text(
                text = "Key player comparisons appear once squad stats load.",
                color = ScoreCenterColors.TextMuted,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            val h = active.homePlayer
            val a = active.awayPlayer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Home Player Face
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .let { base ->
                            if (h != null && onPlayerClick != null) base.clickable { onPlayerClick(h, true) } else base
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PlayerAvatarPortrait(
                        name = h?.name ?: "Home",
                        photoUrl = h?.photoUrl,
                        size = 74.dp,
                        ringColor = ScoreCenterColors.AccentBlue,
                        ringWidth = 1.5.dp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = h?.name ?: "TBA",
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Center Stat Pills (Goals / Assists / Appearances)
                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .padding(horizontal = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KeyPlayerStatPillRow(
                        homeVal = (h?.goals ?: 0).toString(),
                        label = "Goals",
                        awayVal = (a?.goals ?: 0).toString()
                    )
                    KeyPlayerStatPillRow(
                        homeVal = (h?.assists ?: 0).toString(),
                        label = "Assists",
                        awayVal = (a?.assists ?: 0).toString()
                    )
                    KeyPlayerStatPillRow(
                        homeVal = (h?.appearances ?: 0).toString(),
                        label = "Apps",
                        awayVal = (a?.appearances ?: 0).toString()
                    )
                }

                // Away Player Face
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .let { base ->
                            if (a != null && onPlayerClick != null) base.clickable { onPlayerClick(a, false) } else base
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PlayerAvatarPortrait(
                        name = a?.name ?: "Away",
                        photoUrl = a?.photoUrl,
                        size = 74.dp,
                        ringColor = Color(0xFFF59E0B),
                        ringWidth = 1.5.dp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = a?.name ?: "TBA",
                        color = ScoreCenterColors.TextWhite,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyPlayerStatPillRow(
    homeVal: String,
    label: String,
    awayVal: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .width(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ScoreCenterColors.StatBoxDark)
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = homeVal,
                color = ScoreCenterColors.TextWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = label,
            color = ScoreCenterColors.TextMuted,
            fontSize = 11.5.sp,
            textAlign = TextAlign.Center
        )
        Box(
            modifier = Modifier
                .width(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ScoreCenterColors.StatBoxDark)
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = awayVal,
                color = ScoreCenterColors.TextWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun RecentFormCard(
    homeTeamName: String,
    awayTeamName: String,
    homeForm: TeamFormSummary?,
    awayForm: TeamFormSummary?,
    onSeeMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (homeForm == null && awayForm == null) return

    ScoreSectionCard(
        title = "Form",
        modifier = modifier.testTag("recent_form_card")
    ) {
        // Last 5 Results Crests + Colored Score Pills (matching Screenshot 23-06-49)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                homeForm?.recentMatches.orEmpty().take(5).forEach { m ->
                    FormMatchMiniBadge(m)
                }
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(44.dp)
                    .background(ScoreCenterColors.Divider)
            )
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                awayForm?.recentMatches.orEmpty().take(5).forEach { m ->
                    FormMatchMiniBadge(m)
                }
            }
        }

        HorizontalDivider(color = ScoreCenterColors.Divider)
        FormSampleHeaderRow(
            leftText = "Last ${homeForm?.sampleSize ?: 5} matches",
            rightText = "Last ${awayForm?.sampleSize ?: 5} matches"
        )
        HorizontalDivider(color = ScoreCenterColors.Divider)
        FormCompareRow(
            leftText = "${homeForm?.wins ?: 0} (${homeForm?.winPct ?: 0}%)",
            label = "Won match",
            rightText = "${awayForm?.wins ?: 0} (${awayForm?.winPct ?: 0}%)"
        )
        HorizontalDivider(color = ScoreCenterColors.Divider)
        FormCompareRow(
            leftText = "${homeForm?.bothTeamsScored ?: 0} (${homeForm?.bothTeamsScoredPct ?: 0}%)",
            label = "Both teams scored",
            rightText = "${awayForm?.bothTeamsScored ?: 0} (${awayForm?.bothTeamsScoredPct ?: 0}%)"
        )
        HorizontalDivider(color = ScoreCenterColors.Divider)

        val hCon = homeForm?.goalsConcededAvg ?: 0.0
        val aCon = awayForm?.goalsConcededAvg ?: 0.0
        FormCompareRow(
            leftText = String.format(Locale.US, "%.1f", hCon),
            label = "Goals conceded",
            rightText = String.format(Locale.US, "%.1f", aCon),
            highlightLeft = hCon < aCon,
            highlightRight = aCon < hCon
        )
        HorizontalDivider(color = ScoreCenterColors.Divider)

        val hExp = homeForm?.expectedGoalsAvg ?: 0.0
        val aExp = awayForm?.expectedGoalsAvg ?: 0.0
        FormCompareRow(
            leftText = String.format(Locale.US, "%.2f", hExp),
            label = "Goals scored avg",
            rightText = String.format(Locale.US, "%.2f", aExp),
            highlightLeft = hExp > aExp,
            highlightRight = aExp > hExp
        )

        HorizontalDivider(color = ScoreCenterColors.Divider)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSeeMore)
                .padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "See more",
                color = ScoreCenterColors.TextMuted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun FormMatchMiniBadge(item: com.example.live.data.models.RecentFormMatch) {
    val pillColor = when (item.result.uppercase(Locale.US)) {
        "W" -> ScoreCenterColors.WinGreen
        "L" -> ScoreCenterColors.LossRed
        else -> ScoreCenterColors.DrawYellow
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(34.dp)
    ) {
        if (!item.opponentLogoUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.opponentLogoUrl,
                contentDescription = item.opponentName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(ScoreCenterColors.CardHeaderBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.opponentName.take(2).uppercase(),
                    color = ScoreCenterColors.TextWhite,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(pillColor)
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(
                text = item.scoreLabel,
                color = Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun HeadToHeadCard(
    match: FootballMatch,
    headToHead: HeadToHeadSummary?,
    modifier: Modifier = Modifier
) {
    if (headToHead == null) return
    val strings = LocalAppStrings.current
    val compTitle = when (strings.language) {
        AppLanguage.AR -> "المواجهات المباشرة"
        AppLanguage.FR -> "Confrontations directes"
        AppLanguage.EN -> "Comparison"
    }
    val winsLabel = when (strings.language) {
        AppLanguage.AR -> "فوز"
        AppLanguage.FR -> "Victoires"
        AppLanguage.EN -> "Wins"
    }
    val drawsLabel = when (strings.language) {
        AppLanguage.AR -> "تعادل"
        AppLanguage.FR -> "Nuls"
        AppLanguage.EN -> "Draws"
    }

    ScoreSectionCard(
        title = compTitle,
        modifier = modifier.testTag("head_to_head_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TeamBadge(logoUrl = match.homeTeam.logoUrl, teamName = match.homeTeam.name, sizeDp = 44)
            H2HMetricColumn(value = headToHead.homeWins.toString(), label = winsLabel)
            H2HMetricColumn(value = headToHead.draws.toString(), label = drawsLabel)
            H2HMetricColumn(value = headToHead.awayWins.toString(), label = winsLabel)
            TeamBadge(logoUrl = match.awayTeam.logoUrl, teamName = match.awayTeam.name, sizeDp = 44)
        }
    }
}

@Composable
private fun H2HMetricColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = ScoreCenterColors.TextWhite,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = ScoreCenterColors.TextMuted,
            fontSize = 11.5.sp
        )
    }
}

@Composable
fun MatchHighlightsCard(
    highlights: List<MatchHighlightClip>,
    onPlayHighlight: (MatchHighlightClip) -> Unit,
    modifier: Modifier = Modifier
) {
    if (highlights.isEmpty()) return
    val strings = LocalAppStrings.current

    ScoreSectionCard(
        title = strings.matchHighlightsTitle,
        modifier = modifier.testTag("match_highlights_card")
    ) {
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(highlights, key = { it.id }) { clip ->
                Column(
                    modifier = Modifier
                        .width(226.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ScoreCenterColors.CardHeaderBg)
                        .border(1.dp, ScoreCenterColors.Divider, RoundedCornerShape(12.dp))
                        .minimumInteractiveComponentSize()
                        .clickable { onPlayHighlight(clip) }
                        .testTag("match_highlight_item_${clip.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .background(Color(0xFF10131C)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!clip.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = clip.thumbnailUrl,
                                contentDescription = clip.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(Color.Black.copy(alpha = 0.28f))
                        )
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.94f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "${strings.watchHighlightsAction}: ${clip.title}",
                                tint = Color.Black,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        if (!clip.minute.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xE6141822))
                                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                    .testTag("highlight_minute_badge_${clip.id}")
                            ) {
                                Text(
                                    text = clip.minute,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xE6141822))
                                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                .testTag("highlight_beyond_badge_${clip.id}")
                        ) {
                            Text(
                                text = "BEYOND",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        }
                        if (!clip.durationLabel.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.Black.copy(alpha = 0.82f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testTag("highlight_duration_${clip.id}")
                            ) {
                                Text(
                                    text = clip.durationLabel,
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = clip.title,
                            color = ScoreCenterColors.TextWhite,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!clip.descriptionSummary.isNullOrBlank()) {
                            Text(
                                text = clip.descriptionSummary,
                                color = ScoreCenterColors.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = ScoreCenterColors.AccentBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = strings.watchHighlightsAction,
                                color = ScoreCenterColors.AccentBlue,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubstitutedPlayersCard(
    teamName: String,
    lineup: TeamLineup?,
    timelineEvents: List<MatchTimelineEvent>,
    selectedSide: TeamSide,
    onPlayerClick: (MatchPlayer) -> Unit,
    modifier: Modifier = Modifier
) {
    val subEvents = remember(timelineEvents, selectedSide) {
        timelineEvents.filter {
            it.type == MatchEventType.SUBSTITUTION && it.teamSide == selectedSide
        }
    }
    val subbedInPlayers = remember(lineup) {
        lineup?.subbedInPlayers.orEmpty()
    }
    if (subEvents.isEmpty() && subbedInPlayers.isEmpty()) return

    val playerByName = remember(lineup) {
        buildMap {
            lineup?.let { l ->
                (l.starters + l.subbedInPlayers + l.benchPlayers).forEach { p ->
                    put(p.name.lowercase(Locale.US), p)
                }
            }
        }
    }

    ScoreSectionCard(
        title = "Substitutions · $teamName",
        modifier = modifier.testTag("substituted_players_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (subEvents.isNotEmpty()) {
                subEvents.forEachIndexed { idx, ev ->
                    val inName = ev.playerName?.takeIf { it.isNotBlank() } ?: ev.title
                    val outName = ev.assistPlayerName?.takeIf { it.isNotBlank() } ?: ev.subtitle
                    val inPlayer = playerByName[inName.lowercase(Locale.US)]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ScoreCenterColors.CardHeaderBg)
                            .let { base ->
                                if (inPlayer != null) base.clickable { onPlayerClick(inPlayer) } else base
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("sub_event_row_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ScoreCenterColors.StatBoxDark)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = ev.minute.ifBlank { "Sub" },
                                color = ScoreCenterColors.AccentBlue,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "↑ $inName",
                                color = Color(0xFF4ADE80),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!outName.isNullOrBlank()) {
                                Text(
                                    text = "↓ $outName",
                                    color = Color(0xFFF87171),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                subbedInPlayers.forEachIndexed { idx, p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ScoreCenterColors.CardHeaderBg)
                            .clickable { onPlayerClick(p) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("sub_player_row_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ScoreCenterColors.StatBoxDark)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = p.subMinute?.takeIf { it.isNotBlank() } ?: "Sub",
                                color = ScoreCenterColors.AccentBlue,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "↑ ${p.name}",
                                color = Color(0xFF4ADE80),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!p.replacedPlayerName.isNullOrBlank()) {
                                Text(
                                    text = "↓ ${p.replacedPlayerName}",
                                    color = Color(0xFFF87171),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
