package org.jplayer.core

data class AppSettings(
    val defaultAspect: String = "FIT",
    val resumePlayback: Boolean = true,
    val defaultSpeed: Float = 1f,
    val seekStepMs: Long = 10_000L,
    val autoPlayNext: Boolean = true,
    val backgroundPlay: Boolean = true,
    val pictureInPicture: Boolean = true,
    val orientationDefault: String = "AUTO",
    val keepScreenOn: Boolean = true,
    val gestureBrightness: Boolean = true,
    val gestureVolume: Boolean = true,
    val gestureSeek: Boolean = true,
    val gestureZoom: Boolean = true,
    val swipeSensitivity: Float = 1f,
    val volumeBoostLimit: Float = 2f,
    val decoderMode: String = "AUTO",
    val audioLanguage: String = "",
    val audioBoost: Float = 1f,
    val subtitleLanguage: String = "",
    val subtitleSize: Float = 18f,
    val subtitleColor: Int = 0xFFFFFFFF.toInt(),
    val subtitleBackground: Boolean = true,
    val subtitleEncoding: String = "UTF-8",
    val autoLoadSubtitles: Boolean = true,
    val showHiddenFolders: Boolean = false,
    val excludedFolders: String = "",
    val sortField: String = "DATE",
    val sortOrder: String = "DESC",
    val thumbnails: Boolean = true,
    val gridMode: Boolean = false,
    val recentLinks: List<String> = emptyList(),
    val userAgent: String = AppInfo.USER_AGENT,
    val theme: String = "DARK",
    val accent: String = "GREEN",
) {
    fun excludedFolderNames(): Set<String> {
        return excludedFolders.split(',', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.lowercase() }
            .toSet()
    }

    fun withRecentLink(url: String): AppSettings {
        return copy(recentLinks = StreamLinks.remember(recentLinks, url))
    }
}

object SettingsDefaults {
    val aspects = listOf("FIT", "FILL", "CROP", "STRETCH", "ORIGINAL")
    val orientations = listOf("AUTO", "LANDSCAPE", "PORTRAIT", "REVERSE_LANDSCAPE")
    val decoders = listOf("AUTO", "HARDWARE", "SOFTWARE")
    val themes = listOf("DARK", "AMOLED", "LIGHT")
    val accents = listOf("GREEN", "BLUE", "AMBER", "ROSE")
    val encodings = listOf("UTF-8", "UTF-16", "ISO-8859-1", "windows-1252", "GBK", "Shift_JIS")
    val seekSteps = listOf(5_000L, 10_000L, 15_000L, 30_000L)
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
}
