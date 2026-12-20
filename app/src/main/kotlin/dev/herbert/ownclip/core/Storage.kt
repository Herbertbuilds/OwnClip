package dev.herbert.ownclip.core

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import dev.herbert.ownclip.media.DownloadDestination

object Storage {
    fun freeBytes(context: Context, destination: DownloadDestination): Long {
        val path = destination.treeUri?.let { volumePath(context, it) }
            ?: Environment.getExternalStorageDirectory().absolutePath
        return try {
            StatFs(path).availableBytes
        } catch (_: Throwable) {
            0L
        }
    }

    private fun volumePath(context: Context, treeUri: String): String? {
        val uri = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            ?: return null
        val volumeId = docId.substringBefore(':', "").takeIf { it.isNotEmpty() && it != "primary" }
        val manager = context.getSystemService(StorageManager::class.java)
        val volumes = runCatching { manager?.storageVolumes }.getOrNull().orEmpty()
        if (volumeId != null) {
            val match = volumes.firstOrNull { it.uuid?.equals(volumeId, ignoreCase = true) == true }
            val dir = match?.let { volumeDirectory(it) }
            if (dir != null) return dir
        }
        val primary = volumes.firstOrNull { it.isPrimary }?.let { volumeDirectory(it) }
        return primary ?: Environment.getExternalStorageDirectory().absolutePath
    }

    private fun volumeDirectory(volume: android.os.storage.StorageVolume): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching { volume.directory?.absolutePath }.getOrNull()
    }
}
