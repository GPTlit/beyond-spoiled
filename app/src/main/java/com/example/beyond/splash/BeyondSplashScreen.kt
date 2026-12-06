package com.example.beyond.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Animated "beyond" splash screen (Jetpack Compose, Material3).
 */
@Composable
fun BeyondSplashScreen(onFinished: () -> Unit) {
    val word = "beyond"
    val letters = remember { word.toList() }

    val letterProgress = remember { letters.map { Animatable(0f) } }
    val shimmer = remember { Animatable(-0.4f) }
    val edgeGlow = remember { Animatable(0f) }
    val screenAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        // 1. Staggered letter entrance
        coroutineScope {
            letterProgress.forEachIndexed { index, anim ->
                launch {
                    delay(index * 120L)
                    anim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
        // 2. Shimmer sweep + 3. rainbow edge
        coroutineScope {
            launch {
                shimmer.animateTo(
                    targetValue = letters.size + 0.4f,
                    animationSpec = tween(durationMillis = 1200, easing = LinearEasing)
                )
            }
            launch { edgeGlow.animateTo(1f, tween(900)) }
        }
        delay(250)
        // 4. Exit
        screenAlpha.animateTo(0f, tween(450))
        onFinished()
    }

    val fontSize = 72.sp
    val letterWidthPx = with(LocalDensity.current) { fontSize.toPx() * 0.62f }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .graphicsLayer { alpha = screenAlpha.value }
                .testTag("beyond_splash_screen"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                // Rainbow edge on the left of the "b" (inspired by the logo)
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(64.dp)
                        .graphicsLayer {
                            alpha = edgeGlow.value
                            scaleY = edgeGlow.value
                        }
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFFFFD54F),
                                    Color(0xFFFF7043),
                                    Color(0xFFAB47BC),
                                    Color(0xFF42A5F5)
                                )
                            )
                        )
                )

                letters.forEachIndexed { index, char ->
                    val p = letterProgress[index].value

                    // Highlight band position, in this letter's local pixel space
                    val center = (shimmer.value - index) * letterWidthPx
                    val band = (letterWidthPx * 1.2f).coerceAtLeast(1f)
                    val brush = Brush.linearGradient(
                        colors = listOf(SilverBase, SilverHighlight, SilverBase),
                        start = Offset(center - band, 0f),
                        end = Offset(center + band, 0f),
                        tileMode = TileMode.Clamp
                    )

                    Text(
                        text = char.toString(),
                        style = TextStyle(
                            brush = brush,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = (-1).sp
                        ),
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = p
                                translationY = (1f - p) * 80.dp.toPx()
                                val s = 0.55f + 0.45f * p
                                scaleX = s
                                scaleY = s
                                rotationZ = (1f - p) * (if (index % 2 == 0) -14f else 14f)
                            }
                            .drawBehind {
                                // soft glow behind each letter as it lands
                                if (size.minDimension > 0f && size.maxDimension > 0f) {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            listOf(Color.White.copy(alpha = 0.10f * p), Color.Transparent)
                                        ),
                                        radius = size.maxDimension
                                    )
                                }
                            }
                    )
                }
            }
        }
    }
}

private val SilverBase = Color(0xFF9EA3A8)
private val SilverHighlight = Color(0xFFFFFFFF)
