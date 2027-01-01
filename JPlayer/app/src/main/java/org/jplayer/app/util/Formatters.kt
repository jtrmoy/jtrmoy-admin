package org.jplayer.app.util

import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object Formatters {
    fun duration(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(ms)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun signedDelta(ms: Long): String {
        val sign = if (ms >= 0) "+" else "-"
        return sign + duration(abs(ms))
    }

    fun fileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun resolution(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "—"
        return "${width}×${height}"
    }

    fun speedLabel(speed: Float): String {
        val rounded = (speed * 100).toInt() / 100f
        return if (rounded == rounded.toInt().toFloat()) {
            "${rounded.toInt()}x"
        } else {
            String.format(Locale.US, "%sx", rounded.toString().trimEnd('0').trimEnd('.'))
        }
    }
}
