package org.jplayer.app.player

import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.jplayer.app.data.PlaybackStore
import org.jplayer.app.data.SettingsRepository

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private var enhancer: LoudnessEnhancer? = null
    private var enhancerSessionId: Int = 0
    private var boost: Float = 1f

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            attachEnhancer(audioSessionId)
            applyBoost(boost)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val store = PlaybackStore(this)
        val settings = SettingsRepository(this).current()
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(settings.userAgent)
            .setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val exo = ExoPlayer.Builder(this, DecoderSupport.renderersFactory(this, settings.decoderMode))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exo.setPlaybackSpeed(settings.defaultSpeed.takeIf { it > 0f } ?: store.playbackSpeed)
        var tracks = exo.trackSelectionParameters.buildUpon()
        if (settings.audioLanguage.isNotBlank()) {
            tracks = tracks.setPreferredAudioLanguage(settings.audioLanguage)
        }
        if (settings.subtitleLanguage.isNotBlank()) {
            tracks = tracks.setPreferredTextLanguage(settings.subtitleLanguage)
        }
        exo.trackSelectionParameters = tracks.build()
        exo.addListener(playerListener)
        player = exo
        attachEnhancer(exo.audioSessionId)
        mediaSession = MediaSession.Builder(this, exo)
            .setCallback(SessionCallback())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val store = PlaybackStore(this)
        val current = player
        if (!store.backgroundPlayback || current == null || !current.playWhenReady) {
            current?.pause()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releaseEnhancer()
        mediaSession?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(SessionCommand(PlaybackCommands.SET_SCRUB_MODE, Bundle.EMPTY))
                .add(SessionCommand(PlaybackCommands.SCRUB_TO, Bundle.EMPTY))
                .add(SessionCommand(PlaybackCommands.SEEK_EXACT, Bundle.EMPTY))
                .add(SessionCommand(PlaybackCommands.SET_BOOST, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.accept(
                sessionCommands,
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val exo = player ?: return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE))
            when (customCommand.customAction) {
                PlaybackCommands.SET_SCRUB_MODE -> {
                    val closest = args.getBoolean(PlaybackCommands.EXTRA_CLOSEST_SYNC, false)
                    exo.setSeekParameters(if (closest) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
                }
                PlaybackCommands.SCRUB_TO -> {
                    val position = args.getLong(PlaybackCommands.EXTRA_POSITION_MS, exo.currentPosition)
                    exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                    exo.seekTo(position)
                }
                PlaybackCommands.SEEK_EXACT -> {
                    val position = args.getLong(PlaybackCommands.EXTRA_POSITION_MS, exo.currentPosition)
                    exo.setSeekParameters(SeekParameters.EXACT)
                    exo.seekTo(position)
                    exo.setSeekParameters(SeekParameters.DEFAULT)
                }
                PlaybackCommands.SET_BOOST -> {
                    boost = args.getFloat(PlaybackCommands.EXTRA_BOOST, 1f).coerceIn(1f, VolumeMath.MAX_LEVEL)
                    applyBoost(boost)
                }
                else -> return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun attachEnhancer(audioSessionId: Int) {
        if (audioSessionId == 0 || audioSessionId == enhancerSessionId && enhancer != null) return
        releaseEnhancer()
        enhancer = runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()
        enhancerSessionId = if (enhancer != null) audioSessionId else 0
    }

    private fun applyBoost(level: Float) {
        val effect = enhancer ?: run {
            player?.audioSessionId?.let { attachEnhancer(it) }
            enhancer
        } ?: return
        runCatching {
            if (level <= 1.01f) {
                effect.enabled = false
            } else {
                effect.setTargetGain(VolumeMath.boostMillibels(level))
                effect.enabled = true
            }
        }
    }

    private fun releaseEnhancer() {
        runCatching {
            enhancer?.enabled = false
            enhancer?.release()
        }
        enhancer = null
        enhancerSessionId = 0
    }
}
