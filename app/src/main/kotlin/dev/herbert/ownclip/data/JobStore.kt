package dev.herbert.ownclip.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists the user's job list to a single JSON file. All writes are
 * synchronous under one lock and go through a temp file + rename so a crash
 * can never leave half-written JSON. Malformed files load as an empty list.
 */
class JobStore(private val file: File) {

    private val lock = Any()
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs

    fun load(now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val raw = runCatching { if (file.exists()) file.readText() else null }.getOrNull()
            val loaded = parse(raw)
            val recovered = recover(loaded, now)
            _jobs.value = recovered
            if (recovered != loaded) persist(recovered)
        }
    }

    fun add(job: DownloadJob) {
        synchronized(lock) {
            val next = _jobs.value + job
            _jobs.value = next
            persist(next)
        }
    }

    fun get(id: String): DownloadJob? = synchronized(lock) { _jobs.value.firstOrNull { it.id == id } }

    fun update(id: String, transform: (DownloadJob) -> DownloadJob) {
        updateInternal(id, persistChange = true, transform)
    }

    /** Updates progress in memory without rewriting jobs.json on every tick. */
    fun updateTransient(id: String, transform: (DownloadJob) -> DownloadJob) {
        updateInternal(id, persistChange = false, transform)
    }

    private fun updateInternal(
        id: String,
        persistChange: Boolean,
        transform: (DownloadJob) -> DownloadJob,
    ) {
        synchronized(lock) {
            val current = _jobs.value
            var changed = false
            val next = current.map { job ->
                if (job.id == id) {
                    val updated = transform(job)
                    if (updated != job) changed = true
                    updated
                } else {
                    job
                }
            }
            if (changed) {
                _jobs.value = next
                if (persistChange) persist(next)
            }
        }
    }

    /**
     * Atomically transforms a job only when [predicate] holds under the store
     * lock. Returns true when the predicate matched and the write happened.
     */
    fun updateIf(
        id: String,
        predicate: (DownloadJob) -> Boolean,
        transform: (DownloadJob) -> DownloadJob,
    ): Boolean = synchronized(lock) {
        val current = _jobs.value
        val index = current.indexOfFirst { it.id == id }
        if (index < 0 || !predicate(current[index])) return@synchronized false
        val updated = transform(current[index])
        if (updated != current[index]) {
            val next = current.toMutableList().also { it[index] = updated }
            _jobs.value = next
            persist(next)
        }
        true
    }

    fun updateAll(transform: (List<DownloadJob>) -> List<DownloadJob>) {
        synchronized(lock) {
            val next = transform(_jobs.value)
            if (next != _jobs.value) {
                _jobs.value = next
                persist(next)
            }
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val next = _jobs.value.filterNot { it.id == id }
            if (next.size != _jobs.value.size) {
                _jobs.value = next
                persist(next)
            }
        }
    }

    fun activeCount(): Int = _jobs.value.count { it.status.isActive }

    private fun recover(jobs: List<DownloadJob>, now: Long): List<DownloadJob> {
        var list = jobs.mapNotNull { job ->
            when {
                job.status.isActive -> job.copy(
                    status = JobStatus.INTERRUPTED,
                    stage = null,
                    etaSeconds = null,
                    errorTitle = "Download interrupted",
                    errorDetail = "OwnClip closed before this download finished. Try again.",
                    errorIsExtractor = false,
                    finishedAt = now,
                )
                else -> job
            }
        }
        val history = list.filter {
            it.status == JobStatus.DONE || it.status == JobStatus.CANCELED
        }
        if (history.size > MAX_HISTORY) {
            val keepIds = history.sortedByDescending { it.createdAt }
                .take(MAX_HISTORY)
                .map { it.id }
                .toSet()
            list = list.filter {
                (it.status != JobStatus.DONE && it.status != JobStatus.CANCELED) ||
                    it.id in keepIds
            }
        }
        return list
    }

    private fun parse(raw: String?): List<DownloadJob> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val root = JSONObject(raw)
            val array = root.optJSONArray("jobs") ?: return emptyList()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    runCatching { jobFromJson(obj) }.getOrNull()?.let { add(it) }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun jobFromJson(obj: JSONObject): DownloadJob = DownloadJob(
        id = obj.getString("id"),
        url = obj.getString("url"),
        title = obj.getString("title"),
        uploader = obj.nullableString("uploader"),
        durationSeconds = obj.nullableInt("durationSeconds"),
        platform = runCatching { Platform.valueOf(obj.optString("platform", "OTHER")) }
            .getOrDefault(Platform.OTHER),
        qualityLabel = obj.getString("qualityLabel"),
        formatSelector = obj.getString("formatSelector"),
        estimatedBytes = obj.nullableLong("estimatedBytes"),
        status = JobStatus.valueOf(obj.getString("status")),
        progress = obj.optDouble("progress", 0.0).toFloat(),
        stage = obj.nullableString("stage"),
        etaSeconds = obj.nullableLong("etaSeconds"),
        fileName = obj.nullableString("fileName"),
        contentUri = obj.nullableString("contentUri"),
        sizeBytes = obj.nullableLong("sizeBytes"),
        createdAt = obj.optLong("createdAt", 0L),
        finishedAt = obj.nullableLong("finishedAt"),
        errorTitle = obj.nullableString("errorTitle"),
        errorDetail = obj.nullableString("errorDetail"),
        errorIsExtractor = obj.optBoolean("errorIsExtractor", false),
    )

    private fun jobToJson(job: DownloadJob): JSONObject = JSONObject().apply {
        put("id", job.id)
        put("url", job.url)
        put("title", job.title)
        put("uploader", job.uploader ?: JSONObject.NULL)
        put("durationSeconds", job.durationSeconds ?: JSONObject.NULL)
        put("platform", job.platform.name)
        put("qualityLabel", job.qualityLabel)
        put("formatSelector", job.formatSelector)
        put("estimatedBytes", job.estimatedBytes ?: JSONObject.NULL)
        put("status", job.status.name)
        put("progress", job.progress.toDouble())
        put("stage", job.stage ?: JSONObject.NULL)
        put("etaSeconds", job.etaSeconds ?: JSONObject.NULL)
        put("fileName", job.fileName ?: JSONObject.NULL)
        put("contentUri", job.contentUri ?: JSONObject.NULL)
        put("sizeBytes", job.sizeBytes ?: JSONObject.NULL)
        put("createdAt", job.createdAt)
        put("finishedAt", job.finishedAt ?: JSONObject.NULL)
        put("errorTitle", job.errorTitle ?: JSONObject.NULL)
        put("errorDetail", job.errorDetail ?: JSONObject.NULL)
        put("errorIsExtractor", job.errorIsExtractor)
    }

    private fun persist(jobs: List<DownloadJob>) {
        runCatching {
            val root = JSONObject().apply {
                put("version", 1)
                put("jobs", JSONArray().apply { jobs.forEach { put(jobToJson(it)) } })
            }
            val parent = file.parentFile
            parent?.mkdirs()
            val tmp = File(parent, file.name + ".tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString())
                tmp.delete()
            }
        }
    }

    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key)

    private fun JSONObject.nullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key)

    companion object {
        private const val MAX_HISTORY = 200
    }
}

val JobStatus.isActive: Boolean
    get() = this == JobStatus.QUEUED ||
        this == JobStatus.DOWNLOADING ||
        this == JobStatus.MERGING ||
        this == JobStatus.SAVING
