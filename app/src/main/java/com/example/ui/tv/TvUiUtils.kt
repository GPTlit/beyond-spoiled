package com.example.ui.tv

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.performance.LocalAdaptiveRuntimeConfig

/**
 * Adds a high-contrast 10-foot TV focus border + subtle zoom when focused via D-pad or keyboard.
 * Place BEFORE `.clickable(...)` so Compose attaches focus handling without double focus stops.
 */
@Composable
fun Modifier.tvFocusable(
    shape: Shape = RoundedCornerShape(12.dp),
    focusBorderColor: Color = MaterialTheme.colorScheme.primary,
    borderWidth: Dp = 2.5.dp,
    focusScale: Float = 1.035f,
    addStandaloneFocusable: Boolean = false
): Modifier {
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    var isFocused by remember { mutableStateOf(false) }

    val focusAware = this
        .onFocusChanged { state -> isFocused = state.isFocused }
        .let { base -> if (addStandaloneFocusable) base.focusable() else base }

    return if (isFocused) {
        val scale = if (runtimeConfig.enableRichMotion || runtimeConfig.isAndroidTv) focusScale else 1f
        focusAware
            .zIndex(1f)
            .graphicsLayer {
                if (scale != 1f) {
                    scaleX = scale
                    scaleY = scale
                }
            }
            .border(width = borderWidth, color = focusBorderColor, shape = shape)
    } else {
        focusAware
    }
}

fun isTvOrWideRailLayout(
    isAndroidTv: Boolean,
    availableWidthDp: Float
): Boolean = isAndroidTv || availableWidthDp >= 840f
