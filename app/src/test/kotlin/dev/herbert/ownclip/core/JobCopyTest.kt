package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JobCopyTest {

    private val dest = "Movies/OwnClip"

    private fun job(
        status: JobStatus = JobStatus.DOWNLOADING,
        progress: Float = 0f,
        stage: String? = null,
        etaSeconds: Long? = null,
        estimatedBytes: Long? = null,
        sizeBytes: Long? = null,
    ) = DownloadJob(
        id = "job-1",
        url = "https://youtu.be/abc",
        title = "My video",
        qualityLabel = "1080p",
        formatSelector = "selector",
        status = status,
        progress = progress,
        stage = stage,
        etaSeconds = etaSeconds,
        estimatedBytes = estimatedBytes,
        sizeBytes = sizeBytes,
    )

    @Test
    fun queuedLabels() {
        assertEquals(listOf("Waiting to start"), JobCopy.progressLabels(job(status = JobStatus.QUEUED), dest))
    }

    @Test
    fun downloadingVideoShowsEstimatedSizeAndEta() {
        assertEquals(
            listOf("Downloading video", "64%", "72 MB", "0:38 left"),
            JobCopy.progressLabels(
                job(progress = 64f, stage = "video", etaSeconds = 38, estimatedBytes = 72_000_000L),
                dest,
            ),
        )
    }

    @Test
    fun downloadingAudioWithoutSizeOrEta() {
        assertEquals(
            listOf("Downloading audio", "67%"),
            JobCopy.progressLabels(job(progress = 67f, stage = "audio"), dest),
        )
    }

    @Test
    fun finishedSizeWinsOverEstimate() {
        assertEquals(
            listOf("Downloading video", "90%", "744 KB"),
            JobCopy.progressLabels(
                job(progress = 90f, stage = "video", estimatedBytes = 900_000L, sizeBytes = 744_412L),
                dest,
            ),
        )
    }

    @Test
    fun mergingAndSavingText() {
        assertEquals(
            listOf("Merging video and audio…"),
            JobCopy.progressLabels(job(status = JobStatus.MERGING, stage = "merging"), dest),
        )
        assertEquals(
            listOf("Saving to $dest…"),
            JobCopy.progressLabels(job(status = JobStatus.SAVING, stage = "saving"), dest),
        )
        assertEquals(
            listOf("Saved to $dest"),
            JobCopy.progressLabels(job(status = JobStatus.DONE), dest),
        )
    }

    @Test
    fun customDestinationLabelAppearsInSavingAndDone() {
        val label = "My clips"
        assertEquals(
            listOf("Saving to My clips…"),
            JobCopy.progressLabels(job(status = JobStatus.SAVING), label),
        )
        assertEquals(
            listOf("Saved to My clips"),
            JobCopy.progressLabels(job(status = JobStatus.DONE), label),
        )
    }

    @Test
    fun canceledAndFailedHaveSingleLabel() {
        assertEquals(listOf("Canceled"), JobCopy.progressLabels(job(status = JobStatus.CANCELED), dest))
        assertEquals(
            listOf("Download failed"),
            JobCopy.progressLabels(job(status = JobStatus.FAILED), dest),
        )
    }

    @Test
    fun stateDescriptionPerStatusIsDotFree() {
        val cases = listOf(
            job(status = JobStatus.DOWNLOADING, progress = 64f) to "Downloading, 64 percent",
            job(status = JobStatus.QUEUED) to "Waiting to start",
            job(status = JobStatus.MERGING) to "Merging",
            job(status = JobStatus.SAVING) to "Saving",
            job(status = JobStatus.DONE) to "Saved",
            job(status = JobStatus.CANCELED) to "Canceled",
            job(status = JobStatus.FAILED).copy(errorTitle = "Could not reach the platform") to
                "Could not reach the platform",
        )
        cases.forEach { (j, expected) ->
            val text = JobCopy.stateDescription(j)
            assertEquals(expected, text)
            assertTrue("middle dot in $text", !text.contains("·"))
        }
    }

    @Test
    fun canceledRowTextIsPlainCanceledWithoutMiddleDot() {
        val text = JobCopy.stateDescription(job(status = JobStatus.CANCELED))
        assertEquals("Canceled", text)
        assertTrue("middle dot in $text", !text.contains("·"))
    }

    @Test
    fun freeSpaceTextNamesShortfall() {
        val text = JobCopy.freeSpaceText(2_000_000_000, 1_500_000_000)
        assertTrue(text.contains("500 MB"))
    }
}
