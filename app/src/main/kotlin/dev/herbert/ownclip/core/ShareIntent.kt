package dev.herbert.ownclip.core

/** Pure share-intent extraction so the accepted filter is testable off-device. */
object ShareIntent {

    private const val ACTION_SEND = "android.intent.action.SEND"
    private const val TYPE_PLAIN_TEXT = "text/plain"

    fun extractText(
        action: String?,
        type: String?,
        textExtra: String?,
        charExtra: CharSequence?,
    ): String? {
        if (action != ACTION_SEND) return null
        if (type != TYPE_PLAIN_TEXT) return null
        val text = textExtra ?: charExtra?.toString()
        return text?.takeIf { it.isNotBlank() }
    }
}
