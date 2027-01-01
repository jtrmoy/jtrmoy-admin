package org.jplayer.desktop

import org.jplayer.core.AppSettings
import org.jplayer.core.SettingsCodec
import java.io.File

class DesktopSettings {
    private val file: File = configFile()

    fun load(): AppSettings {
        if (!file.exists()) return AppSettings()
        return runCatching { SettingsCodec.decode(file.readText()) }.getOrDefault(AppSettings())
    }

    fun save(settings: AppSettings) {
        file.parentFile?.mkdirs()
        file.writeText(SettingsCodec.encode(settings))
    }

    companion object {
        fun configFile(): File {
            val home = System.getProperty("user.home")
            val os = System.getProperty("os.name").lowercase()
            val dir = when {
                os.contains("win") -> File(System.getenv("APPDATA") ?: home, "JPlayer")
                os.contains("mac") -> File(home, "Library/Application Support/JPlayer")
                else -> File(home, ".config/JPlayer")
            }
            return File(dir, "settings.properties")
        }

        fun resumeFile(): File = File(configFile().parentFile, "resume.properties")
    }
}

class ResumeStore {
    private val file = DesktopSettings.resumeFile()
    private val values = linkedMapOf<String, Long>()

    init {
        if (file.exists()) {
            file.readLines().forEach { line ->
                val index = line.lastIndexOf('=')
                if (index > 0) {
                    val key = line.substring(0, index)
                    val position = line.substring(index + 1).toLongOrNull() ?: return@forEach
                    values[key] = position
                }
            }
        }
    }

    fun position(uri: String): Long = values[uri] ?: 0L

    fun save(uri: String, positionMs: Long, durationMs: Long) {
        if (positionMs < 3_000L || (durationMs > 0 && positionMs >= durationMs - 5_000L)) {
            values.remove(uri)
        } else {
            values[uri] = positionMs
        }
        persist()
    }

    private fun persist() {
        file.parentFile?.mkdirs()
        file.writeText(values.entries.joinToString("\n") { "${it.key}=${it.value}" })
    }
}
