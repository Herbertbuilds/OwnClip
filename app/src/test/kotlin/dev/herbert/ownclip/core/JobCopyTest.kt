package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JobCopyTest {

    private fun job(
        status: JobStatus = JobStatus.DOWNLOADING,
        progress: Float = 0f,
        stage: String? = null,
        etaSeconds: Long? = null,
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
    )

    @Test
    fun queuedText() {
        assertEquals("Waiting to start", JobCopy.progressText(job(status = JobStatus.QUEUED)))
    }

    @Test
    fun downloadingVideoWithEta() {
        assertEquals(
            "Downloading video · 64% · 0:38 left",
            JobCopy.progressText(job(progress = 64f, stage = "video", etaSeconds = 38)),
        )
    }

    @Test
    fun downloadingAudioWithoutEta() {
        assertEquals(
            "Downloading audio · 67%",
            JobCopy.progressText(job(progress = 67f, stage = "audio")),
        )
    }

    @Test
    fun mergingAndSavingText() {
        assertEquals(
            "Merging video and audio…",
            JobCopy.progressText(job(status = JobStatus.MERGING, stage = "merging")),
        )
        assertEquals(
            "Saving to Movies/OwnClip…",
            JobCopy.progressText(job(status = JobStatus.SAVING, stage = "saving")),
        )
    }

    @Test
    fun freeSpaceTextNamesShortfall() {
        val text = JobCopy.freeSpaceText(2_000_000_000, 1_500_000_000)
        assertTrue(text.contains("500 MB"))
    }
}
