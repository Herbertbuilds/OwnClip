package dev.herbert.ownclip.engine

import dev.herbert.ownclip.core.MappedError
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.FetchedVideo
import dev.herbert.ownclip.data.Platform
import dev.herbert.ownclip.data.ProgressUpdate
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface EngineInitState {
    data object Loading : EngineInitState
    data object Ready : EngineInitState
    data class Failed(val error: MappedError) : EngineInitState
}

class UserFacingException(val mapped: MappedError) : Exception(mapped.title)

class FetchCanceledException : Exception()

class DownloadCanceledException : Exception()

data class EngineUpdate(val updated: Boolean, val version: String) {
    companion object {
        internal const val ASSET_NAME = "yt-dlp"
        internal const val SUMS_NAME = "SHA2-256SUMS"

        internal fun releaseAsset(tag: String, name: String): ReleaseAsset =
            EngineUpdateHelpers.releaseAsset(tag, name)

        internal fun sha256For(sumsText: String, asset: String): String? =
            EngineUpdateHelpers.sha256For(sumsText, asset)

        internal fun sha256(file: File): String = EngineUpdateHelpers.sha256(file)

        internal fun parseContentRange(header: String?): Pair<Long, Long?>? =
            EngineUpdateHelpers.parseContentRange(header)
    }
}

interface VideoEngine {
    val initState: StateFlow<EngineInitState>

    suspend fun initialize()

    suspend fun fetchInfo(url: String, platform: Platform, processId: String): FetchedVideo

    suspend fun download(job: DownloadJob, onProgress: (ProgressUpdate) -> Unit): File

    fun cancel(processId: String)

    suspend fun updateEngine(onProgress: (Int?) -> Unit = {}): EngineUpdate

    fun engineVersion(): String

    fun cleanupStaleDownloads(activeJobIds: Set<String>)
}
