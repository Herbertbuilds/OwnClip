package dev.herbert.ownclip.ui

import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeScreenTest {

    private fun job(
        id: String,
        status: JobStatus,
        finishedAt: Long? = null,
    ) = DownloadJob(
        id = id,
        url = "https://youtu.be/$id",
        title = "Title $id",
        qualityLabel = "1080p",
        formatSelector = "best",
        status = status,
        createdAt = 1_000L,
        finishedAt = finishedAt,
    )

    @Test
    fun savedHeadingCountExcludesCanceledButRowsIncludeThem() {
        val jobs = listOf(
            job("d", JobStatus.DONE, finishedAt = 2_000L),
            job("c", JobStatus.CANCELED, finishedAt = 3_000L),
        )
        val rows = savedJobs(jobs)
        assertEquals(listOf("c", "d"), rows.map { it.id })
        assertEquals(1, savedCompletedCount(rows))
    }
}
