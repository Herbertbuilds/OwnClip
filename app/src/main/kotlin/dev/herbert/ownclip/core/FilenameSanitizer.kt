package dev.herbert.ownclip.core

/** Produces a safe MediaStore display name (without extension) and handles collisions. */
object FilenameSanitizer {

    private const val MAX_LENGTH = 100
    private val illegal = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val whitespace = Regex("""\s+""")

    fun sanitize(title: String): String {
        val withoutExt = title.trim().replace(Regex("""(?i)\.mp4$"""), "")
        val cleaned = withoutExt
            .replace(illegal, " ")
            .replace(whitespace, " ")
            .trim()
            .trimEnd('.', ' ')
        if (cleaned.isBlank()) return "video"
        return if (cleaned.length <= MAX_LENGTH) cleaned else cleaned.take(MAX_LENGTH).trimEnd('.', ' ')
    }

    /**
     * Returns a `.mp4` name that is not in [taken]. Appends " (2)", " (3)"…
     * before the extension when the base is already used.
     */
    fun uniqueName(base: String, taken: Set<String>): String {
        val cleanBase = sanitize(base)
        val firstName = "$cleanBase.mp4"
        if (firstName !in taken) return firstName
        var n = 2
        while (true) {
            val candidate = "$cleanBase ($n).mp4"
            if (candidate !in taken) return candidate
            n++
        }
    }
}
