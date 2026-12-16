package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.ProgressUpdate
import kotlin.math.floor

/**
 * Maps yt-dlp's per-stream percentages into a single 0..100 progress value
 * with a known stage. Download work occupies 0..90, merging 92, saving 97;
 * the service moves to 100 when MediaStore has the file.
 *
 * Single stream: percent * 0.9.
 * Two streams (video+audio): video percent * 0.45, then 45 + audio percent * 0.45.
 * Progress never goes backwards.
 */
class ProgressTracker(private val twoStream: Boolean) {

    private var lastProgress = 0f
    private var streamIndex = 0 // 0 = not seen yet, 1 = video, 2 = audio

    fun onLine(percent: Float, etaSeconds: Long, line: String): ProgressUpdate? {
        val lowered = line.lowercase()
        if (lowered.contains("[merger]") || lowered.contains("merging formats")) {
            return emit("merging", 92f, null, merging = true)
        }
        if (isDestination(lowered)) {
            return if (twoStream) {
                streamIndex = (streamIndex + 1).coerceAtMost(2)
                if (streamIndex == 1) {
                    emit("video", lastProgress, null, merging = false)
                } else {
                    emit("audio", maxOf(lastProgress, 45f), null, merging = false)
                }
            } else {
                streamIndex = 1
                emit("video", lastProgress, null, merging = false)
            }
        }
        if (percent < 0f) return null
        val p = percent.coerceIn(0f, 100f)
        val stage: String
        val scaled: Float
        if (!twoStream) {
            stage = "video"
            scaled = p * 0.90f
        } else {
            if (streamIndex == 0) streamIndex = 1
            if (streamIndex == 1) {
                stage = "video"
                scaled = p * 0.45f
            } else {
                stage = "audio"
                scaled = 45f + p * 0.45f
            }
        }
        val eta = if (etaSeconds >= 0) etaSeconds else null
        return emit(stage, floor(scaled), eta, merging = false)
    }

    fun saving(): ProgressUpdate = emit("saving", 97f, null, merging = false)

    private fun emit(stage: String, progress: Float, eta: Long?, merging: Boolean): ProgressUpdate {
        val floored = if (stage == "saving" || stage == "merging") progress else floor(progress)
        val next = maxOf(lastProgress, floored)
        lastProgress = next
        return ProgressUpdate(stage = stage, progress = next, etaSeconds = eta, merging = merging)
    }

    private fun isDestination(lowered: String): Boolean =
        lowered.contains("destination:") && lowered.contains("[download]")
}
