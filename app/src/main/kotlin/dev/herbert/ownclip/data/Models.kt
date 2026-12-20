package dev.herbert.ownclip.data

enum class Platform { YOUTUBE, TIKTOK, INSTAGRAM, OTHER }

enum class Orientation { LANDSCAPE, PORTRAIT }

enum class JobStatus { QUEUED, DOWNLOADING, MERGING, SAVING, DONE, FAILED, CANCELED, INTERRUPTED }

data class FormatInfo(
    val width: Int,
    val height: Int,
    val vcodec: String?,
    val acodec: String?,
    val ext: String?,
    val formatNote: String?,
    val filesize: Long?,
    val filesizeApprox: Long?,
)

data class QualityOption(
    val label: String,
    val capShortSide: Int?,
    val formatSelector: String,
    val estimatedBytes: Long?,
)

data class QualityPlan(
    val orientation: Orientation,
    val sourceMaxShortSide: Int,
    val options: List<QualityOption>,
)

data class FetchedVideo(
    val url: String,
    val title: String,
    val uploader: String?,
    val durationSeconds: Int?,
    val platform: Platform,
    val plan: QualityPlan,
)

data class ProgressUpdate(
    val stage: String,
    val progress: Float,
    val etaSeconds: Long? = null,
    val merging: Boolean = false,
)

/** Newest-first order for DONE/CANCELED history; matches the Saved list. */
val historyOrder: Comparator<DownloadJob> =
    compareByDescending<DownloadJob> { it.finishedAt ?: it.createdAt }
        .thenByDescending { it.createdAt }
        .thenByDescending { it.id }

data class DownloadJob(
    val id: String,
    val url: String,
    val title: String,
    val qualityLabel: String,
    val formatSelector: String,
    val status: JobStatus,
    val uploader: String? = null,
    val durationSeconds: Int? = null,
    val platform: Platform = Platform.OTHER,
    val estimatedBytes: Long? = null,
    val progress: Float = 0f,
    val stage: String? = null,
    val etaSeconds: Long? = null,
    val fileName: String? = null,
    val contentUri: String? = null,
    val sizeBytes: Long? = null,
    val createdAt: Long = 0L,
    val finishedAt: Long? = null,
    val errorTitle: String? = null,
    val errorDetail: String? = null,
    val errorIsExtractor: Boolean = false,
)

sealed interface LinkParseResult {
    data class Valid(val url: String, val platform: Platform) : LinkParseResult
    data object NoLink : LinkParseResult
    data object NotHttps : LinkParseResult
}
