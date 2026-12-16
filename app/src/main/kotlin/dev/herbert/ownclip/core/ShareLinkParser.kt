package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.LinkParseResult
import dev.herbert.ownclip.data.Platform
import java.net.URI

/**
 * Pulls the first http(s) URL out of shared text and classifies its platform.
 * Only https links are accepted; plain http is rejected so downloads never
 * happen over an unencrypted connection.
 */
object ShareLinkParser {

    private val urlPattern = Regex("""(?i)https?://[^\s<>"']+""")
    private val trailingJunk = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')

    fun parse(text: String): LinkParseResult {
        val raw = urlPattern.find(text)?.value ?: return LinkParseResult.NoLink
        val url = raw.trimEnd(*trailingJunk)
        if (!url.startsWith("https://", ignoreCase = true)) {
            return LinkParseResult.NotHttps
        }
        val host = hostOf(url) ?: return LinkParseResult.NoLink
        return LinkParseResult.Valid(url, platformFor(host))
    }

    fun platformFor(host: String): Platform {
        val normalized = host.lowercase().trimEnd('.').removePrefix("www.")
        return when {
            matches(normalized, "youtu.be") ||
                matches(normalized, "youtube.com") ||
                matches(normalized, "youtube-nocookie.com") -> Platform.YOUTUBE
            matches(normalized, "tiktok.com") -> Platform.TIKTOK
            matches(normalized, "instagram.com") ||
                matches(normalized, "instagr.am") -> Platform.INSTAGRAM
            else -> Platform.OTHER
        }
    }

    private fun matches(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")

    private fun hostOf(url: String): String? {
        val fromUri = runCatching { URI(url).host }.getOrNull()
        if (!fromUri.isNullOrBlank()) return fromUri
        val match = Regex("""(?i)^https://([^/:?#]+)""").find(url) ?: return null
        return match.groupValues[1].takeIf { it.isNotBlank() }
    }
}
