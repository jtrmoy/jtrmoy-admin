package org.jplayer.desktop

import org.jplayer.core.AppSettings
import java.io.File

data class DesktopVideo(
    val file: File,
    val folder: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
)

private val videoExtensions = setOf(
    "mp4", "mkv", "webm", "avi", "mov", "m4v", "wmv", "flv", "ts", "m2ts", "mpg", "mpeg", "3gp",
)

fun scanLibrary(settings: AppSettings): List<DesktopVideo> {
    val roots = libraryRoots()
    val excluded = settings.excludedFolderNames()
    val found = mutableListOf<DesktopVideo>()
    roots.forEach { root ->
        if (!root.exists()) return@forEach
        root.walkTopDown()
            .onEnter { dir ->
                val hidden = dir.name.startsWith(".")
                val blocked = dir.name.lowercase() in excluded
                (settings.showHiddenFolders || !hidden) && !blocked
            }
            .filter { it.isFile && it.extension.lowercase() in videoExtensions }
            .forEach { file ->
                found += DesktopVideo(
                    file = file,
                    folder = file.parentFile?.name ?: root.name,
                    sizeBytes = file.length(),
                    modifiedMs = file.lastModified(),
                )
            }
    }
    return found.sortedByDescending { it.modifiedMs }
}

fun libraryRoots(): List<File> {
    val home = File(System.getProperty("user.home"))
    // Do not walk whole drive roots. On Windows that scan can run for many minutes
    // and, if it starts before the window is shown, the app looks hung.
    return listOf(
        File(home, "Videos"),
        File(home, "Movies"),
        File(home, "Downloads"),
        File(home, "Desktop"),
    ).distinctBy { it.absolutePath }
}

fun siblingSubtitle(video: File): File? {
    val base = video.nameWithoutExtension
    val parent = video.parentFile ?: return null
    return listOf("srt", "ass", "vtt").map { File(parent, "$base.$it") }.firstOrNull { it.isFile }
}
