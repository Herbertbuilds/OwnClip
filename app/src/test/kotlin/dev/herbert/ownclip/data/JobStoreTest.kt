package dev.herbert.ownclip.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JobStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun job(
        id: String,
        status: JobStatus = JobStatus.QUEUED,
        createdAt: Long = 1_000L,
        full: Boolean = false,
    ) = DownloadJob(
        id = id,
        url = "https://youtu.be/$id",
        title = "Title $id",
        uploader = if (full) "Uploader" else null,
        durationSeconds = if (full) 134 else null,
        platform = if (full) Platform.TIKTOK else Platform.OTHER,
        qualityLabel = "1080p",
        formatSelector = "best[ext=mp4][height<=1080]",
        estimatedBytes = if (full) 42_000_000L else null,
        status = status,
        progress = if (full) 64f else 0f,
        stage = if (full) "audio" else null,
        etaSeconds = if (full) 38L else null,
        fileName = if (full) "Title.mp4" else null,
        contentUri = if (full) "content://media/external/video/media/1" else null,
        sizeBytes = if (full) 41_000_000L else null,
        createdAt = createdAt,
        finishedAt = if (full) 2_000L else null,
        errorTitle = if (full) "Some error" else null,
        errorDetail = if (full) "Raw detail" else null,
        errorIsExtractor = full,
    )

    @Test
    fun roundTripsAllFields() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        val done = job("a", JobStatus.DONE, full = true)
        store.add(done)

        val reloaded = JobStore(file)
        reloaded.load()
        assertEquals(listOf(done), reloaded.jobs.value)

        store.add(job("b", JobStatus.FAILED))
        val reloaded2 = JobStore(file)
        reloaded2.load()
        assertEquals(JobStatus.FAILED, reloaded2.jobs.value.first { it.id == "b" }.status)
        assertNull(reloaded2.jobs.value.first { it.id == "b" }.uploader)
    }

    @Test
    fun activeJobsBecomeInterruptedOnLoadAndArePersisted() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        store.add(job("q", JobStatus.QUEUED))
        store.add(job("d", JobStatus.DOWNLOADING))
        store.add(job("m", JobStatus.MERGING))
        store.add(job("s", JobStatus.SAVING))

        val reloaded = JobStore(file)
        reloaded.load(now = 9_999L)
        val jobs = reloaded.jobs.value
        assertEquals(4, jobs.size)
        for (j in jobs) {
            assertEquals(JobStatus.INTERRUPTED, j.status)
            assertEquals("Download interrupted", j.errorTitle)
            assertNotNull(j.errorDetail)
            assertEquals(9_999L, j.finishedAt)
            assertNull(j.stage)
            assertNull(j.etaSeconds)
        }
        // Second reload sees the persisted interrupted state, not active again.
        val third = JobStore(file)
        third.load(now = 1L)
        assertEquals(4, third.jobs.value.count { it.status == JobStatus.INTERRUPTED })
    }

    @Test
    fun canceledJobsSurviveLoad() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        store.add(job("c", JobStatus.CANCELED))
        store.add(job("k", JobStatus.DONE))

        val reloaded = JobStore(file)
        reloaded.load()
        assertEquals(listOf("c", "k"), reloaded.jobs.value.map { it.id })
        assertEquals(JobStatus.CANCELED, reloaded.get("c")?.status)
    }

    @Test
    fun doneHistoryIsCappedAt200OldestDropped() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        val done = (1..205).map { job("d$it", JobStatus.DONE, createdAt = it.toLong()) }
        store.updateAll { done + job("f", JobStatus.FAILED, createdAt = 1L) }

        val reloaded = JobStore(file)
        reloaded.load()
        val jobs = reloaded.jobs.value
        assertEquals(201, jobs.size)
        assertEquals(200, jobs.count { it.status == JobStatus.DONE })
        assertTrue(jobs.none { it.id == "d1" || it.id == "d5" })
        assertTrue(jobs.any { it.id == "d6" })
        assertTrue(jobs.any { it.id == "d205" })
        assertTrue(jobs.any { it.id == "f" })
    }

    @Test
    fun doneAndCanceledHistoryShareCapOf200KeepingNewest() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        val done = (1..150).map { job("d$it", JobStatus.DONE, createdAt = it.toLong()) }
        val canceled = (1..100).map {
            job("c$it", JobStatus.CANCELED, createdAt = (1_000 + it).toLong())
        }
        store.updateAll { done + canceled + job("f", JobStatus.FAILED, createdAt = 1L) }

        val reloaded = JobStore(file)
        reloaded.load()
        val jobs = reloaded.jobs.value
        assertEquals(201, jobs.size)
        assertEquals(
            200,
            jobs.count { it.status == JobStatus.DONE || it.status == JobStatus.CANCELED },
        )
        // Newest 200: all 100 canceled entries plus done d51..d150.
        assertTrue(jobs.none { it.id == "d1" || it.id == "d50" })
        assertTrue(jobs.any { it.id == "d51" })
        assertTrue(jobs.any { it.id == "d150" })
        assertTrue(jobs.any { it.id == "c1" })
        assertTrue(jobs.any { it.id == "c100" })
        assertTrue(jobs.any { it.id == "f" })
    }

    @Test
    fun canceledNewestByFinishedTimeSurvivesTrim() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        val canceled = job("c", JobStatus.CANCELED, createdAt = 1L, full = true)
            .copy(finishedAt = 9_999_999L)
        val done = (101..300).map { job("d$it", JobStatus.DONE, createdAt = it.toLong()) }
        store.updateAll { listOf(canceled) + done }

        val reloaded = JobStore(file)
        reloaded.load()
        val jobs = reloaded.jobs.value
        assertEquals(200, jobs.size)
        assertEquals(
            200,
            jobs.count { it.status == JobStatus.DONE || it.status == JobStatus.CANCELED },
        )
        assertTrue(jobs.any { it.id == "c" })
        assertTrue(jobs.none { it.id == "d101" })
        assertTrue(jobs.any { it.id == "d300" })
    }

    @Test
    fun updateAndRemovePersist() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        store.add(job("a"))
        store.update("a") { it.copy(status = JobStatus.FAILED, errorTitle = "Boom") }

        val reloaded = JobStore(file)
        reloaded.load()
        assertEquals(JobStatus.FAILED, reloaded.get("a")?.status)
        assertEquals("Boom", reloaded.get("a")?.errorTitle)

        reloaded.remove("a")
        val third = JobStore(file)
        third.load()
        assertTrue(third.jobs.value.isEmpty())
    }

    @Test
    fun transientUpdateSkipsDiskUntilARealUpdate() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        store.add(job("a"))

        store.updateTransient("a") { it.copy(progress = 64f, etaSeconds = 12L) }
        assertEquals(64f, store.get("a")?.progress)

        val reloaded = JobStore(file)
        reloaded.load()
        assertEquals(0f, reloaded.get("a")?.progress)
        assertNull(reloaded.get("a")?.etaSeconds)

        store.update("a") { it.copy(status = JobStatus.DONE, progress = 100f) }
        val final = JobStore(file)
        final.load()
        assertEquals(JobStatus.DONE, final.get("a")?.status)
        assertEquals(100f, final.get("a")?.progress)
    }

    @Test
    fun malformedFileLoadsEmptyWithoutThrowing() {
        val file = File(temp.root, "jobs.json")
        file.writeText("{not json at all")
        val store = JobStore(file)
        store.load()
        assertTrue(store.jobs.value.isEmpty())
        assertEquals(0, store.activeCount())
    }

    @Test
    fun activeCountCountsOnlyActiveStatuses() {
        val store = JobStore(File(temp.root, "jobs.json"))
        store.load()
        store.add(job("q", JobStatus.QUEUED))
        store.add(job("d", JobStatus.DOWNLOADING))
        store.add(job("done", JobStatus.DONE))
        store.add(job("fail", JobStatus.FAILED))
        assertEquals(2, store.activeCount())

        store.update("q") { it.copy(status = JobStatus.MERGING) }
        store.update("d") { it.copy(status = JobStatus.SAVING) }
        assertEquals(2, store.activeCount())
    }

    @Test
    fun updateIfOnlyWritesWhenPredicateHolds() {
        val store = JobStore(File(temp.root, "jobs.json"))
        store.load()
        store.add(job("a", JobStatus.QUEUED))
        val missed = store.updateIf("a", { it.status == JobStatus.DONE }) {
            it.copy(status = JobStatus.FAILED)
        }
        assertTrue(!missed)
        assertEquals(JobStatus.QUEUED, store.get("a")?.status)
        val applied = store.updateIf("a", { it.status == JobStatus.QUEUED }) {
            it.copy(status = JobStatus.DOWNLOADING)
        }
        assertTrue(applied)
        assertEquals(JobStatus.DOWNLOADING, store.get("a")?.status)
    }

    @Test
    fun canceledJobSurvivesReload() {
        val file = File(temp.root, "jobs.json")
        val store = JobStore(file)
        store.load()
        store.add(job("c", JobStatus.QUEUED))
        assertTrue(store.updateIf("c", { it.status == JobStatus.QUEUED }) {
            it.copy(status = JobStatus.CANCELED, finishedAt = 5_000L)
        })
        val reloaded = JobStore(file)
        reloaded.load()
        assertEquals(JobStatus.CANCELED, reloaded.get("c")?.status)
    }
}
