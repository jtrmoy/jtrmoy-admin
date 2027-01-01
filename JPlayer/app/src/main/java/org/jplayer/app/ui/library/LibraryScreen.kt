package org.jplayer.app.ui.library

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jplayer.app.data.FolderItem
import org.jplayer.app.data.LibraryTab
import org.jplayer.app.data.ResumePolicy
import org.jplayer.app.data.SortField
import org.jplayer.app.data.VideoItem
import org.jplayer.app.ui.theme.JpAccent
import org.jplayer.app.ui.theme.JpBlack
import org.jplayer.app.ui.theme.JpMuted
import org.jplayer.app.ui.theme.JpNew
import org.jplayer.app.ui.theme.JpSurface
import org.jplayer.app.util.Formatters
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    videos: List<VideoItem>,
    folders: List<FolderItem>,
    onRequestPermission: () -> Unit,
    onTab: (LibraryTab) -> Unit,
    onOpenFolder: (FolderItem) -> Unit,
    onCloseFolder: () -> Unit,
    onQuery: (String) -> Unit,
    onSearching: (Boolean) -> Unit,
    onToggleGrid: () -> Unit,
    onSort: (SortField) -> Unit,
    onPlay: (VideoItem) -> Unit,
    onShare: (VideoItem) -> Unit,
    onRename: (VideoItem, String) -> Unit,
    onDelete: (VideoItem) -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit = {},
    onOpenLink: () -> Unit = {},
) {
    var sortMenu by remember { mutableStateOf(false) }
    var libraryMenu by remember { mutableStateOf(false) }
    var actionVideo by remember { mutableStateOf<VideoItem?>(null) }
    var renameVideo by remember { mutableStateOf<VideoItem?>(null) }
    var deleteVideo by remember { mutableStateOf<VideoItem?>(null) }
    var propertiesVideo by remember { mutableStateOf<VideoItem?>(null) }

    Scaffold(
        containerColor = JpBlack,
        topBar = {
            Column(Modifier.background(JpSurface)) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = JpSurface),
                    title = {
                        if (state.searching) {
                            OutlinedTextField(
                                value = state.query,
                                onValueChange = onQuery,
                                singleLine = true,
                                placeholder = { Text("Search videos") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = state.openFolder?.name ?: "JPlayer",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                    navigationIcon = {
                        if (state.openFolder != null || state.searching) {
                            IconButton(onClick = {
                                if (state.searching) onSearching(false) else onCloseFolder()
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { onSearching(!state.searching) }) {
                            Icon(Icons.Filled.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = onToggleGrid) {
                            Icon(
                                if (state.grid) Icons.Filled.ViewList else Icons.Filled.GridView,
                                contentDescription = "Toggle list or grid",
                            )
                        }
                        Box {
                            IconButton(onClick = { libraryMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Library menu")
                            }
                            DropdownMenu(expanded = libraryMenu, onDismissRequest = { libraryMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Network stream") },
                                    onClick = {
                                        libraryMenu = false
                                        onOpenLink()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    onClick = {
                                        libraryMenu = false
                                        onSettings()
                                    },
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { sortMenu = true }) {
                                Icon(Icons.Filled.Sort, contentDescription = "Sort")
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                SortField.entries.forEach { field ->
                                    DropdownMenuItem(
                                        text = {
                                            val selected = state.sort.field == field
                                            val arrow = if (!selected) "" else if (state.sort.order.name == "ASC") " ↑" else " ↓"
                                            Text(field.name.lowercase().replaceFirstChar { it.titlecase() } + arrow)
                                        },
                                        onClick = {
                                            onSort(field)
                                            sortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                if (state.openFolder == null) {
                    TabRow(
                        selectedTabIndex = if (state.tab == LibraryTab.FOLDERS) 0 else 1,
                        containerColor = JpSurface,
                        contentColor = JpAccent,
                    ) {
                        Tab(
                            selected = state.tab == LibraryTab.FOLDERS,
                            onClick = { onTab(LibraryTab.FOLDERS) },
                            text = { Text("Folders") },
                        )
                        Tab(
                            selected = state.tab == LibraryTab.ALL_VIDEOS,
                            onClick = { onTab(LibraryTab.ALL_VIDEOS) },
                            text = { Text("All videos") },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(JpBlack),
        ) {
            androidx.compose.material3.FloatingActionButton(
                onClick = onOpenLink,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            ) {
                Text("+ Link")
            }
            when {
                !state.permissionGranted -> PermissionPane(onRequestPermission)
                state.loading -> Text("Loading library…", color = JpMuted, modifier = Modifier.align(Alignment.Center))
                state.openFolder != null || state.tab == LibraryTab.ALL_VIDEOS -> {
                    if (videos.isEmpty()) {
                        Text("No videos found", color = JpMuted, modifier = Modifier.align(Alignment.Center))
                    } else if (state.grid) {
                        VideoGrid(videos, state, onPlay) { actionVideo = it }
                    } else {
                        VideoList(videos, state, onPlay) { actionVideo = it }
                    }
                }
                else -> {
                    if (folders.isEmpty()) {
                        Text("No folders found", color = JpMuted, modifier = Modifier.align(Alignment.Center))
                    } else if (state.grid) {
                        FolderGrid(folders, onOpenFolder)
                    } else {
                        FolderList(folders, onOpenFolder)
                    }
                }
            }
        }
    }

    actionVideo?.let { video ->
        AlertDialog(
            onDismissRequest = { actionVideo = null },
            title = { Text(video.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    ActionRow(Icons.Outlined.DriveFileRenameOutline, "Rename") {
                        renameVideo = video
                        actionVideo = null
                    }
                    ActionRow(Icons.Filled.Share, "Share") {
                        onShare(video)
                        actionVideo = null
                    }
                    ActionRow(Icons.Filled.Info, "Properties") {
                        propertiesVideo = video
                        actionVideo = null
                    }
                    ActionRow(Icons.Filled.Delete, "Delete") {
                        deleteVideo = video
                        actionVideo = null
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionVideo = null }) { Text("Close") }
            },
        )
    }

    renameVideo?.let { video ->
        var name by remember(video.id) { mutableStateOf(video.displayName) }
        AlertDialog(
            onDismissRequest = { renameVideo = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(video, name.trim())
                    renameVideo = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameVideo = null }) { Text("Cancel") }
            },
        )
    }

    deleteVideo?.let { video ->
        AlertDialog(
            onDismissRequest = { deleteVideo = null },
            title = { Text("Delete video?") },
            text = { Text("Delete ${video.displayName}? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(video)
                    deleteVideo = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteVideo = null }) { Text("Cancel") }
            },
        )
    }

    propertiesVideo?.let { video ->
        AlertDialog(
            onDismissRequest = { propertiesVideo = null },
            title = { Text("Properties") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Prop("Name", video.displayName)
                    Prop("Path", video.absolutePath ?: video.relativePath)
                    Prop("Size", Formatters.fileSize(video.sizeBytes))
                    Prop("Duration", Formatters.duration(video.durationMs))
                    Prop("Resolution", Formatters.resolution(video.width, video.height))
                    Prop("Type", video.mimeType)
                    Prop(
                        "Modified",
                        DateFormat.getDateTimeInstance().format(Date(video.dateModifiedSec * 1000)),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { propertiesVideo = null }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun PermissionPane(onRequestPermission: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = JpAccent, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text("JPlayer needs access to videos on this device.", color = Color.White)
        Spacer(Modifier.height(8.dp))
        Text("Playback stays on the phone. Nothing is uploaded.", color = JpMuted)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRequestPermission) { Text("Allow video access") }
    }
}

@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Text(label, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Prop(label: String, value: String) {
    Column {
        Text(label, color = JpMuted, fontSize = 12.sp)
        Text(value, color = Color.White)
    }
}

@Composable
private fun FolderList(folders: List<FolderItem>, onOpen: (FolderItem) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
        items(folders, key = { it.bucketId }) { folder ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = { onOpen(folder) })
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = JpAccent, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(folder.name, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${folder.videoCount} videos · ${Formatters.fileSize(folder.totalSizeBytes)}",
                        color = JpMuted,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderGrid(folders: List<FolderItem>, onOpen: (FolderItem) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(140.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(folders, key = { it.bucketId }) { folder ->
            Column(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(JpSurface)
                    .combinedClickable(onClick = { onOpen(folder) })
                    .padding(12.dp),
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = JpAccent, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                Text(folder.name, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${folder.videoCount}", color = JpMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun VideoList(
    videos: List<VideoItem>,
    state: LibraryUiState,
    onPlay: (VideoItem) -> Unit,
    onMore: (VideoItem) -> Unit,
) {
    LazyColumn {
        items(videos, key = { it.id }) { video ->
            val uri = video.uriString
            val played = uri in state.played
            val progress = ResumePolicy.progressFraction(state.positions[uri] ?: 0L, video.durationMs)
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = { onPlay(video) }, onLongClick = { onMore(video) })
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumbnail(video.uriString, Modifier.size(width = 112.dp, height = 64.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            video.displayName,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!played) {
                            Text(
                                "NEW",
                                color = Color.Black,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .background(JpNew, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        "${Formatters.duration(video.durationMs)} · ${Formatters.fileSize(video.sizeBytes)} · ${Formatters.resolution(video.width, video.height)}",
                        color = JpMuted,
                        fontSize = 12.sp,
                    )
                    if (progress > 0f) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .height(3.dp),
                            color = JpAccent,
                            trackColor = Color(0xFF333333),
                        )
                    }
                }
                IconButton(onClick = { onMore(video) }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = JpMuted)
                }
            }
        }
    }
}

@Composable
private fun VideoGrid(
    videos: List<VideoItem>,
    state: LibraryUiState,
    onPlay: (VideoItem) -> Unit,
    onMore: (VideoItem) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(videos, key = { it.id }) { video ->
            val uri = video.uriString
            val played = uri in state.played
            val progress = ResumePolicy.progressFraction(state.positions[uri] ?: 0L, video.durationMs)
            Column(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(JpSurface)
                    .combinedClickable(onClick = { onPlay(video) }, onLongClick = { onMore(video) }),
            ) {
                Box {
                    Thumbnail(video.uriString, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    Text(
                        Formatters.duration(video.durationMs),
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(Color(0x99000000), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                    if (!played) {
                        Text(
                            "NEW",
                            color = Color.Black,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .background(JpNew, RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                if (progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = JpAccent,
                        trackColor = Color(0xFF333333),
                    )
                }
                Text(
                    video.displayName,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(8.dp),
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun Thumbnail(uriString: String, modifier: Modifier) {
    val uri = Uri.parse(uriString)
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(uri, Size(320, 180), null)
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver,
                        android.content.ContentUris.parseId(uri),
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null,
                    )
                }
            }.getOrNull()
        }
    }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF222222)), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = JpMuted)
        }
    }
}
