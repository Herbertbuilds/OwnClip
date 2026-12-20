package dev.herbert.ownclip.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import dev.herbert.ownclip.core.ErrorMapper
import dev.herbert.ownclip.core.FilenameSanitizer
import dev.herbert.ownclip.core.MappedError
import dev.herbert.ownclip.engine.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class SavedFile(
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
)

/**
 * Copies a finished MP4 into the selected destination. The default is
 * MediaStore's `Movies/OwnClip`; a picked folder is written through SAF.
 * Both paths roll back the new entry if the copy fails.
 */
class VideoSaver(context: Context, private val destinations: DestinationStore) {

    private val app: Context = context.applicationContext

    suspend fun saveVideo(source: File, baseName: String): SavedFile = withContext(Dispatchers.IO) {
        val destination = destinations.current()
        if (destination.treeUri != null) {
            saveToTree(Uri.parse(destination.treeUri), source, baseName)
        } else {
            saveToMediaStore(source, baseName)
        }
    }

    /** Best-effort removal of a file saved before the job was cancelled. */
    suspend fun deleteSaved(saved: SavedFile) = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(saved.uri)
            app.contentResolver.delete(uri, null, null)
        }
        Unit
    }

    private fun saveToTree(treeUri: Uri, source: File, baseName: String): SavedFile {
        val tree = runCatching { DocumentFile.fromTreeUri(app, treeUri) }.getOrNull()
            ?: throw saveError("The selected folder can't be opened. Pick another folder in Settings.")
        if (!tree.canWrite()) {
            throw saveError("The selected folder is read-only. Pick another folder in Settings.")
        }
        val taken = runCatching {
            tree.listFiles().mapNotNull { it.name }.toSet()
        }.getOrDefault(emptySet())
        val displayName = FilenameSanitizer.uniqueName(
            FilenameSanitizer.sanitize(baseName),
            taken,
        )
        val document = tree.createFile("video/mp4", displayName)
            ?: throw saveError("The selected folder refused the new file. Pick another folder in Settings.")
        try {
            app.contentResolver.openOutputStream(document.uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IOException("Could not open the new video for writing.")
            return SavedFile(
                uri = document.uri.toString(),
                displayName = document.name ?: displayName,
                sizeBytes = source.length(),
            )
        } catch (e: Exception) {
            runCatching { document.delete() }
            throw saveError(ErrorMapper.map(e.message).detail)
        }
    }

    private fun saveToMediaStore(source: File, baseName: String): SavedFile {
        val resolver = app.contentResolver
        val names = queryExistingNames()
        val displayName = FilenameSanitizer.uniqueName(
            FilenameSanitizer.sanitize(baseName),
            names,
        )
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, DEFAULT_RELATIVE_PATH)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        var uri: Uri? = null
        try {
            uri = resolver.insert(collection, values)
                ?: throw IOException("MediaStore refused the new video entry.")
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IOException("Could not open the new video for writing.")
            val completed = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(uri, completed, null, null)
            return SavedFile(uri.toString(), displayName, source.length())
        } catch (e: Exception) {
            if (uri != null) {
                runCatching { resolver.delete(uri, null, null) }
            }
            throw saveError(ErrorMapper.map(e.message).detail)
        }
    }

    private fun saveError(detail: String): UserFacingException =
        UserFacingException(MappedError("Couldn't save the video", detail))

    private fun queryExistingNames(): Set<String> {
        val names = mutableSetOf<String>()
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(MediaStore.Video.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("$DEFAULT_RELATIVE_PATH/%")
        runCatching {
            app.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                val column = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    cursor.getString(column)?.let { names += it }
                }
            }
        }
        return names
    }

    companion object {
        const val DEFAULT_RELATIVE_PATH = "Movies/OwnClip"
    }
}
