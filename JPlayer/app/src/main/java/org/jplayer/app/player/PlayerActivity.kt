package org.jplayer.app.player

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import android.widget.Toast
import org.jplayer.app.data.AspectMode
import org.jplayer.app.data.OrientationMode
import org.jplayer.app.data.PlaybackStore
import org.jplayer.app.data.SettingsRepository
import org.jplayer.core.AppSettings
import org.jplayer.core.StreamLinks
import org.jplayer.app.ui.player.PlayerScreen
import org.jplayer.app.ui.theme.JPlayerTheme

class PlayerActivity : ComponentActivity() {
    private lateinit var store: PlaybackStore
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    var player by mutableStateOf<Player?>(null)
        private set
    var title by mutableStateOf("JPlayer")
        private set
    var locked by mutableStateOf(false)
    var aspect by mutableStateOf(AspectMode.FIT)
    var orientationMode by mutableStateOf(OrientationMode.AUTO)
    var speed by mutableFloatStateOf(1f)
    var inPip by mutableStateOf(false)
        private set
    var videoFrameRate by mutableFloatStateOf(0f)
        private set
    var brightness by mutableFloatStateOf(0.5f)
    var volumeFraction by mutableFloatStateOf(0.5f)
    var sleepRemainingMs by mutableLongStateOf(0L)
    var abStartMs by mutableStateOf<Long?>(null)
    var abEndMs by mutableStateOf<Long?>(null)
    var preferSoftware by mutableStateOf(false)
    var subtitleSize by mutableFloatStateOf(18f)
    var subtitleColor by mutableIntStateOf(0xFFFFFFFF.toInt())
    var seekStepMs by mutableLongStateOf(10_000L)
    var gestureBrightness by mutableStateOf(true)
    var gestureVolume by mutableStateOf(true)
    var gestureSeek by mutableStateOf(true)
    var gestureZoom by mutableStateOf(true)
    var swipeSensitivity by mutableFloatStateOf(1f)
    var volumeBoostLimit by mutableFloatStateOf(2f)
    var subtitleBackground by mutableStateOf(true)
    private var resumePlayback = true
    private var autoPlayNext = true
    private var pictureInPictureEnabled = true
    private var keepScreenOn = true
    private var streamPlayback = false

    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var playlistUris: List<Uri> = emptyList()
    private var playlistTitles: List<String> = emptyList()
    private var startIndex: Int = 0
    private val externalSubtitles = mutableListOf<MediaItem.SubtitleConfiguration>()
    private var lastScrubAtMs: Long = 0L

    private val listener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            val rate = selectedFrameRate(tracks)
            if (rate > 0f) {
                videoFrameRate = rate
                DisplayTuning.matchVideoFrameRate(this@PlayerActivity, null, rate)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            title = mediaItem?.mediaMetadata?.title?.toString()
                ?: mediaItem?.mediaId
                ?: title
            externalSubtitles.clear()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) persistPosition()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && autoPlayNext) {
                val player = controller ?: return
                if (player.hasNextMediaItem()) player.seekToNextMediaItem()
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val message = if (streamPlayback) {
                "Could not play this link. Check the URL and your connection."
            } else {
                "Could not play this video."
            }
            Toast.makeText(this@PlayerActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PlaybackStore(this)
        applySettings(SettingsRepository(this).current())
        applyOrientation()
        DisplayTuning.applyPlayer(this)
        if (!keepScreenOn) {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        volumeControlStream = AudioManager.STREAM_MUSIC
        readIntent(intent)
        syncVolumeFraction()
        brightness = currentWindowBrightness()

        setContent {
            JPlayerTheme {
                PlayerScreen(activity = this)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        connectController()
    }

    override fun onStop() {
        persistPosition()
        if (!store.backgroundPlayback) {
            controller?.pause()
        }
        releaseController()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
        controller?.let { preparePlaylist(it) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (pictureInPictureEnabled && controller?.isPlaying == true && !locked) {
            enterPip()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            DisplayTuning.hideSystemBars(this)
        } else {
            DisplayTuning.applyPlayer(this)
            applyOrientation()
        }
    }

    override fun onResume() {
        super.onResume()
        DisplayTuning.applyPlayer(this)
        applyOrientation()
        if (videoFrameRate > 0f) {
            DisplayTuning.matchVideoFrameRate(this, null, videoFrameRate)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            controller?.volume = 1f
            sendBoost(1f)
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            syncVolumeFraction()
        }
        return super.onKeyUp(keyCode, event)
    }

    fun cycleAspect() {
        aspect = aspect.next()
    }

    fun toggleOrientation() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        updateOrientationMode(OrientationMode.tapToggle(landscape))
    }

    fun updateOrientationMode(mode: OrientationMode) {
        orientationMode = mode
        store.orientationMode = mode
        applyOrientation()
    }

    fun updateSpeed(value: Float) {
        speed = value.coerceIn(0.25f, 4f)
        store.playbackSpeed = speed
        controller?.setPlaybackSpeed(speed)
    }

    fun setBrightnessFraction(value: Float) {
        brightness = value.coerceIn(0.01f, 1f)
        val attrs = window.attributes
        attrs.screenBrightness = brightness
        window.attributes = attrs
    }

    fun updateVolumeFraction(value: Float) {
        volumeFraction = value.coerceIn(0f, volumeBoostLimit.coerceIn(1f, VolumeMath.MAX_LEVEL))
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val output = VolumeMath.interpolate(volumeFraction, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, output.streamIndex, 0)
        controller?.volume = output.playerVolume
        sendBoost(output.boost)
    }

    fun seekBy(deltaMs: Long) {
        val player = controller ?: return
        val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        player.seekTo(GestureMath.clampPosition(player.currentPosition + deltaMs, duration))
    }

    fun beginScrub() {
        lastScrubAtMs = 0L
        sendScrubMode(closestSync = true)
    }

    fun scrubTo(positionMs: Long) {
        val now = System.currentTimeMillis()
        if (now - lastScrubAtMs < 40L) return
        lastScrubAtMs = now
        val extras = Bundle().apply { putLong(PlaybackCommands.EXTRA_POSITION_MS, positionMs) }
        if (!sendCommand(PlaybackCommands.SCRUB_TO, extras)) {
            controller?.seekTo(positionMs)
        }
    }

    fun endScrub(positionMs: Long) {
        val extras = Bundle().apply { putLong(PlaybackCommands.EXTRA_POSITION_MS, positionMs) }
        if (!sendCommand(PlaybackCommands.SEEK_EXACT, extras)) {
            controller?.seekTo(positionMs)
        }
        sendScrubMode(closestSync = false)
        lastScrubAtMs = 0L
    }

    fun currentMediaUri(): Uri? {
        val mediaId = controller?.currentMediaItem?.mediaId ?: playlistUris.getOrNull(startIndex)?.toString()
        return mediaId?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    fun playNext() {
        controller?.seekToNextMediaItem()
    }

    fun playPrevious() {
        controller?.seekToPreviousMediaItem()
    }

    fun setSleepTimer(minutes: Int) {
        sleepRemainingMs = if (minutes <= 0) 0L else minutes * 60_000L
    }

    fun tickSleep(deltaMs: Long) {
        if (sleepRemainingMs <= 0L) return
        sleepRemainingMs = (sleepRemainingMs - deltaMs).coerceAtLeast(0L)
        if (sleepRemainingMs == 0L) {
            controller?.pause()
        }
    }

    fun markAbPoint() {
        val position = controller?.currentPosition ?: return
        when {
            abStartMs == null -> abStartMs = position
            abEndMs == null && position > (abStartMs ?: 0L) -> abEndMs = position
            else -> {
                abStartMs = null
                abEndMs = null
            }
        }
    }

    fun enforceAbRepeat() {
        val start = abStartMs ?: return
        val end = abEndMs ?: return
        val player = controller ?: return
        if (player.currentPosition >= end) {
            player.seekTo(start)
        }
    }

    fun addExternalSubtitle(uri: Uri, name: String) {
        val config = SubtitleSupport.configuration(uri, name) ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The picker grant is enough for this session.
        }
        externalSubtitles.removeAll { it.uri == uri }
        externalSubtitles += config
        val player = controller ?: return
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val items = currentMediaItems(player)
        if (index in items.indices) {
            player.setMediaItems(items, index, position)
            player.prepare()
            player.play()
        }
    }

    fun selectTrack(type: @C.TrackType Int, groupIndex: Int, trackIndex: Int) {
        val player = controller ?: return
        val groups = player.currentTracks.groups.filter { it.type == type }
        val group = groups.getOrNull(groupIndex) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(
                androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, trackIndex),
            )
            .setTrackTypeDisabled(type, false)
            .build()
    }

    fun disableTrackType(type: @C.TrackType Int) {
        val player = controller ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(type, true)
            .build()
    }

    fun updateSubtitleStyle(sizeSp: Float, color: Int) {
        subtitleSize = sizeSp
        subtitleColor = color
        store.subtitleSizeSp = sizeSp
        store.subtitleColor = color
    }

    fun setSoftwareDecoder(enabled: Boolean) {
        preferSoftware = enabled
        store.preferSoftwareDecoder = enabled
        // Takes effect the next time the playback service creates its player.
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26) {
            val width = controller?.videoSize?.width ?: 16
            val height = controller?.videoSize?.height ?: 9
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(width.coerceAtLeast(1), height.coerceAtLeast(1)))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    private fun applyOrientation() {
        requestedOrientation = when (orientationMode) {
            OrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
            OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationMode.REVERSE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        }
    }

    private fun connectController() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val mediaController = future.get()
                controller = mediaController
                player = mediaController
                mediaController.addListener(listener)
                mediaController.setPlaybackSpeed(speed)
                if (volumeFraction > 1f) {
                    updateVolumeFraction(volumeFraction)
                } else {
                    mediaController.volume = 1f
                    sendBoost(1f)
                }
                if (mediaController.mediaItemCount == 0) {
                    preparePlaylist(mediaController)
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun releaseController() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    private fun preparePlaylist(player: MediaController) {
        if (playlistUris.isEmpty()) return
        val items = playlistUris.mapIndexed { index, uri -> mediaItem(uri, playlistTitles.getOrElse(index) { "Video" }) }
        val startUri = playlistUris.getOrNull(startIndex)?.toString().orEmpty()
        val duration = intent.getLongExtra(EXTRA_DURATION, 0L)
        val resume = if (resumePlayback) store.resumePosition(startUri, duration) else 0L
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), resume)
        player.prepare()
        player.playWhenReady = true
        store.markPlayed(startUri)
    }

    private fun currentMediaItems(player: Player): List<MediaItem> {
        return (0 until player.mediaItemCount).map { index ->
            val item = player.getMediaItemAt(index)
            if (index == player.currentMediaItemIndex && externalSubtitles.isNotEmpty()) {
                item.buildUpon().setSubtitleConfigurations(externalSubtitles).build()
            } else {
                item
            }
        }
    }

    private fun mediaItem(uri: Uri, title: String): MediaItem {
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(uri.toString())
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
    }

    private fun readIntent(intent: Intent) {
        val extraUris = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(EXTRA_URIS, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(EXTRA_URIS)
        }
        val extraTitles = intent.getStringArrayListExtra(EXTRA_TITLES)
        val data = intent.data
        if (!extraUris.isNullOrEmpty()) {
            playlistUris = extraUris
            playlistTitles = extraTitles ?: extraUris.map { it.lastPathSegment ?: "Video" }
            startIndex = intent.getIntExtra(EXTRA_INDEX, 0)
        } else if (data != null) {
            playlistUris = listOf(data)
            playlistTitles = listOf(intent.getStringExtra(EXTRA_TITLE) ?: data.lastPathSegment ?: "Video")
            startIndex = 0
        }
        title = playlistTitles.getOrElse(startIndex) { "JPlayer" }
        streamPlayback = intent.getBooleanExtra(EXTRA_STREAM, false) ||
            playlistUris.any { StreamLinks.looksLikeUrl(it.toString()) }
    }

    private fun applySettings(settings: AppSettings) {
        preferSoftware = settings.decoderMode == "SOFTWARE"
        subtitleSize = settings.subtitleSize
        subtitleColor = settings.subtitleColor
        subtitleBackground = settings.subtitleBackground
        speed = settings.defaultSpeed
        orientationMode = OrientationMode.fromStored(settings.orientationDefault)
        aspect = runCatching { AspectMode.valueOf(settings.defaultAspect) }.getOrDefault(AspectMode.FIT)
        seekStepMs = settings.seekStepMs
        gestureBrightness = settings.gestureBrightness
        gestureVolume = settings.gestureVolume
        gestureSeek = settings.gestureSeek
        gestureZoom = settings.gestureZoom
        swipeSensitivity = settings.swipeSensitivity
        volumeBoostLimit = settings.volumeBoostLimit
        resumePlayback = settings.resumePlayback
        autoPlayNext = settings.autoPlayNext
        pictureInPictureEnabled = settings.pictureInPicture
        keepScreenOn = settings.keepScreenOn
        store.playbackSpeed = settings.defaultSpeed
        store.subtitleSizeSp = settings.subtitleSize
        store.subtitleColor = settings.subtitleColor
        store.orientationMode = orientationMode
        store.backgroundPlayback = settings.backgroundPlay
        store.preferSoftwareDecoder = preferSoftware
    }

    private fun persistPosition() {
        val player = controller ?: return
        val uri = player.currentMediaItem?.mediaId ?: return
        if (!resumePlayback) return
        val duration = player.duration.takeIf { it > 0 } ?: 0L
        store.savePosition(uri, player.currentPosition, duration)
    }

    private fun selectedFrameRate(tracks: Tracks): Float {
        tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.forEach { group ->
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) {
                    val rate = group.getTrackFormat(i).frameRate
                    if (rate > 0f) return rate
                }
            }
        }
        return 0f
    }

    private fun syncVolumeFraction() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        volumeFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun currentWindowBrightness(): Float {
        val value = window.attributes.screenBrightness
        if (value >= 0f) return value
        val system = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        return (system / 255f).coerceIn(0.01f, 1f)
    }

    private fun sendScrubMode(closestSync: Boolean) {
        val extras = Bundle().apply { putBoolean(PlaybackCommands.EXTRA_CLOSEST_SYNC, closestSync) }
        sendCommand(PlaybackCommands.SET_SCRUB_MODE, extras)
    }

    private fun sendBoost(level: Float) {
        val extras = Bundle().apply { putFloat(PlaybackCommands.EXTRA_BOOST, level) }
        sendCommand(PlaybackCommands.SET_BOOST, extras)
    }

    private fun sendCommand(action: String, extras: Bundle): Boolean {
        val mediaController = controller ?: return false
        val command = SessionCommand(action, Bundle.EMPTY)
        if (!mediaController.isSessionCommandAvailable(command)) return false
        mediaController.sendCustomCommand(command, extras)
        return true
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_URIS = "uris"
        const val EXTRA_TITLES = "titles"
        const val EXTRA_INDEX = "index"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_STREAM = "stream"
    }
}
