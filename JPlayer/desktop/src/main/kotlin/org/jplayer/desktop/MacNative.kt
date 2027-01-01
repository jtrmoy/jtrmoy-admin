package org.jplayer.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import org.jplayer.desktop.mpv.MpvLib
import java.io.File

internal object MacNative {
    val available: Boolean by lazy { api != null }

    private val api: MacLib? by lazy {
        if (!isMac()) return@lazy null
        val dir = MpvLib.nativeDir() ?: return@lazy null
        val dylib = File(dir, "libjplayer_mac.dylib")
        if (!dylib.isFile) return@lazy null
        runCatching { Native.load(dylib.absolutePath, MacLib::class.java) }.getOrNull()
    }

    fun attachVideoView(): Pointer? {
        val raw = api?.jp_attach_video_view() ?: return null
        return if (Pointer.nativeValue(raw) == 0L) null else raw
    }

    fun layoutVideoView(view: Pointer, x: Double, y: Double, w: Double, h: Double) {
        api?.jp_layout_video_view(view, x, y, w, h)
    }

    fun detachVideoView(view: Pointer) {
        api?.jp_detach_video_view(view)
    }

    fun thumbnailJpeg(video: File, jpeg: File, maxEdge: Int): Boolean {
        val lib = api ?: return false
        jpeg.parentFile?.mkdirs()
        return lib.jp_thumbnail_jpeg(video.absolutePath, jpeg.absolutePath, maxEdge) == 0 && jpeg.isFile
    }

    fun prepareVulkan() {
        if (!isMac()) return
        val dir = MpvLib.nativeDir() ?: return
        val icd = File(dir, "MoltenVK_icd.json")
        if (!icd.isFile) return
        runCatching {
            val libc = Native.load("c", CLib::class.java)
            libc.setenv("VK_ICD_FILENAMES", icd.absolutePath, 1)
            libc.setenv("VK_DRIVER_FILES", icd.absolutePath, 1)
        }.getOrNull()
    }

    fun isMac(): Boolean = System.getProperty("os.name").lowercase().contains("mac")
}

private interface MacLib : Library {
    fun jp_attach_video_view(): Pointer?
    fun jp_layout_video_view(view: Pointer, x: Double, y: Double, w: Double, h: Double)
    fun jp_detach_video_view(view: Pointer)
    fun jp_thumbnail_jpeg(videoPath: String, jpegPath: String, maxEdge: Int): Int
}

private interface CLib : Library {
    fun setenv(name: String, value: String, overwrite: Int): Int
}
