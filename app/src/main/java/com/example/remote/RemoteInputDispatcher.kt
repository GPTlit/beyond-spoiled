package com.example.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot

data class TvCursorState(
    val xPx: Float = 0f,
    val yPx: Float = 0f,
    val visible: Boolean = false,
    val isPressed: Boolean = false,
    val lastInteractionMs: Long = 0L,
    val viewportWidthPx: Int = 0,
    val viewportHeightPx: Int = 0
)

/**
 * Translates:
 * - 1-finger touchpad drags -> visible on-screen TV cursor (TvCursorState)
 * - 1-finger touchpad tap -> exact coordinate touch click at (cursorX, cursorY)
 * - 2-finger touchpad pan -> laptop-style page swipe/scroll injected on the TV window
 */
class TvTouchpadInputBridge(
    private val cursorSensitivity: Float = 1.45f,
    private val scrollSensitivity: Float = 1.75f
) {
    private val _cursorState = MutableStateFlow(TvCursorState())
    val cursorState: StateFlow<TvCursorState> = _cursorState.asStateFlow()

    // Synthetic two-finger drag gesture state
    private var isScrollDragging = false
    private var scrollDownTimeMs = 0L
    private var scrollStartX = 0f
    private var scrollStartY = 0f
    private var scrollCurrentX = 0f
    private var scrollCurrentY = 0f
    private var scrollTotalDistance = 0f

    var scrollEventsDispatchedCount: Int = 0
        private set
    var tapEventsDispatchedCount: Int = 0
        private set

    fun setViewportSize(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        val prev = _cursorState.value
        val initialized = prev.viewportWidthPx > 0 && prev.viewportHeightPx > 0
        val nextX = if (!initialized) {
            widthPx / 2f
        } else {
            prev.xPx.coerceIn(EDGE_MARGIN_PX, (widthPx - EDGE_MARGIN_PX).coerceAtLeast(EDGE_MARGIN_PX))
        }
        val nextY = if (!initialized) {
            heightPx / 2f
        } else {
            prev.yPx.coerceIn(EDGE_MARGIN_PX, (heightPx - EDGE_MARGIN_PX).coerceAtLeast(EDGE_MARGIN_PX))
        }
        _cursorState.value = prev.copy(
            xPx = nextX,
            yPx = nextY,
            viewportWidthPx = widthPx,
            viewportHeightPx = heightPx
        )
    }

    fun onTouchMove(activity: Activity?, dx: Float, dy: Float) {
        if (dx == 0f && dy == 0f) return
        val (w, h) = resolveViewport(activity)
        val prev = _cursorState.value
        val baseX = if (prev.viewportWidthPx > 0) prev.xPx else w / 2f
        val baseY = if (prev.viewportHeightPx > 0) prev.yPx else h / 2f
        val maxX = (w - EDGE_MARGIN_PX).coerceAtLeast(EDGE_MARGIN_PX)
        val maxY = (h - EDGE_MARGIN_PX).coerceAtLeast(EDGE_MARGIN_PX)
        val nextX = (baseX + dx * cursorSensitivity).coerceIn(EDGE_MARGIN_PX, maxX)
        val nextY = (baseY + dy * cursorSensitivity).coerceIn(EDGE_MARGIN_PX, maxY)

        _cursorState.value = prev.copy(
            xPx = nextX,
            yPx = nextY,
            visible = true,
            lastInteractionMs = System.currentTimeMillis(),
            viewportWidthPx = w,
            viewportHeightPx = h
        )
    }

    fun onTouchTap(activity: Activity?) {
        val (w, h) = resolveViewport(activity)
        val prev = _cursorState.value
        val tapX = (if (prev.viewportWidthPx > 0) prev.xPx else w / 2f).coerceIn(EDGE_MARGIN_PX, (w - EDGE_MARGIN_PX).coerceAtLeast(EDGE_MARGIN_PX))
        val tapY = (if (prev.viewportHeightPx > 0) prev.yPx else h / 2f).coerceIn(EDGE_MARGIN_PX, (h - EDGE_MARGIN_PX).coerceAtLeast(EDGE_MARGIN_PX))
        val nowMs = System.currentTimeMillis()
        val wasVisible = prev.visible

        _cursorState.value = prev.copy(
            xPx = tapX,
            yPx = tapY,
            visible = true,
            isPressed = true,
            lastInteractionMs = nowMs,
            viewportWidthPx = w,
            viewportHeightPx = h
        )
        tapEventsDispatchedCount += 1

        if (activity != null) {
            if (wasVisible || prev.viewportWidthPx > 0) {
                dispatchTouchClick(activity, tapX, tapY)
            } else {
                dispatchDpadKey(activity, KeyEvent.KEYCODE_DPAD_CENTER)
            }
        }
        _cursorState.value = _cursorState.value.copy(isPressed = false)
    }

    fun onTwoFingerScroll(activity: Activity?, dx: Float, dy: Float, phase: String) {
        val (w, h) = resolveViewport(activity)
        val nowMs = System.currentTimeMillis()
        val prev = _cursorState.value
        _cursorState.value = prev.copy(
            visible = true,
            lastInteractionMs = nowMs,
            viewportWidthPx = w,
            viewportHeightPx = h
        )

        when (phase.lowercase()) {
            "start" -> {
                if (isScrollDragging && activity != null) {
                    dispatchTouchEvent(activity, scrollDownTimeMs, MotionEvent.ACTION_CANCEL, scrollCurrentX, scrollCurrentY)
                }
                isScrollDragging = true
                scrollDownTimeMs = SystemClock.uptimeMillis()
                scrollStartX = (if (prev.viewportWidthPx > 0) prev.xPx else w / 2f)
                    .coerceIn(w * 0.12f, (w * 0.88f).coerceAtLeast(w * 0.12f + 1f))
                scrollStartY = (if (prev.viewportHeightPx > 0) prev.yPx else h / 2f)
                    .coerceIn(h * 0.12f, (h * 0.88f).coerceAtLeast(h * 0.12f + 1f))
                scrollCurrentX = scrollStartX
                scrollCurrentY = scrollStartY
                scrollTotalDistance = 0f
                if (activity != null) {
                    dispatchTouchEvent(activity, scrollDownTimeMs, MotionEvent.ACTION_DOWN, scrollCurrentX, scrollCurrentY)
                }
            }

            "move" -> {
                if (!isScrollDragging) {
                    onTwoFingerScroll(activity, 0f, 0f, "start")
                }
                val stepX = dx * scrollSensitivity
                val stepY = dy * scrollSensitivity
                if (stepX == 0f && stepY == 0f) return
                scrollTotalDistance += hypot(stepX.toDouble(), stepY.toDouble()).toFloat()
                val minX = 8f
                val maxX = (w - 8f).coerceAtLeast(16f)
                val minY = 8f
                val maxY = (h - 8f).coerceAtLeast(16f)
                val nextX = (scrollCurrentX + stepX).coerceIn(minX, maxX)
                val nextY = (scrollCurrentY + stepY).coerceIn(minY, maxY)

                // Re-anchor smoothly if an extra-long swipe hits a screen edge
                if (activity != null && (nextY <= minY + 2f || nextY >= maxY - 2f || nextX <= minX + 2f || nextX >= maxX - 2f)) {
                    dispatchTouchEvent(activity, scrollDownTimeMs, MotionEvent.ACTION_UP, scrollCurrentX, scrollCurrentY)
                    scrollDownTimeMs = SystemClock.uptimeMillis()
                    scrollStartX = w / 2f
                    scrollStartY = h / 2f
                    scrollCurrentX = scrollStartX + stepX
                    scrollCurrentY = scrollStartY + stepY
                    dispatchTouchEvent(activity, scrollDownTimeMs, MotionEvent.ACTION_DOWN, scrollStartX, scrollStartY)
                    dispatchTouchEvent(activity, scrollDownTimeMs, MotionEvent.ACTION_MOVE, scrollCurrentX, scrollCurrentY)
                } else {
                    scrollCurrentX = nextX
                    scrollCurrentY = nextY
                    if (activity != null) {
                        dispatchTouchEvent(activity, scrollDownTimeMs, MotionEvent.ACTION_MOVE, scrollCurrentX, scrollCurrentY)
                    }
                }
                scrollEventsDispatchedCount += 1
            }

            "end" -> {
                if (isScrollDragging) {
                    if (activity != null) {
                        val endAction = if (scrollTotalDistance >= 14f) {
                            MotionEvent.ACTION_UP
                        } else {
                            MotionEvent.ACTION_CANCEL
                        }
                        dispatchTouchEvent(activity, scrollDownTimeMs, endAction, scrollCurrentX, scrollCurrentY)
                    }
                    isScrollDragging = false
                    scrollTotalDistance = 0f
                }
            }
        }
    }

    fun hideCursorIfIdle(nowMs: Long = System.currentTimeMillis(), idleTimeoutMs: Long = 8_500L) {
        val current = _cursorState.value
        if (current.visible && !current.isPressed && (nowMs - current.lastInteractionMs) >= idleTimeoutMs) {
            _cursorState.value = current.copy(visible = false)
        }
    }

    private fun resolveViewport(activity: Activity?): Pair<Int, Int> {
        val current = _cursorState.value
        if (current.viewportWidthPx > 0 && current.viewportHeightPx > 0) {
            return current.viewportWidthPx to current.viewportHeightPx
        }
        val decor = activity?.window?.decorView
        val w = decor?.width?.takeIf { it > 0 } ?: 1920
        val h = decor?.height?.takeIf { it > 0 } ?: 1080
        return w to h
    }

    private fun dispatchTouchClick(activity: Activity, x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        dispatchTouchEvent(activity, downTime, MotionEvent.ACTION_DOWN, x, y)
        dispatchTouchEvent(activity, downTime, MotionEvent.ACTION_UP, x, y, eventTimeOffsetMs = 24L)
    }

    private fun dispatchTouchEvent(
        activity: Activity,
        downTime: Long,
        action: Int,
        x: Float,
        y: Float,
        eventTimeOffsetMs: Long = 0L
    ) {
        val eventTime = (SystemClock.uptimeMillis() + eventTimeOffsetMs).coerceAtLeast(downTime)
        val props = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_FINGER
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = 1.0f
            size = 1.0f
        })
        val ev = MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            props,
            coords,
            0,
            0,
            1.0f,
            1.0f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        runCatching { activity.dispatchTouchEvent(ev) }
        ev.recycle()
    }

    private fun dispatchDpadKey(activity: Activity, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        runCatching {
            activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            activity.dispatchKeyEvent(KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, keyCode, 0))
        }
    }

    companion object {
        private const val EDGE_MARGIN_PX = 8f

        tailrec fun Context.findHostActivity(): Activity? = when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findHostActivity()
            else -> null
        }
    }
}
