package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import kotlin.math.roundToInt

/** One-line status copy shared by notifications and cards. */
object JobCopy {

    fun progressText(job: DownloadJob): String {
        return when {
            job.status == JobStatus.QUEUED -> "Waiting to start"
            job.status == JobStatus.MERGING || job.stage == "merging" -> "Merging video and audio…"
            job.status == JobStatus.SAVING || job.stage == "saving" -> "Saving to Movies/OwnClip…"
            job.status == JobStatus.DONE -> "Saved to Movies/OwnClip"
            job.status == JobStatus.FAILED || job.status == JobStatus.INTERRUPTED ->
                job.errorTitle ?: "Download failed"
            job.status == JobStatus.CANCELED -> "Canceled"
            else -> {
                val stage = if (job.stage == "audio") "audio" else "video"
                val percent = job.progress.roundToInt().coerceIn(0, 100)
                val size = Formatters.bytes(job.sizeBytes ?: job.estimatedBytes)
                val base = buildString {
                    append("Downloading $stage · $percent%")
                    if (size != null) append(" · $size")
                }
                val eta = job.etaSeconds?.let { Formatters.duration(it.toInt()) }
                if (eta != null) "$base · $eta left" else base
            }
        }
    }

    fun freeSpaceText(requiredBytes: Long, availableBytes: Long): String {
        val shortage = (requiredBytes - availableBytes).coerceAtLeast(0L)
        val amount = Formatters.bytes(shortage) ?: "$shortage B"
        return "Not enough free space. Free up about $amount and try again."
    }
}
