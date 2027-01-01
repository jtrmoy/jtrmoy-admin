package org.jplayer.app.player

import kotlin.math.abs
import kotlin.math.hypot

enum class GestureKind { NONE, SEEK, BRIGHTNESS, VOLUME, ZOOM }

object GestureMath {
    const val DOUBLE_TAP_SEEK_MS = 10_000L
    const val TOUCH_SLOP_PX = 18f
    const val VOLUME_MAX = 2f
    const val BRIGHTNESS_MAX = 1f

    fun classifyDrag(dx: Float, dy: Float, startX: Float, width: Float): GestureKind {
        return lockAxis(dx, dy, startX, width, TOUCH_SLOP_PX)
    }

    fun lockAxis(
        dx: Float,
        dy: Float,
        startX: Float,
        width: Float,
        slopPx: Float = TOUCH_SLOP_PX,
    ): GestureKind {
        if (hypot(dx, dy) < slopPx) return GestureKind.NONE
        return if (abs(dx) > abs(dy)) {
            GestureKind.SEEK
        } else if (startX < width / 2f) {
            GestureKind.BRIGHTNESS
        } else {
            GestureKind.VOLUME
        }
    }

    fun isSystemGestureStart(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        leftInset: Float,
        topInset: Float,
        rightInset: Float,
        bottomInset: Float,
    ): Boolean {
        if (width <= 0f || height <= 0f) return true
        return x < leftInset ||
            x > width - rightInset ||
            y < topInset ||
            y > height - bottomInset
    }

    fun seekDeltaMs(dx: Float, width: Float, durationMs: Long): Long {
        if (width <= 0f) return 0L
        val window = seekWindowMs(durationMs)
        return ((dx / width) * window).toLong()
    }

    fun seekWindowMs(durationMs: Long): Long {
        if (durationMs <= 0L) return 90_000L
        return (durationMs / 4).coerceIn(30_000L, 180_000L)
    }

    fun applyFraction(current: Float, dy: Float, height: Float): Float {
        return applyLevel(current, dy, height, 1f)
    }

    fun applyLevel(current: Float, dy: Float, height: Float, max: Float): Float {
        if (height <= 0f) return current.coerceIn(0f, max)
        // Swipe up increases the value. A full-height swipe changes the level by 100 points.
        val next = current - (dy / height)
        return next.coerceIn(0f, max)
    }

    fun percent(value: Float): Int = (value * 100f).toInt().coerceAtLeast(0)

    fun doubleTapSeekMs(x: Float, width: Float, stepMs: Long = DOUBLE_TAP_SEEK_MS): Long {
        if (width <= 0f) return 0L
        return when {
            x < width / 3f -> -stepMs
            x > width * 2f / 3f -> stepMs
            else -> 0L
        }
    }

    fun clampPosition(positionMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return positionMs.coerceAtLeast(0L)
        return positionMs.coerceIn(0L, durationMs)
    }

    fun quantizePreviewMs(positionMs: Long, stepMs: Long = 200L): Long {
        if (stepMs <= 0L) return positionMs.coerceAtLeast(0L)
        return (positionMs.coerceAtLeast(0L) / stepMs) * stepMs
    }
}
