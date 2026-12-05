package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.ButtonDarkGray
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun BeyondWaveLoader(
    modifier: Modifier = Modifier,
    width: Dp = 84.dp,
    height: Dp = 18.dp,
    fontSizeSp: Float = 16f,
    subtitle: String? = null,
    tint: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val wordGap = if (fontSizeSp < 12f) 2.dp else 4.dp

    if (!runtimeConfig.enableInfiniteAnimations) {
        Column(
            modifier = modifier.testTag("beyond_infinity_loader"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "beyond",
                color = tint,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = if (fontSizeSp < 12f) 0.9.sp else 1.4.sp
            )
            Spacer(modifier = Modifier.height(wordGap))
            BeyondInfinityMark(
                width = width,
                height = (height * 0.72f).coerceAtLeast(10.dp),
                tint = tint.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                color = AccentCyan,
                trackColor = tint.copy(alpha = 0.16f),
                modifier = Modifier
                    .width((width * 0.8f).coerceAtLeast(44.dp))
                    .height(2.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    color = subtitleColor,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "beyond_wave_loader")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val wordWave by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_word_shimmer"
    )

    val primaryWave = remember { Path() }
    val echoWave = remember { Path() }

    Column(
        modifier = modifier.testTag("beyond_infinity_loader"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val sweepCenter = wordWave * 200f
        Text(
            text = "beyond",
            style = TextStyle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.50f),
                        tint,
                        tint.copy(alpha = 0.50f)
                    ),
                    start = Offset(sweepCenter - 80f, 0f),
                    end = Offset(sweepCenter + 80f, 0f)
                ),
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = if (fontSizeSp < 12f) 0.9.sp else 1.4.sp
            )
        )

        Spacer(modifier = Modifier.height(wordGap))

        Canvas(
            modifier = Modifier
                .width(width)
                .height(height)
        ) {
            val midY = size.height * 0.5f
            val amp = size.height * 0.34f
            val strokePx = (if (height < 14.dp) 1.5.dp else 2.dp).toPx()
            val samples = 36

            primaryWave.rewind()
            echoWave.rewind()
            for (i in 0..samples) {
                val frac = i.toFloat() / samples.toFloat()
                val x = frac * size.width
                val envelope = sin(frac * PI).toFloat()
                val y1 = midY + sin(frac * 2.5f * PI.toFloat() - phase) * amp * envelope
                val y2 = midY + sin(frac * 2.5f * PI.toFloat() - phase + 1.4f) * (amp * 0.65f) * envelope
                if (i == 0) {
                    primaryWave.moveTo(x, y1)
                    echoWave.moveTo(x, y2)
                } else {
                    primaryWave.lineTo(x, y1)
                    echoWave.lineTo(x, y2)
                }
            }

            drawPath(
                path = echoWave,
                color = AccentCyan.copy(alpha = 0.42f),
                style = Stroke(width = strokePx * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = primaryWave,
                color = tint,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun BeyondInfinityLoader(
    modifier: Modifier = Modifier,
    width: Dp = 84.dp,
    height: Dp = 18.dp,
    fontSizeSp: Float = 16f,
    subtitle: String? = null,
    tint: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    BeyondWaveLoader(
        modifier = modifier,
        width = width.coerceAtMost(96.dp),
        height = height.coerceAtMost(24.dp),
        fontSizeSp = fontSizeSp.coerceAtMost(18f),
        subtitle = subtitle,
        tint = tint,
        subtitleColor = subtitleColor
    )
}

@Composable
fun BeyondInfinityMark(
    modifier: Modifier = Modifier,
    width: Dp = 54.dp,
    height: Dp = 14.dp,
    tint: Color = Color.White
) {
    Canvas(
        modifier = modifier
            .width(width)
            .height(height)
    ) {
        val midY = size.height * 0.5f
        val amp = size.height * 0.36f
        val strokePx = 2.dp.toPx()
        val path = Path()
        val samples = 48
        for (i in 0..samples) {
            val frac = i.toFloat() / samples.toFloat()
            val x = frac * size.width
            val envelope = sin(frac * PI).toFloat()
            val y = midY + sin(frac * 2.4f * PI.toFloat()) * amp * envelope
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun BeyondConnectionErrorView(
    onTryAgain: () -> Unit,
    onGoBack: () -> Unit,
    modifier: Modifier = Modifier,
    goBackLabel: String = "Go Back",
    detailText: String? = null
) {
    val headline = buildAnnotatedString {
        append("Your internet connection is ")
        withStyle(
            SpanStyle(
                color = AccentCyan,
                fontWeight = FontWeight.ExtraBold
            )
        ) {
            append("Beyond")
        }
        append(" our capabilities")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xEE000000))
            .padding(20.dp)
            .testTag("beyond_connection_error_view"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "beyond",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.6.sp
            )
            Spacer(modifier = Modifier.height(3.dp))
            BeyondInfinityMark(tint = Color.White)

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = headline,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 22.sp,
                textAlign = TextAlign.Center
            )

            if (!detailText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = detailText,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onGoBack,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ButtonDarkGray,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("error_go_back_button")
                ) {
                    Text(goBackLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onTryAgain,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.testTag("error_try_again_button")
                ) {
                    Text("Try Again", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
