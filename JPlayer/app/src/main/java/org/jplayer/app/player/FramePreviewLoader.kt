package org.jplayer.app.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FramePreviewLoader(private val context: Context) {
    private val lock = Any()
    private val cache = LruCache<Long, Bitmap>(32)
    private var retriever: MediaMetadataRetriever? = null
    private var openUri: String? = null

    suspend fun open(uri: Uri) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val key = uri.toString()
            if (openUri == key && retriever != null) return@synchronized
            closeLocked()
            val next = MediaMetadataRetriever()
            try {
                next.setDataSource(context, uri)
                retriever = next
                openUri = key
            } catch (_: Exception) {
                runCatching { next.release() }
                retriever = null
                openUri = null
            }
        }
    }

    suspend fun frameAt(positionMs: Long): Bitmap? = withContext(Dispatchers.IO) {
        val quantized = GestureMath.quantizePreviewMs(positionMs)
        synchronized(lock) {
            cache.get(quantized)?.let { return@synchronized it }
            val source = retriever ?: return@synchronized null
            val bitmap = decode(source, quantized) ?: return@synchronized null
            cache.put(quantized, bitmap)
            bitmap
        }
    }

    fun close() {
        synchronized(lock) { closeLocked() }
    }

    private fun closeLocked() {
        cache.evictAll()
        runCatching { retriever?.release() }
        retriever = null
        openUri = null
    }

    private fun decode(source: MediaMetadataRetriever, positionMs: Long): Bitmap? {
        val timeUs = positionMs * 1000L
        return try {
            if (Build.VERSION.SDK_INT >= 27) {
                source.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    320,
                    180,
                )
            } else {
                source.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        }
    }
}
