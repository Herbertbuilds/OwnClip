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
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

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

    override suspend fun updateEngine(
        onProgress: (Int?) -> Unit,
    ): EngineUpdate = withContext(Dispatchers.IO) {
        ensureReady()
        try {
            val current = installedVersion()
            val latestTag = runCatching { fetchLatestTagWithRetry() }.getOrNull()
            if (latestTag != null && current != null && !EngineVersion.isNewerVersion(latestTag, current)) {
                return@withContext EngineUpdate(updated = false, version = readVersion())
            }
            val downloaded = downloadEngine(onProgress)
            val version = readEngineVersion(downloaded)
                ?: throw IOException("the downloaded file was not a yt-dlp release")
            if (current != null && !EngineVersion.isNewerVersion(version, current)) {
                downloaded.delete()
                return@withContext EngineUpdate(updated = false, version = readVersion())
            }
            installEngine(downloaded)
            cachedVersion = readVersion()
            EngineUpdate(updated = true, version = cachedVersion)
        } catch (e: Throwable) {
            android.util.Log.e("OwnClipEngine", "engine update failed", e)
            val message = when (e) {
                is IOException -> "The download didn't finish. Check your connection and try again."
                else -> e.message?.takeIf { it.isNotBlank() } ?: "Try again later."
            }
            throw UserFacingException(MappedError("Couldn't update the engine", message))
        }
    }

    override fun engineVersion(): String = cachedVersion

    private fun readVersion(): String {
        return installedVersion() ?: "Bundled"
    }

    private val installedEngineFile: File
        get() = File(
            File(File(app.noBackupFilesDir, "youtubedl-android"), "yt-dlp"),
            "yt-dlp",
        )

    private fun installedVersion(): String? {
        val file = installedEngineFile
        if (!file.exists()) return null
        return readEngineVersion(file)
    }

    /** Pulls the release tag out of the redirect from /releases/latest; avoids the rate-limited API. */
    private fun fetchLatestTagWithRetry(): String? {
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            try {
                val tag = fetchLatestTag()
                if (tag != null) return tag
            } catch (e: Throwable) {
                lastError = e
            }
            if (attempt < 2) Thread.sleep(1000L * (attempt + 1))
        }
        val err = lastError
        if (err != null) throw (err as? IOException ?: IOException(err))
        return null
    }

    private fun fetchLatestTag(): String? {
        var url = URL(LATEST_RELEASE_URL)
        repeat(8) {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                EngineVersion.tagFromLocation(location)?.let { return it }
                url = URL(url, location)
                return@repeat
            }
            conn.disconnect()
            return null
        }
        return null
    }

    /**
     * Downloads the latest yt-dlp zipapp, resuming across dropped connections. The
     * bundled library updater uses a 10 s read timeout and fails on slow networks.
     */
    private fun downloadEngine(onProgress: (Int?) -> Unit): File {
        val tmp = File(app.cacheDir, "yt-dlp-update.tmp")
        var lastError: Throwable? = null
        repeat(MAX_DOWNLOAD_ATTEMPTS) { attempt ->
            if (attempt > 0) {
                Thread.sleep(1500L * attempt)
            }
            try {
                val existing = if (tmp.exists()) tmp.length() else 0L
                val conn = openDownloadConnection(existing)
                try {
                    val code = conn.responseCode
                    if (code == 416) {
                        if (readEngineVersion(tmp) != null) return tmp
                        tmp.delete()
                        throw IOException("server rejected resume request")
                    }
                    if (code != HttpURLConnection.HTTP_OK && code != 206) {
                        throw IOException("HTTP $code")
                    }
                    val append = code == 206 && existing > 0
                    val start = if (append) existing else 0L
                    val contentLength = conn.contentLengthLong
                    val expectedTotal = if (contentLength > 0) start + contentLength else -1L
                    RandomAccessFile(tmp, "rw").use { raf ->
                        raf.setLength(start)
                        raf.seek(start)
                        conn.inputStream.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var total = start
                            var lastPercent = -1
                            var sentUnknown = false
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                raf.write(buffer, 0, read)
                                total += read
                                if (expectedTotal > 0) {
                                    val pct = ((total * 100) / expectedTotal).toInt().coerceIn(0, 100)
                                    if (pct != lastPercent) {
                                        lastPercent = pct
                                        onProgress(pct)
                                    }
                                } else if (!sentUnknown) {
                                    sentUnknown = true
                                    onProgress(null)
                                }
                            }
                        }
                    }
                    if (readEngineVersion(tmp) != null) return tmp
                    tmp.delete()
                    throw IOException("downloaded file was not a valid yt-dlp package")
                } finally {
                    conn.disconnect()
                }
            } catch (e: IOException) {
                lastError = e
                android.util.Log.w("OwnClipEngine", "engine download attempt ${attempt + 1} failed", e)
                if (attempt == MAX_DOWNLOAD_ATTEMPTS - 1) {
                    throw IOException(e.message ?: "network error", e)
                }
            }
        }
        throw IOException(lastError?.message ?: "network error", lastError)
    }

    private fun openDownloadConnection(existing: Long): HttpURLConnection {
        var url = URL(DOWNLOAD_URL)
        repeat(8) {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
                if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
            }
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IOException("HTTP $code without redirect target")
                url = URL(url, location)
                return@repeat
            }
            return conn
        }
        throw IOException("too many redirects")
    }

    private fun installEngine(downloaded: File) {
        val base = File(app.noBackupFilesDir, "youtubedl-android")
        val dir = File(base, "yt-dlp")
        val target = File(dir, "yt-dlp")
        base.mkdirs()
        val staging = File(base, "yt-dlp.staging")
        downloaded.copyTo(staging, overwrite = true)
        if (dir.exists() && !dir.deleteRecursively()) {
            staging.delete()
            throw IOException("couldn't replace the old engine")
        }
        dir.mkdirs()
        if (!staging.renameTo(target)) {
            staging.copyTo(target, overwrite = true)
            staging.delete()
        }
        downloaded.delete()
    }

    /** Reads the yt-dlp version from a zipapp; tolerates the shebang prefix. */
    private fun readEngineVersion(file: File): String? {
        if (!file.exists() || file.length() < 100_000) return null
        return try {
            FileInputStream(file).use { EngineVersion.readFromZipapp(it) }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val DOWNLOAD_URL =
            "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"
        private const val LATEST_RELEASE_URL =
            "https://github.com/yt-dlp/yt-dlp/releases/latest"
        private const val USER_AGENT = "OwnClip/1.1 (Android)"
        private const val CONNECT_TIMEOUT_MS = 25_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_DOWNLOAD_ATTEMPTS = 8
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
