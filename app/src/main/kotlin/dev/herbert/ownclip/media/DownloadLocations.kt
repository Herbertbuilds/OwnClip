package dev.herbert.ownclip.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

data class DownloadDestination(
    val treeUri: String?,
    val label: String,
) {
    val isCustom: Boolean get() = treeUri != null

    companion object {
        const val DEFAULT_LABEL = "Movies/OwnClip"
    }
}

/** Where finished videos go. `null` tree means the default MediaStore folder. */
interface DestinationStore {
    fun current(): DownloadDestination
    fun select(treeUri: String): Boolean
}

class DownloadLocations(context: Context) : DestinationStore {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun current(): DownloadDestination {
        val stored = prefs.getString(KEY_TREE, null) ?: return DEFAULT
        val label = prefs.getString(KEY_LABEL, null)?.takeIf { it.isNotBlank() }
            ?: labelFor(Uri.parse(stored))
        return DownloadDestination(stored, label)
    }

    override fun select(treeUri: String): Boolean {
        val uri = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return false
        val granted = runCatching {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        if (!granted) return false
        val label = labelFor(uri)
        prefs.edit()
            .putString(KEY_TREE, uri.toString())
            .putString(KEY_LABEL, label)
            .apply()
        return true
    }

    private fun labelFor(uri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        if (docId != null) {
            val path = docId.substringAfter(':', "").trim('/')
            if (path.isNotBlank()) return path
            if (docId.startsWith("primary:")) return "Internal storage"
        }
        val name = runCatching { DocumentFile.fromTreeUri(app, uri)?.name }.getOrNull()
        return name?.takeIf { it.isNotBlank() } ?: "Selected folder"
    }

    companion object {
        const val PREFS = "ownclip_prefs"
        const val DEFAULT_LABEL = DownloadDestination.DEFAULT_LABEL
        private const val KEY_TREE = "destination_tree"
        private const val KEY_LABEL = "destination_label"
        val DEFAULT = DownloadDestination(null, DownloadDestination.DEFAULT_LABEL)
    }
}
