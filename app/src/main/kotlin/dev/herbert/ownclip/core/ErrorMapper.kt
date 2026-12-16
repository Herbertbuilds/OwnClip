package dev.herbert.ownclip.core

data class MappedError(
    val title: String,
    val detail: String,
    val isExtractor: Boolean = false,
)

/**
 * Turns raw yt-dlp failure text into one plain title plus a short tail detail.
 * `isExtractor` marks failures that an engine update may fix.
 */
object ErrorMapper {

    fun map(raw: String?): MappedError {
        val text = raw?.trim().orEmpty()
        val detail = tailDetail(text)
        if (text.isBlank()) {
            return MappedError("Download failed.", "No further details.")
        }
        val t = text.lowercase()
        return when {
            t.contains("only single-video links are supported") ->
                MappedError("Only single-video links are supported.", detail)

            t.contains("live event will begin") ||
                t.contains("live stream") ||
                t.contains("is_live") ||
                t.contains("\"live_status\": \"is_live\"") ||
                t.contains("is_upcoming") ||
                t.contains("premieres in") ||
                t.contains("this live event") ->
                MappedError("Live streams aren't supported yet.", detail)

            t.contains("private video") ||
                t.contains("sign in if you've been granted access") ||
                t.contains("video is private") ||
                t.contains("members-only") ||
                t.contains("join this channel") ||
                t.contains("only available for members") ->
                MappedError("This video isn't publicly accessible.", detail)

            t.contains("unsupported url") ->
                MappedError("This link isn't supported yet.", detail)

            t.contains("video unavailable") ||
                t.contains("this video is unavailable") ||
                t.contains("has been removed") ||
                t.contains("no longer available") ||
                t.contains("video has been deleted") ->
                MappedError("This video isn't available.", detail)

            t.contains("sign in to confirm") ||
                t.contains("not a bot") ||
                t.contains("http error 403") ||
                t.contains("403: forbidden") ||
                t.contains("http error 429") ||
                t.contains("too many requests") ||
                t.contains("login required") ||
                t.contains("rate-limit") ||
                t.contains("rate limit") ->
                MappedError("The platform refused this link.", detail, isExtractor = true)

            t.contains("no space left on device") || t.contains("enospc") ->
                MappedError("Not enough free space.", detail)

            t.contains("unable to download webpage") ||
                t.contains("timed out") ||
                t.contains("timeout") ||
                t.contains("unknownhost") ||
                t.contains("unable to connect") ||
                t.contains("network is unreachable") ||
                t.contains("failed to resolve") ||
                t.contains("connection refused") ||
                t.contains("ssl") ->
                MappedError("Couldn't reach the platform. Check your connection.", detail)

            else -> MappedError("Download failed.", detail)
        }
    }

    private fun tailDetail(text: String): String {
        if (text.isBlank()) return "No further details."
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val joined = lines.takeLast(8).joinToString("\n")
        return if (joined.length <= 600) joined else joined.takeLast(600)
    }
}
