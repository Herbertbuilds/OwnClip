package dev.herbert.ownclip.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dev.herbert.ownclip.AppGraph
import dev.herbert.ownclip.MainActivity
import dev.herbert.ownclip.OwnClipApp
import dev.herbert.ownclip.core.DownloadFiles
import dev.herbert.ownclip.core.ErrorMapper
import dev.herbert.ownclip.engine.UserFacingException
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.JobStore
import dev.herbert.ownclip.data.isActive
import dev.herbert.ownclip.engine.DownloadCanceledException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/**
 * Runs the sequential download queue in a foreground service (type dataSync).
 * One job at a time; each job's state lives in [JobStore] so the UI and
 * notifications always read the same source of truth.
 */
class DownloadService : Service() {

    private lateinit var graph: AppGraph
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private lateinit var queueState: DownloadQueueState
    private var workerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        graph = (application as OwnClipApp).graph
        queueState = DownloadQueueState(graph.jobStore)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val id = intent.getStringExtra(EXTRA_JOB_ID)
                if (id != null) cancelJob(id)
            }
            ACTION_START -> {
                val id = intent.getStringExtra(EXTRA_JOB_ID)
                if (id != null) {
                    startForeground(
                        Notifications.PROGRESS_ID,
                        Notifications.startingNotification(this),
                    )
                    enqueue(id)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        val active = synchronized(lock) { queueState.teardown() }
        if (active != null) graph.engine.cancel(active)
        scope.cancel()
        super.onDestroy()
    }

    private fun enqueue(id: String) {
        val shouldStartWorker = synchronized(lock) {
            queueState.enqueue(id)
            workerJob == null
        }
        if (shouldStartWorker) {
            synchronized(lock) {
                if (workerJob == null) {
                    workerJob = scope.launch {
                        runQueue()
                    }
                }
            }
        }
    }

    private suspend fun runQueue() {
        while (true) {
            val nextId = synchronized(lock) {
                val id = queueState.poll()
                if (id == null) {
                    workerJob = null
                }
                id
            } ?: break
            try {
                processJob(nextId)
            } finally {
                synchronized(lock) { queueState.finish(nextId) }
            }
        }
        finishIfIdle()
    }

    private fun finishIfIdle() {
        val stillBusy = synchronized(lock) {
            workerJob != null || queueState.hasQueued()
        }
        if (stillBusy || graph.jobStore.activeCount() > 0) return
        Notifications.cancelProgress(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun processJob(id: String) {
        val store = graph.jobStore
        val initial = queueState.claim(id) ?: return
        var lastNotifyAt = 0L
        var lastNotifyProgress = -1f
        fun maybePostProgress(force: Boolean = false) {
            val current = store.get(id) ?: return
            val now = SystemClock.elapsedRealtime()
            if (force || now - lastNotifyAt >= 300 || abs(current.progress - lastNotifyProgress) >= 2f) {
                lastNotifyAt = now
                lastNotifyProgress = current.progress
                Notifications.postProgress(
                    this,
                    current,
                    cancelPendingIntent(id),
                    graph.locations.current().label,
                )
            }
        }
        maybePostProgress(force = true)
        val jobDir = File(File(cacheDir, "downloads"), id)

        try {
            val file = graph.engine.download(initial) { update ->
                store.updateTransient(id) { cur ->
                    cur.copy(
                        stage = update.stage,
                        progress = update.progress,
                        etaSeconds = update.etaSeconds,
                        status = when (update.stage) {
                            "merging" -> JobStatus.MERGING
                            "saving" -> JobStatus.SAVING
                            else -> JobStatus.DOWNLOADING
                        },
                    )
                }
                maybePostProgress()
            }

            if (queueState.isCancelRequested(id)) throw DownloadCanceledException()
            store.update(id) {
                it.copy(
                    status = JobStatus.SAVING,
                    stage = "saving",
                    progress = 97f,
                    etaSeconds = null,
                )
            }
            maybePostProgress(force = true)
            if (queueState.isCancelRequested(id)) throw DownloadCanceledException()

            val saved = graph.saver.saveVideo(file, initial.title)
            val committed = commitSavedOrCancel(
                queueState = queueState,
                id = id,
                saved = saved,
                deleteSaved = { graph.saver.deleteSaved(it) },
            ) { job ->
                job.copy(
                    status = JobStatus.DONE,
                    progress = 100f,
                    stage = null,
                    etaSeconds = null,
                    fileName = saved.displayName,
                    contentUri = saved.uri,
                    sizeBytes = saved.sizeBytes,
                    finishedAt = System.currentTimeMillis(),
                    errorTitle = null,
                    errorDetail = null,
                    errorIsExtractor = false,
                )
            }
            if (!committed) throw DownloadCanceledException()
            Notifications.cancelProgress(this)
            val done = store.get(id)
            if (done != null) {
                Notifications.postDone(
                    this,
                    done,
                    graph.locations.current().label,
                    openAppPendingIntent(),
                    openVideoPendingIntent(done),
                )
            }
        } catch (e: CancellationException) {
            queueState.markCanceled()
            Notifications.cancelProgress(this)
            throw e
        } catch (_: DownloadCanceledException) {
            queueState.markCanceled()
            Notifications.cancelProgress(this)
        } catch (e: Throwable) {
            val mapped = if (e is UserFacingException) e.mapped else ErrorMapper.map(e.message)
            val failed = failUnlessCanceled(queueState, store, id) {
                it.copy(
                    status = JobStatus.FAILED,
                    stage = null,
                    etaSeconds = null,
                    errorTitle = mapped.title,
                    errorDetail = mapped.detail,
                    errorIsExtractor = mapped.isExtractor,
                    finishedAt = System.currentTimeMillis(),
                )
            }
            Notifications.cancelProgress(this)
            if (failed) {
                val failedJob = store.get(id)
                if (failedJob != null) {
                    Notifications.postFailed(this, failedJob, openAppPendingIntent())
                }
            }
        } finally {
            DownloadFiles.deleteRecursively(jobDir)
        }
    }

    private fun cancelJob(id: String) {
        val outcome = synchronized(lock) {
            dispatchCancel(queueState, id) { graph.engine.cancel(it) }
        }
        when (outcome) {
            CancelOutcome.QUEUED_CANCELED, CancelOutcome.NONE -> finishIfIdle()
            CancelOutcome.ACTIVE_CANCEL_REQUESTED -> Unit
        }
    }

    private fun cancelPendingIntent(jobId: String): PendingIntent {
        val intent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_JOB_ID, jobId)
        }
        return PendingIntent.getService(
            this,
            jobId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openVideoPendingIntent(job: DownloadJob): PendingIntent? {
        val uri = job.contentUri?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return null
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/mp4")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return PendingIntent.getActivity(
            this,
            job.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_START = "dev.herbert.ownclip.action.START_DOWNLOAD"
        const val ACTION_CANCEL = "dev.herbert.ownclip.action.CANCEL_DOWNLOAD"
        const val EXTRA_JOB_ID = "job_id"

        fun start(context: Context, jobId: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_JOB_ID, jobId)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context, jobId: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_JOB_ID, jobId)
            }
            runCatching { context.startService(intent) }
        }
    }
}

internal suspend fun <T> commitSavedOrCancel(
    queueState: DownloadQueueState,
    id: String,
    saved: T,
    deleteSaved: suspend (T) -> Unit,
    done: (DownloadJob) -> DownloadJob,
): Boolean {
    if (queueState.commitSaved(id, done)) return true
    deleteSaved(saved)
    queueState.markCanceled(id)
    return false
}

/**
 * Writes the failure state unless a cancel request is already pending, in
 * which case the job ends CANCELED instead of FAILED.
 */
internal fun failUnlessCanceled(
    queueState: DownloadQueueState,
    store: JobStore,
    id: String,
    transform: (DownloadJob) -> DownloadJob,
): Boolean {
    if (queueState.isCancelRequested(id)) {
        queueState.markCanceled(id)
        return false
    }
    store.update(id, transform)
    return true
}
