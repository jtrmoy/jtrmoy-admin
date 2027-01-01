package org.jplayer.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jplayer.app.ui.theme.JpMuted
import org.jplayer.app.ui.theme.JpSurface
import org.jplayer.app.ui.theme.LocalJpColors
import org.jplayer.core.AppInfo
import org.jplayer.core.AppSettings
import org.jplayer.core.SettingsDefaults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onChange: (AppSettings) -> Unit,
    onClearLinks: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = LocalJpColors.current
    var confirmReset by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = JpSurface),
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(colors.background)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
        ) {
            Section("Player")
            ChoiceRow("Default aspect", settings.defaultAspect, SettingsDefaults.aspects) {
                onChange(settings.copy(defaultAspect = it))
            }
            ToggleRow("Resume playback", settings.resumePlayback) { onChange(settings.copy(resumePlayback = it)) }
            ChoiceRow("Default speed", "${settings.defaultSpeed}x", SettingsDefaults.speeds.map { "${it}x" }) { label ->
                onChange(settings.copy(defaultSpeed = label.removeSuffix("x").toFloat()))
            }
            ChoiceRow("Seek step", "${settings.seekStepMs / 1000} s", SettingsDefaults.seekSteps.map { "${it / 1000} s" }) { label ->
                onChange(settings.copy(seekStepMs = label.removeSuffix(" s").toLong() * 1000L))
            }
            ToggleRow("Auto-play next", settings.autoPlayNext) { onChange(settings.copy(autoPlayNext = it)) }
            ToggleRow("Background play", settings.backgroundPlay) { onChange(settings.copy(backgroundPlay = it)) }
            ToggleRow("Picture-in-picture", settings.pictureInPicture) { onChange(settings.copy(pictureInPicture = it)) }
            ChoiceRow("Screen orientation default", settings.orientationDefault, SettingsDefaults.orientations) {
                onChange(settings.copy(orientationDefault = it))
            }
            ToggleRow("Keep screen on", settings.keepScreenOn) { onChange(settings.copy(keepScreenOn = it)) }

            Section("Gestures")
            ToggleRow("Brightness swipe", settings.gestureBrightness) { onChange(settings.copy(gestureBrightness = it)) }
            ToggleRow("Volume swipe", settings.gestureVolume) { onChange(settings.copy(gestureVolume = it)) }
            ToggleRow("Seek swipe", settings.gestureSeek) { onChange(settings.copy(gestureSeek = it)) }
            ToggleRow("Pinch zoom", settings.gestureZoom) { onChange(settings.copy(gestureZoom = it)) }
            SliderRow("Swipe sensitivity", settings.swipeSensitivity, 0.5f..2f) {
                onChange(settings.copy(swipeSensitivity = it))
            }
            SliderRow("Volume boost limit", settings.volumeBoostLimit, 1f..2f) {
                onChange(settings.copy(volumeBoostLimit = it))
            }

            Section("Decoder")
            ChoiceRow("Decoder", settings.decoderMode, SettingsDefaults.decoders) {
                onChange(settings.copy(decoderMode = it))
            }

            Section("Audio")
            TextRow("Preferred language", settings.audioLanguage, "e.g. en") {
                onChange(settings.copy(audioLanguage = it))
            }
            SliderRow("Audio boost", settings.audioBoost, 1f..settings.volumeBoostLimit.coerceAtLeast(1f)) {
                onChange(settings.copy(audioBoost = it))
            }

            Section("Subtitles")
            TextRow("Preferred language", settings.subtitleLanguage, "e.g. en") {
                onChange(settings.copy(subtitleLanguage = it))
            }
            SliderRow("Size", settings.subtitleSize, 12f..36f) { onChange(settings.copy(subtitleSize = it)) }
            ChoiceRow(
                "Colour",
                colorLabel(settings.subtitleColor),
                listOf("White", "Yellow", "Cyan", "Green"),
            ) { label ->
                onChange(settings.copy(subtitleColor = colorValue(label)))
            }
            ToggleRow("Background", settings.subtitleBackground) { onChange(settings.copy(subtitleBackground = it)) }
            ChoiceRow("Encoding", settings.subtitleEncoding, SettingsDefaults.encodings) {
                onChange(settings.copy(subtitleEncoding = it))
            }
            ToggleRow("Auto-load same-name .srt", settings.autoLoadSubtitles) {
                onChange(settings.copy(autoLoadSubtitles = it))
            }

            Section("Library")
            ToggleRow("Show hidden folders", settings.showHiddenFolders) {
                onChange(settings.copy(showHiddenFolders = it))
            }
            TextRow("Excluded folders", settings.excludedFolders, "Comma-separated names") {
                onChange(settings.copy(excludedFolders = it))
            }
            ChoiceRow("Sort default", settings.sortField, listOf("NAME", "DATE", "SIZE", "LENGTH")) {
                onChange(settings.copy(sortField = it))
            }
            ToggleRow("Thumbnails", settings.thumbnails) { onChange(settings.copy(thumbnails = it)) }
            ToggleRow("Grid layout", settings.gridMode) { onChange(settings.copy(gridMode = it)) }

            Section("Network")
            TextRow("User agent", settings.userAgent, AppInfo.USER_AGENT) {
                onChange(settings.copy(userAgent = it.ifBlank { AppInfo.USER_AGENT }))
            }
            if (settings.recentLinks.isEmpty()) {
                Text("No recent links", color = JpMuted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            } else {
                settings.recentLinks.forEach { link ->
                    Text(link, color = colors.text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
            }
            TextButton(onClick = onClearLinks, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Clear recent links")
            }

            Section("Appearance")
            ChoiceRow("Theme", settings.theme, SettingsDefaults.themes) { onChange(settings.copy(theme = it)) }
            ChoiceRow("Accent colour", settings.accent, SettingsDefaults.accents) { onChange(settings.copy(accent = it)) }

            Section("About")
            Text(AppInfo.NAME, color = colors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Text("Version ${AppInfo.VERSION}", color = colors.text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            Text(AppInfo.CREDIT, color = colors.text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            Spacer(Modifier.height(8.dp))
            AppInfo.licenses.forEach { line ->
                Text(line, color = JpMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp))
            }
            TextButton(onClick = { confirmReset = true }, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text("Reset settings")
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset settings?") },
            text = { Text("This restores the default JPlayer settings. Resume positions stay saved.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onReset()
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        color = LocalJpColors.current.accent,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = LocalJpColors.current.text, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ChoiceRow(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { open = true }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(label, color = LocalJpColors.current.text)
        Text(value, color = JpMuted, fontSize = 13.sp)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column {
                    options.forEach { option ->
                        TextButton(onClick = {
                            onPick(option)
                            open = false
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(option, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text("$label  ${"%.2f".format(value)}", color = LocalJpColors.current.text)
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun TextRow(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(label, color = LocalJpColors.current.text)
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                onChange(it)
            },
            placeholder = { Text(placeholder) },
            singleLine = label != "Excluded folders",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun colorLabel(color: Int): String = when (color) {
    0xFFFFFF00.toInt() -> "Yellow"
    0xFF00E5FF.toInt() -> "Cyan"
    0xFF3DDC97.toInt() -> "Green"
    else -> "White"
}

private fun colorValue(label: String): Int = when (label) {
    "Yellow" -> 0xFFFFFF00.toInt()
    "Cyan" -> 0xFF00E5FF.toInt()
    "Green" -> 0xFF3DDC97.toInt()
    else -> 0xFFFFFFFF.toInt()
}
