package org.jplayer.app.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jplayer.app.data.FolderItem
import org.jplayer.app.data.LibraryTab
import org.jplayer.app.data.MediaLibrary
import org.jplayer.app.data.PlaybackStore
import org.jplayer.app.data.SortField
import org.jplayer.app.data.SortOrder
import org.jplayer.app.data.SortSpec
import org.jplayer.app.data.VideoItem
import org.jplayer.app.data.VideoSort
import org.jplayer.core.AppSettings

data class LibraryUiState(
    val loading: Boolean = true,
    val permissionGranted: Boolean = false,
    val tab: LibraryTab = LibraryTab.FOLDERS,
    val query: String = "",
    val searching: Boolean = false,
    val grid: Boolean = false,
    val sort: SortSpec = SortSpec(),
    val videos: List<VideoItem> = emptyList(),
    val folders: List<FolderItem> = emptyList(),
    val openFolder: FolderItem? = null,
    val played: Set<String> = emptySet(),
    val positions: Map<String, Long> = emptyMap(),
    val message: String? = null,
    val thumbnails: Boolean = true,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val library = MediaLibrary(application)
    private val store = PlaybackStore(application)

    private val _state = MutableStateFlow(
        LibraryUiState(
            grid = store.gridMode,
            sort = SortSpec(store.sortField, store.sortOrder),
        ),
    )
    val state: StateFlow<LibraryUiState> = _state
    private var settings: AppSettings = AppSettings()

    fun applySettings(next: AppSettings) {
        settings = next
        store.gridMode = next.gridMode
        _state.update {
            it.copy(
                grid = next.gridMode,
                thumbnails = next.thumbnails,
                sort = SortSpec(
                    runCatching { SortField.valueOf(next.sortField) }.getOrDefault(SortField.DATE),
                    runCatching { SortOrder.valueOf(next.sortOrder) }.getOrDefault(SortOrder.DESC),
                ),
            )
        }
        refresh()
    }

    fun setPermission(granted: Boolean) {
        _state.update { it.copy(permissionGranted = granted) }
        if (granted) refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val videos = withContext(Dispatchers.IO) { library.loadVideos() }.filter { video ->
                val hidden = video.bucketName.startsWith(".") || video.relativePath.split('/').any { it.startsWith(".") }
                val excluded = settings.excludedFolderNames()
                val blocked = video.bucketName.lowercase() in excluded ||
                    video.relativePath.lowercase().split('/').any { it in excluded }
                (settings.showHiddenFolders || !hidden) && !blocked
            }
            val played = videos.map { it.uriString }.filter { store.isPlayed(it) }.toSet()
            val positions = videos.associate { video ->
                video.uriString to store.positionMs(video.uriString)
            }
            _state.update { current ->
                val sortedVideos = VideoSort.sortVideos(videos, current.sort)
                current.copy(
                    loading = false,
                    videos = sortedVideos,
                    folders = VideoSort.sortFolders(VideoSort.foldersFrom(videos), current.sort),
                    played = played,
                    positions = positions,
                    openFolder = current.openFolder?.let { open ->
                        VideoSort.foldersFrom(videos).find { it.bucketId == open.bucketId }
                    },
                )
            }
        }
    }

    fun setTab(tab: LibraryTab) {
        _state.update { it.copy(tab = tab, openFolder = null) }
    }

    fun openFolder(folder: FolderItem) {
        _state.update { it.copy(openFolder = folder) }
    }

    fun closeFolder() {
        _state.update { it.copy(openFolder = null) }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
    }

    fun setSearching(searching: Boolean) {
        _state.update { it.copy(searching = searching, query = if (searching) it.query else "") }
    }

    fun toggleGrid() {
        val next = !_state.value.grid
        store.gridMode = next
        _state.update { it.copy(grid = next) }
    }

    fun setSort(field: SortField) {
        val current = _state.value.sort
        val order = if (current.field == field) {
            if (current.order == SortOrder.ASC) SortOrder.DESC else SortOrder.ASC
        } else {
            if (field == SortField.NAME) SortOrder.ASC else SortOrder.DESC
        }
        val spec = SortSpec(field, order)
        store.sortField = field
        store.sortOrder = order
        _state.update { state ->
            state.copy(
                sort = spec,
                videos = VideoSort.sortVideos(state.videos, spec),
                folders = VideoSort.sortFolders(state.folders, spec),
            )
        }
    }

    fun visibleVideos(): List<VideoItem> {
        val state = _state.value
        val base = when {
            state.openFolder != null -> state.videos.filter { it.bucketId == state.openFolder.bucketId }
            state.tab == LibraryTab.ALL_VIDEOS -> state.videos
            else -> emptyList()
        }
        return base.filter { VideoSort.matchesQuery(it, state.query) }
    }

    fun visibleFolders(): List<FolderItem> {
        val state = _state.value
        if (state.query.isBlank()) return state.folders
        val matchingBuckets = state.videos
            .filter { VideoSort.matchesQuery(it, state.query) }
            .map { it.bucketId }
            .toSet()
        return state.folders.filter {
            it.name.lowercase().contains(state.query.trim().lowercase()) || it.bucketId in matchingBuckets
        }
    }

    fun playlistFor(video: VideoItem): List<VideoItem> {
        val state = _state.value
        val folderVideos = state.videos.filter { it.bucketId == video.bucketId }
        return VideoSort.sortVideos(folderVideos, state.sort)
    }

    fun rename(video: VideoItem, newName: String): Boolean {
        val ok = library.rename(android.net.Uri.parse(video.uriString), newName)
        if (ok) refresh()
        return ok
    }

    fun delete(video: VideoItem): Boolean {
        val ok = library.delete(android.net.Uri.parse(video.uriString))
        if (ok) refresh()
        return ok
    }

    fun videoByUri(uri: Uri): VideoItem? = _state.value.videos.find { it.uriString == uri.toString() }
}
