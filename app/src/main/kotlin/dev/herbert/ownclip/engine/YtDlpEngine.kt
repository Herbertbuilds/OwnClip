package dev.herbert.ownclip.engine

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.herbert.ownclip.core.DownloadFiles
import dev.herbert.ownclip.core.ErrorMapper
import dev.herbert.ownclip.core.MappedError
import dev.herbert.ownclip.core.ProgressTracker
import dev.herbert.ownclip.core.QualityPlanner
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.FetchedVideo
import dev.herbert.ownclip.data.FormatInfo
import dev.herbert.ownclip.data.Platform
import dev.herbert.ownclip.data.ProgressUpdate
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * [VideoEngine] backed by the embedded yt-dlp + ffmpeg binaries from
 * youtubedl-android. Every call that talks to the engine runs on Dispatchers.IO.
 */
class YtDlpEngine(context: Context) : VideoEngine {

    private val app: Context = context.applicationContext
    private val _initState = MutableStateFlow<EngineInitState>(EngineInitState.Loading)
    override val initState: StateFlow<EngineInitState> = _initState

    private val initMutex = Mutex()
    @Volatile
    private var initialized = false

    @Volatile
    private var cachedVersion: String = "Bundled"

    override suspend fun initialize() {
        initMutex.withLock {
            if (initialized) return
            withContext(Dispatchers.IO) {
                try {
                    FFmpeg.getInstance().init(app)
                    YoutubeDL.getInstance().init(app)
                    cachedVersion = readVersion()
                    initialized = true
                    _initState.value = EngineInitState.Ready
                } catch (e: Throwable) {
                    val described = describeCauseChain(e)
                    android.util.Log.e("OwnClipEngine", "engine init failed: $described", e)
                    val mapped = ErrorMapper.map(described)
                    _initState.value = EngineInitState.Failed(mapped)
                    throw UserFacingException(mapped)
                }
            }
        }
    }

    private suspend fun ensureReady() {
        if (initialized) return
        initialize()
    }

    /** Flattens a throwable's cause chain into one line per hop for error copy. */
    private fun describeCauseChain(e: Throwable): String {
        val parts = mutableListOf<String>()
        var current: Throwable? = e
        var depth = 0
        while (current != null && depth < 6) {
            val frame = current.stackTrace.firstOrNull()
            parts += buildString {
                append(current.javaClass.name)
                current.message?.let { append(": ").append(it) }
                frame?.let {
                    append(" @ ").append(it.className).append(".").append(it.methodName)
                }
            }
            current = current.cause
            depth++
        }
        return parts.joinToString("\n")
    }

    override suspend fun fetchInfo(
        url: String,
        platform: Platform,
        processId: String,
    ): FetchedVideo = withContext(Dispatchers.IO) {
        ensureReady()
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--ignore-config")
            addOption("--socket-timeout", 20)
        }
        val response = try {
            YoutubeDL.getInstance().execute(request, processId, callback = null)
        } catch (e: YoutubeDL.CanceledException) {
            throw FetchCanceledException()
        } catch (e: InterruptedException) {
            throw FetchCanceledException()
        } catch (e: YoutubeDLException) {
            throw UserFacingException(ErrorMapper.map(e.message))
        }

        val root = try {
            JSONObject(response.out.trim())
        } catch (e: Exception) {
            null
        } ?: throw UserFacingException(
            MappedError("Download failed", "yt-dlp returned no readable information."),
        )

        var node: JSONObject = root
        val entries = node.optJSONArray("entries")
        if (entries != null) {
            val itemEntries = (0 until entries.length()).mapNotNull { entries.optJSONObject(it) }
            if (itemEntries.size > 1) {
                throw UserFacingException(
                    ErrorMapper.map("Only single-video links are supported."),
                )
            }
            val single = itemEntries.firstOrNull()
                ?: throw UserFacingException(
                    MappedError("Download failed", "This link contained no video."),
                )
            node = single
        } else if (node.optString("_type", "") == "playlist") {
            throw UserFacingException(ErrorMapper.map("Only single-video links are supported."))
        }

        val liveStatus = node.optString("live_status", "")
        if (node.optBoolean("is_live", false) ||
            liveStatus == "is_live" ||
            liveStatus == "is_upcoming"
        ) {
            throw UserFacingException(ErrorMapper.map("live stream"))
        }

        val formats = mutableListOf<FormatInfo>()
        val formatsNode = node.optJSONArray("formats")
        if (formatsNode != null) {
            for (i in 0 until formatsNode.length()) {
                val f = formatsNode.optJSONObject(i) ?: continue
                formats += FormatInfo(
                    width = f.optInt("width", 0),
                    height = f.optInt("height", 0),
                    vcodec = f.textOrNull("vcodec"),
                    acodec = f.textOrNull("acodec"),
                    ext = f.textOrNull("ext"),
                    formatNote = f.textOrNull("format_note") ?: f.textOrNull("format"),
                    filesize = f.longOrNull("filesize"),
                    filesizeApprox = f.longOrNull("filesize_approx"),
                )
            }
        }

        val title = node.textOrNull("title")
            ?: node.textOrNull("id")
            ?: "Untitled video"
        val uploader = node.textOrNull("uploader")
            ?: node.textOrNull("channel")
            ?: node.textOrNull("uploader_id")
        val duration = if (node.has("duration") && !node.isNull("duration") &&
            node.optDouble("duration", 0.0) > 0
        ) {
            node.optInt("duration")
        } else {
            null
        }

        FetchedVideo(
            url = url,
            title = title,
            uploader = uploader,
            durationSeconds = duration,
            platform = platform,
            plan = QualityPlanner.plan(formats),
        )
    }

    override suspend fun download(
        job: DownloadJob,
        onProgress: (ProgressUpdate) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        ensureReady()
        val dir = File(File(app.cacheDir, "downloads"), job.id)
        dir.mkdirs()
        val request = YoutubeDLRequest(job.url).apply {
            addOption("-f", job.formatSelector)
            addOption("-o", DownloadFiles.outputTemplate(dir))
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--newline")
            addOption("--no-mtime")
            addOption("--merge-output-format", "mp4")
            addOption("--socket-timeout", 20)
            addOption("--retries", 3)
        }
        val tracker = ProgressTracker(twoStream = job.formatSelector.contains("+"))
        try {
            YoutubeDL.getInstance().execute(request, job.id) { percent, eta, line ->
                tracker.onLine(percent, eta, line)?.let(onProgress)
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw DownloadCanceledException()
        } catch (e: InterruptedException) {
            throw DownloadCanceledException()
        } catch (e: YoutubeDLException) {
            throw UserFacingException(ErrorMapper.map(e.message))
        }
        DownloadFiles.findOutputFile(dir) ?: throw UserFacingException(
            MappedError("Download failed", "yt-dlp finished but produced no MP4 file."),
        )
    }

    override fun cancel(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    override suspend fun updateEngine(): EngineUpdate = withContext(Dispatchers.IO) {
        ensureReady()
        try {
            val status = YoutubeDL.getInstance()
                .updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            cachedVersion = readVersion()
            EngineUpdate(
                updated = status == YoutubeDL.UpdateStatus.DONE,
                version = cachedVersion,
            )
        } catch (e: YoutubeDLException) {
            val mapped = ErrorMapper.map(e.message)
            throw UserFacingException(MappedError("Couldn't update the engine", mapped.detail))
        }
    }

    override fun engineVersion(): String = cachedVersion

    private fun readVersion(): String {
        return try {
            YoutubeDL.getInstance().versionName(app)?.takeIf { it.isNotBlank() }
                ?: YoutubeDL.getInstance().version(app)?.takeIf { it.isNotBlank() }
                ?: "Bundled"
        } catch (_: Throwable) {
            "Bundled"
        }
    }

    override fun cleanupStaleDownloads(activeJobIds: Set<String>) {
        DownloadFiles.cleanupOrphans(File(app.cacheDir, "downloads"), activeJobIds)
    }

    private fun JSONObject.textOrNull(field: String): String? {
        if (!has(field) || isNull(field)) return null
        return optString(field, "").takeIf { it.isNotBlank() }
    }

    private fun JSONObject.longOrNull(field: String): Long? {
        if (!has(field) || isNull(field)) return null
        val value = optLong(field, 0L)
        return value.takeIf { it > 0 }
    }
}
