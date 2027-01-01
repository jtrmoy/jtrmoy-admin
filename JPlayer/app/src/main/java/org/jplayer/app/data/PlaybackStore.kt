package org.jplayer.app.data

import android.content.Context
import android.content.SharedPreferences

class PlaybackStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun positionMs(uri: String): Long = prefs.getLong(positionKey(uri), 0L)

    fun savePosition(uri: String, positionMs: Long, durationMs: Long) {
        val editor = prefs.edit()
        if (ResumePolicy.shouldClear(positionMs, durationMs)) {
            editor.remove(positionKey(uri))
        } else {
            editor.putLong(positionKey(uri), positionMs)
        }
        editor.putBoolean(playedKey(uri), true)
        editor.apply()
    }

    fun markPlayed(uri: String) {
        prefs.edit().putBoolean(playedKey(uri), true).apply()
    }

    fun isPlayed(uri: String): Boolean = prefs.getBoolean(playedKey(uri), false)

    fun resumePosition(uri: String, durationMs: Long): Long {
        val saved = positionMs(uri)
        return ResumePolicy.resumeOrZero(saved, durationMs)
    }

    var gridMode: Boolean
        get() = prefs.getBoolean(KEY_GRID, false)
        set(value) { prefs.edit().putBoolean(KEY_GRID, value).apply() }

    var sortField: SortField
        get() = runCatching { SortField.valueOf(prefs.getString(KEY_SORT_FIELD, SortField.DATE.name)!!) }
            .getOrDefault(SortField.DATE)
        set(value) { prefs.edit().putString(KEY_SORT_FIELD, value.name).apply() }

    var sortOrder: SortOrder
        get() = runCatching { SortOrder.valueOf(prefs.getString(KEY_SORT_ORDER, SortOrder.DESC.name)!!) }
            .getOrDefault(SortOrder.DESC)
        set(value) { prefs.edit().putString(KEY_SORT_ORDER, value.name).apply() }

    var preferSoftwareDecoder: Boolean
        get() = prefs.getBoolean(KEY_SOFTWARE, false)
        set(value) { prefs.edit().putBoolean(KEY_SOFTWARE, value).apply() }

    var backgroundPlayback: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND, true)
        set(value) { prefs.edit().putBoolean(KEY_BACKGROUND, value).apply() }

    var subtitleSizeSp: Float
        get() = prefs.getFloat(KEY_SUB_SIZE, 18f)
        set(value) { prefs.edit().putFloat(KEY_SUB_SIZE, value).apply() }

    var subtitleColor: Int
        get() = prefs.getInt(KEY_SUB_COLOR, 0xFFFFFFFF.toInt())
        set(value) { prefs.edit().putInt(KEY_SUB_COLOR, value).apply() }

    var playbackSpeed: Float
        get() = prefs.getFloat(KEY_SPEED, 1f)
        set(value) { prefs.edit().putFloat(KEY_SPEED, value).apply() }

    var orientationMode: OrientationMode
        get() = OrientationMode.fromStored(prefs.getString(KEY_ORIENTATION, OrientationMode.AUTO.name))
        set(value) { prefs.edit().putString(KEY_ORIENTATION, value.name).apply() }

    companion object {
        private const val PREFS = "jplayer_store"
        private const val KEY_GRID = "grid"
        private const val KEY_SORT_FIELD = "sort_field"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_SOFTWARE = "software_decoder"
        private const val KEY_BACKGROUND = "background_playback"
        private const val KEY_SUB_SIZE = "subtitle_size"
        private const val KEY_SUB_COLOR = "subtitle_color"
        private const val KEY_SPEED = "playback_speed"
        private const val KEY_ORIENTATION = "orientation_mode"

        private fun positionKey(uri: String) = "pos:$uri"
        private fun playedKey(uri: String) = "played:$uri"
    }
}

object ResumePolicy {
    const val MIN_RESUME_MS = 3_000L
    const val END_GUARD_MS = 5_000L

    fun shouldClear(positionMs: Long, durationMs: Long): Boolean {
        if (positionMs < MIN_RESUME_MS) return true
        if (durationMs > 0L && positionMs >= durationMs - END_GUARD_MS) return true
        return false
    }

    fun resumeOrZero(savedMs: Long, durationMs: Long): Long {
        return if (shouldClear(savedMs, durationMs)) 0L else savedMs
    }

    fun progressFraction(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L || positionMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }
}
