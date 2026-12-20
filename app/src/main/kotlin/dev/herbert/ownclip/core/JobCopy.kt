package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import kotlin.math.roundToInt

/** Status copy shared by notifications, cards and saved rows. */
object JobCopy {

    fun progressLabels(job: DownloadJob, destinationLabel: String): List<String> {
        return when {
            job.status == JobStatus.QUEUED -> listOf("Waiting to start")
            job.status == JobStatus.MERGING || job.stage == "merging" ->
                listOf("Merging video and audio…")
            job.status == JobStatus.SAVING || job.stage == "saving" ->
                listOf("Saving to $destinationLabel…")
            job.status == JobStatus.DONE -> listOf("Saved to $destinationLabel")
            job.status == JobStatus.FAILED || job.status == JobStatus.INTERRUPTED ->
                listOf(job.errorTitle ?: "Download failed")
            job.status == JobStatus.CANCELED -> listOf("Canceled")
            else -> {
                val stage = if (job.stage == "audio") "audio" else "video"
                val percent = "${job.progress.roundToInt().coerceIn(0, 100)}%"
                val size = Formatters.bytes(job.sizeBytes ?: job.estimatedBytes)
                val eta = job.etaSeconds?.let { Formatters.duration(it.toInt()) + " left" }
                buildList {
                    add("Downloading $stage")
                    add(percent)
                    size?.let { add(it) }
                    eta?.let { add(it) }
                }
            }
        }
    }

    fun progressText(job: DownloadJob): String =
        progressLabels(job, "Movies/OwnClip").joinToString(" · ")

    /** Screen-reader status for the progress strip, independent of visible labels. */
    fun stateDescription(job: DownloadJob): String = when {
        job.status == JobStatus.QUEUED -> "Waiting to start"
        job.status == JobStatus.MERGING || job.stage == "merging" -> "Merging"
        job.status == JobStatus.SAVING || job.stage == "saving" -> "Saving"
        job.status == JobStatus.DONE -> "Saved"
        job.status == JobStatus.CANCELED -> "Canceled"
        job.status == JobStatus.FAILED || job.status == JobStatus.INTERRUPTED ->
            job.errorTitle ?: "Download failed"
        else -> "Downloading, ${job.progress.roundToInt().coerceIn(0, 100)} percent"
    }

    fun freeSpaceText(requiredBytes: Long, availableBytes: Long): String {
        val shortage = (requiredBytes - availableBytes).coerceAtLeast(0L)
        val amount = Formatters.bytes(shortage) ?: "$shortage B"
        return "Not enough free space. Free up about $amount and try again."
    }
}
