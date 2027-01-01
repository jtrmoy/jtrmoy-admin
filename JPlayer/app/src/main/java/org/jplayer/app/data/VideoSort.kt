package org.jplayer.app.data

object VideoSort {
    fun sortVideos(videos: List<VideoItem>, spec: SortSpec): List<VideoItem> {
        val comparator = when (spec.field) {
            SortField.NAME -> compareBy<VideoItem> { it.displayName.lowercase() }
            SortField.DATE -> compareBy { it.dateModifiedSec }
            SortField.SIZE -> compareBy { it.sizeBytes }
            SortField.LENGTH -> compareBy { it.durationMs }
        }
        val sorted = videos.sortedWith(comparator)
        return if (spec.order == SortOrder.DESC) sorted.reversed() else sorted
    }

    fun sortFolders(folders: List<FolderItem>, spec: SortSpec): List<FolderItem> {
        val comparator = when (spec.field) {
            SortField.NAME -> compareBy<FolderItem> { it.name.lowercase() }
            SortField.DATE -> compareBy { it.newestDateSec }
            SortField.SIZE -> compareBy { it.totalSizeBytes }
            SortField.LENGTH -> compareBy { it.videoCount }
        }
        val sorted = folders.sortedWith(comparator)
        return if (spec.order == SortOrder.DESC) sorted.reversed() else sorted
    }

    fun matchesQuery(video: VideoItem, query: String): Boolean {
        if (query.isBlank()) return true
        val q = query.trim().lowercase()
        return video.displayName.lowercase().contains(q) ||
            video.bucketName.lowercase().contains(q) ||
            video.relativePath.lowercase().contains(q)
    }

    fun foldersFrom(videos: List<VideoItem>): List<FolderItem> {
        return videos.groupBy { it.bucketId }.map { (bucketId, items) ->
            val newest = items.maxBy { it.dateModifiedSec }
            FolderItem(
                bucketId = bucketId,
                name = newest.bucketName.ifBlank { "Internal storage" },
                path = newest.relativePath,
                videoCount = items.size,
                totalSizeBytes = items.sumOf { it.sizeBytes },
                newestDateSec = newest.dateModifiedSec,
                coverUriString = newest.uriString,
            )
        }
    }
}
