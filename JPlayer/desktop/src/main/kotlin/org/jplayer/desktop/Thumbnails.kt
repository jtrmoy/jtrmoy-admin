package org.jplayer.desktop

import java.awt.Image
import java.awt.image.BufferedImage
import java.io.File
import java.util.LinkedHashMap
import javax.imageio.ImageIO

/**
 * Small preview cache. Library rows ask for a thumbnail only when they are composed,
 * and each image is stored downscaled so an 8 GB Mac does not keep full frames.
 */
object Thumbnails {
    private const val MAX_EDGE = 160
    private const val MEMORY_LIMIT = 24
    private val memory = object : LinkedHashMap<String, BufferedImage>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BufferedImage>?): Boolean {
            return size > MEMORY_LIMIT
        }
    }

    @Synchronized
    fun cached(path: String): BufferedImage? = memory[path]

    fun load(file: File): BufferedImage? {
        cached(file.absolutePath)?.let { return it }
        val disk = cacheFile(file)
        val image = when {
            disk.isFile -> runCatching { ImageIO.read(disk) }.getOrNull()
            MacNative.isMac() && MacNative.thumbnailJpeg(file, disk, MAX_EDGE) -> runCatching { ImageIO.read(disk) }.getOrNull()
            else -> null
        } ?: return null
        val scaled = downscale(image, MAX_EDGE)
        synchronized(this) { memory[file.absolutePath] = scaled }
        return scaled
    }

    fun preview(file: File, maxEdge: Int = 240): BufferedImage? {
        if (!file.isFile) return null
        val disk = File(cacheDir(), "preview-${file.name.hashCode()}-$maxEdge.jpg")
        if (MacNative.isMac()) {
            MacNative.thumbnailJpeg(file, disk, maxEdge)
            val image = runCatching { ImageIO.read(disk) }.getOrNull() ?: return null
            return downscale(image, maxEdge)
        }
        return null
    }

    private fun cacheFile(file: File): File {
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}".hashCode().toUInt().toString(16)
        return File(cacheDir(), "$key.jpg")
    }

    private fun cacheDir(): File {
        val home = File(System.getProperty("user.home"))
        val dir = if (MacNative.isMac()) {
            File(home, "Library/Caches/JPlayer/thumbs")
        } else {
            File(home, ".cache/JPlayer/thumbs")
        }
        dir.mkdirs()
        return dir
    }

    private fun downscale(image: BufferedImage, maxEdge: Int): BufferedImage {
        val edge = maxOf(image.width, image.height)
        if (edge <= maxEdge) return image
        val scale = maxEdge.toDouble() / edge
        val w = (image.width * scale).toInt().coerceAtLeast(1)
        val h = (image.height * scale).toInt().coerceAtLeast(1)
        val scaled = image.getScaledInstance(w, h, Image.SCALE_SMOOTH)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val graphics = out.createGraphics()
        graphics.drawImage(scaled, 0, 0, null)
        graphics.dispose()
        return out
    }
}
