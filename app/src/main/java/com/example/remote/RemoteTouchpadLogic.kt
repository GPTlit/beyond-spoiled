package com.example.remote

import kotlin.math.roundToInt

object RemoteTouchpadLogic {
    fun classifyZone(x: Float, y: Float, widthPx: Float, heightPx: Float): TouchpadZone {
        val safeW = widthPx.coerceAtLeast(1f)
        val safeH = heightPx.coerceAtLeast(1f)
        return if (y < safeH * 0.5f) {
            TouchpadZone.UPPER
        } else if (x < safeW * 0.5f) {
            TouchpadZone.LOWER_LEFT
        } else {
            TouchpadZone.LOWER_RIGHT
        }
    }

    /**
     * Maps vertical finger position on a slim side volume rail (top = 1.0, bottom = 0.0)
     * to a normalized volume fraction in [0f, 1f].
     */
    fun volumeFractionFromVerticalPosition(y: Float, heightPx: Float): Float {
        val safeH = heightPx.coerceAtLeast(1f)
        return (1f - (y / safeH)).coerceIn(0f, 1f)
    }

    /**
     * Computes target integer volume index [0..maxVolume] from normalized fraction [0f..1f].
     */
    fun targetVolumeIndex(fraction: Float, maxVolume: Int): Int {
        val safeMax = maxVolume.coerceAtLeast(1)
        return (fraction.coerceIn(0f, 1f) * safeMax).roundToInt().coerceIn(0, safeMax)
    }

    /**
     * Resolves double-tap command during active video playback according to Beyond Smart Remote rules:
     * - UPPER: Play / Pause
     * - LOWER_LEFT: Rewind 10s (-10_000 ms)
     * - LOWER_RIGHT: Forward 10s (+10_000 ms)
     */
    fun resolveDoubleTapCommand(zone: TouchpadZone, isPlayingVideo: Boolean): RemoteCommand? {
        if (!isPlayingVideo) return null
        return when (zone) {
            TouchpadZone.UPPER -> RemoteCommand.MediaPlayPause
            TouchpadZone.LOWER_LEFT -> RemoteCommand.MediaSeekDelta(-10_000L)
            TouchpadZone.LOWER_RIGHT -> RemoteCommand.MediaSeekDelta(10_000L)
        }
    }

    /**
     * Resolves upper-half long-press/hold speed command during active video playback:
     * holding upper half activates 2.0x; releasing restores 1.0x.
     */
    fun resolveHoldSpeedCommand(
        zone: TouchpadZone,
        isPressed: Boolean,
        isPlayingVideo: Boolean
    ): RemoteCommand? {
        if (!isPlayingVideo || zone != TouchpadZone.UPPER) return null
        return RemoteCommand.MediaSetSpeed(if (isPressed) 2.0f else 1.0f)
    }
}
