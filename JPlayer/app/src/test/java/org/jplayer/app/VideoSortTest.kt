package org.jplayer.app

import org.jplayer.app.data.SortField
import org.jplayer.app.data.SortOrder
import org.jplayer.app.data.SortSpec
import org.jplayer.app.data.VideoItem
import org.jplayer.app.data.VideoSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSortTest {
    private fun video(
        id: Long,
        name: String,
        size: Long,
        duration: Long,
        modified: Long,
        bucket: String = "Camera",
    ) = VideoItem(
        id = id,
        uriString = "content://media/external/video/media/$id",
        displayName = name,
        durationMs = duration,
        sizeBytes = size,
        width = 1920,
        height = 1080,
        dateAddedSec = modified,
        dateModifiedSec = modified,
        bucketId = bucket,
        bucketName = bucket,
        relativePath = "DCIM/$bucket/",
        mimeType = "video/mp4",
        absolutePath = "/sdcard/DCIM/$bucket/$name",
    )

    @Test
    fun sortsByNameAscending() {
        val videos = listOf(video(1, "b.mp4", 10, 1000, 1), video(2, "A.mp4", 20, 2000, 2))
        val sorted = VideoSort.sortVideos(videos, SortSpec(SortField.NAME, SortOrder.ASC))
        assertEquals(listOf("A.mp4", "b.mp4"), sorted.map { it.displayName })
    }

    @Test
    fun sortsBySizeDescending() {
        val videos = listOf(video(1, "a.mp4", 10, 1000, 1), video(2, "b.mp4", 50, 2000, 2))
        val sorted = VideoSort.sortVideos(videos, SortSpec(SortField.SIZE, SortOrder.DESC))
        assertEquals(listOf(50L, 10L), sorted.map { it.sizeBytes })
    }

    @Test
    fun groupsFoldersAndMatchesSearch() {
        val videos = listOf(
            video(1, "clip.mp4", 10, 1000, 5, "Camera"),
            video(2, "movie.mkv", 20, 2000, 9, "Movies"),
        )
        val folders = VideoSort.foldersFrom(videos)
        assertEquals(2, folders.size)
        assertTrue(VideoSort.matchesQuery(videos[0], "clip"))
        assertFalse(VideoSort.matchesQuery(videos[0], "movie"))
    }
}
