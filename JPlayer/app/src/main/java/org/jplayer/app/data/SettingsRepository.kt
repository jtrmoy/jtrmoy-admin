package org.jplayer.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.jplayer.core.AppSettings
import org.jplayer.core.StreamLinks

private val Context.settingsDataStore by preferencesDataStore(name = "jplayer_settings")

class SettingsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val legacy = PlaybackStore(appContext)

    val settings: Flow<AppSettings> = appContext.settingsDataStore.data.map { prefs ->
        prefs.toSettings(legacy)
    }

    fun current(): AppSettings = runBlocking { settings.first() }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        appContext.settingsDataStore.edit { prefs ->
            val next = transform(prefs.toSettings(legacy))
            prefs.write(next)
        }
        mirrorLegacy(current())
    }

    suspend fun rememberLink(url: String) {
        val normalized = StreamLinks.normalize(url) ?: return
        update { it.withRecentLink(normalized) }
    }

    suspend fun clearRecentLinks() {
        update { it.copy(recentLinks = emptyList()) }
    }

    suspend fun reset() {
        appContext.settingsDataStore.edit { it.clear() }
        mirrorLegacy(AppSettings())
    }

    private fun mirrorLegacy(settings: AppSettings) {
        legacy.gridMode = settings.gridMode
        legacy.sortField = runCatching { SortField.valueOf(settings.sortField) }.getOrDefault(SortField.DATE)
        legacy.sortOrder = runCatching { SortOrder.valueOf(settings.sortOrder) }.getOrDefault(SortOrder.DESC)
        legacy.preferSoftwareDecoder = settings.decoderMode == "SOFTWARE"
        legacy.backgroundPlayback = settings.backgroundPlay
        legacy.subtitleSizeSp = settings.subtitleSize
        legacy.subtitleColor = settings.subtitleColor
        legacy.playbackSpeed = settings.defaultSpeed
        legacy.orientationMode = OrientationMode.fromStored(settings.orientationDefault)
    }

    private fun Preferences.toSettings(legacy: PlaybackStore): AppSettings {
        val defaults = AppSettings(
            gridMode = legacy.gridMode,
            sortField = legacy.sortField.name,
            sortOrder = legacy.sortOrder.name,
            decoderMode = if (legacy.preferSoftwareDecoder) "SOFTWARE" else "AUTO",
            backgroundPlay = legacy.backgroundPlayback,
            subtitleSize = legacy.subtitleSizeSp,
            subtitleColor = legacy.subtitleColor,
            defaultSpeed = legacy.playbackSpeed,
            orientationDefault = legacy.orientationMode.name,
        )
        if (this[Keys.SEEDED] != true && this[Keys.THEME] == null) {
            return defaults
        }
        return AppSettings(
            defaultAspect = this[Keys.ASPECT] ?: defaults.defaultAspect,
            resumePlayback = this[Keys.RESUME] ?: defaults.resumePlayback,
            defaultSpeed = this[Keys.SPEED] ?: defaults.defaultSpeed,
            seekStepMs = this[Keys.SEEK_STEP] ?: defaults.seekStepMs,
            autoPlayNext = this[Keys.AUTO_NEXT] ?: defaults.autoPlayNext,
            backgroundPlay = this[Keys.BACKGROUND] ?: defaults.backgroundPlay,
            pictureInPicture = this[Keys.PIP] ?: defaults.pictureInPicture,
            orientationDefault = this[Keys.ORIENTATION] ?: defaults.orientationDefault,
            keepScreenOn = this[Keys.KEEP_SCREEN] ?: defaults.keepScreenOn,
            gestureBrightness = this[Keys.GESTURE_BRIGHTNESS] ?: defaults.gestureBrightness,
            gestureVolume = this[Keys.GESTURE_VOLUME] ?: defaults.gestureVolume,
            gestureSeek = this[Keys.GESTURE_SEEK] ?: defaults.gestureSeek,
            gestureZoom = this[Keys.GESTURE_ZOOM] ?: defaults.gestureZoom,
            swipeSensitivity = this[Keys.SENSITIVITY] ?: defaults.swipeSensitivity,
            volumeBoostLimit = this[Keys.BOOST_LIMIT] ?: defaults.volumeBoostLimit,
            decoderMode = this[Keys.DECODER] ?: defaults.decoderMode,
            audioLanguage = this[Keys.AUDIO_LANG] ?: defaults.audioLanguage,
            audioBoost = this[Keys.AUDIO_BOOST] ?: defaults.audioBoost,
            subtitleLanguage = this[Keys.SUB_LANG] ?: defaults.subtitleLanguage,
            subtitleSize = this[Keys.SUB_SIZE] ?: defaults.subtitleSize,
            subtitleColor = this[Keys.SUB_COLOR] ?: defaults.subtitleColor,
            subtitleBackground = this[Keys.SUB_BG] ?: defaults.subtitleBackground,
            subtitleEncoding = this[Keys.SUB_ENCODING] ?: defaults.subtitleEncoding,
            autoLoadSubtitles = this[Keys.AUTO_SUBS] ?: defaults.autoLoadSubtitles,
            showHiddenFolders = this[Keys.HIDDEN] ?: defaults.showHiddenFolders,
            excludedFolders = this[Keys.EXCLUDED] ?: defaults.excludedFolders,
            sortField = this[Keys.SORT_FIELD] ?: defaults.sortField,
            sortOrder = this[Keys.SORT_ORDER] ?: defaults.sortOrder,
            thumbnails = this[Keys.THUMBS] ?: defaults.thumbnails,
            gridMode = this[Keys.GRID] ?: defaults.gridMode,
            recentLinks = this[Keys.LINKS].orEmpty().split('\n').filter { it.isNotBlank() },
            userAgent = this[Keys.USER_AGENT] ?: defaults.userAgent,
            theme = this[Keys.THEME] ?: defaults.theme,
            accent = this[Keys.ACCENT] ?: defaults.accent,
        )
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(settings: AppSettings) {
        this[Keys.SEEDED] = true
        this[Keys.ASPECT] = settings.defaultAspect
        this[Keys.RESUME] = settings.resumePlayback
        this[Keys.SPEED] = settings.defaultSpeed
        this[Keys.SEEK_STEP] = settings.seekStepMs
        this[Keys.AUTO_NEXT] = settings.autoPlayNext
        this[Keys.BACKGROUND] = settings.backgroundPlay
        this[Keys.PIP] = settings.pictureInPicture
        this[Keys.ORIENTATION] = settings.orientationDefault
        this[Keys.KEEP_SCREEN] = settings.keepScreenOn
        this[Keys.GESTURE_BRIGHTNESS] = settings.gestureBrightness
        this[Keys.GESTURE_VOLUME] = settings.gestureVolume
        this[Keys.GESTURE_SEEK] = settings.gestureSeek
        this[Keys.GESTURE_ZOOM] = settings.gestureZoom
        this[Keys.SENSITIVITY] = settings.swipeSensitivity
        this[Keys.BOOST_LIMIT] = settings.volumeBoostLimit
        this[Keys.DECODER] = settings.decoderMode
        this[Keys.AUDIO_LANG] = settings.audioLanguage
        this[Keys.AUDIO_BOOST] = settings.audioBoost
        this[Keys.SUB_LANG] = settings.subtitleLanguage
        this[Keys.SUB_SIZE] = settings.subtitleSize
        this[Keys.SUB_COLOR] = settings.subtitleColor
        this[Keys.SUB_BG] = settings.subtitleBackground
        this[Keys.SUB_ENCODING] = settings.subtitleEncoding
        this[Keys.AUTO_SUBS] = settings.autoLoadSubtitles
        this[Keys.HIDDEN] = settings.showHiddenFolders
        this[Keys.EXCLUDED] = settings.excludedFolders
        this[Keys.SORT_FIELD] = settings.sortField
        this[Keys.SORT_ORDER] = settings.sortOrder
        this[Keys.THUMBS] = settings.thumbnails
        this[Keys.GRID] = settings.gridMode
        this[Keys.LINKS] = settings.recentLinks.joinToString("\n")
        this[Keys.USER_AGENT] = settings.userAgent
        this[Keys.THEME] = settings.theme
        this[Keys.ACCENT] = settings.accent
    }

    private object Keys {
        val SEEDED = booleanPreferencesKey("seeded")
        val ASPECT = stringPreferencesKey("aspect")
        val RESUME = booleanPreferencesKey("resume")
        val SPEED = floatPreferencesKey("speed")
        val SEEK_STEP = longPreferencesKey("seek_step")
        val AUTO_NEXT = booleanPreferencesKey("auto_next")
        val BACKGROUND = booleanPreferencesKey("background")
        val PIP = booleanPreferencesKey("pip")
        val ORIENTATION = stringPreferencesKey("orientation")
        val KEEP_SCREEN = booleanPreferencesKey("keep_screen")
        val GESTURE_BRIGHTNESS = booleanPreferencesKey("gesture_brightness")
        val GESTURE_VOLUME = booleanPreferencesKey("gesture_volume")
        val GESTURE_SEEK = booleanPreferencesKey("gesture_seek")
        val GESTURE_ZOOM = booleanPreferencesKey("gesture_zoom")
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val BOOST_LIMIT = floatPreferencesKey("boost_limit")
        val DECODER = stringPreferencesKey("decoder")
        val AUDIO_LANG = stringPreferencesKey("audio_lang")
        val AUDIO_BOOST = floatPreferencesKey("audio_boost")
        val SUB_LANG = stringPreferencesKey("sub_lang")
        val SUB_SIZE = floatPreferencesKey("sub_size")
        val SUB_COLOR = intPreferencesKey("sub_color")
        val SUB_BG = booleanPreferencesKey("sub_bg")
        val SUB_ENCODING = stringPreferencesKey("sub_encoding")
        val AUTO_SUBS = booleanPreferencesKey("auto_subs")
        val HIDDEN = booleanPreferencesKey("hidden")
        val EXCLUDED = stringPreferencesKey("excluded")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val THUMBS = booleanPreferencesKey("thumbs")
        val GRID = booleanPreferencesKey("grid")
        val LINKS = stringPreferencesKey("links")
        val USER_AGENT = stringPreferencesKey("user_agent")
        val THEME = stringPreferencesKey("theme")
        val ACCENT = stringPreferencesKey("accent")
    }
}
