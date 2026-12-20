package dev.herbert.ownclip.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.herbert.ownclip.core.JobCopy
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.historyOrder
import dev.herbert.ownclip.data.isActive
import dev.herbert.ownclip.engine.EngineInitState
import kotlinx.coroutines.launch

@Composable
fun OwnClipRoot(
    viewModel: MainViewModel,
    pendingShare: String?,
    onShareConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val engineInit by viewModel.engineInit.collectAsStateWithLifecycle()
    val engineVersion by viewModel.engineVersion.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()

    var showSettings by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = remember {
        context.getSharedPreferences("ownclip_prefs", Context.MODE_PRIVATE)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("notif_asked", false)
        ) {
            prefs.edit().putBoolean("notif_asked", true).apply()
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun pasteFromClipboard() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip = clipboard?.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        } else {
            ""
        }
        viewModel.onTextReceived(text)
    }

    LaunchedEffect(pendingShare) {
        pendingShare?.let { share ->
            viewModel.onTextReceived(share)
            onShareConsumed()
        }
    }

    val nowMs = remember(jobs) { System.currentTimeMillis() }
    val pasteEnabled = engineInit is EngineInitState.Ready

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OwnClipTopBar(
                onPaste = ::pasteFromClipboard,
                onSettings = { showSettings = true },
                showPaste = jobs.isNotEmpty(),
                pasteEnabled = pasteEnabled,
                modifier = Modifier.statusBarsPadding(),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            HomeContent(
                jobs = jobs,
                engineInit = engineInit,
                nowMs = nowMs,
                pasteEnabled = pasteEnabled,
                destinationLabel = destination.label,
                engineUpdating = updateState is EngineUpdateState.Updating,
                onPaste = ::pasteFromClipboard,
                onRetryInit = viewModel::retryInit,
                onCancelJob = viewModel::cancelJob,
                onRetryJob = { id ->
                    when (val result = viewModel.retryJob(id)) {
                        is QueueResult.NotEnoughSpace -> {
                            val message = JobCopy.freeSpaceText(
                                result.requiredBytes,
                                result.availableBytes,
                            )
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        }
                        else -> Unit
                    }
                },
                onUpdateEngineFromSlip = {
                    showSettings = true
                    viewModel.updateEngine()
                },
                onRemoveJob = viewModel::removeJob,
            )
        }
    }

    preview?.let { current ->
        LinkSheet(
            preview = current,
            updateState = updateState,
            destinationLabel = destination.label,
            onSelectQuality = viewModel::selectQuality,
            onRetry = viewModel::retryFetch,
            onUpdateEngine = viewModel::updateEngine,
            onDownload = {
                when (val result = viewModel.queueDownload()) {
                    QueueResult.Started -> maybeRequestNotificationPermission()
                    is QueueResult.NotEnoughSpace -> {
                        val message = JobCopy.freeSpaceText(
                            result.requiredBytes,
                            result.availableBytes,
                        )
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
                    null -> Unit
                }
            },
            onDismiss = viewModel::dismissPreview,
        )
    }

    if (showSettings) {
        SettingsSheet(
            engineVersion = engineVersion,
            updateState = updateState,
            canUpdate = engineInit is EngineInitState.Ready && jobs.none { it.status.isActive },
            engineFailed = engineInit is EngineInitState.Failed,
            destination = destination,
            hasHistory = jobs.any { !it.status.isActive },
            onUpdate = viewModel::updateEngine,
            onChooseFolder = { uri ->
                if (!viewModel.selectDestination(uri)) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            "Couldn't use that folder. Pick another one.",
                        )
                    }
                }
            },
            onClearHistory = viewModel::clearHistory,
            onDismiss = { showSettings = false },
        )
    }
}

internal fun savedJobs(jobs: List<DownloadJob>): List<DownloadJob> =
    jobs.filter { it.status == JobStatus.DONE || it.status == JobStatus.CANCELED }
        .sortedWith(historyOrder)

internal fun savedCompletedCount(jobs: List<DownloadJob>): Int =
    jobs.count { it.status == JobStatus.DONE }

@Composable
private fun HomeContent(
    jobs: List<DownloadJob>,
    engineInit: EngineInitState,
    nowMs: Long,
    pasteEnabled: Boolean,
    destinationLabel: String,
    engineUpdating: Boolean,
    onPaste: () -> Unit,
    onRetryInit: () -> Unit,
    onCancelJob: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onUpdateEngineFromSlip: () -> Unit,
    onRemoveJob: (String) -> Unit,
) {
    val active = jobs.filter { it.status.isActive }
    val attention = jobs.filter {
        it.status == JobStatus.FAILED || it.status == JobStatus.INTERRUPTED
    }
    val saved = savedJobs(jobs)
    val hasAny = active.isNotEmpty() || attention.isNotEmpty() || saved.isNotEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
    ) {
        when (engineInit) {
            EngineInitState.Loading -> item(key = "engine-loading") {
                InlineNotice(text = "Preparing engine…")
                Spacer(Modifier.height(16.dp))
            }
            is EngineInitState.Failed -> item(key = "engine-failed") {
                InlineNotice(
                    text = "${engineInit.error.title} ${engineInit.error.detail}",
                    isError = true,
                    action = {
                        TextAction(
                            text = "Retry",
                            onClick = onRetryInit,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    },
                )
                Spacer(Modifier.height(16.dp))
            }
            EngineInitState.Ready -> Unit
        }

        if (!hasAny) {
            item(key = "empty") {
                EmptyState(
                    onPaste = onPaste,
                    pasteEnabled = pasteEnabled,
                    destinationLabel = destinationLabel,
                )
            }
        } else {
            if (active.isNotEmpty()) {
                item(key = "active-header") {
                    SectionHeader(title = "Downloading")
                    Spacer(Modifier.height(10.dp))
                }
                items(active, key = { "active-${it.id}" }) { job ->
                    ActiveJobCard(
                        job = job,
                        onCancel = { onCancelJob(job.id) },
                        destinationLabel = destinationLabel,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (attention.isNotEmpty()) {
                if (active.isNotEmpty()) {
                    item(key = "gap-attention") { Spacer(Modifier.height(12.dp)) }
                }
                item(key = "attention-header") {
                    SectionHeader(
                        title = "Needs attention",
                        count = if (attention.size > 1) attention.size else null,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                items(attention, key = { "attention-${it.id}" }) { job ->
                    AttentionSlip(
                        job = job,
                        onRetry = { onRetryJob(job.id) },
                        onUpdateEngine = onUpdateEngineFromSlip,
                        onRemove = { onRemoveJob(job.id) },
                        retryEnabled = !engineUpdating,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (saved.isNotEmpty()) {
                if (active.isNotEmpty() || attention.isNotEmpty()) {
                    item(key = "gap-saved") { Spacer(Modifier.height(12.dp)) }
                }
                item(key = "saved-header") {
                    SectionHeader(
                        title = "Saved",
                        count = savedCompletedCount(saved),
                        meta = destinationLabel,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                items(saved, key = { "saved-${it.id}" }) { job ->
                    SavedRow(
                        job = job,
                        nowMs = nowMs,
                        onRemove = { onRemoveJob(job.id) },
                    )
                }
            }
        }
    }
}
