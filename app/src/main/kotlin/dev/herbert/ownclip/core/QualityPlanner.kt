package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.FormatInfo
import dev.herbert.ownclip.data.Orientation
import dev.herbert.ownclip.data.QualityOption
import dev.herbert.ownclip.data.QualityPlan

/**
 * Quality is measured on the frame's short side, so a 1080x1920 phone video
 * counts as 1080p. "Best" is uncapped; every other option caps the short side.
 */
object QualityPlanner {

    const val SELECTOR_BEST =
        "bestvideo[ext=mp4][vcodec^=avc1]+bestaudio[ext=m4a]/" +
            "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]"

    val STANDARD_CAPS: List<Int> = listOf(1080, 720, 480)

    fun plan(formats: List<FormatInfo>): QualityPlan {
        val videos = formats.filter(::isVideo)
        val primary = videos.maxByOrNull { shortSide(it) }
        val orientation = when {
            primary == null -> Orientation.LANDSCAPE
            primary.height > primary.width -> Orientation.PORTRAIT
            else -> Orientation.LANDSCAPE
        }
        val sourceMax = primary?.let(::shortSide) ?: 0

        val options = buildList {
            add(
                QualityOption(
                    label = "Best",
                    capShortSide = null,
                    formatSelector = SELECTOR_BEST,
                    estimatedBytes = estimate(formats, cap = null),
                ),
            )
            for (cap in STANDARD_CAPS) {
                if (sourceMax < cap) continue
                add(
                    QualityOption(
                        label = "${cap}p",
                        capShortSide = cap,
                        formatSelector = selectorFor(orientation, cap),
                        estimatedBytes = estimate(formats, cap = cap),
                    ),
                )
            }
        }
        return QualityPlan(orientation, sourceMax, options)
    }

    fun selectorFor(orientation: Orientation, capShortSide: Int?): String {
        if (capShortSide == null) return SELECTOR_BEST
        val cap = if (orientation == Orientation.PORTRAIT) {
            "width<=$capShortSide"
        } else {
            "height<=$capShortSide"
        }
        return "bestvideo[ext=mp4][vcodec^=avc1][$cap]+bestaudio[ext=m4a]/" +
            "bestvideo[ext=mp4][$cap]+bestaudio[ext=m4a]/best[ext=mp4][$cap]"
    }

    /**
     * Estimate rule: the largest known video size among the formats under the
     * cap, plus the largest known audio-only size when separate audio exists.
     * Returns null when the video size is unknown, or when separate audio
     * exists but its size is unknown.
     */
    private fun estimate(formats: List<FormatInfo>, cap: Int?): Long? {
        val videoSize = formats.filter(::isVideo)
            .filter { cap == null || shortSide(it) <= cap }
            .mapNotNull(::knownSize)
            .maxOrNull() ?: return null

        val audio = formats.filter(::isAudioOnly)
        if (audio.isEmpty()) return videoSize
        val audioSize = audio.mapNotNull(::knownSize).maxOrNull() ?: return null
        return videoSize + audioSize
    }

    private fun isVideo(format: FormatInfo): Boolean {
        if (format.width <= 0 || format.height <= 0) return false
        if (format.vcodec == null || format.vcodec == "none") return false
        if (format.ext == "mhtml") return false
        if (format.formatNote?.contains("storyboard", ignoreCase = true) == true) return false
        return true
    }

    private fun isAudioOnly(format: FormatInfo): Boolean {
        if (format.width > 0 && format.height > 0) return false
        val audio = format.acodec
        return !audio.isNullOrBlank() && audio != "none"
    }

    private fun knownSize(format: FormatInfo): Long? =
        format.filesize ?: format.filesizeApprox

    private fun shortSide(format: FormatInfo): Int = minOf(format.width, format.height)
}
