package org.jplayer.desktop.mpv

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File

class MpvPlayer(
    private val macView: Pointer? = null,
    decoderMode: String = "AUTO",
) {
    private val lib = MpvLib.load()
    private val handle: Pointer = lib.mpv_create() ?: error("mpv_create failed; LC_NUMERIC must be C")
    private var render: Pointer? = null
    private val renderLib: MpvRenderLib? = runCatching { MpvRenderLib.load() }.getOrNull()
    val metalOutput: Boolean = macView != null && Pointer.nativeValue(macView) != 0L

    var width: Int = 960
        private set
    var height: Int = 540
        private set

    init {
        // Keep the demuxer cache small. This machine class includes 8 GB Macs.
        lib.mpv_set_option_string(handle, "demuxer-max-bytes", "32MiB")
        lib.mpv_set_option_string(handle, "demuxer-max-back-bytes", "12MiB")
        lib.mpv_set_option_string(handle, "demuxer-readahead-secs", "4")
        lib.mpv_set_option_string(handle, "cache-secs", "8")
        lib.mpv_set_option_string(handle, "keep-open", "yes")
        lib.mpv_set_option_string(handle, "osc", "no")
        lib.mpv_set_option_string(handle, "input-default-bindings", "no")
        lib.mpv_set_option_string(handle, "video-sync", "display-resample")
        lib.mpv_set_option_string(handle, "interpolation", "no")
        val hwdec = when (decoderMode) {
            "SOFTWARE" -> "no"
            "HARDWARE" -> if (metalOutput || isMac()) "videotoolbox" else "auto"
            else -> if (isMac()) "videotoolbox" else "auto"
        }
        // Software frames are copied out of mpv. Hardware frames can stay on the GPU and never
        // reach the Compose image, which looks like playback that never starts.
        val software = !metalOutput
        val decode = if (software) "no" else hwdec
        lib.mpv_set_option_string(handle, "hwdec", decode)
        lib.mpv_set_option_string(handle, "hwdec-codecs", "h264,hevc,prores,av1,vp9")
        if (metalOutput) {
            // gpu-next on macvk presents through a CAMetalLayer backed by Metal.
            lib.mpv_set_option_string(handle, "vo", "gpu-next")
            lib.mpv_set_option_string(handle, "gpu-api", "vulkan")
            lib.mpv_set_option_string(handle, "gpu-context", "macvk")
            lib.mpv_set_option_string(handle, "wid", Pointer.nativeValue(macView).toString())
            lib.mpv_set_option_string(handle, "target-colorspace-hint", "yes")
            lib.mpv_set_option_string(handle, "target-trc", "auto")
            lib.mpv_set_option_string(handle, "target-prim", "auto")
            lib.mpv_set_option_string(handle, "tone-mapping", "auto")
            lib.mpv_set_option_string(handle, "hdr-compute-peak", "yes")
            lib.mpv_set_option_string(handle, "dither-depth", "auto")
        } else {
            lib.mpv_set_option_string(handle, "vo", "libmpv")
        }
        org.jplayer.desktop.StartupLog.write(
            "mpv init metal=$metalOutput hwdec=$decode vo=${if (metalOutput) "gpu-next" else "libmpv"} view=${macView?.let { Pointer.nativeValue(it) }}",
        )
        val initialized = lib.mpv_initialize(handle)
        org.jplayer.desktop.StartupLog.write("mpv_initialize result=$initialized ${errorText(initialized)}")
        check(initialized >= 0) { "mpv_initialize failed: ${errorText(initialized)}" }
        if (!metalOutput) createRenderer()
    }

    fun setBrightness(fraction: Float) {
        val value = ((fraction.coerceIn(0.2f, 1f) - 1f) * 100f).toInt()
        lib.mpv_set_property_string(handle, "brightness", value.toString())
    }

    fun open(target: String, userAgent: String) {
        val resolved = resolveTarget(target)
        org.jplayer.desktop.StartupLog.write("open file $resolved exists=${File(resolved).isFile}")
        val agent = lib.mpv_set_property_string(handle, "user-agent", userAgent)
        org.jplayer.desktop.StartupLog.write("mpv user-agent result=$agent ${errorText(agent)}")
        val loaded = lib.mpv_command_string(handle, "loadfile ${quote(resolved)} replace")
        org.jplayer.desktop.StartupLog.write("mpv_command loadfile result=$loaded ${errorText(loaded)}")
        drainEvents()
    }

    fun drainEvents() {
        while (true) {
            val event = lib.mpv_wait_event(handle, 0.0) ?: break
            val id = event.getInt(0)
            if (id == 0) break
            val error = event.getInt(4)
            org.jplayer.desktop.StartupLog.write("mpv event id=$id error=$error ${errorText(error)}")
        }
    }

    fun setPaused(paused: Boolean) {
        lib.mpv_set_property_string(handle, "pause", if (paused) "yes" else "no")
    }

    fun paused(): Boolean = propertyString("pause") == "yes"

    fun seek(seconds: Double) {
        lib.mpv_command_string(handle, "seek $seconds absolute")
    }

    fun positionMs(): Long = ((propertyDouble("time-pos") ?: 0.0) * 1000).toLong()

    fun durationMs(): Long = ((propertyDouble("duration") ?: 0.0) * 1000).toLong()

    fun setSpeed(speed: Float) {
        lib.mpv_set_property_string(handle, "speed", speed.toString())
    }

    fun setVolume(percent: Double) {
        lib.mpv_set_property_string(handle, "volume", percent.coerceIn(0.0, 200.0).toString())
    }

    fun setAudioTrack(id: Int) {
        lib.mpv_set_property_string(handle, "aid", id.toString())
    }

    fun setSubtitleTrack(id: Int) {
        lib.mpv_set_property_string(handle, "sid", if (id < 0) "no" else id.toString())
    }

    fun addSubtitle(path: String) {
        lib.mpv_command_string(handle, "sub-add ${quote(path)} select")
    }

    fun setSubtitleStyle(size: Float, encoding: String) {
        lib.mpv_set_property_string(handle, "sub-font-size", size.toInt().toString())
        lib.mpv_set_property_string(handle, "sub-codepage", encoding)
    }

    fun tracks(type: String): List<Pair<Int, String>> {
        val count = propertyString("track-list/count")?.toIntOrNull() ?: return emptyList()
        return (0 until count).mapNotNull { index ->
            val trackType = propertyString("track-list/$index/type") ?: return@mapNotNull null
            if (trackType != type) return@mapNotNull null
            val id = propertyString("track-list/$index/id")?.toIntOrNull() ?: return@mapNotNull null
            val title = propertyString("track-list/$index/title")
                ?: propertyString("track-list/$index/lang")
                ?: "Track $id"
            id to title
        }
    }

    fun renderFrame(targetWidth: Int, targetHeight: Int): BufferedImage? {
        val renderer = render ?: return null
        val api = renderLib ?: return null
        // Software frames stay modest so a Retina window does not allocate a full-size buffer.
        val scale = minOf(1.0, 1280.0 / targetWidth.coerceAtLeast(1), 720.0 / targetHeight.coerceAtLeast(1))
        val w = (targetWidth * scale).toInt().coerceAtLeast(2)
        val h = (targetHeight * scale).toInt().coerceAtLeast(2)
        width = w
        height = h
        val stride = w * 4
        val pixels = Memory((stride * h).toLong())
        val size = Memory(8)
        size.setInt(0, w)
        size.setInt(4, h)
        val format = Memory(Native.POINTER_SIZE.toLong()).also { it.setPointer(0, Pointer.createConstant(0)) }
        // format string must stay reachable
        val formatBytes = "bgr0".toByteArray(Charsets.US_ASCII) + 0
        val formatMem = Memory(formatBytes.size.toLong())
        formatMem.write(0, formatBytes, 0, formatBytes.size)
        val strideMem = Memory(8)
        strideMem.setLong(0, stride.toLong())
        val params = renderParams(
            17 to size,
            18 to formatMem,
            19 to strideMem,
            20 to pixels,
        )
        val result = api.mpv_render_context_render(renderer, params)
        if (result < 0) {
            org.jplayer.desktop.StartupLog.write("mpv_render_context_render result=$result ${errorText(result)}")
            return null
        }
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val dest = (image.raster.dataBuffer as DataBufferInt).data
        var offset = 0
        for (i in dest.indices) {
            val b = pixels.getByte(offset.toLong()).toInt() and 0xff
            val g = pixels.getByte(offset + 1L).toInt() and 0xff
            val r = pixels.getByte(offset + 2L).toInt() and 0xff
            dest[i] = (r shl 16) or (g shl 8) or b
            offset += 4
        }
        format.use { }
        return image
    }

    fun close() {
        render?.let { renderLib?.mpv_render_context_free(it) }
        render = null
        lib.mpv_terminate_destroy(handle)
    }

    private fun createRenderer() {
        val api = renderLib
        if (api == null) {
            org.jplayer.desktop.StartupLog.write("mpv render library was not loaded")
            return
        }
        val apiType = Memory(16)
        apiType.setString(0, "sw")
        val params = renderParams(1 to apiType)
        val out = Memory(Native.POINTER_SIZE.toLong())
        val created = api.mpv_render_context_create(out, handle, params)
        org.jplayer.desktop.StartupLog.write("mpv_render_context_create result=$created ${errorText(created)}")
        if (created >= 0) {
            render = out.getPointer(0)
        }
    }

    private fun errorText(code: Int): String {
        if (code >= 0) return "ok"
        return lib.mpv_error_string(code) ?: "error $code"
    }

    private fun resolveTarget(target: String): String {
        if (target.contains("://")) return target
        val file = File(target)
        return if (file.isFile) file.absolutePath else target
    }

    private fun renderParams(vararg entries: Pair<Int, Pointer>): Pointer {
        val paramSize = MpvRenderParam().size()
        val memory = Memory((paramSize * (entries.size + 1)).toLong())
        entries.forEachIndexed { index, (type, data) ->
            val offset = (index * paramSize).toLong()
            memory.setInt(offset, type)
            memory.setPointer(offset + Native.POINTER_SIZE, data)
        }
        return memory
    }

    private fun propertyString(name: String): String? {
        val pointer = lib.mpv_get_property_string(handle, name) ?: return null
        val value = pointer.getString(0)
        lib.mpv_free(pointer)
        return value
    }

    private fun propertyDouble(name: String): Double? {
        val memory = Memory(8)
        return if (lib.mpv_get_property(handle, name, MpvLib.FORMAT_DOUBLE, memory) >= 0) memory.getDouble(0) else null
    }

    private fun quote(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

interface MpvRenderLib : Library {
    fun mpv_render_context_create(res: Pointer, mpv: Pointer, params: Pointer): Int
    fun mpv_render_context_render(ctx: Pointer, params: Pointer): Int
    fun mpv_render_context_free(ctx: Pointer)

    companion object {
        fun load(): MpvRenderLib {
            val dir = MpvLib.nativeDir()
            if (dir != null) {
                val mac = File(dir, "libmpv.2.dylib")
                if (mac.exists()) return Native.load(mac.absolutePath, MpvRenderLib::class.java)
                val win = File(dir, "libmpv-2.dll")
                if (win.exists()) return Native.load(win.absolutePath, MpvRenderLib::class.java)
            }
            val absolute = dir?.let { MpvLib.bundledLibrary(it) }
            if (absolute != null) return Native.load(absolute.absolutePath, MpvRenderLib::class.java)
            return Native.load("mpv", MpvRenderLib::class.java)
        }
    }
}

private fun isMac(): Boolean = System.getProperty("os.name").lowercase().contains("mac")

private inline fun <T> Memory.use(block: (Memory) -> T): T = block(this)
