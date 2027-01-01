package org.jplayer.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jplayer.core.AppInfo
import org.jplayer.core.AppSettings
import org.jplayer.core.SettingsDefaults
import org.jplayer.core.StreamLinks
import org.jplayer.desktop.mpv.MpvPlayer
import java.awt.FileDialog
import java.awt.Frame
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetDropEvent
import com.sun.jna.Pointer
import java.awt.image.BufferedImage
import java.io.File
import javax.swing.SwingUtilities

fun main(args: Array<String>) {
    StartupLog.install()
    StartupLog.write("args ${args.joinToString(" | ")}")
    org.jplayer.desktop.mpv.MpvLib.ensureNumericLocale()
    val launchFile = args.firstOrNull { it.isNotBlank() && !it.startsWith("-") }
    if (!SingleInstance.acquire()) {
        OpenRequest.offer(launchFile)
        StartupLog.write("exiting second launch")
        return
    }
    installOpenFileHandler()
    try {
        startUi(launchFile)
    } catch (error: Throwable) {
        StartupLog.write("startup failed", error)
        throw error
    } finally {
        SingleInstance.release()
    }
}

private fun installOpenFileHandler() {
    runCatching {
        if (!java.awt.Desktop.isDesktopSupported()) return
        val desktop = java.awt.Desktop.getDesktop()
        if (desktop.isSupported(java.awt.Desktop.Action.APP_OPEN_FILE)) {
            desktop.setOpenFileHandler { event ->
                val file = event.files.firstOrNull()
                StartupLog.write("open-with ${file?.absolutePath}")
                if (file != null) OpenRequest.offer(file.absolutePath)
            }
        }
    }.onFailure { StartupLog.write("open-file handler failed", it) }
}

private fun startUi(launchFile: String?) = application {
    val settingsStore = remember { DesktopSettings() }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    val resume = remember { ResumeStore() }
    var videos by remember { mutableStateOf(emptyList<DesktopVideo>()) }
    var scanning by remember { mutableStateOf(true) }
    var scanEpoch by remember { mutableStateOf(0) }
    LaunchedEffect(scanEpoch, settings.showHiddenFolders, settings.excludedFolders) {
        scanning = true
        videos = withContext(Dispatchers.IO) { scanLibrary(settings) }
        scanning = false
        StartupLog.write("library scan finished, ${videos.size} videos")
    }
    var playing by remember {
        mutableStateOf(launchFile?.let { PlayTarget(File(it).absolutePath, File(it).name) })
    }
    LaunchedEffect(Unit) {
        if (playing != null) StartupLog.write("launch file ${playing?.uri}")
        while (true) {
            val requested = OpenRequest.take()
            if (requested != null) {
                StartupLog.write("opening requested file $requested")
                playing = PlayTarget(File(requested).absolutePath, File(requested).name)
            }
            delay(250)
        }
    }
    var showSettings by remember { mutableStateOf(false) }
    var showLink by remember { mutableStateOf(false) }
    var linkError by remember { mutableStateOf<String?>(null) }
    val windowState = rememberWindowState(width = 1180.dp, height = 760.dp)
    val mac = System.getProperty("os.name").lowercase().contains("mac")

    Window(
        onCloseRequest = {
            StartupLog.write("window close")
            exitApplication()
        },
        title = "JPlayer",
        state = windowState,
        onPreviewKeyEvent = { event ->
            if (event.type != KeyEventType.KeyDown) return@Window false
            val modifier = if (mac) event.isMetaPressed else event.isCtrlPressed
            when {
                modifier && event.key == Key.N -> {
                    showLink = true
                    true
                }
                modifier && event.key == Key.Comma -> {
                    showSettings = true
                    true
                }
                else -> false
            }
        },
    ) {
        LaunchedEffect(window) {
            window.isVisible = true
            window.toFront()
            StartupLog.write("window shown")
            window.dropTarget = object : DropTarget() {
                override fun drop(event: DropTargetDropEvent) {
                    event.acceptDrop(DnDConstants.ACTION_COPY)
                    val files = event.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
                    val file = files?.firstOrNull() as? File
                    if (file != null) playing = PlayTarget(file.absolutePath, file.name)
                    event.dropComplete(true)
                }
            }
        }
        MaterialTheme(colorScheme = scheme(settings)) {
            Box(Modifier.fillMaxSize().background(background(settings))) {
                when {
                    showSettings -> SettingsPane(
                        settings = settings,
                        onBack = { showSettings = false },
                        onChange = {
                            settings = it
                            settingsStore.save(it)
                            videos = emptyList()
                            scanning = true
                            scanEpoch++
                        },
                    )
                    playing != null -> PlayerPane(
                        target = playing!!,
                        settings = settings,
                        resume = resume,
                        fullscreen = windowState.placement == WindowPlacement.Fullscreen,
                        onToggleFullscreen = {
                            windowState.placement = if (windowState.placement == WindowPlacement.Fullscreen) {
                                WindowPlacement.Floating
                            } else {
                                WindowPlacement.Fullscreen
                            }
                        },
                        onClose = { playing = null },
                    )
                    else -> LibraryPane(
                        videos = videos,
                        scanning = scanning,
                        settings = settings,
                        resume = resume,
                        onOpen = { playing = PlayTarget(it.file.absolutePath, it.file.name) },
                        onOpenFile = {
                            val dialog = FileDialog(null as Frame?, "Open video", FileDialog.LOAD)
                            dialog.isVisible = true
                            val file = dialog.file
                            if (file != null) {
                                val path = File(dialog.directory, file)
                                playing = PlayTarget(path.absolutePath, path.name)
                            }
                        },
                        onLink = { showLink = true },
                        onSettings = { showSettings = true },
                        onRefresh = {
                            scanning = true
                            videos = emptyList()
                            scanEpoch++
                        },
                    )
                }
            }
        }

        if (showLink) {
            val clipboard = runCatching {
                java.awt.Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
            }.getOrNull()
            LinkDialog(
                initial = StreamLinks.clipboardUrl(clipboard).orEmpty(),
                recent = settings.recentLinks,
                error = linkError,
                onDismiss = { showLink = false; linkError = null },
                onOpen = { raw ->
                    val url = StreamLinks.normalize(raw)
                    if (url == null) {
                        linkError = "Enter an http, https, rtsp, or rtmp link."
                    } else {
                        settings = settings.withRecentLink(url)
                        settingsStore.save(settings)
                        showLink = false
                        linkError = null
                        playing = PlayTarget(url, url)
                    }
                },
            )
        }
    }
}

data class PlayTarget(val uri: String, val title: String)

@Composable
private fun LibraryPane(
    videos: List<DesktopVideo>,
    scanning: Boolean,
    settings: AppSettings,
    resume: ResumeStore,
    onOpen: (DesktopVideo) -> Unit,
    onOpenFile: () -> Unit,
    onLink: () -> Unit,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    var folder by remember { mutableStateOf<String?>(null) }
    var all by remember { mutableStateOf(false) }
    val folders = videos.groupBy { it.folder }.toList().sortedBy { it.first.lowercase() }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF161616)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("JPlayer", color = Color.White, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenFile) { Text("Open") }
            TextButton(onClick = onLink) { Text("Network stream") }
            TextButton(onClick = onRefresh) { Text("Refresh") }
            TextButton(onClick = onSettings) { Text("Settings") }
        }
        Row(Modifier.padding(8.dp)) {
            TextButton(onClick = { all = false; folder = null }) { Text("Folders") }
            TextButton(onClick = { all = true; folder = null }) { Text("All videos") }
        }
        if (scanning) {
            Text("Scanning library…", color = Color.White, modifier = Modifier.padding(14.dp))
        }
        if (!all && folder == null) {
            LazyColumn {
                items(folders) { (name, items) ->
                    Text(
                        "$name  (${items.size})",
                        color = Color.White,
                        modifier = Modifier.fillMaxWidth().clickable { folder = name }.padding(14.dp),
                    )
                }
            }
        } else {
            val shown = if (folder != null) videos.filter { it.folder == folder } else videos
            LazyColumn {
                items(shown) { video ->
                    val saved = resume.position(video.file.absolutePath)
                    // LazyColumn composes visible rows only, so thumbnails load on demand.
                    val thumb by produceState<BufferedImage?>(null, video.file, settings.thumbnails) {
                        value = if (settings.thumbnails) withContext(Dispatchers.IO) { Thumbnails.load(video.file) } else null
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(video) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val image = thumb
                        if (image != null) {
                            Image(
                                bitmap = image.toComposeImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.width(72.dp).height(42.dp),
                                contentScale = ContentScale.Crop,
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Column {
                            Text(video.file.name, color = Color.White)
                            Text(
                                "${video.folder}  ${video.sizeBytes / 1024} KB" + if (saved > 0) "  resume" else "",
                                color = Color(0xFFB0B0B0),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPane(
    target: PlayTarget,
    settings: AppSettings,
    resume: ResumeStore,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
) {
    var macView by remember { mutableStateOf<Pointer?>(null) }
    var player by remember { mutableStateOf<MpvPlayer?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var frame by remember { mutableStateOf<BufferedImage?>(null) }
    var previewImage by remember { mutableStateOf<BufferedImage?>(null) }
    var videoOriginX by remember { mutableStateOf(0.0) }
    var videoOriginY by remember { mutableStateOf(0.0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(100f) }
    var brightness by remember { mutableFloatStateOf(1f) }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var preview by remember { mutableStateOf<String?>(null) }
    var abStart by remember { mutableStateOf<Long?>(null) }
    var abEnd by remember { mutableStateOf<Long?>(null) }
    var sleepUntil by remember { mutableLongStateOf(0L) }
    var viewWidth by remember { mutableStateOf(960) }
    var viewHeight by remember { mutableStateOf(540) }
    val focus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        // Software frames are drawn by Compose. A Metal child view sits above that image,
        // so a failed embedded mpv init leaves a black overlay and playback looks dead.
        macView = null
        StartupLog.write("playback start ${target.uri}")
        Thread {
            val created = runCatching { MpvPlayer(null, settings.decoderMode) }.getOrElse { failure ->
                StartupLog.write("mpv create failed", failure)
                null
            }
            player = created
            if (created == null) {
                error = "Could not load the bundled playback engine."
                StartupLog.write("playback engine unavailable")
            } else {
                StartupLog.write("playback engine ready metal=${created.metalOutput}")
            }
        }.start()
        onDispose {
            val created = player
            Thread {
                created?.close()
            }.start()
        }
    }

    LaunchedEffect(player, target.uri) {
        val mpv = player ?: return@LaunchedEffect
        withContext(Dispatchers.Default) {
            StartupLog.write("loadfile begin ${target.uri}")
            mpv.open(target.uri, settings.userAgent)
            mpv.setSpeed(settings.defaultSpeed)
            mpv.setSubtitleStyle(settings.subtitleSize, settings.subtitleEncoding)
            if (settings.audioBoost > 1f) mpv.setVolume((settings.audioBoost * 100).toDouble())
            val saved = if (settings.resumePlayback) resume.position(target.uri) else 0L
            if (saved > 0) mpv.seek(saved / 1000.0)
            if (settings.autoLoadSubtitles && !StreamLinks.looksLikeUrl(target.uri)) {
                siblingSubtitle(File(target.uri))?.let { mpv.addSubtitle(it.absolutePath) }
            }
        }
        focus.requestFocus()
    }

    LaunchedEffect(player) {
        val mpv = player ?: return@LaunchedEffect
        while (true) {
            withContext(Dispatchers.Default) {
                mpv.drainEvents()
                position = mpv.positionMs()
                duration = mpv.durationMs()
                paused = mpv.paused()
                if (!mpv.metalOutput) {
                    val rendered = mpv.renderFrame(viewWidth, viewHeight)
                    if (rendered != null && frame == null) {
                        StartupLog.write("first frame rendered ${rendered.width}x${rendered.height} position=${position}ms")
                    }
                    frame = rendered
                }
                val end = abEnd
                val start = abStart
                if (start != null && end != null && position >= end) mpv.seek(start / 1000.0)
                if (sleepUntil > 0 && System.currentTimeMillis() >= sleepUntil) {
                    mpv.setPaused(true)
                    sleepUntil = 0
                }
                if (settings.resumePlayback) resume.save(target.uri, position, duration)
            }
            if (position > 0 && position / 1000 != (position - 8) / 1000) {
                StartupLog.write("playback position=${position}ms duration=${duration}ms paused=$paused frame=${frame != null}")
            }
            // Poll near the display refresh. mpv paces presented frames to the display link.
            delay(8)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val mpv = player
                if (event.type != KeyEventType.KeyDown || mpv == null) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Spacebar -> {
                        Thread { mpv.setPaused(!mpv.paused()) }.start(); true
                    }
                    Key.F -> {
                        onToggleFullscreen(); true
                    }
                    Key.DirectionLeft -> {
                        Thread { mpv.seek(((position - settings.seekStepMs).coerceAtLeast(0)) / 1000.0) }.start(); true
                    }
                    Key.DirectionRight -> {
                        Thread { mpv.seek((position + settings.seekStepMs) / 1000.0) }.start(); true
                    }
                    Key.Escape -> {
                        onClose(); true
                    }
                    else -> false
                }
            }
            .pointerInput(settings) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val delta = event.changes.first().scrollDelta.y
                            val left = event.changes.first().position.x < size.width / 2f
                            if (left && settings.gestureBrightness) {
                                brightness = (brightness - delta * 0.05f * settings.swipeSensitivity).coerceIn(0.2f, 1f)
                                val level = brightness
                                Thread { player?.setBrightness(level) }.start()
                            } else if (!left && settings.gestureVolume) {
                                volume = (volume - delta * 4f * settings.swipeSensitivity)
                                    .coerceIn(0f, settings.volumeBoostLimit * 100f)
                                val level = volume.toDouble()
                                Thread { player?.setVolume(level) }.start()
                            }
                        }
                    }
                }
            },
    ) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF161616)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Library") }
            Text(target.title, color = Color.White, modifier = Modifier.weight(1f))
            Text(if (fullscreen) "Fullscreen" else "", color = Color.White)
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged {
                    viewWidth = it.width
                    viewHeight = it.height
                }
                .onGloballyPositioned { coordinates ->
                    val origin = coordinates.positionInWindow()
                    videoOriginX = origin.x.toDouble()
                    videoOriginY = origin.y.toDouble()
                    val view = macView
                    if (view != null) {
                        val scale = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                            .defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX
                            .coerceAtLeast(1.0)
                        MacNative.layoutVideoView(
                            view,
                            videoOriginX / scale,
                            videoOriginY / scale,
                            viewWidth / scale,
                            viewHeight / scale,
                        )
                    }
                }
                .clickable(
                    onClick = {},
                )
                .pointerInput(Unit) {
                    // Double-click fullscreen is handled by the window key F as well.
                },
            contentAlignment = Alignment.Center,
        ) {
            val image = frame
            if (image != null) {
                Image(
                    bitmap = image.toComposeImageBitmap(),
                    contentDescription = "Video",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = when (settings.defaultAspect) {
                        "CROP" -> ContentScale.Crop
                        "STRETCH" -> ContentScale.FillBounds
                        "FILL" -> ContentScale.FillWidth
                        else -> ContentScale.Fit
                    },
                )
            } else if (error != null) {
                Text(error ?: "", color = Color.White)
            }
            if (player?.metalOutput != true) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - brightness).coerceIn(0f, 0.8f))))
            }
            if (preview != null) {
                Column(Modifier.align(Alignment.BottomCenter).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val shot = previewImage
                    if (shot != null) {
                        Image(
                            bitmap = shot.toComposeImageBitmap(),
                            contentDescription = "Seek preview",
                            modifier = Modifier.width(160.dp).height(90.dp),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Text(preview ?: "", color = Color.White)
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF161616)).padding(8.dp)) {
            Slider(
                value = if (duration > 0) position.toFloat() / duration else 0f,
                onValueChange = { fraction ->
                    val targetMs = (fraction * duration).toLong()
                    preview = formatTime(targetMs)
                    Thread { player?.seek(targetMs / 1000.0) }.start()
                    val local = File(target.uri)
                    if (local.isFile) {
                        Thread { previewImage = Thumbnails.preview(local, 240) }.start()
                    }
                },
                onValueChangeFinished = {
                    preview = null
                    previewImage = null
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val mpv = player
                    if (mpv != null) Thread { mpv.setPaused(!mpv.paused()) }.start()
                }) { Text(if (paused) "Play" else "Pause") }
                Text("${formatTime(position)} / ${formatTime(duration)}", color = Color.White)
                Text("Vol ${volume.toInt()}%", color = Color.White)
                listOf(0.5f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                    TextButton(onClick = {
                        speed = value
                        Thread { player?.setSpeed(value) }.start()
                    }) { Text("${value}x") }
                }
                TextButton(onClick = {
                    Thread {
                        val tracks = player?.tracks("audio").orEmpty()
                        tracks.firstOrNull()?.let { player?.setAudioTrack(it.first) }
                    }.start()
                }) { Text("Audio") }
                TextButton(onClick = {
                    Thread {
                        val tracks = player?.tracks("sub").orEmpty()
                        if (tracks.isEmpty()) player?.setSubtitleTrack(-1) else player?.setSubtitleTrack(tracks.first().first)
                    }.start()
                }) { Text("Subs") }
                TextButton(onClick = {
                    val dialog = FileDialog(null as Frame?, "Open subtitle", FileDialog.LOAD)
                    dialog.isVisible = true
                    if (dialog.file != null) {
                        val sub = File(dialog.directory, dialog.file).absolutePath
                        Thread { player?.addSubtitle(sub) }.start()
                    }
                }) { Text("Load sub") }
                TextButton(onClick = {
                    when {
                        abStart == null -> abStart = position
                        abEnd == null -> abEnd = position
                        else -> {
                            abStart = null
                            abEnd = null
                        }
                    }
                }) { Text("A-B") }
                TextButton(onClick = { sleepUntil = System.currentTimeMillis() + 15 * 60_000L }) { Text("Sleep 15") }
                TextButton(onClick = onToggleFullscreen) { Text("Fullscreen") }
            }
        }
    }
}

@Composable
private fun SettingsPane(settings: AppSettings, onBack: () -> Unit, onChange: (AppSettings) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Settings", color = Color.White)
        section("Player")
        toggle("Resume playback", settings.resumePlayback) { onChange(settings.copy(resumePlayback = it)) }
        toggle("Auto-play next", settings.autoPlayNext) { onChange(settings.copy(autoPlayNext = it)) }
        toggle("Keep screen on", settings.keepScreenOn) { onChange(settings.copy(keepScreenOn = it)) }
        choice("Default aspect", settings.defaultAspect, SettingsDefaults.aspects) { onChange(settings.copy(defaultAspect = it)) }
        choice("Default speed", settings.defaultSpeed.toString(), SettingsDefaults.speeds.map { it.toString() }) {
            onChange(settings.copy(defaultSpeed = it.toFloat()))
        }
        choice("Seek step", settings.seekStepMs.toString(), SettingsDefaults.seekSteps.map { it.toString() }) {
            onChange(settings.copy(seekStepMs = it.toLong()))
        }
        section("Gestures")
        toggle("Brightness wheel", settings.gestureBrightness) { onChange(settings.copy(gestureBrightness = it)) }
        toggle("Volume wheel", settings.gestureVolume) { onChange(settings.copy(gestureVolume = it)) }
        toggle("Seek", settings.gestureSeek) { onChange(settings.copy(gestureSeek = it)) }
        Text("Swipe sensitivity ${"%.2f".format(settings.swipeSensitivity)}", color = Color.White)
        Slider(settings.swipeSensitivity, { onChange(settings.copy(swipeSensitivity = it)) }, valueRange = 0.5f..2f)
        Text("Volume boost limit ${"%.2f".format(settings.volumeBoostLimit)}", color = Color.White)
        Slider(settings.volumeBoostLimit, { onChange(settings.copy(volumeBoostLimit = it)) }, valueRange = 1f..2f)
        section("Decoder")
        choice("Decoder", settings.decoderMode, SettingsDefaults.decoders) {
            onChange(settings.copy(decoderMode = it))
        }
        section("Audio")
        field("Preferred language", settings.audioLanguage) { onChange(settings.copy(audioLanguage = it)) }
        section("Subtitles")
        field("Preferred language", settings.subtitleLanguage) { onChange(settings.copy(subtitleLanguage = it)) }
        choice("Encoding", settings.subtitleEncoding, SettingsDefaults.encodings) { onChange(settings.copy(subtitleEncoding = it)) }
        toggle("Auto-load same-name .srt", settings.autoLoadSubtitles) { onChange(settings.copy(autoLoadSubtitles = it)) }
        section("Library")
        toggle("Show hidden folders", settings.showHiddenFolders) { onChange(settings.copy(showHiddenFolders = it)) }
        field("Excluded folders", settings.excludedFolders) { onChange(settings.copy(excludedFolders = it)) }
        toggle("Thumbnails", settings.thumbnails) { onChange(settings.copy(thumbnails = it)) }
        section("Network")
        field("User agent", settings.userAgent) { onChange(settings.copy(userAgent = it)) }
        settings.recentLinks.forEach { Text(it, color = Color.White) }
        TextButton(onClick = { onChange(settings.copy(recentLinks = emptyList())) }) { Text("Clear recent links") }
        section("Appearance")
        choice("Theme", settings.theme, SettingsDefaults.themes) { onChange(settings.copy(theme = it)) }
        choice("Accent", settings.accent, SettingsDefaults.accents) { onChange(settings.copy(accent = it)) }
        section("About")
        Text(AppInfo.NAME, color = Color.White)
        Text("Version ${AppInfo.VERSION}", color = Color.White)
        Text(AppInfo.CREDIT, color = Color.White)
        AppInfo.licenses.forEach { Text(it, color = Color(0xFFB0B0B0)) }
        TextButton(onClick = { onChange(AppSettings()) }) { Text("Reset settings") }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LinkDialog(
    initial: String,
    recent: List<String>,
    error: String?,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    var url by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open network stream") },
        text = {
            Column {
                OutlinedTextField(url, { url = it }, modifier = Modifier.fillMaxWidth().focusRequester(focus), label = { Text("URL") })
                if (error != null) Text(error, color = Color(0xFFFF6B6B))
                recent.forEach { link ->
                    Text(link, modifier = Modifier.fillMaxWidth().clickable { url = link }.padding(4.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onOpen(url) }) { Text("Open") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable private fun section(text: String) { Text(text, color = Color(0xFF3DDC97), modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) }
@Composable private fun toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, modifier = Modifier.weight(1f)); Switch(value, onChange)
    }
}
@Composable private fun choice(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$label: $value", color = Color.White, modifier = Modifier.weight(1f))
        options.forEach { option -> TextButton(onClick = { onPick(option) }) { Text(option) } }
    }
}
@Composable private fun field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
}

private fun scheme(settings: AppSettings) = if (settings.theme == "LIGHT") lightColorScheme() else darkColorScheme(
    background = if (settings.theme == "AMOLED") Color.Black else Color(0xFF101010),
)
private fun background(settings: AppSettings) = if (settings.theme == "LIGHT") Color(0xFFF4F4F4) else if (settings.theme == "AMOLED") Color.Black else Color(0xFF101010)
private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
