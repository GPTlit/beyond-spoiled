package com.example.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.prefs.LocalAppStrings
import kotlin.math.roundToInt

@Composable
fun BeyondBottomNavigation(
    currentRoute: String,
    onNavigate: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    pagerPosition: Float? = null
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    val activeIndex = when (currentRoute) {
        Screen.Home.route -> 0
        Screen.Movies.route -> 1
        Screen.Live.route -> 2
        Screen.Anime.route -> 3
        Screen.Downloads.route -> 4
        else -> 0
    }
    val smoothTarget = pagerPosition ?: activeIndex.toFloat()
    val animatedIndex by animateFloatAsState(
        targetValue = smoothTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bottom_nav_indicator"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colorScheme.surface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(
            thickness = 0.8.dp,
            color = colorScheme.outline
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val slotWidth = maxWidth / 5f
            val pillWidth = 28.dp
            val pillCenterOffset = (slotWidth - pillWidth) / 2f

            // Sliding top pill indicator synced with swipe / selection
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .offset {
                            val pxPerSlot = slotWidth.toPx()
                            val startPx = pillCenterOffset.toPx()
                            IntOffset((startPx + animatedIndex * pxPerSlot).roundToInt(), 0)
                        }
                        .width(pillWidth)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                        .background(colorScheme.primary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Home
                NavItem(
                    iconRes = R.drawable.ic_nav_home,
                    label = strings.navHome,
                    isSelected = currentRoute == Screen.Home.route,
                    onClick = { onNavigate(Screen.Home) },
                    testTag = "nav_home",
                    modifier = Modifier.weight(1f)
                )

                // 2. Movies
                NavItem(
                    iconRes = R.drawable.ic_nav_movies,
                    label = strings.navMovies,
                    isSelected = currentRoute == Screen.Movies.route,
                    onClick = { onNavigate(Screen.Movies) },
                    testTag = "nav_movies",
                    modifier = Modifier.weight(1f)
                )

                // 3. LIVE
                VectorNavItem(
                    icon = Icons.Rounded.LiveTv,
                    label = strings.navLive,
                    isSelected = currentRoute == Screen.Live.route,
                    onClick = { onNavigate(Screen.Live) },
                    testTag = "nav_live",
                    modifier = Modifier.weight(1f)
                )

                // 4. Anime
                NavItem(
                    iconRes = R.drawable.ic_nav_anime,
                    label = strings.navAnime,
                    isSelected = currentRoute == Screen.Anime.route,
                    onClick = { onNavigate(Screen.Anime) },
                    testTag = "nav_anime",
                    modifier = Modifier.weight(1f)
                )

                // 5. Downloads
                NavItem(
                    iconRes = R.drawable.ic_nav_downloads,
                    label = strings.navDownloads,
                    isSelected = currentRoute == Screen.Downloads.route,
                    onClick = { onNavigate(Screen.Downloads) },
                    testTag = "nav_downloads",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun NavItem(
    iconRes: Int,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 180),
        label = "nav_color_$testTag"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.12f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "nav_scale_$testTag"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                letterSpacing = (-0.1).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VectorNavItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 180),
        label = "nav_color_$testTag"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.12f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "nav_scale_$testTag"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                letterSpacing = (-0.1).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
