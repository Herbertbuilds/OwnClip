package dev.herbert.ownclip.media

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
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
 * Copies a finished MP4 into shared storage via MediaStore under
 * Movies/OwnClip, keeping the row pending until the copy succeeds and
 * rolling it back on any failure.
 */
class MediaStoreSaver(context: Context) {

    private val app: Context = context.applicationContext

    suspend fun existingNames(): Set<String> = withContext(Dispatchers.IO) { queryExistingNames() }

    suspend fun saveVideo(source: File, baseName: String): SavedFile = withContext(Dispatchers.IO) {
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
            put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        var uri: android.net.Uri? = null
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
            val size = source.length()
            SavedFile(uri.toString(), displayName, size)
        } catch (e: Exception) {
            if (uri != null) {
                runCatching { resolver.delete(uri, null, null) }
            }
            if (e is UserFacingException) throw e
            throw UserFacingException(
                MappedError(
                    "Couldn't save the video",
                    ErrorMapper.map(e.message).detail,
                ),
            )
        }
    }

    private fun queryExistingNames(): Set<String> {
        val names = mutableSetOf<String>()
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(MediaStore.Video.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("$RELATIVE_PATH/%")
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
        const val RELATIVE_PATH = "Movies/OwnClip"
    }
}
