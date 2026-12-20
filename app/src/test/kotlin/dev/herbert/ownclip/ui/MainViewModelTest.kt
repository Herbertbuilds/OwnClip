package dev.herbert.ownclip.ui

import dev.herbert.ownclip.core.MappedError
import dev.herbert.ownclip.core.QualityPlanner
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.FetchedVideo
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.JobStore
import dev.herbert.ownclip.data.Orientation
import dev.herbert.ownclip.data.Platform
import dev.herbert.ownclip.data.ProgressUpdate
import dev.herbert.ownclip.data.QualityOption
import dev.herbert.ownclip.data.QualityPlan
import dev.herbert.ownclip.engine.EngineInitState
import dev.herbert.ownclip.engine.UserFacingException
import dev.herbert.ownclip.engine.EngineUpdate
import dev.herbert.ownclip.engine.VideoEngine
import dev.herbert.ownclip.media.DestinationStore
import dev.herbert.ownclip.media.DownloadDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    private class FakeEngine : VideoEngine {
        val state = MutableStateFlow<EngineInitState>(EngineInitState.Ready)
        override val initState: StateFlow<EngineInitState> = state

        var fetchHandler: suspend (String, Platform, String) -> FetchedVideo =
            { url, platform, _ -> sampleVideo(url, platform) }
        var fetchCalls = 0
        var initializeCalls = 0
        val canceled = mutableListOf<String>()
        var updateCalls = 0
        var updateThrows: Throwable? = null
        var updateResult = EngineUpdate(updated = true, version = "2026.12.12")

        override suspend fun initialize() {
            initializeCalls++
        }

        override suspend fun fetchInfo(
            url: String,
            platform: Platform,
            processId: String,
        ): FetchedVideo {
            fetchCalls++
            return fetchHandler(url, platform, processId)
        }

        override suspend fun download(
            job: DownloadJob,
            onProgress: (ProgressUpdate) -> Unit,
        ): File = error("download is not used in view model tests")

        override fun cancel(processId: String) {
            canceled += processId
        }

        override suspend fun updateEngine(onProgress: (Int?) -> Unit): EngineUpdate {
            updateCalls++
            updateThrows?.let { throw it }
            return updateResult
        }

        override fun engineVersion(): String = "2026.12.12"

        override fun cleanupStaleDownloads(activeJobIds: Set<String>) {}
    }

    private class FakeDestinations : DestinationStore {
        var destination = DownloadDestination(null, DownloadDestination.DEFAULT_LABEL)
        var selectResult = true

        override fun current(): DownloadDestination = destination

        override fun select(treeUri: String): Boolean {
            if (!selectResult) return false
            destination = DownloadDestination(treeUri, "My clips")
            return true
        }
    }

    private lateinit var engine: FakeEngine
    private lateinit var store: JobStore
    private val destinations = FakeDestinations()
    private val started = mutableListOf<String>()
    private val canceled = mutableListOf<String>()
    private var free: Long = 10_000_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine = FakeEngine()
        store = JobStore(File(temp.root, "jobs.json"))
        store.load()
        started.clear()
        canceled.clear()
        free = 10_000_000_000L
        destinations.selectResult = true
        destinations.destination = DownloadDestination(null, DownloadDestination.DEFAULT_LABEL)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = MainViewModel(
        engine = engine,
        store = store,
        startDownload = { started += it },
        cancelDownload = { canceled += it },
        freeBytes = { _ -> free },
        destinations = destinations,
        now = { 1_000L },
    )

    @Test
    fun destinationDefaultsToDefaultFolder() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals("Movies/OwnClip", vm.destination.value.label)
        assertFalse(vm.destination.value.isCustom)
    }

    @Test
    fun selectDestinationUpdatesLabel() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.selectDestination("content://tree/1"))
        assertEquals("My clips", vm.destination.value.label)
        assertTrue(vm.destination.value.isCustom)
    }

    @Test
    fun selectDestinationKeepsOldFolderWhenRefused() = runTest(dispatcher) {
        val vm = viewModel()
        destinations.selectResult = false
        assertFalse(vm.selectDestination("content://tree/1"))
        assertEquals("Movies/OwnClip", vm.destination.value.label)
        assertFalse(vm.destination.value.isCustom)
    }

    @Test
    fun validTextLoadsPreviewWithBestSelected() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextReceived("https://youtu.be/abc")
        assertEquals(PreviewPhase.Fetching, vm.preview.value?.phase)
        advanceUntilIdle()

        val state = vm.preview.value
        assertEquals("https://youtu.be/abc", state?.url)
        assertEquals(Platform.YOUTUBE, state?.platform)
        val phase = state?.phase as PreviewPhase.Loaded
        assertEquals("Best", phase.selected.label)
        assertEquals("My video", phase.video.title)
        assertEquals(1, engine.fetchCalls)
    }

    @Test
    fun extractorFailureShowsRetryableError() = runTest(dispatcher) {
        val vm = viewModel()
        engine.fetchHandler = { _, _, _ ->
            throw UserFacingException(
                MappedError("The platform refused this link.", "HTTP Error 403", isExtractor = true),
            )
        }
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()

        val phase = vm.preview.value?.phase as PreviewPhase.Error
        assertEquals("The platform refused this link.", phase.error.title)
        assertTrue(phase.error.isExtractor)
        assertTrue(phase.canRetry)
    }

    @Test
    fun httpLinkIsRejectedWithoutCallingEngine() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextReceived("http://youtu.be/x")
        advanceUntilIdle()
        val phase = vm.preview.value?.phase as PreviewPhase.Error
        assertFalse(phase.canRetry)
        assertEquals(0, engine.fetchCalls)
    }

    @Test
    fun textWithoutLinkShowsNoLinkError() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextReceived("hello")
        advanceUntilIdle()
        val phase = vm.preview.value?.phase as PreviewPhase.Error
        assertEquals("No link found", phase.error.title)
        assertFalse(phase.canRetry)
        assertEquals(0, engine.fetchCalls)
    }

    @Test
    fun dismissCancelsInfoProcessAndClearsPreview() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextReceived("https://youtu.be/abc")
        vm.dismissPreview()
        assertNull(vm.preview.value)
        val infoCancel = engine.canceled.single()
        assertTrue(infoCancel.startsWith("info-"))
    }

    @Test
    fun retryFetchCallsEngineAgain() = runTest(dispatcher) {
        val vm = viewModel()
        var fail = true
        engine.fetchHandler = { url, platform, _ ->
            if (fail) {
                fail = false
                throw UserFacingException(MappedError("The platform refused this link.", "detail", true))
            }
            sampleVideo(url, platform)
        }
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()
        assertTrue(vm.preview.value?.phase is PreviewPhase.Error)

        vm.retryFetch()
        advanceUntilIdle()
        assertTrue(vm.preview.value?.phase is PreviewPhase.Loaded)
        assertEquals(2, engine.fetchCalls)
    }

    @Test
    fun selectQualityChangesSelectionAndIgnoresUnknown() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()
        vm.selectQuality("720p")
        val selected = (vm.preview.value?.phase as PreviewPhase.Loaded).selected
        assertEquals("720p", selected.label)
        assertEquals("720-selector", selected.formatSelector)

        vm.selectQuality("4320p")
        assertEquals("720p", (vm.preview.value?.phase as PreviewPhase.Loaded).selected.label)
    }

    @Test
    fun queueDownloadStartsJobAndClosesPreview() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()
        vm.selectQuality("720p")

        val result = vm.queueDownload()
        assertEquals(QueueResult.Started, result)
        assertNull(vm.preview.value)
        val job = vm.jobs.value.single()
        assertEquals(JobStatus.QUEUED, job.status)
        assertEquals("720p", job.qualityLabel)
        assertEquals("720-selector", job.formatSelector)
        assertEquals("https://youtu.be/abc", job.url)
        assertEquals(1_000L, job.createdAt)
        assertEquals(listOf(job.id), started)
    }

    @Test
    fun queueDownloadRefusesWhenSpaceIsTight() = runTest(dispatcher) {
        val vm = viewModel()
        engine.fetchHandler = { url, platform, _ ->
            sampleVideo(url, platform, estimatedBytes = 1_000_000_000L)
        }
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()

        free = 1_100_000_000L
        val result = vm.queueDownload()
        assertEquals(QueueResult.NotEnoughSpace(2_300_000_000L, 1_100_000_000L), result)
        assertTrue(vm.jobs.value.isEmpty())
        assertTrue(vm.preview.value?.phase is PreviewPhase.Loaded)
        assertTrue(started.isEmpty())
    }

    @Test
    fun queueDownloadUsesHalfGigabyteGuardWhenSizeUnknown() = runTest(dispatcher) {
        val vm = viewModel()
        engine.fetchHandler = { url, platform, _ ->
            sampleVideo(url, platform, estimatedBytes = null)
        }
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()

        free = 400_000_000L
        val result = vm.queueDownload() as QueueResult.NotEnoughSpace
        assertEquals(500_000_000L, result.requiredBytes)
        assertEquals(400_000_000L, result.availableBytes)
    }

    @Test
    fun retryJobReplacesFailedJobInPlace() = runTest(dispatcher) {
        val vm = viewModel()
        val done = sampleJob("done", JobStatus.DONE)
        val failed = sampleJob("failed", JobStatus.FAILED).copy(
            progress = 40f,
            stage = "video",
            etaSeconds = 12L,
            errorTitle = "Download failed",
            errorDetail = "raw detail",
            errorIsExtractor = true,
            finishedAt = 900L,
        )
        val saved = sampleJob("saved", JobStatus.DONE)
        store.updateAll { listOf(done, failed, saved) }

        vm.retryJob("failed")
        val jobs = vm.jobs.value
        assertEquals(3, jobs.size)
        assertNotEquals("failed", jobs[1].id)
        assertEquals(JobStatus.QUEUED, jobs[1].status)
        assertEquals(0f, jobs[1].progress)
        assertNull(jobs[1].stage)
        assertNull(jobs[1].etaSeconds)
        assertNull(jobs[1].errorTitle)
        assertNull(jobs[1].errorDetail)
        assertFalse(jobs[1].errorIsExtractor)
        assertNull(jobs[1].finishedAt)
        assertEquals(listOf(jobs[1].id), started)
        // Other entries are untouched.
        assertEquals(done, jobs[0])
        assertEquals(saved, jobs[2])
    }

    @Test
    fun retryJobOnDoneDoesNothing() = runTest(dispatcher) {
        val vm = viewModel()
        val done = sampleJob("done", JobStatus.DONE)
        store.add(done)
        vm.retryJob("done")
        assertEquals(listOf(done), vm.jobs.value)
        assertTrue(started.isEmpty())
    }

    @Test
    fun clearHistoryKeepsActiveDownloads() = runTest(dispatcher) {
        val vm = viewModel()
        val active = sampleJob("active", JobStatus.DOWNLOADING)
        store.updateAll {
            listOf(
                active,
                sampleJob("done", JobStatus.DONE),
                sampleJob("failed", JobStatus.FAILED),
                sampleJob("interrupted", JobStatus.INTERRUPTED),
            )
        }

        vm.clearHistory()

        assertEquals(listOf(active), vm.jobs.value)
    }

    @Test
    fun clearHistoryLeavesAnEmptyListEmpty() = runTest(dispatcher) {
        val vm = viewModel()
        vm.clearHistory()
        assertTrue(vm.jobs.value.isEmpty())
    }

    @Test
    fun removeAndCancelJobDelegate() = runTest(dispatcher) {
        val vm = viewModel()
        val failed = sampleJob("failed", JobStatus.FAILED)
        store.add(failed)
        vm.removeJob("failed")
        assertTrue(vm.jobs.value.isEmpty())

        vm.cancelJob("active-1")
        assertEquals(listOf("active-1"), canceled)
    }

    @Test
    fun updateEngineWaitsUntilEngineIsReady() = runTest(dispatcher) {
        engine.state.value = EngineInitState.Loading
        val vm = viewModel()
        vm.updateEngine()
        advanceUntilIdle()

        val state = vm.updateState.value as EngineUpdateState.Result
        assertTrue(state.message.contains("engine to finish starting"))
        assertEquals(0, engine.updateCalls)
    }

    @Test
    fun updateEngineAfterEngineFailurePointsAtRetry() = runTest(dispatcher) {
        engine.state.value = EngineInitState.Failed(
            MappedError(title = "Engine failed", detail = "Missing files"),
        )
        val vm = viewModel()
        vm.updateEngine()
        advanceUntilIdle()

        val state = vm.updateState.value as EngineUpdateState.Result
        assertEquals(ENGINE_FAILED_UPDATE_MESSAGE, state.message)
        assertEquals(0, engine.updateCalls)
    }

    @Test
    fun updateEngineWaitsWhileDownloadIsActive() = runTest(dispatcher) {
        val vm = viewModel()
        store.add(sampleJob("active", JobStatus.DOWNLOADING))
        vm.updateEngine()
        advanceUntilIdle()

        val state = vm.updateState.value as EngineUpdateState.Result
        assertTrue(state.message.contains("Wait for the current download"))
        assertEquals(0, engine.updateCalls)
    }

    @Test
    fun queueDownloadBlockedWhileEngineUpdating() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()
        vm.updateEngine()
        val result = vm.queueDownload()
        assertNull(result)
        assertTrue(vm.jobs.value.isEmpty())
        assertTrue(started.isEmpty())
        assertTrue(vm.preview.value != null)
        advanceUntilIdle()
    }

    @Test
    fun retryJobBlockedWhileEngineUpdating() = runTest(dispatcher) {
        val vm = viewModel()
        val failed = sampleJob("failed", JobStatus.FAILED)
        store.add(failed)
        vm.updateEngine()
        vm.retryJob("failed")
        assertEquals(listOf(failed), vm.jobs.value)
        assertTrue(started.isEmpty())
        advanceUntilIdle()
    }

    @Test
    fun retryJobRefusesWhenSpaceIsTight() = runTest(dispatcher) {
        val vm = viewModel()
        val failed = sampleJob("failed", JobStatus.FAILED).copy(estimatedBytes = 1_000_000_000L)
        store.add(failed)
        free = 1_100_000_000L
        val result = vm.retryJob("failed")
        assertEquals(QueueResult.NotEnoughSpace(2_300_000_000L, 1_100_000_000L), result)
        assertEquals(listOf(failed), vm.jobs.value)
        assertTrue(started.isEmpty())
    }

    @Test
    fun retryJobStartsWhenSpaceFits() = runTest(dispatcher) {
        val vm = viewModel()
        val failed = sampleJob("failed", JobStatus.FAILED).copy(estimatedBytes = 1_000_000_000L)
        store.add(failed)
        free = 5_000_000_000L
        val result = vm.retryJob("failed")
        assertEquals(QueueResult.Started, result)
        val job = vm.jobs.value.single()
        assertEquals(JobStatus.QUEUED, job.status)
        assertEquals(listOf(job.id), started)
    }

    @Test
    fun queueDownloadChecksSpaceOnCurrentDestination() = runTest(dispatcher) {
        var seen: DownloadDestination? = null
        val vm = MainViewModel(
            engine = engine,
            store = store,
            startDownload = { started += it },
            cancelDownload = { canceled += it },
            freeBytes = { d -> seen = d; free },
            destinations = destinations,
            now = { 1_000L },
        )
        vm.onTextReceived("https://youtu.be/abc")
        advanceUntilIdle()
        vm.selectDestination("content://tree/custom")
        vm.queueDownload()
        assertEquals(destinations.current(), seen)
        assertEquals("My clips", seen?.label)
    }

    @Test
    fun updateEngineReportsUpdatedVersion() = runTest(dispatcher) {
        val vm = viewModel()
        engine.updateResult = EngineUpdate(updated = true, version = "2026.12.20")
        vm.updateEngine()
        assertEquals(EngineUpdateState.Updating(), vm.updateState.value)
        advanceUntilIdle()

        val state = vm.updateState.value as EngineUpdateState.Result
        assertFalse(state.isError)
        assertEquals("Engine updated to 2026.12.20.", state.message)
        assertEquals("2026.12.20", vm.engineVersion.value)
    }

    @Test
    fun updateEngineReportsAlreadyUpToDate() = runTest(dispatcher) {
        val vm = viewModel()
        engine.updateResult = EngineUpdate(updated = false, version = "2026.12.12")
        vm.updateEngine()
        advanceUntilIdle()
        val state = vm.updateState.value as EngineUpdateState.Result
        assertFalse(state.isError)
        assertTrue(state.message.contains("already up to date"))
    }

    @Test
    fun updateEngineFailureSetsErrorResult() = runTest(dispatcher) {
        val vm = viewModel()
        engine.updateThrows = UserFacingException(
            MappedError("Couldn't update the engine", "Network unreachable"),
        )
        vm.updateEngine()
        advanceUntilIdle()
        val state = vm.updateState.value as EngineUpdateState.Result
        assertTrue(state.isError)
        assertTrue(state.message.contains("Couldn't update the engine"))
    }

    companion object {
        private fun sampleVideo(
            url: String,
            platform: Platform,
            estimatedBytes: Long? = 100_000_000L,
        ): FetchedVideo {
            val options = listOf(
                QualityOption("Best", null, QualityPlanner.SELECTOR_BEST, estimatedBytes),
                QualityOption("720p", 720, "720-selector", estimatedBytes),
            )
            val plan = QualityPlan(Orientation.LANDSCAPE, 1080, options)
            return FetchedVideo(
                url = url,
                title = "My video",
                uploader = "Me",
                durationSeconds = 134,
                platform = platform,
                plan = plan,
            )
        }

        private fun sampleJob(id: String, status: JobStatus): DownloadJob = DownloadJob(
            id = id,
            url = "https://youtu.be/$id",
            title = "Video $id",
            qualityLabel = "1080p",
            formatSelector = "selector",
            status = status,
            createdAt = 10L,
        )
    }
}
