package org.jplayer.core

object SettingsCodec {
    fun encode(settings: AppSettings): String {
        val links = settings.recentLinks.joinToString("|") { escape(it) }
        return buildString {
            appendLine("defaultAspect=${settings.defaultAspect}")
            appendLine("resumePlayback=${settings.resumePlayback}")
            appendLine("defaultSpeed=${settings.defaultSpeed}")
            appendLine("seekStepMs=${settings.seekStepMs}")
            appendLine("autoPlayNext=${settings.autoPlayNext}")
            appendLine("backgroundPlay=${settings.backgroundPlay}")
            appendLine("pictureInPicture=${settings.pictureInPicture}")
            appendLine("orientationDefault=${settings.orientationDefault}")
            appendLine("keepScreenOn=${settings.keepScreenOn}")
            appendLine("gestureBrightness=${settings.gestureBrightness}")
            appendLine("gestureVolume=${settings.gestureVolume}")
            appendLine("gestureSeek=${settings.gestureSeek}")
            appendLine("gestureZoom=${settings.gestureZoom}")
            appendLine("swipeSensitivity=${settings.swipeSensitivity}")
            appendLine("volumeBoostLimit=${settings.volumeBoostLimit}")
            appendLine("decoderMode=${settings.decoderMode}")
            appendLine("audioLanguage=${escape(settings.audioLanguage)}")
            appendLine("audioBoost=${settings.audioBoost}")
            appendLine("subtitleLanguage=${escape(settings.subtitleLanguage)}")
            appendLine("subtitleSize=${settings.subtitleSize}")
            appendLine("subtitleColor=${settings.subtitleColor}")
            appendLine("subtitleBackground=${settings.subtitleBackground}")
            appendLine("subtitleEncoding=${settings.subtitleEncoding}")
            appendLine("autoLoadSubtitles=${settings.autoLoadSubtitles}")
            appendLine("showHiddenFolders=${settings.showHiddenFolders}")
            appendLine("excludedFolders=${escape(settings.excludedFolders)}")
            appendLine("sortField=${settings.sortField}")
            appendLine("sortOrder=${settings.sortOrder}")
            appendLine("thumbnails=${settings.thumbnails}")
            appendLine("gridMode=${settings.gridMode}")
            appendLine("recentLinks=$links")
            appendLine("userAgent=${escape(settings.userAgent)}")
            appendLine("theme=${settings.theme}")
            appendLine("accent=${settings.accent}")
        }
    }

    fun decode(text: String): AppSettings {
        val values = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.contains('=') }
            .associate { line ->
                val index = line.indexOf('=')
                line.substring(0, index) to unescape(line.substring(index + 1))
            }
        val defaults = AppSettings()
        return AppSettings(
            defaultAspect = values["defaultAspect"] ?: defaults.defaultAspect,
            resumePlayback = values.bool("resumePlayback", defaults.resumePlayback),
            defaultSpeed = values.float("defaultSpeed", defaults.defaultSpeed),
            seekStepMs = values.long("seekStepMs", defaults.seekStepMs),
            autoPlayNext = values.bool("autoPlayNext", defaults.autoPlayNext),
            backgroundPlay = values.bool("backgroundPlay", defaults.backgroundPlay),
            pictureInPicture = values.bool("pictureInPicture", defaults.pictureInPicture),
            orientationDefault = values["orientationDefault"] ?: defaults.orientationDefault,
            keepScreenOn = values.bool("keepScreenOn", defaults.keepScreenOn),
            gestureBrightness = values.bool("gestureBrightness", defaults.gestureBrightness),
            gestureVolume = values.bool("gestureVolume", defaults.gestureVolume),
            gestureSeek = values.bool("gestureSeek", defaults.gestureSeek),
            gestureZoom = values.bool("gestureZoom", defaults.gestureZoom),
            swipeSensitivity = values.float("swipeSensitivity", defaults.swipeSensitivity),
            volumeBoostLimit = values.float("volumeBoostLimit", defaults.volumeBoostLimit),
            decoderMode = values["decoderMode"] ?: defaults.decoderMode,
            audioLanguage = values["audioLanguage"] ?: defaults.audioLanguage,
            audioBoost = values.float("audioBoost", defaults.audioBoost),
            subtitleLanguage = values["subtitleLanguage"] ?: defaults.subtitleLanguage,
            subtitleSize = values.float("subtitleSize", defaults.subtitleSize),
            subtitleColor = values.int("subtitleColor", defaults.subtitleColor),
            subtitleBackground = values.bool("subtitleBackground", defaults.subtitleBackground),
            subtitleEncoding = values["subtitleEncoding"] ?: defaults.subtitleEncoding,
            autoLoadSubtitles = values.bool("autoLoadSubtitles", defaults.autoLoadSubtitles),
            showHiddenFolders = values.bool("showHiddenFolders", defaults.showHiddenFolders),
            excludedFolders = values["excludedFolders"] ?: defaults.excludedFolders,
            sortField = values["sortField"] ?: defaults.sortField,
            sortOrder = values["sortOrder"] ?: defaults.sortOrder,
            thumbnails = values.bool("thumbnails", defaults.thumbnails),
            gridMode = values.bool("gridMode", defaults.gridMode),
            recentLinks = values["recentLinks"].orEmpty().split('|').map { it.trim() }.filter { it.isNotEmpty() },
            userAgent = values["userAgent"] ?: defaults.userAgent,
            theme = values["theme"] ?: defaults.theme,
            accent = values["accent"] ?: defaults.accent,
        )
    }

    private fun escape(value: String): String {
        return value.replace("\\", "\\\\").replace("\n", "\\n").replace("=", "\\e").replace(",", "\\c")
    }

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> out.append('\\')
                    'n' -> out.append('\n')
                    'e' -> out.append('=')
                    'c' -> out.append(',')
                    else -> out.append(value[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i += 1
            }
        }
        return out.toString()
    }

    private fun Map<String, String>.bool(key: String, fallback: Boolean): Boolean {
        return this[key]?.toBooleanStrictOrNull() ?: fallback
    }

    private fun Map<String, String>.float(key: String, fallback: Float): Float {
        return this[key]?.toFloatOrNull() ?: fallback
    }

    private fun Map<String, String>.long(key: String, fallback: Long): Long {
        return this[key]?.toLongOrNull() ?: fallback
    }

    private fun Map<String, String>.int(key: String, fallback: Int): Int {
        return this[key]?.toIntOrNull() ?: fallback
    }
}
