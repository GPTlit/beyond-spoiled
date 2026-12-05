package com.example.ui.remote

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.remote.TvCursorState
import kotlin.math.roundToInt

/**
 * Renders the crisp monochrome on-screen pointer cursor on Beyond TV whenever the connected
 * phone touchpad moves with 1 finger. Purely visual overlay (does not intercept touch events).
 */
@Composable
fun TvRemoteCursorOverlay(
    cursorState: TvCursorState,
    modifier: Modifier = Modifier
) {
    val scale = if (cursorState.isPressed) 0.86f else 1.0f
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("tv_remote_cursor")
    ) {
        Canvas(
            modifier = Modifier
                .offset {
                    IntOffset(
                        cursorState.xPx.roundToInt(),
                        cursorState.yPx.roundToInt()
                    )
                }
                .size(28.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            val w = size.width
            val h = size.height
            val pointerPath = Path().apply {
                moveTo(0f, 0f)
                lineTo(0f, h * 0.86f)
                lineTo(w * 0.25f, h * 0.65f)
                lineTo(w * 0.44f, h * 0.96f)
                lineTo(w * 0.58f, h * 0.89f)
                lineTo(w * 0.39f, h * 0.58f)
                lineTo(w * 0.72f, h * 0.56f)
                close()
            }
            drawPath(
                path = pointerPath,
                color = Color(0x55000000),
                style = Stroke(width = 5.dp.toPx(), join = StrokeJoin.Round)
            )
            drawPath(
                path = pointerPath,
                color = Color.White
            )
            drawPath(
                path = pointerPath,
                color = Color.Black,
                style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
            )
        }
    }
}
