package dev.herbert.ownclip

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import dev.herbert.ownclip.core.DownloadFiles
import dev.herbert.ownclip.core.ErrorMapper
import dev.herbert.ownclip.core.ShareLinkParser
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.LinkParseResult
import dev.herbert.ownclip.data.Platform
import dev.herbert.ownclip.engine.UserFacingException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Debug-only device gate: exercises engine init, info fetch, and a real
 * download of a short freely licensed clip. Writes SMOKE_* lines to logcat
 * (tag `OwnClipSmoke`) and to filesDir/smoke.log so results survive log
 * rotation. Runs in an app-level coroutine, not tied to this activity.
 */
class SmokeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as? OwnClipApp
        val engine = app?.graph?.engine
        val logFile = File(filesDir, "smoke.log")
        val update = intent.getBooleanExtra("update", false)
        val url = intent.getStringExtra("url")?.takeIf { it.isNotBlank() } ?: DEFAULT_URL

        fun log(line: String) {
            Log.i(TAG, line)
            runCatching {
                val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                logFile.appendText("$stamp $line\n")
            }
        }

        log("SMOKE_START url=$url update=$update")
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (engine == null) {
                    log("SMOKE_FAIL App | application is not OwnClipApp")
                    return@launch
                }
                log("SMOKE_BUNDLED_VERSION ${runCatching { engine.engineVersion() }.getOrDefault("?")}")
                engine.initialize()
                log("SMOKE_INIT_OK")
                if (update) {
                    log("SMOKE_UPDATE_START")
                    val result = engine.updateEngine()
                    log("SMOKE_UPDATE updated=${result.updated} version=${result.version}")
                }
                val platform = (ShareLinkParser.parse(url) as? LinkParseResult.Valid)?.platform
                    ?: Platform.OTHER
                log("SMOKE_FETCH_START")
                val video = engine.fetchInfo(url, platform, "smoke-info")
                val options = video.plan.options
                log(
                    "SMOKE_FETCH_OK title=${video.title} qualities=${options.joinToString(",") { it.label }} " +
                        "orientation=${video.plan.orientation} sourceMax=${video.plan.sourceMaxShortSide} " +
                        "duration=${video.durationSeconds} uploader=${video.uploader}",
                )
                val chosen = options.firstOrNull { it.label == "480p" } ?: options.last()
                val job = DownloadJob(
                    id = "smoke-dl",
                    url = url,
                    title = video.title,
                    qualityLabel = chosen.label,
                    formatSelector = chosen.formatSelector,
                    status = JobStatus.QUEUED,
                    platform = platform,
                    createdAt = System.currentTimeMillis(),
                )
                log("SMOKE_DOWNLOAD_START quality=${chosen.label} selector=${chosen.formatSelector}")
                var lastLogged = -1
                val file = engine.download(job) { p ->
                    val bucket = (p.progress / 10).toInt()
                    if (bucket != lastLogged || p.stage != "video") {
                        lastLogged = bucket
                        log("SMOKE_PROGRESS stage=${p.stage} progress=${p.progress} eta=${p.etaSeconds}")
                    }
                }
                log(
                    "SMOKE_OK title=${video.title} qualities=${options.joinToString(",") { it.label }} " +
                        "file=${file.name} bytes=${file.length()}",
                )
                DownloadFiles.deleteRecursively(file.parentFile!!)
            } catch (e: Throwable) {
                val mapped = if (e is UserFacingException) {
                    e.mapped
                } else {
                    ErrorMapper.map(e.message ?: e.toString())
                }
                log("SMOKE_FAIL ${mapped.title} | ${mapped.detail}")
            } finally {
                withContext(Dispatchers.Main) { runCatching { finish() } }
            }
        }
    }

    companion object {
        private const val TAG = "OwnClipSmoke"
        private const val DEFAULT_URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
    }
}
