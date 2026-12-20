package dev.herbert.ownclip.service

import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.JobStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadQueueStateTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun job(id: String, status: JobStatus = JobStatus.QUEUED) = DownloadJob(
        id = id,
        url = "https://youtu.be/$id",
        title = "Title $id",
        qualityLabel = "1080p",
        formatSelector = "best",
        status = status,
        createdAt = 1_000L,
    )

    private fun setUpStore(): Pair<JobStore, DownloadQueueState> {
        val store = JobStore(File(temp.root, "jobs.json"))
        store.load()
        return store to DownloadQueueState(store, now = { 5_000L }, durationMs = 60_000L)
    }

    @Test
    fun cancelQueuedMarksCanceledAndClaimReturnsNull() {
        val (store, state) = setUpStore()
        store.add(job("q"))
        state.enqueue("q")
        assertEquals(CancelOutcome.QUEUED_CANCELED, state.cancel("q"))
        assertEquals(JobStatus.CANCELED, store.get("q")?.status)
        assertNull(state.claim("q"))
        assertEquals(JobStatus.CANCELED, store.get("q")?.status)
    }

    @Test
    fun claimThenCancelMarksCanceledNotFailed() {
        val (store, state) = setUpStore()
        store.add(job("a"))
        state.enqueue("a")
        assertEquals("a", state.poll())
        val claimed = state.claim("a")
        assertNotNull(claimed)
        assertEquals(JobStatus.DOWNLOADING, claimed?.status)
        assertEquals(CancelOutcome.ACTIVE_CANCEL_REQUESTED, state.cancel("a"))
        assertTrue(state.isCancelRequested("a"))
        assertTrue(state.markCanceled())
        assertEquals(JobStatus.CANCELED, store.get("a")?.status)
        assertTrue(store.get("a")?.status != JobStatus.FAILED)
    }

    @Test
    fun cancelDuringSavingIsHonoured() {
        val (store, state) = setUpStore()
        store.add(job("s"))
        state.enqueue("s")
        state.poll()
        state.claim("s")
        store.update("s") { it.copy(status = JobStatus.SAVING, progress = 97f) }
        assertEquals(CancelOutcome.ACTIVE_CANCEL_REQUESTED, state.cancel("s"))
        assertTrue(state.isCancelRequested("s"))
        // Worker checks the flag before/after saving; simulate the flag check.
        assertTrue(state.markCanceled())
        assertEquals(JobStatus.CANCELED, store.get("s")?.status)
    }

    @Test
    fun teardownMarksActiveJobCanceled() {
        val (store, state) = setUpStore()
        store.add(job("t"))
        state.enqueue("t")
        state.poll()
        state.claim("t")
        assertEquals("t", state.teardown())
        assertEquals(JobStatus.CANCELED, store.get("t")?.status)
    }

    @Test
    fun lateCancelLeavesNoActiveWorkerWork() {
        val (store, state) = setUpStore()
        store.add(job("done", JobStatus.DONE))
        assertEquals(CancelOutcome.NONE, state.cancel("done"))
        assertEquals(CancelOutcome.NONE, state.cancel("missing"))
        assertEquals(0, state.activeCount())
        assertNull(state.poll())
    }

    @Test
    fun cancelAfterWorkerClaimsQueuedJobStillCancelsEngine() {
        val (store, state) = setUpStore()
        store.add(job("q"))
        state.enqueue("q")
        // Reproduce the old race: the service read QUEUED before the worker claimed.
        assertEquals(JobStatus.QUEUED, store.get("q")?.status)
        assertEquals("q", state.poll())
        assertNotNull(state.claim("q"))
        assertEquals(JobStatus.DOWNLOADING, store.get("q")?.status)
        val canceled = mutableListOf<String>()
        val outcome = dispatchCancel(state, "q") { canceled += it }
        assertEquals(CancelOutcome.ACTIVE_CANCEL_REQUESTED, outcome)
        assertEquals(listOf("q"), canceled)
        assertTrue(state.markCanceled())
        assertEquals(JobStatus.CANCELED, store.get("q")?.status)
    }

    @Test
    fun cancelArrivingDuringSavingRollsBackAndEndsCanceled() = runTest {
        val (store, state) = setUpStore()
        store.add(job("s"))
        state.enqueue("s")
        state.poll()
        state.claim("s")
        store.update("s") { it.copy(status = JobStatus.SAVING, progress = 97f) }
        val deleted = mutableListOf<String>()
        // saveVideo is in flight; cancel arrives during the SAVING window.
        assertEquals(CancelOutcome.ACTIVE_CANCEL_REQUESTED, state.cancel("s"))
        val committed = commitSavedOrCancel(
            queueState = state,
            id = "s",
            saved = "content://saved/s",
            deleteSaved = { deleted += it },
            done = { it.copy(status = JobStatus.DONE, progress = 100f) },
        )
        assertFalse(committed)
        assertEquals(listOf("content://saved/s"), deleted)
        assertEquals(JobStatus.CANCELED, store.get("s")?.status)
    }

    @Test
    fun nonCancelErrorWhileCancelRequestedEndsCanceled() {
        val (store, state) = setUpStore()
        store.add(job("e"))
        state.enqueue("e")
        state.poll()
        state.claim("e")
        assertEquals(CancelOutcome.ACTIVE_CANCEL_REQUESTED, state.cancel("e"))
        val failed = state.failUnlessCancelRequested("e") {
            it.copy(status = JobStatus.FAILED, errorTitle = "Network error")
        }
        assertFalse(failed)
        assertEquals(JobStatus.CANCELED, store.get("e")?.status)
        assertNull(store.get("e")?.errorTitle)
    }

    @Test
    fun nonCancelErrorWithoutCancelRequestEndsFailed() {
        val (store, state) = setUpStore()
        store.add(job("e"))
        state.enqueue("e")
        state.poll()
        state.claim("e")
        val failed = state.failUnlessCancelRequested("e") {
            it.copy(status = JobStatus.FAILED, errorTitle = "Network error")
        }
        assertTrue(failed)
        assertEquals(JobStatus.FAILED, store.get("e")?.status)
        assertEquals("Network error", store.get("e")?.errorTitle)
    }

    @Test
    fun lateCancelCannotSlipBetweenFailureCheckAndWrite() {
        val (store, state) = setUpStore()
        store.add(job("e"))
        state.enqueue("e")
        state.poll()
        state.claim("e")

        val transformEntered = java.util.concurrent.CountDownLatch(1)
        val releaseTransform = java.util.concurrent.CountDownLatch(1)
        val cancelStarted = java.util.concurrent.CountDownLatch(1)
        val failed = java.util.concurrent.atomic.AtomicBoolean()
        val cancelOutcome = java.util.concurrent.atomic.AtomicReference<CancelOutcome>()

        val failThread = Thread {
            failed.set(
                state.failUnlessCancelRequested("e") {
                    transformEntered.countDown()
                    releaseTransform.await()
                    it.copy(status = JobStatus.FAILED, errorTitle = "Network error")
                },
            )
        }
        failThread.start()
        assertTrue(transformEntered.await(5, java.util.concurrent.TimeUnit.SECONDS))

        val cancelThread = Thread {
            cancelStarted.countDown()
            cancelOutcome.set(state.cancel("e"))
        }
        cancelThread.start()
        assertTrue(cancelStarted.await(5, java.util.concurrent.TimeUnit.SECONDS))
        Thread.sleep(100)
        // Cancel blocks on the state lock until the failure write completes.
        assertNull(cancelOutcome.get())
        releaseTransform.countDown()
        failThread.join(5_000)
        cancelThread.join(5_000)

        assertTrue(failed.get())
        assertEquals(JobStatus.FAILED, store.get("e")?.status)
        assertEquals(CancelOutcome.NONE, cancelOutcome.get())
    }

    @Test
    fun cancelRequestDoesNotExpireWhileJobActive() {
        val store = JobStore(File(temp.root, "jobs.json"))
        store.load()
        var clock = 1_000L
        val state = DownloadQueueState(store, now = { clock }, durationMs = 500L)
        store.add(job("a"))
        state.enqueue("a")
        state.poll()
        state.claim("a")
        state.cancel("a")
        assertTrue(state.isCancelRequested("a"))
        clock += 501L
        assertTrue(state.isCancelRequested("a"))
        assertTrue(state.markCanceled())
        assertEquals(JobStatus.CANCELED, store.get("a")?.status)
    }
}
