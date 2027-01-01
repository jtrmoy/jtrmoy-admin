package org.jplayer.desktop.mpv

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.io.File

interface MpvLib : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_command_string(ctx: Pointer, args: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_free(data: Pointer)
    fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_set_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer?
    fun mpv_error_string(error: Int): String?

    companion object {
        const val FORMAT_FLAG = 3
        const val FORMAT_INT64 = 4
        const val FORMAT_DOUBLE = 5

        fun ensureNumericLocale() {
            val os = System.getProperty("os.name").lowercase()
            // mpv_create() returns null unless LC_NUMERIC is "C". The JVM sets the user locale.
            val category = if (os.contains("linux")) 1 else 4
            val libcName = if (os.contains("win")) "msvcrt" else "c"
            try {
                val libc = Native.load(libcName, CLocaleLib::class.java)
                val before = libc.setlocale(category, null)
                val after = libc.setlocale(category, "C")
                org.jplayer.desktop.StartupLog.write("LC_NUMERIC before=$before after=$after")
            } catch (error: Throwable) {
                org.jplayer.desktop.StartupLog.write("LC_NUMERIC setup failed", error)
            }
        }

        fun load(): MpvLib {
            ensureNumericLocale()
            val dir = nativeDir()
            org.jplayer.desktop.StartupLog.write(
                "libmpv search resources=${System.getProperty("compose.application.resources.dir")} dir=${dir?.absolutePath}",
            )
            if (dir != null) {
                System.setProperty("jna.library.path", dir.absolutePath)
                val absolute = bundledLibrary(dir)
                if (absolute != null) {
                    return try {
                        Native.load(absolute.absolutePath, MpvLib::class.java).also {
                            org.jplayer.desktop.StartupLog.write("libmpv loaded ${absolute.absolutePath}")
                        }
                    } catch (error: Throwable) {
                        org.jplayer.desktop.StartupLog.write("libmpv absolute load failed ${absolute.absolutePath}", error)
                        throw IllegalStateException("Could not load bundled libmpv", error)
                    }
                }
            }
            val names = listOf("mpv", "libmpv", "mpv-2", "libmpv.2")
            var last: Throwable? = null
            for (name in names) {
                try {
                    return Native.load(name, MpvLib::class.java).also {
                        org.jplayer.desktop.StartupLog.write("libmpv loaded by name $name")
                    }
                } catch (error: Throwable) {
                    last = error
                    org.jplayer.desktop.StartupLog.write("libmpv name $name failed: ${error.message}")
                }
            }
            throw IllegalStateException("Could not load bundled libmpv", last)
        }

        fun bundledLibrary(dir: File): File? {
            val os = System.getProperty("os.name").lowercase()
            val names = when {
                os.contains("win") -> listOf("libmpv-2.dll", "mpv-2.dll")
                os.contains("mac") -> listOf("libmpv.2.dylib", "libmpv.dylib")
                else -> listOf("libmpv.so.2", "libmpv.so")
            }
            return names.map { File(dir, it) }.firstOrNull { it.isFile }
        }

        fun nativeDir(): File? {
            val os = System.getProperty("os.name").lowercase()
            val sub = when {
                os.contains("win") -> "windows"
                os.contains("mac") -> "macos"
                else -> "linux"
            }
            val resources = System.getProperty("compose.application.resources.dir")
            val candidates = listOfNotNull(
                resources?.let { File(it, sub) },
                resources?.let { File(it) },
                File("desktop/natives/$sub"),
                File("natives/$sub"),
            )
            candidates.forEach { dir ->
                org.jplayer.desktop.StartupLog.write(
                    "libmpv candidate ${dir.absolutePath} exists=${dir.isDirectory} lib=${bundledLibrary(dir)?.name}",
                )
            }
            return candidates.firstOrNull { dir -> dir.isDirectory && bundledLibrary(dir) != null }
        }
    }
}

private interface CLocaleLib : Library {
    fun setlocale(category: Int, locale: String?): String?
}

@Structure.FieldOrder("type", "data")
class MpvRenderParam : Structure() {
    @JvmField var type: Int = 0
    @JvmField var data: Pointer? = null
}
