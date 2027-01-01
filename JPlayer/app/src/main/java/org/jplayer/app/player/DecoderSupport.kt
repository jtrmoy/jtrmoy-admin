package org.jplayer.app.player

import android.content.Context
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

object DecoderSupport {
    fun renderersFactory(context: Context, preferSoftware: Boolean): DefaultRenderersFactory {
        return renderersFactory(context, if (preferSoftware) "SOFTWARE" else "AUTO")
    }

    fun renderersFactory(context: Context, decoderMode: String): DefaultRenderersFactory {
        val factory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(decoderMode != "HARDWARE")
            .setExtensionRendererMode(
                if (decoderMode == "HARDWARE") {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                },
            )
        if (decoderMode == "SOFTWARE") {
            factory.setMediaCodecSelector(SoftwarePreferredSelector)
        }
        return factory
    }

    private object SoftwarePreferredSelector : MediaCodecSelector {
        override fun getDecoderInfos(
            mimeType: String,
            requiresSecureDecoder: Boolean,
            requiresTunnelingDecoder: Boolean,
        ): List<MediaCodecInfo> {
            val infos = MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder,
            )
            return infos.sortedBy { info -> if (info.hardwareAccelerated) 1 else 0 }
        }
    }
}
