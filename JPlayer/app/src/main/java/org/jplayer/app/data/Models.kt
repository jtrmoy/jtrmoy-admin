package org.jplayer.app.data

data class VideoItem(
    val id: Long,
    val uriString: String,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val mimeType: String,
    val absolutePath: String?,
)

data class FolderItem(
    val bucketId: String,
    val name: String,
    val path: String,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val newestDateSec: Long,
    val coverUriString: String?,
)

enum class LibraryTab { FOLDERS, ALL_VIDEOS }

enum class SortField { NAME, DATE, SIZE, LENGTH }

enum class SortOrder { ASC, DESC }

data class SortSpec(
    val field: SortField = SortField.DATE,
    val order: SortOrder = SortOrder.DESC,
)

enum class AspectMode {
    FIT,
    FILL,
    CROP,
    STRETCH,
    ORIGINAL,
    ;

    fun next(): AspectMode {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }

    fun label(): String = when (this) {
        FIT -> "Fit"
        FILL -> "Fill"
        CROP -> "Crop"
        STRETCH -> "Stretch"
        ORIGINAL -> "100%"
    }
}

enum class OrientationMode {
    AUTO,
    LANDSCAPE,
    PORTRAIT,
    REVERSE_LANDSCAPE,
    ;

    fun next(): OrientationMode {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }

    fun label(): String = when (this) {
        AUTO -> "Auto-rotate"
        LANDSCAPE -> "Landscape"
        PORTRAIT -> "Portrait"
        REVERSE_LANDSCAPE -> "Reverse landscape"
    }

    companion object {
        fun tapToggle(currentlyLandscape: Boolean): OrientationMode {
            return if (currentlyLandscape) PORTRAIT else LANDSCAPE
        }

        fun fromStored(value: String?): OrientationMode {
            return entries.firstOrNull { it.name == value } ?: AUTO
        }
    }
}
