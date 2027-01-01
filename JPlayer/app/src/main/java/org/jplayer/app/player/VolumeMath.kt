package org.jplayer.app.player

import kotlin.math.ceil
import kotlin.math.ln

data class VolumeOutput(
    val streamIndex: Int,
    val playerVolume: Float,
    val boost: Float,
)

object VolumeMath {
    const val MAX_LEVEL = 2f

    fun interpolate(level: Float, maxIndex: Int): VolumeOutput {
        val max = maxIndex.coerceAtLeast(1)
        val clamped = level.coerceIn(0f, MAX_LEVEL)
        if (clamped <= 0f) {
            return VolumeOutput(streamIndex = 0, playerVolume = 0f, boost = 1f)
        }
        if (clamped <= 1f) {
            val exact = clamped * max
            val index = ceil(exact.toDouble()).toInt().coerceIn(1, max)
            val playerVolume = (exact / index.toFloat()).coerceIn(0f, 1f)
            return VolumeOutput(streamIndex = index, playerVolume = playerVolume, boost = 1f)
        }
        return VolumeOutput(streamIndex = max, playerVolume = 1f, boost = clamped)
    }

    fun boostMillibels(boost: Float): Int {
        if (boost <= 1.01f) return 0
        val gainDb = 20.0 * (ln(boost.toDouble()) / ln(10.0))
        return (gainDb * 100.0).toInt().coerceAtLeast(0)
    }
}
