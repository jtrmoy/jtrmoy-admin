package org.jplayer.app.ui.player

import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Typeface
import android.os.BatteryManager
import android.text.format.DateFormat
import android.util.TypedValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.SubtitleView
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jplayer.app.data.AspectMode
import org.jplayer.app.data.OrientationMode
import org.jplayer.app.player.FramePreviewLoader
import org.jplayer.app.player.GestureKind
import org.jplayer.app.player.GestureMath
import org.jplayer.app.player.PlayerActivity
import org.jplayer.app.ui.theme.JpAccent
import org.jplayer.app.util.Formatters
import java.util.Date
import kotlin.math.abs
import kotlin.math.max

private val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)

private data class LevelHud(
    val kind: GestureKind,
    val value: Float,
    val max: Float,
)

private data class SeekHud(
    val deltaMs: Long,
    val targetMs: Long,
    val frame: Bitmap?,
)

@Composable
fun PlayerScreen(activity: PlayerActivity) {
    val player = activity.player
    var controlsVisible by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var hud by remember { mutableStateOf<String?>(null) }
    var levelHud by remember { mutableStateOf<LevelHud?>(null) }
    var seekHud by remember { mutableStateOf<SeekHud?>(null) }
    var moreMenu by remember { mutableStateOf(false) }
    var orientationMenu by remember { mutableStateOf(false) }
    var speedDialog by remember { mutableStateOf(false) }
    var audioDialog by remember { mutableStateOf(false) }
    var subtitleDialog by remember { mutableStateOf(false) }
    var subtitleStyleDialog by remember { mutableStateOf(false) }
    var sleepDialog by remember { mutableStateOf(false) }
    val clock = rememberClock()
    val battery = rememberBattery()
    val scope = rememberCoroutineScope()
    val previewLoader = remember { FramePreviewLoader(activity) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var lastTapX by remember { mutableFloatStateOf(0f) }
    var pendingToggle by remember { mutableStateOf<Job?>(null) }

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val viewConfiguration = LocalViewConfiguration.current
    val minEdgePx = with(density) { 24.dp.toPx() }
    val gestureInsets = WindowInsets.systemGestures
    val statusInsets = WindowInsets.statusBars
    val leftGuard = max(gestureInsets.getLeft(density, layoutDirection).toFloat(), minEdgePx)
    val rightGuard = max(gestureInsets.getRight(density, layoutDirection).toFloat(), minEdgePx)
    val topGuard = max(
        max(statusInsets.getTop(density).toFloat(), gestureInsets.getTop(density).toFloat()),
        minEdgePx,
    )
    val bottomGuard = max(gestureInsets.getBottom(density).toFloat(), minEdgePx)
    val touchSlop = max(viewConfiguration.touchSlop, GestureMath.TOUCH_SLOP_PX)

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = activity.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
                ?: uri.lastPathSegment
                ?: "subtitle.srt"
            activity.addExternalSubtitle(uri, name)
        }
    }

    DisposableEffect(previewLoader) {
        onDispose { previewLoader.close() }
    }

    LaunchedEffect(player?.currentMediaItem?.mediaId) {
        val uri = activity.currentMediaUri()
        if (uri != null) previewLoader.open(uri)
    }

    LaunchedEffect(player) {
        while (true) {
            val current = activity.player
            if (current != null) {
                position = current.currentPosition
                duration = current.duration.coerceAtLeast(0L)
                playing = current.isPlaying
                activity.enforceAbRepeat()
            }
            activity.tickSleep(250L)
            delay(250L)
        }
    }

    LaunchedEffect(controlsVisible, playing, activity.locked, orientationMenu, moreMenu) {
        if (controlsVisible && playing && !activity.locked && !orientationMenu && !moreMenu) {
            delay(3500L)
            controlsVisible = false
        }
    }

    val contentScale = when (activity.aspect) {
        AspectMode.FIT -> ContentScale.Fit
        AspectMode.FILL -> ContentScale.FillWidth
        AspectMode.CROP -> ContentScale.Crop
        AspectMode.STRETCH -> ContentScale.FillBounds
        AspectMode.ORIGINAL -> ContentScale.None
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(
                activity.locked,
                player,
                leftGuard,
                rightGuard,
                topGuard,
                bottomGuard,
                touchSlop,
            ) {
                if (activity.locked) {
                    awaitEachGesture {
                        awaitFirstDown()
                        controlsVisible = true
                    }
                    return@pointerInput
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val width = size.width.toFloat()
                    val height = size.height.toFloat()
                    val ignoreSwipe = GestureMath.isSystemGestureStart(
                        down.position.x,
                        down.position.y,
                        width,
                        height,
                        leftGuard,
                        topGuard,
                        rightGuard,
                        bottomGuard,
                    )
                    var kind = GestureKind.NONE
                    var totalDx = 0f
                    var totalDy = 0f
                    var lastX = down.position.x
                    var lastY = down.position.y
                    var seekBase = activity.player?.currentPosition ?: 0L
                    var brightnessBase = activity.brightness
                    var volumeBase = activity.volumeFraction
                    var zooming = false
                    var moved = false
                    var lastPreviewAt = 0L
                    val mediaDuration = (activity.player?.duration ?: 0L).coerceAtLeast(0L)

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2 && activity.gestureZoom) {
                            zooming = true
                            pendingToggle?.cancel()
                            val zoomChange = event.calculateZoom()
                            zoom = (zoom * zoomChange).coerceIn(1f, 4f)
                            hud = "Zoom ${(zoom * 100).toInt()}%"
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressed.size == 1 && !zooming && !ignoreSwipe) {
                            val change = pressed.first()
                            val dx = change.position.x - lastX
                            val dy = change.position.y - lastY
                            totalDx += dx * activity.swipeSensitivity
                            totalDy += dy * activity.swipeSensitivity
                            lastX = change.position.x
                            lastY = change.position.y
                            if (kind == GestureKind.NONE) {
                                kind = GestureMath.lockAxis(totalDx, totalDy, down.position.x, width, touchSlop)
                                if (kind == GestureKind.SEEK && !activity.gestureSeek) kind = GestureKind.NONE
                                if (kind == GestureKind.BRIGHTNESS && !activity.gestureBrightness) kind = GestureKind.NONE
                                if (kind == GestureKind.VOLUME && !activity.gestureVolume) kind = GestureKind.NONE
                                if (kind == GestureKind.SEEK) {
                                    pendingToggle?.cancel()
                                    activity.beginScrub()
                                } else if (kind != GestureKind.NONE) {
                                    pendingToggle?.cancel()
                                }
                            }
                            if (kind != GestureKind.NONE) {
                                moved = true
                                change.consume()
                                when (kind) {
                                    GestureKind.SEEK -> {
                                        val delta = GestureMath.seekDeltaMs(totalDx, width, mediaDuration)
                                        val target = GestureMath.clampPosition(seekBase + delta, mediaDuration)
                                        activity.scrubTo(target)
                                        val currentFrame = seekHud?.frame
                                        seekHud = SeekHud(delta, target, currentFrame)
                                        val now = System.currentTimeMillis()
                                        if (now - lastPreviewAt >= 50L) {
                                            lastPreviewAt = now
                                            scope.launch {
                                                val frame = previewLoader.frameAt(target)
                                                val latest = seekHud
                                                if (latest != null && latest.targetMs == target) {
                                                    seekHud = latest.copy(frame = frame ?: latest.frame)
                                                }
                                            }
                                        }
                                    }
                                    GestureKind.BRIGHTNESS -> {
                                        val next = GestureMath.applyLevel(
                                            brightnessBase,
                                            totalDy,
                                            height,
                                            GestureMath.BRIGHTNESS_MAX,
                                        )
                                        activity.setBrightnessFraction(next)
                                        levelHud = LevelHud(GestureKind.BRIGHTNESS, next, GestureMath.BRIGHTNESS_MAX)
                                    }
                                    GestureKind.VOLUME -> {
                                        val next = GestureMath.applyLevel(
                                            volumeBase,
                                            totalDy,
                                            height,
                                            activity.volumeBoostLimit,
                                        )
                                        activity.updateVolumeFraction(next)
                                        levelHud = LevelHud(GestureKind.VOLUME, next, activity.volumeBoostLimit)
                                    }
                                    else -> Unit
                                }
                            }
                        }
                        if (event.changes.all { !it.pressed }) break
                    }

                    if (kind == GestureKind.SEEK && seekHud != null) {
                        val delta = GestureMath.seekDeltaMs(totalDx, width, mediaDuration)
                        activity.endScrub(GestureMath.clampPosition(seekBase + delta, mediaDuration))
                    }
                    seekHud = null
                    levelHud = null
                    if (zooming) {
                        hud = null
                    }

                    if (!moved && !zooming) {
                        val upX = lastX
                        val now = System.currentTimeMillis()
                        if (now - lastTapAt < 300L && abs(upX - lastTapX) < 96f) {
                            pendingToggle?.cancel()
                            pendingToggle = null
                            lastTapAt = 0L
                            val delta = GestureMath.doubleTapSeekMs(upX, width, activity.seekStepMs)
                            if (delta != 0L) {
                                activity.seekBy(delta)
                                hud = Formatters.signedDelta(delta)
                                scope.launch {
                                    delay(700L)
                                    if (hud == Formatters.signedDelta(delta)) hud = null
                                }
                            } else {
                                val current = activity.player
                                if (current != null) {
                                    if (current.isPlaying) current.pause() else current.play()
                                }
                            }
                        } else {
                            lastTapAt = now
                            lastTapX = upX
                            pendingToggle?.cancel()
                            pendingToggle = scope.launch {
                                delay(280L)
                                controlsVisible = !controlsVisible
                            }
                        }
                    }
                }
            },
    ) {
        ContentFrame(
            player = player,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                },
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            contentScale = contentScale,
        )

        SubtitleOverlay(player = player, sizeSp = activity.subtitleSize, color = activity.subtitleColor)

        if (!activity.inPip && (controlsVisible || activity.locked)) {
            if (activity.locked) {
                IconButton(
                    onClick = { activity.locked = false },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(16.dp)
                        .background(Color(0x66000000), RoundedCornerShape(24.dp)),
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = "Unlock", tint = Color.White)
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Color(0x99000000))
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { activity.finish() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Text(
                            activity.title,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.Medium,
                        )
                        Text("$battery%", color = Color.White, fontSize = 13.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(clock, color = Color.White, fontSize = 13.sp)
                        Spacer(Modifier.width(4.dp))
                        OrientationButton(
                            mode = activity.orientationMode,
                            menuOpen = orientationMenu,
                            onMenuOpenChange = { orientationMenu = it },
                            onToggle = {
                                activity.toggleOrientation()
                                hud = activity.orientationMode.label()
                                scope.launch {
                                    delay(800L)
                                    if (hud == activity.orientationMode.label()) hud = null
                                }
                            },
                            onSelect = { mode ->
                                activity.updateOrientationMode(mode)
                                orientationMenu = false
                                hud = mode.label()
                                scope.launch {
                                    delay(800L)
                                    if (hud == mode.label()) hud = null
                                }
                            },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Color(0x99000000))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Formatters.duration(position), color = Color.White, fontSize = 12.sp)
                            Slider(
                                value = if (duration > 0) position.toFloat() / duration.toFloat() else 0f,
                                onValueChange = { fraction ->
                                    if (duration > 0) activity.player?.seekTo((fraction * duration).toLong())
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Text(Formatters.duration(duration), color = Color.White, fontSize = 12.sp)
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { activity.locked = true; controlsVisible = true }) {
                                Icon(Icons.Filled.LockOpen, contentDescription = "Lock", tint = Color.White)
                            }
                            IconButton(onClick = { activity.playPrevious() }) {
                                Icon(Icons.Filled.FastRewind, contentDescription = "Previous", tint = Color.White)
                            }
                            IconButton(onClick = {
                                val current = activity.player ?: return@IconButton
                                if (current.isPlaying) current.pause() else current.play()
                            }) {
                                Icon(
                                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = "Play or pause",
                                    tint = JpAccent,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                            IconButton(onClick = { activity.playNext() }) {
                                Icon(Icons.Filled.FastForward, contentDescription = "Next", tint = Color.White)
                            }
                            IconButton(onClick = { activity.cycleAspect() }) {
                                Icon(Icons.Filled.AspectRatio, contentDescription = activity.aspect.label(), tint = Color.White)
                            }
                            IconButton(onClick = { speedDialog = true }) {
                                Icon(Icons.Filled.Speed, contentDescription = "Speed", tint = Color.White)
                            }
                            IconButton(onClick = { audioDialog = true }) {
                                Icon(Icons.Filled.Audiotrack, contentDescription = "Audio", tint = Color.White)
                            }
                            IconButton(onClick = { subtitleDialog = true }) {
                                Icon(Icons.Filled.ClosedCaption, contentDescription = "Subtitles", tint = Color.White)
                            }
                            Box {
                                IconButton(onClick = { moreMenu = true }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White)
                                }
                                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                                    DropdownMenuItem(text = { Text("Sleep timer") }, onClick = { moreMenu = false; sleepDialog = true })
                                    DropdownMenuItem(
                                        text = {
                                            val label = when {
                                                activity.abStartMs == null -> "A-B repeat: set A"
                                                activity.abEndMs == null -> "A-B repeat: set B"
                                                else -> "A-B repeat: clear"
                                            }
                                            Text(label)
                                        },
                                        onClick = { activity.markAbPoint(); moreMenu = false },
                                    )
                                    DropdownMenuItem(text = { Text("Picture-in-picture") }, onClick = { activity.enterPip(); moreMenu = false })
                                    DropdownMenuItem(text = { Text("Subtitle style") }, onClick = { moreMenu = false; subtitleStyleDialog = true })
                                    DropdownMenuItem(
                                        text = { Text(if (activity.preferSoftware) "Decoder: software" else "Decoder: hardware") },
                                        onClick = {
                                            activity.setSoftwareDecoder(!activity.preferSoftware)
                                            moreMenu = false
                                        },
                                    )
                                    DropdownMenuItem(text = { Text("Aspect: ${activity.aspect.label()}") }, onClick = { activity.cycleAspect(); moreMenu = false })
                                    OrientationMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = {
                                                val mark = if (activity.orientationMode == mode) " ✓" else ""
                                                Text("Orientation: ${mode.label()}$mark")
                                            },
                                            onClick = {
                                                activity.updateOrientationMode(mode)
                                                moreMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (activity.sleepRemainingMs > 0L) {
                            Text(
                                "Sleep in ${Formatters.duration(activity.sleepRemainingMs)}",
                                color = JpAccent,
                                fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
            }
        }

        levelHud?.let { level ->
            VerticalLevelBar(
                hud = level,
                modifier = Modifier
                    .align(if (level.kind == GestureKind.BRIGHTNESS) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 28.dp),
            )
        }

        seekHud?.let { seek ->
            SeekPreview(
                seek = seek,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (hud != null && seekHud == null && levelHud == null) {
            Text(
                hud ?: "",
                color = Color.White,
                fontSize = 18.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0x99000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    if (speedDialog) {
        ChoiceDialog("Playback speed", speeds.map { Formatters.speedLabel(it) }, onDismiss = { speedDialog = false }) { index ->
            activity.updateSpeed(speeds[index])
            speedDialog = false
        }
    }
    if (sleepDialog) {
        val options = listOf(0, 15, 30, 45, 60)
        ChoiceDialog("Sleep timer", options.map { if (it == 0) "Off" else "$it min" }, onDismiss = { sleepDialog = false }) { index ->
            activity.setSleepTimer(options[index])
            sleepDialog = false
        }
    }
    if (audioDialog) {
        TrackDialog(
            player = player,
            type = C.TRACK_TYPE_AUDIO,
            title = "Audio track",
            onDismiss = { audioDialog = false },
            onSelect = { group, track -> activity.selectTrack(C.TRACK_TYPE_AUDIO, group, track); audioDialog = false },
        )
    }
    if (subtitleDialog) {
        TrackDialog(
            player = player,
            type = C.TRACK_TYPE_TEXT,
            title = "Subtitles",
            extraAction = "Load .srt / .ass / .vtt",
            onExtra = {
                subtitleDialog = false
                subtitlePicker.launch(arrayOf("*/*"))
            },
            onDisable = { activity.disableTrackType(C.TRACK_TYPE_TEXT); subtitleDialog = false },
            onDismiss = { subtitleDialog = false },
            onSelect = { group, track -> activity.selectTrack(C.TRACK_TYPE_TEXT, group, track); subtitleDialog = false },
        )
    }
    if (subtitleStyleDialog) {
        SubtitleStyleDialog(
            size = activity.subtitleSize,
            color = activity.subtitleColor,
            onDismiss = { subtitleStyleDialog = false },
            onChange = { size, color -> activity.updateSubtitleStyle(size, color) },
        )
    }
}

@Composable
private fun OrientationButton(
    mode: OrientationMode,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onToggle: () -> Unit,
    onSelect: (OrientationMode) -> Unit,
) {
    val icon = orientationIcon(mode)
    Box {
        Box(
            modifier = Modifier
                .size(48.dp)
                .combinedClickable(
                    onClick = onToggle,
                    onLongClick = { onMenuOpenChange(true) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = mode.label(),
                tint = Color.White,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        rotationZ = if (mode == OrientationMode.REVERSE_LANDSCAPE) 180f else 0f
                    },
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }) {
            OrientationMode.entries.forEach { option ->
                DropdownMenuItem(
                    text = {
                        val mark = if (mode == option) " ✓" else ""
                        Text("${option.label()}$mark")
                    },
                    onClick = { onSelect(option) },
                )
            }
        }
    }
}

private fun orientationIcon(mode: OrientationMode): ImageVector {
    return when (mode) {
        OrientationMode.AUTO -> Icons.Filled.ScreenRotation
        OrientationMode.LANDSCAPE, OrientationMode.REVERSE_LANDSCAPE -> Icons.Filled.StayCurrentLandscape
        OrientationMode.PORTRAIT -> Icons.Filled.StayCurrentPortrait
    }
}

@Composable
private fun VerticalLevelBar(hud: LevelHud, modifier: Modifier = Modifier) {
    val fraction = (hud.value / hud.max).coerceIn(0f, 1f)
    val icon = when (hud.kind) {
        GestureKind.BRIGHTNESS -> Icons.Filled.Brightness6
        GestureKind.VOLUME -> if (hud.value <= 0.001f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp
        else -> Icons.Filled.Brightness6
    }
    Column(
        modifier = modifier
            .background(Color(0x99000000), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .width(8.dp)
                .height(160.dp)
                .background(Color(0x55FFFFFF), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fraction)
                    .background(if (hud.value > 1f) JpAccent else Color.White, RoundedCornerShape(4.dp)),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("${GestureMath.percent(hud.value)}%", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SeekPreview(seek: SeekHud, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color(0xCC000000), RoundedCornerShape(10.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val frame = seek.frame
        if (frame != null && !frame.isRecycled) {
            Image(
                bitmap = frame.asImageBitmap(),
                contentDescription = "Seek preview",
                modifier = Modifier
                    .width(180.dp)
                    .height(102.dp),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.height(8.dp))
        }
        Text(
            "${Formatters.signedDelta(seek.deltaMs)}   ${Formatters.duration(seek.targetMs)}",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SubtitleOverlay(player: Player?, sizeSp: Float, color: Int) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            SubtitleView(context).apply {
                setApplyEmbeddedStyles(false)
                setApplyEmbeddedFontSizes(false)
            }
        },
        update = { view ->
            view.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            view.setStyle(
                androidx.media3.ui.CaptionStyleCompat(
                    color,
                    0x80000000.toInt(),
                    android.graphics.Color.TRANSPARENT,
                    androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK,
                    Typeface.SANS_SERIF,
                ),
            )
            view.setCues(player?.currentCues?.cues ?: emptyList())
        },
    )
    // Recompose while cues change.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            tick = player?.currentPosition ?: 0L
            delay(200L)
        }
    }
    tick
}

@Composable
private fun TrackDialog(
    player: Player?,
    type: Int,
    title: String,
    extraAction: String? = null,
    onExtra: (() -> Unit)? = null,
    onDisable: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSelect: (Int, Int) -> Unit,
) {
    val entries = remember(player, type, player?.currentTracks) {
        val groups = player?.currentTracks?.groups?.filter { it.type == type }.orEmpty()
        buildList {
            groups.forEachIndexed { groupIndex, group ->
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val label = format.label
                        ?: format.language
                        ?: format.sampleMimeType
                        ?: "Track ${i + 1}"
                    add(Triple(groupIndex, i, label + if (group.isTrackSelected(i)) " ✓" else ""))
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (entries.isEmpty()) Text("No tracks found")
                entries.forEach { (group, track, label) ->
                    TextButton(onClick = { onSelect(group, track) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label, modifier = Modifier.fillMaxWidth())
                    }
                }
                if (onDisable != null) {
                    TextButton(onClick = onDisable) { Text("Off") }
                }
                if (extraAction != null && onExtra != null) {
                    TextButton(onClick = onExtra) { Text(extraAction) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ChoiceDialog(title: String, options: List<String>, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { index, label ->
                    TextButton(onClick = { onPick(index) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun SubtitleStyleDialog(
    size: Float,
    color: Int,
    onDismiss: () -> Unit,
    onChange: (Float, Int) -> Unit,
) {
    var localSize by remember { mutableFloatStateOf(size) }
    val colors = listOf(
        0xFFFFFFFF.toInt() to "White",
        0xFFFFFF00.toInt() to "Yellow",
        0xFF00E5FF.toInt() to "Cyan",
        0xFF3DDC97.toInt() to "Green",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Subtitle style") },
        text = {
            Column {
                Text("Size ${localSize.toInt()} sp")
                Slider(value = localSize, onValueChange = {
                    localSize = it
                    onChange(it, color)
                }, valueRange = 12f..36f)
                colors.forEach { (value, label) ->
                    TextButton(onClick = { onChange(localSize, value) }) { Text(label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun rememberClock(): String {
    val context = LocalContext.current
    var clock by remember { mutableStateOf(DateFormat.getTimeFormat(context).format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            clock = DateFormat.getTimeFormat(context).format(Date())
            delay(15_000L)
        }
    }
    return clock
}

@Composable
private fun rememberBattery(): Int {
    val context = LocalContext.current
    var level by remember { mutableStateOf(readBattery(context)) }
    DisposableEffect(Unit) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, intent: Intent?) {
                level = readBattery(context)
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return level
}

private fun readBattery(context: android.content.Context): Int {
    val manager = context.getSystemService(android.content.Context.BATTERY_SERVICE) as BatteryManager
    return manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
}
