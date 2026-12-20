package dev.herbert.ownclip.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.herbert.ownclip.OwnClipApp
import dev.herbert.ownclip.core.ErrorMapper
import dev.herbert.ownclip.core.MappedError
import dev.herbert.ownclip.core.ShareLinkParser
import dev.herbert.ownclip.core.Storage
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.FetchedVideo
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.JobStore
import dev.herbert.ownclip.data.LinkParseResult
import dev.herbert.ownclip.data.Platform
import dev.herbert.ownclip.data.QualityOption
import dev.herbert.ownclip.data.isActive
import dev.herbert.ownclip.engine.EngineInitState
import dev.herbert.ownclip.engine.EngineUpdate
import dev.herbert.ownclip.engine.FetchCanceledException
import dev.herbert.ownclip.engine.UserFacingException
import dev.herbert.ownclip.engine.VideoEngine
import dev.herbert.ownclip.media.DestinationStore
import dev.herbert.ownclip.media.DownloadDestination
import dev.herbert.ownclip.service.DownloadService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class PreviewState(
    val url: String,
    val platform: Platform,
    val phase: PreviewPhase,
)

sealed interface PreviewPhase {
    data object Fetching : PreviewPhase
    data class Loaded(val video: FetchedVideo, val selected: QualityOption) : PreviewPhase
    data class Error(val error: MappedError, val canRetry: Boolean) : PreviewPhase
}

sealed interface QueueResult {
    data object Started : QueueResult
    data class NotEnoughSpace(val requiredBytes: Long, val availableBytes: Long) : QueueResult
}

sealed interface EngineUpdateState {
    data object Idle : EngineUpdateState
    data class Updating(val percent: Int? = null) : EngineUpdateState
    data class Result(val message: String, val isError: Boolean) : EngineUpdateState
}

internal const val ENGINE_FAILED_UPDATE_MESSAGE =
    "The engine couldn't start. Use Retry on the home screen before updating."

class MainViewModel(
    private val engine: VideoEngine,
    private val store: JobStore,
    private val startDownload: (String) -> Unit,
    private val cancelDownload: (String) -> Unit,
    private val freeBytes: (DownloadDestination) -> Long,
    private val destinations: DestinationStore,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    val jobs: StateFlow<List<DownloadJob>> = store.jobs
    val engineInit: StateFlow<EngineInitState> = engine.initState

    private val _destination = MutableStateFlow(destinations.current())
    val destination: StateFlow<DownloadDestination> = _destination

    private val _engineVersion = MutableStateFlow("")
    val engineVersion: StateFlow<String> = _engineVersion

    private val _preview = MutableStateFlow<PreviewState?>(null)
    val preview: StateFlow<PreviewState?> = _preview

    private val _updateState = MutableStateFlow<EngineUpdateState>(EngineUpdateState.Idle)
    val updateState: StateFlow<EngineUpdateState> = _updateState

    private var fetchJob: Job? = null
    private var activeInfoId: String? = null
    private var updateJob: Job? = null

    init {
        viewModelScope.launch {
            engine.initState.collect { state ->
                if (state is EngineInitState.Ready) {
                    _engineVersion.value = runCatching { engine.engineVersion() }.getOrDefault("")
                }
            }
        }
    }

    fun onTextReceived(text: String) {
        when (val parsed = ShareLinkParser.parse(text)) {
            is LinkParseResult.NoLink -> showPreviewError(
                url = "",
                platform = Platform.OTHER,
                error = MappedError("No link found", "Paste or share a link that starts with https://."),
                canRetry = false,
            )
            is LinkParseResult.NotHttps -> showPreviewError(
                url = "",
                platform = Platform.OTHER,
                error = MappedError(
                    "Only HTTPS links work",
                    "Open the link in its app and share it again over a secure connection.",
                ),
                canRetry = false,
            )
            is LinkParseResult.Valid -> startFetch(parsed.url, parsed.platform)
        }
    }

    fun retryFetch() {
        val current = _preview.value ?: return
        if (current.url.isBlank()) return
        startFetch(current.url, current.platform)
    }

    fun selectQuality(label: String) {
        val current = _preview.value ?: return
        val loaded = current.phase as? PreviewPhase.Loaded ?: return
        val option = loaded.video.plan.options.firstOrNull { it.label == label } ?: return
        _preview.value = current.copy(phase = loaded.copy(selected = option))
    }

    fun dismissPreview() {
        cancelActiveFetch()
        _preview.value = null
    }

    private fun engineUpdateBlocked(): Boolean =
        _updateState.value is EngineUpdateState.Updating

    private fun showEngineUpdateBusy() {
        _updateState.value = EngineUpdateState.Result(
            message = "Wait for the engine update to finish, then try again.",
            isError = false,
        )
    }

    fun queueDownload(): QueueResult? {
        if (engineUpdateBlocked()) {
            showEngineUpdateBusy()
            return null
        }
        val current = _preview.value ?: return null
        val loaded = current.phase as? PreviewPhase.Loaded ?: return null
        val selected = loaded.selected

        val available = freeBytes(_destination.value)
        val required = requiredBytes(selected.estimatedBytes)
        if (available < required) {
            return QueueResult.NotEnoughSpace(required, available)
        }

        val job = DownloadJob(
            id = UUID.randomUUID().toString(),
            url = current.url,
            title = loaded.video.title,
            uploader = loaded.video.uploader,
            durationSeconds = loaded.video.durationSeconds,
            platform = current.platform,
            qualityLabel = selected.label,
            formatSelector = selected.formatSelector,
            estimatedBytes = selected.estimatedBytes,
            status = JobStatus.QUEUED,
            createdAt = now(),
        )
        store.add(job)
        cancelActiveFetch()
        _preview.value = null
        startDownload(job.id)
        return QueueResult.Started
    }

    fun retryJob(id: String): QueueResult? {
        if (engineUpdateBlocked()) {
            showEngineUpdateBusy()
            return null
        }
        val job = store.get(id) ?: return null
        if (job.status != JobStatus.FAILED && job.status != JobStatus.INTERRUPTED) return null
        val available = freeBytes(_destination.value)
        val required = requiredBytes(job.estimatedBytes)
        if (available < required) {
            return QueueResult.NotEnoughSpace(required, available)
        }
        val replacement = job.copy(
            id = UUID.randomUUID().toString(),
            status = JobStatus.QUEUED,
            progress = 0f,
            stage = null,
            etaSeconds = null,
            fileName = null,
            contentUri = null,
            sizeBytes = null,
            finishedAt = null,
            errorTitle = null,
            errorDetail = null,
            errorIsExtractor = false,
        )
        store.updateAll { list -> list.map { if (it.id == id) replacement else it } }
        startDownload(replacement.id)
        return QueueResult.Started
    }

    private fun requiredBytes(estimatedBytes: Long?): Long =
        if (estimatedBytes != null) {
            (estimatedBytes * 22L + 9L) / 10L + 100_000_000L
        } else {
            500_000_000L
        }

    fun removeJob(id: String) {
        store.remove(id)
    }

    fun cancelJob(id: String) {
        cancelDownload(id)
    }

    fun clearHistory() {
        store.updateAll { jobs -> jobs.filter { it.status.isActive } }
    }

    fun selectDestination(treeUri: String): Boolean {
        val selected = destinations.select(treeUri)
        if (selected) _destination.value = destinations.current()
        return selected
    }

    fun updateEngine() {
        if (updateJob?.isActive == true) return
        when (engine.initState.value) {
            is EngineInitState.Ready -> Unit
            is EngineInitState.Failed -> {
                _updateState.value = EngineUpdateState.Result(
                    message = ENGINE_FAILED_UPDATE_MESSAGE,
                    isError = false,
                )
                return
            }
            is EngineInitState.Loading -> {
                _updateState.value = EngineUpdateState.Result(
                    message = "Wait for the engine to finish starting, then try again.",
                    isError = false,
                )
                return
            }
        }
        if (store.activeCount() > 0) {
            _updateState.value = EngineUpdateState.Result(
                message = "Wait for the current download to finish, then update the engine.",
                isError = false,
            )
            return
        }
        _updateState.value = EngineUpdateState.Updating()
        updateJob = viewModelScope.launch {
            try {
                val result: EngineUpdate = engine.updateEngine { percent ->
                    _updateState.value = EngineUpdateState.Updating(percent)
                }
                _engineVersion.value = result.version
                _updateState.value = EngineUpdateState.Result(
                    message = if (result.updated) {
                        "Engine updated to ${result.version}."
                    } else {
                        "Engine is already up to date."
                    },
                    isError = false,
                )
            } catch (e: UserFacingException) {
                _updateState.value = EngineUpdateState.Result(
                    message = "${e.mapped.title}. ${e.mapped.detail}",
                    isError = true,
                )
            } catch (e: Throwable) {
                _updateState.value = EngineUpdateState.Result(
                    message = "Couldn't update the engine. ${e.message ?: "Try again later."}",
                    isError = true,
                )
            }
        }
    }

    fun retryInit() {
        viewModelScope.launch {
            runCatching { engine.initialize() }
        }
    }

    private fun startFetch(url: String, platform: Platform) {
        cancelActiveFetch()
        val infoId = "info-" + UUID.randomUUID()
        activeInfoId = infoId
        _preview.value = PreviewState(url, platform, PreviewPhase.Fetching)
        fetchJob = viewModelScope.launch {
            try {
                val video = engine.fetchInfo(url, platform, infoId)
                if (activeInfoId != infoId) return@launch
                val selected = video.plan.options.first()
                _preview.value = PreviewState(
                    url,
                    platform,
                    PreviewPhase.Loaded(video, selected),
                )
            } catch (_: FetchCanceledException) {
                // Dismissed or superseded; leave preview state to its new owner.
            } catch (e: UserFacingException) {
                if (activeInfoId == infoId) {
                    _preview.value = PreviewState(
                        url,
                        platform,
                        PreviewPhase.Error(e.mapped, canRetry = true),
                    )
                }
            } catch (e: Throwable) {
                if (activeInfoId == infoId) {
                    _preview.value = PreviewState(
                        url,
                        platform,
                        PreviewPhase.Error(ErrorMapper.map(e.message), canRetry = true),
                    )
                }
            }
        }
    }

    private fun showPreviewError(
        url: String,
        platform: Platform,
        error: MappedError,
        canRetry: Boolean,
    ) {
        cancelActiveFetch()
        _preview.value = PreviewState(url, platform, PreviewPhase.Error(error, canRetry))
    }

    private fun cancelActiveFetch() {
        fetchJob?.cancel()
        fetchJob = null
        activeInfoId?.let { engine.cancel(it) }
        activeInfoId = null
    }

    companion object {
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val graph = (app as OwnClipApp).graph
                MainViewModel(
                    engine = graph.engine,
                    store = graph.jobStore,
                    startDownload = { id -> DownloadService.start(app, id) },
                    cancelDownload = { id -> DownloadService.cancel(app, id) },
                    freeBytes = { destination -> Storage.freeBytes(app, destination) },
                    destinations = graph.locations,
                )
            }
        }
    }
}
