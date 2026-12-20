package dev.herbert.ownclip.service

import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.JobStore
import dev.herbert.ownclip.data.isActive

enum class CancelOutcome {
    QUEUED_CANCELED,
    ACTIVE_CANCEL_REQUESTED,
    NONE,
}

/**
 * Applies a cancel request and always stops an accepted active job's engine.
 * The service used to decide from a status read outside the state lock, which
 * skipped the engine cancel when a worker claimed the job first.
 */
internal fun dispatchCancel(
    queueState: DownloadQueueState,
    id: String,
    onEngineCancel: (String) -> Unit,
): CancelOutcome {
    val outcome = queueState.cancel(id)
    if (outcome == CancelOutcome.ACTIVE_CANCEL_REQUESTED) onEngineCancel(id)
    return outcome
}

/**
 * Owns queue membership and the cancel-request flags for the download
 * service. Job status writes go through [JobStore.updateIf] so the store lock
 * decides races between claiming a queued job and cancelling it.
 */
class DownloadQueueState(
    private val store: JobStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val durationMs: Long = DEFAULT_CANCEL_TTL_MS,
) {
    private val queue = ArrayDeque<String>()
    private val queuedIds = mutableSetOf<String>()
    private val cancelRequestedAt = mutableMapOf<String, Long>()
    private var currentId: String? = null

    @Synchronized
    fun enqueue(id: String): Boolean {
        if (id in queuedIds) return false
        queuedIds += id
        queue.addLast(id)
        return true
    }

    @Synchronized
    fun hasQueued(): Boolean = queue.isNotEmpty()

    @Synchronized
    fun poll(): String? = queue.removeFirstOrNull()

    /** Atomically moves a QUEUED job to DOWNLOADING. Null when it can't be claimed. */
    @Synchronized
    fun claim(id: String): DownloadJob? {
        if (isCancelRequestedLocked(id)) return null
        val claimed = store.updateIf(
            id,
            predicate = { it.status == JobStatus.QUEUED },
            transform = {
                it.copy(
                    status = JobStatus.DOWNLOADING,
                    stage = "video",
                    progress = 0f,
                    etaSeconds = null,
                    errorTitle = null,
                    errorDetail = null,
                    errorIsExtractor = false,
                    finishedAt = null,
                )
            },
        )
        if (!claimed) return null
        currentId = id
        return store.get(id)
    }

    /**
     * Cancels a queued job in place, or records a cancel request for an
     * active one so its worker can mark it CANCELED at a safe point.
     */
    @Synchronized
    fun cancel(id: String): CancelOutcome {
        val job = store.get(id) ?: return CancelOutcome.NONE
        if (job.status == JobStatus.QUEUED) {
            val changed = store.updateIf(
                id,
                predicate = { it.status == JobStatus.QUEUED },
                transform = { canceledCopy(it) },
            )
            if (changed) {
                queue.remove(id)
                queuedIds.remove(id)
                return CancelOutcome.QUEUED_CANCELED
            }
        }
        val current = store.get(id) ?: return CancelOutcome.NONE
        if (!current.status.isActive) return CancelOutcome.NONE
        cancelRequestedAt[id] = now()
        return CancelOutcome.ACTIVE_CANCEL_REQUESTED
    }

    @Synchronized
    fun isCancelRequested(id: String): Boolean = isCancelRequestedLocked(id)

    /**
     * Writes the DONE state only if no cancel arrived while saving. Runs under
     * this state's lock so [cancel] cannot interleave between the check and
     * the DONE update.
     */
    @Synchronized
    fun commitSaved(id: String, transform: (DownloadJob) -> DownloadJob): Boolean {
        if (isCancelRequestedLocked(id)) return false
        val job = store.get(id) ?: return false
        if (job.status == JobStatus.CANCELED || !job.status.isActive) return false
        return store.updateIf(id, predicate = { it.status.isActive }, transform = transform)
    }

    /**
     * Writes the failure state unless a cancel request is already pending;
     * check and write happen under this state's lock so a late cancel cannot
     * slip between them. Returns true when the failure transform was written.
     */
    @Synchronized
    fun failUnlessCancelRequested(id: String, transform: (DownloadJob) -> DownloadJob): Boolean {
        if (isCancelRequestedLocked(id)) {
            markCanceled(id)
            return false
        }
        store.update(id, transform)
        return true
    }

    /** Marks the job CANCELED at a safe point; returns true if it changed. */
    @Synchronized
    fun markCanceled(id: String): Boolean {
        cancelRequestedAt.remove(id)
        return store.updateIf(
            id,
            predicate = { it.status.isActive },
            transform = { canceledCopy(it) },
        )
    }

    /** Marks the active job CANCELED at a safe point; returns true if it changed. */
    @Synchronized
    fun markCanceled(): Boolean = currentId?.let { markCanceled(it) } ?: false

    /** Called when the service is destroyed; marks the in-flight job CANCELED. */
    @Synchronized
    fun teardown(): String? {
        val id = currentId ?: return null
        cancelRequestedAt[id] = now()
        store.updateIf(
            id,
            predicate = { it.status.isActive },
            transform = { canceledCopy(it) },
        )
        return id
    }

    @Synchronized
    fun finish(id: String) {
        queue.remove(id)
        queuedIds.remove(id)
        cancelRequestedAt.remove(id)
        if (currentId == id) currentId = null
    }

    fun activeCount(): Int = store.activeCount()

    private fun isCancelRequestedLocked(id: String): Boolean {
        val at = cancelRequestedAt[id] ?: return false
        if (store.get(id)?.status?.isActive == true) return true
        if (now() - at > durationMs) {
            cancelRequestedAt.remove(id)
            return false
        }
        return true
    }

    private fun canceledCopy(job: DownloadJob): DownloadJob = job.copy(
        status = JobStatus.CANCELED,
        stage = null,
        etaSeconds = null,
        errorTitle = null,
        errorDetail = null,
        errorIsExtractor = false,
        finishedAt = now(),
    )

    companion object {
        private const val DEFAULT_CANCEL_TTL_MS = 5 * 60_000L
    }
}
