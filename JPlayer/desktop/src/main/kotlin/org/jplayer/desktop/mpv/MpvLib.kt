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

    companion object {
        const val FORMAT_FLAG = 3
        const val FORMAT_INT64 = 4
        const val FORMAT_DOUBLE = 5

        fun load(): MpvLib {
            val dir = nativeDir()
            if (dir != null) {
                System.setProperty("jna.library.path", dir.absolutePath)
                val os = System.getProperty("os.name").lowercase()
                if (os.contains("mac")) {
                    // Dependent dylibs sit next to libmpv and use @loader_path.
                    runCatching { Native.load(File(dir, "libmpv.2.dylib").absolutePath, MpvLib::class.java) }
                }
            }
            val names = listOf("mpv", "libmpv", "mpv-2", "libmpv.2")
            var last: Throwable? = null
            for (name in names) {
                try {
                    return Native.load(name, MpvLib::class.java)
                } catch (error: Throwable) {
                    last = error
                }
            }
            throw IllegalStateException("Could not load bundled libmpv", last)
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
            return candidates.firstOrNull { dir ->
                dir.isDirectory && dir.listFiles()?.any { file ->
                    file.name.contains("mpv", ignoreCase = true)
                } == true
            }
        }
    }
}

@Structure.FieldOrder("type", "data")
class MpvRenderParam : Structure() {
    @JvmField var type: Int = 0
    @JvmField var data: Pointer? = null
}
