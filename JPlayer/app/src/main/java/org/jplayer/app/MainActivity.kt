package org.jplayer.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.jplayer.app.data.SettingsRepository
import org.jplayer.app.data.VideoItem
import org.jplayer.app.player.DisplayTuning
import org.jplayer.app.player.PlayerActivity
import org.jplayer.app.ui.library.LibraryScreen
import org.jplayer.app.ui.library.LibraryViewModel
import org.jplayer.app.ui.library.OpenLinkDialog
import org.jplayer.app.ui.settings.SettingsScreen
import org.jplayer.app.ui.theme.JPlayerTheme
import org.jplayer.app.util.Permissions
import org.jplayer.core.AppSettings
import org.jplayer.core.StreamLinks

class MainActivity : ComponentActivity() {
    private val viewModel: LibraryViewModel by viewModels()
    private lateinit var settingsRepository: SettingsRepository
    private var openLinkRequest by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsRepository = SettingsRepository(this)
        DisplayTuning.applyLibrary(this)
        handleSharedText(intent)
        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(AppSettings())
            JPlayerTheme(settings) {
                val state by viewModel.state.collectAsStateWithLifecycle()
                var pendingDelete by remember { mutableStateOf<VideoItem?>(null) }
                var showSettings by remember { mutableStateOf(false) }
                var linkError by remember { mutableStateOf<String?>(null) }
                val scope = rememberCoroutineScope()

                LaunchedEffect(settings) {
                    viewModel.applySettings(settings)
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) { result ->
                    val granted = result[Permissions.videoReadPermission()] == true ||
                        hasVideoPermission()
                    viewModel.setPermission(granted)
                }

                val deleteLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartIntentSenderForResult(),
                ) {
                    pendingDelete = null
                    viewModel.refresh()
                }

                LaunchedEffect(Unit) {
                    if (hasVideoPermission()) {
                        viewModel.setPermission(true)
                    } else {
                        val needed = mutableListOf(Permissions.videoReadPermission())
                        Permissions.extraLegacyWritePermission()?.let { needed += it }
                        if (Permissions.needsNotificationPermission()) {
                            needed += Manifest.permission.POST_NOTIFICATIONS
                        }
                        permissionLauncher.launch(needed.toTypedArray())
                    }
                }

                if (showSettings) {
                    SettingsScreen(
                        settings = settings,
                        onBack = { showSettings = false },
                        onChange = { next -> scope.launch { settingsRepository.update { next } } },
                        onClearLinks = { scope.launch { settingsRepository.clearRecentLinks() } },
                        onReset = { scope.launch { settingsRepository.reset() } },
                    )
                } else {
                    LibraryScreen(
                        state = state,
                        videos = viewModel.visibleVideos(),
                        folders = viewModel.visibleFolders(),
                        onRequestPermission = {
                            val needed = mutableListOf(Permissions.videoReadPermission())
                            Permissions.extraLegacyWritePermission()?.let { needed += it }
                            permissionLauncher.launch(needed.toTypedArray())
                        },
                        onTab = viewModel::setTab,
                        onOpenFolder = viewModel::openFolder,
                        onCloseFolder = viewModel::closeFolder,
                        onQuery = viewModel::setQuery,
                        onSearching = viewModel::setSearching,
                        onToggleGrid = {
                            viewModel.toggleGrid()
                            scope.launch {
                                settingsRepository.update { it.copy(gridMode = !settings.gridMode) }
                            }
                        },
                        onSort = viewModel::setSort,
                        onPlay = { video -> openPlayer(video) },
                        onShare = { video -> share(video) },
                        onRename = { video, name ->
                            val ok = viewModel.rename(video, name)
                            if (!ok) requestWriteThenRename(video, name)
                        },
                        onDelete = { video ->
                            if (Build.VERSION.SDK_INT >= 30) {
                                pendingDelete = video
                                val sender = MediaStore.createDeleteRequest(
                                    contentResolver,
                                    listOf(Uri.parse(video.uriString)),
                                ).intentSender
                                deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                            } else {
                                val ok = viewModel.delete(video)
                                if (!ok) {
                                    Toast.makeText(this, "Could not delete ${video.displayName}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onRefresh = viewModel::refresh,
                        onSettings = { showSettings = true },
                        onOpenLink = {
                            linkError = null
                            openLinkRequest = true
                        },
                    )
                }

                if (openLinkRequest) {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
                    OpenLinkDialog(
                        clipboardText = clip,
                        recentLinks = settings.recentLinks,
                        error = linkError,
                        onDismiss = { openLinkRequest = false },
                        onOpen = { raw ->
                            val url = StreamLinks.normalize(raw)
                            if (url == null) {
                                linkError = "Enter an http, https, rtsp, or rtmp link."
                            } else {
                                openLinkRequest = false
                                scope.launch { settingsRepository.rememberLink(url) }
                                openStream(url)
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSharedText(intent)
    }

    override fun onResume() {
        super.onResume()
        DisplayTuning.applyLibrary(this)
        if (hasVideoPermission()) viewModel.refresh()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.isCtrlPressed && event.keyCode == KeyEvent.KEYCODE_N) {
            openLinkRequest = true
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleSharedText(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val url = StreamLinks.normalize(text) ?: text.lineSequence().mapNotNull { StreamLinks.normalize(it) }.firstOrNull()
        if (url != null) openStream(url)
    }

    private fun hasVideoPermission(): Boolean {
        val permission = Permissions.videoReadPermission()
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun openPlayer(video: VideoItem) {
        val playlist = viewModel.playlistFor(video)
        val intent = Intent(this, PlayerActivity::class.java).apply {
            data = Uri.parse(video.uriString)
            putExtra(PlayerActivity.EXTRA_TITLE, video.displayName)
            putExtra(PlayerActivity.EXTRA_INDEX, playlist.indexOfFirst { it.id == video.id }.coerceAtLeast(0))
            putParcelableArrayListExtra(
                PlayerActivity.EXTRA_URIS,
                ArrayList(playlist.map { Uri.parse(it.uriString) }),
            )
            putStringArrayListExtra(
                PlayerActivity.EXTRA_TITLES,
                ArrayList(playlist.map { it.displayName }),
            )
            putExtra(PlayerActivity.EXTRA_DURATION, video.durationMs)
        }
        startActivity(intent)
    }

    private fun openStream(url: String) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            data = Uri.parse(url)
            putExtra(PlayerActivity.EXTRA_TITLE, url)
            putExtra(PlayerActivity.EXTRA_STREAM, true)
        }
        startActivity(intent)
    }

    private fun share(video: VideoItem) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = video.mimeType.ifBlank { "video/*" }
            putExtra(Intent.EXTRA_STREAM, Uri.parse(video.uriString))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Share video"))
    }

    private fun requestWriteThenRename(video: VideoItem, name: String) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val sender = MediaStore.createWriteRequest(contentResolver, listOf(Uri.parse(video.uriString))).intentSender
                writeRename = video to name
                writeLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (_: Exception) {
                Toast.makeText(this, "Could not rename ${video.displayName}", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Could not rename ${video.displayName}", Toast.LENGTH_SHORT).show()
        }
    }

    private var writeRename: Pair<VideoItem, String>? = null
    private val writeLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val pending = writeRename
        writeRename = null
        if (result.resultCode == RESULT_OK && pending != null) {
            viewModel.rename(pending.first, pending.second)
        }
    }
}
