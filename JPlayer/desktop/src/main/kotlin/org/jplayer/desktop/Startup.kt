package org.jplayer.desktop

import java.io.File
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.io.StringWriter
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.time.Instant

object StartupLog {
    private val lock = Any()

    fun dir(): File {
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        val dir = when {
            os.contains("win") -> File(System.getenv("LOCALAPPDATA") ?: home, "JPlayer")
            os.contains("mac") -> File(home, "Library/Logs/JPlayer")
            else -> File(home, ".local/share/JPlayer")
        }
        dir.mkdirs()
        return dir
    }

    fun file(): File = File(dir(), "jplayer.log")

    fun write(message: String) {
        synchronized(lock) {
            try {
                file().appendText("${Instant.now()} $message\n")
            } catch (_: Exception) {
            }
        }
    }

    fun write(message: String, error: Throwable) {
        val text = StringWriter()
        error.printStackTrace(PrintWriter(text))
        write("$message\n$text")
    }

    fun install() {
        write("startup ${System.getProperty("os.name")} ${System.getProperty("os.arch")} java ${System.getProperty("java.version")} vm ${System.getProperty("java.vm.name")}")
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            write("uncaught on ${thread.name}", error)
        }
    }
}

object OpenRequest {
    fun file(): File = File(StartupLog.dir(), "open-request.txt")

    fun offer(path: String?) {
        val value = path?.trim().orEmpty()
        if (value.isEmpty()) return
        file().writeText(value)
        StartupLog.write("queued open request $value")
    }

    fun take(): String? {
        val request = file()
        if (!request.isFile) return null
        val value = request.readText().trim()
        request.delete()
        return value.ifEmpty { null }
    }
}

object SingleInstance {
    private var raf: RandomAccessFile? = null
    private var channel: FileChannel? = null
    private var held: FileLock? = null

    fun acquire(): Boolean {
        return try {
            val file = File(StartupLog.dir(), "jplayer.lock")
            val opened = RandomAccessFile(file, "rw")
            val ch = opened.channel
            val lock = ch.tryLock()
            if (lock == null) {
                ch.close()
                opened.close()
                StartupLog.write("second launch refused; another JPlayer instance holds the lock")
                false
            } else {
                raf = opened
                channel = ch
                held = lock
                true
            }
        } catch (error: Throwable) {
            StartupLog.write("instance lock failed; continuing", error)
            true
        }
    }

    fun release() {
        try { held?.release() } catch (_: Exception) {}
        try { channel?.close() } catch (_: Exception) {}
        try { raf?.close() } catch (_: Exception) {}
        held = null
        channel = null
        raf = null
    }
}
