package dev.herbert.ownclip

import android.app.Application
import android.content.Context
import dev.herbert.ownclip.data.JobStore
import dev.herbert.ownclip.data.isActive
import dev.herbert.ownclip.engine.VideoEngine
import dev.herbert.ownclip.engine.YtDlpEngine
import dev.herbert.ownclip.media.DownloadLocations
import dev.herbert.ownclip.media.VideoSaver
import dev.herbert.ownclip.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class OwnClipApp : Application() {
    lateinit var graph: AppGraph

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        graph = AppGraph(this)
        graph.start()
    }
}

class AppGraph(context: Context) {
    private val app = context.applicationContext

    val jobStore = JobStore(File(app.filesDir, "jobs.json"))
    val engine: VideoEngine = YtDlpEngine(app)
    val locations = DownloadLocations(app)
    val saver = VideoSaver(app, locations)

    fun start() {
        jobStore.load()
        val activeIds = jobStore.jobs.value.filter { it.status.isActive }.map { it.id }.toSet()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                engine.cleanupStaleDownloads(activeIds)
                engine.initialize()
            }
        }
    }
}
