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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.prefs.LocalAppStrings
import com.example.ui.tv.tvFocusable
import kotlin.math.roundToInt

@Composable
fun BeyondTvNavigationRail(
    currentRoute: String,
    onNavigate: (Screen) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenPairPhone: (() -> Unit)? = null,
    onOpenBluetoothAudio: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(colorScheme.surface)
            .testTag("beyond_tv_navigation_rail")
    ) {
        Column(
            modifier = Modifier
                .width(96.dp)
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "beyond",
                    color = colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                TvRailVectorItem(
                    icon = Icons.Default.Search,
                    label = "Search",
                    isSelected = currentRoute == Screen.Search.route,
                    onClick = { onNavigate(Screen.Search) },
                    testTag = "nav_search"
                )
                TvRailDrawableItem(
                    iconRes = R.drawable.ic_nav_home,
                    label = strings.navHome,
                    isSelected = currentRoute == Screen.Home.route,
                    onClick = { onNavigate(Screen.Home) },
                    testTag = "nav_home"
                )
                TvRailDrawableItem(
                    iconRes = R.drawable.ic_nav_movies,
                    label = strings.navMovies,
                    isSelected = currentRoute == Screen.Movies.route,
                    onClick = { onNavigate(Screen.Movies) },
                    testTag = "nav_movies"
                )
                TvRailVectorItem(
                    icon = Icons.Rounded.LiveTv,
                    label = strings.navLive,
                    isSelected = currentRoute == Screen.Live.route,
                    onClick = { onNavigate(Screen.Live) },
                    testTag = "nav_live"
                )
                TvRailDrawableItem(
                    iconRes = R.drawable.ic_nav_anime,
                    label = strings.navAnime,
                    isSelected = currentRoute == Screen.Anime.route,
                    onClick = { onNavigate(Screen.Anime) },
                    testTag = "nav_anime"
                )
                TvRailDrawableItem(
                    iconRes = R.drawable.ic_nav_downloads,
                    label = strings.navDownloads,
                    isSelected = currentRoute == Screen.Downloads.route,
                    onClick = { onNavigate(Screen.Downloads) },
                    testTag = "nav_downloads"
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onOpenBluetoothAudio != null) {
                    TvRailVectorItem(
                        icon = Icons.Default.Headphones,
                        label = "Audio",
                        isSelected = false,
                        onClick = onOpenBluetoothAudio,
                        testTag = "tv_bluetooth_button"
                    )
                }
                if (onOpenPairPhone != null) {
                    TvRailVectorItem(
                        icon = Icons.Default.QrCode2,
                        label = "Pair",
                        isSelected = false,
                        onClick = onOpenPairPhone,
                        testTag = "tv_pair_phone_button"
                    )
                }
                TvRailVectorItem(
                    icon = Icons.Default.Person,
                    label = strings.profileTitle,
                    isSelected = false,
                    onClick = onOpenProfile,
                    testTag = "tv_nav_profile"
                )
            }
        }

        VerticalDivider(
            thickness = 0.8.dp,
            color = colorScheme.outlineVariant
        )
    }
}

@Composable
private fun TvRailDrawableItem(
    iconRes: Int,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentColor = if (isSelected) colorScheme.onPrimary else colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) colorScheme.primary else Color.Transparent)
            .tvFocusable(shape = RoundedCornerShape(12.dp), focusBorderColor = colorScheme.onSurface)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 10.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvRailVectorItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentColor = if (isSelected) colorScheme.onPrimary else colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) colorScheme.primary else Color.Transparent)
            .tvFocusable(shape = RoundedCornerShape(12.dp), focusBorderColor = colorScheme.onSurface)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 10.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BeyondBottomNavigation(
    currentRoute: String,
    onNavigate: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    pagerPosition: Float? = null,
    pagerPositionProvider: (() -> Float?)? = null
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val activeIndex = when (currentRoute) {
        Screen.Home.route -> 0
        Screen.Movies.route -> 1
        Screen.Live.route -> 2
        Screen.Anime.route -> 3
        Screen.Downloads.route -> 4
        else -> 0
    }
    val fallbackIndex = animateFloatAsState(
        targetValue = activeIndex.toFloat(),
        animationSpec = if (runtimeConfig.enableRichMotion) {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        } else {
            androidx.compose.animation.core.snap()
        },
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

            // Sliding top pill indicator evaluated in Draw phase via graphicsLayer (zero recomposition per drag frame)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            val pos = pagerPositionProvider?.invoke()
                                ?: pagerPosition
                                ?: fallbackIndex.value
                            val pxPerSlot = slotWidth.toPx()
                            val startPx = pillCenterOffset.toPx()
                            translationX = startPx + pos * pxPerSlot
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
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val contentColor = if (runtimeConfig.enableRichMotion) {
        animateColorAsState(
            targetValue = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
            animationSpec = tween(durationMillis = 160),
            label = "nav_color_$testTag"
        ).value
    } else {
        if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant
    }
    val iconScale = if (runtimeConfig.enableRichMotion) {
        animateFloatAsState(
            targetValue = if (isSelected) 1.12f else 1.0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "nav_scale_$testTag"
        ).value
    } else {
        if (isSelected) 1.08f else 1.0f
    }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .tvFocusable(shape = RoundedCornerShape(10.dp), focusScale = 1.04f)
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
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val contentColor = if (runtimeConfig.enableRichMotion) {
        animateColorAsState(
            targetValue = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
            animationSpec = tween(durationMillis = 160),
            label = "nav_color_$testTag"
        ).value
    } else {
        if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant
    }
    val iconScale = if (runtimeConfig.enableRichMotion) {
        animateFloatAsState(
            targetValue = if (isSelected) 1.12f else 1.0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "nav_scale_$testTag"
        ).value
    } else {
        if (isSelected) 1.08f else 1.0f
    }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .tvFocusable(shape = RoundedCornerShape(10.dp), focusScale = 1.04f)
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
