package dev.herbert.ownclip

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.herbert.ownclip.core.DownloadFiles
import dev.herbert.ownclip.core.ErrorMapper
import dev.herbert.ownclip.core.ShareLinkParser
import dev.herbert.ownclip.engine.UserFacingException
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import dev.herbert.ownclip.data.LinkParseResult
import dev.herbert.ownclip.data.Platform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Debug-only device gate: exercises engine init, info fetch, and a real
 * download of a short freely licensed clip, logging `SMOKE_OK` or `SMOKE_FAIL`
 * under tag `OwnClipSmoke`.
 */
class SmokeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as? OwnClipApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (app == null) {
                    Log.e(TAG, "SMOKE_FAIL App | application is not OwnClipApp")
                    return@launch
                }
                val engine = app.graph.engine
                engine.initialize()
                if (intent.getBooleanExtra("update", false)) {
                    val update = engine.updateEngine()
                    Log.i(TAG, "SMOKE_UPDATE updated=${update.updated} version=${update.version}")
                }
                val url = intent.getStringExtra("url")?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_URL
                val platform = (ShareLinkParser.parse(url) as? LinkParseResult.Valid)?.platform
                    ?: Platform.OTHER
                val video = engine.fetchInfo(url, platform, "smoke-info")
                val options = video.plan.options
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
                val file = engine.download(job) { }
                Log.i(
                    TAG,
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
                Log.e(TAG, "SMOKE_FAIL ${mapped.title} | ${mapped.detail}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "OwnClipSmoke"
        private const val DEFAULT_URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
    }
}
