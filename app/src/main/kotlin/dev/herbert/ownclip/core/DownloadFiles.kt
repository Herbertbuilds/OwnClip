package dev.herbert.ownclip.core

import java.io.File

/** Helpers for the per-job temporary download folders under cacheDir/downloads. */
object DownloadFiles {

    fun outputTemplate(dir: File): String =
        File(dir, "%(title).80s [%(id)s].%(ext)s").absolutePath

    fun findOutputFile(dir: File): File? {
        if (!dir.isDirectory) return null
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.filter { it.name.endsWith(".mp4", ignoreCase = true) }
            ?.filterNot { it.name.endsWith(".part") || it.name.endsWith(".ytdl") }
            ?.maxByOrNull { it.length() }
    }

    fun cleanupOrphans(root: File, keepIds: Set<String>) {
        if (!root.isDirectory) return
        root.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name !in keepIds) {
                deleteRecursively(child)
            }
        }
    }

    fun deleteRecursively(file: File) {
        runCatching { file.deleteRecursively() }
    }
}
