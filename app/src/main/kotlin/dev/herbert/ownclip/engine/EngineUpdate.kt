package dev.herbert.ownclip.engine

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

internal data class ReleaseAsset(val tag: String, val name: String, val url: String)

internal class ReleaseResponse(
    val code: Int,
    val contentLength: Long?,
    val contentRange: String?,
    val etag: String?,
    val body: InputStream,
)

internal interface ReleaseFetcher {
    suspend fun get(url: String, start: Long, ifRange: String?): ReleaseResponse
}

internal data class ContentRange(val start: Long, val end: Long, val total: Long?)

internal object EngineUpdateHelpers {
    const val ASSET_NAME = "yt-dlp"
    const val SUMS_NAME = "SHA2-256SUMS"
    private const val RELEASE_BASE = "https://github.com/yt-dlp/yt-dlp/releases/download"
    private val SUMS_LINE = Regex("""^([0-9a-fA-F]{64})\s+\*?(.+)$""")

    fun releaseAsset(tag: String, name: String): ReleaseAsset =
        ReleaseAsset(tag, name, "$RELEASE_BASE/$tag/$name")

    fun sha256For(sumsText: String, asset: String): String? =
        sumsText.lineSequence().firstNotNullOfOrNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@firstNotNullOfOrNull null
            val match = SUMS_LINE.find(trimmed) ?: return@firstNotNullOfOrNull null
            val name = match.groupValues[2].trim().removePrefix("./")
            if (name == asset) match.groupValues[1].lowercase() else null
        }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun parseContentRange(header: String?): ContentRange? {
        val match = Regex("""^bytes (\d+)-(\d+)/(\d+|\*)$""").matchEntire(header ?: return null)
            ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        if (end < start) return null
        val total = match.groupValues[3].toLongOrNull()
        if (total != null && end >= total) return null
        return ContentRange(start = start, end = end, total = total)
    }
}

/**
 * Runs one engine update under [mutex]. The second concurrent caller waits,
 * then sees the freshly installed version and skips the download.
 */
internal suspend fun runEngineUpdate(
    mutex: Mutex,
    currentVersion: () -> String?,
    readVersion: () -> String,
    latestTag: suspend () -> String?,
    fetchSums: suspend (String) -> String,
    download: suspend (ReleaseAsset, String, (Int?) -> Unit) -> File,
    readAssetVersion: (File) -> String?,
    install: (File) -> Unit,
    deleteAsset: (File) -> Unit,
    onProgress: (Int?) -> Unit,
): EngineUpdate = mutex.withLock {
    currentCoroutineContext().ensureActive()
    val current = currentVersion()
    val tag = latestTag() ?: throw IOException("couldn't find the latest yt-dlp release")
    if (current != null && !EngineVersion.isNewerVersion(tag, current)) {
        return@withLock EngineUpdate(updated = false, version = readVersion())
    }
    val sumsUrl = EngineUpdate.releaseAsset(tag, EngineUpdate.SUMS_NAME).url
    val sumsText = fetchSums(sumsUrl)
    val expectedSha = EngineUpdate.sha256For(sumsText, EngineUpdate.ASSET_NAME)
        ?: throw IOException("the release didn't include a yt-dlp checksum")
    val asset = EngineUpdate.releaseAsset(tag, EngineUpdate.ASSET_NAME)
    val downloaded = download(asset, expectedSha, onProgress)
    currentCoroutineContext().ensureActive()
    val version = readAssetVersion(downloaded)
        ?: throw IOException("the downloaded file was not a yt-dlp release")
    if (current != null && !EngineVersion.isNewerVersion(version, current)) {
        deleteAsset(downloaded)
        return@withLock EngineUpdate(updated = false, version = readVersion())
    }
    currentCoroutineContext().ensureActive()
    install(downloaded)
    EngineUpdate(updated = true, version = readVersion())
}

/**
 * Downloads a pinned release asset into [temp] with Range/If-Range resume,
 * a sibling [metaFile] holding `{tag, etag, totalBytes}` and SHA-256 check.
 */
internal class EngineUpdateDownloader(
    private val temp: File,
    private val metaFile: File,
    private val asset: ReleaseAsset,
    private val expectedSha256: String,
) {
    private data class Meta(val tag: String, val etag: String?, val totalBytes: Long?)

    fun prepare() {
        val meta = readMeta()
        if (temp.exists() && meta?.tag != asset.tag) {
            temp.delete()
            metaFile.delete()
        }
    }

    suspend fun download(fetcher: ReleaseFetcher, onProgress: (Int?) -> Unit): File {
        prepare()
        var restarted = false
        while (true) {
            currentCoroutineContext().ensureActive()
            val meta = readMeta()?.takeIf { it.tag == asset.tag }
            if (temp.exists() && meta == null) temp.delete()
            val start = if (temp.exists()) temp.length() else 0L
            val response = fetcher.get(asset.url, start, meta?.etag)
            try {
                val code = response.code
                if (code == 416) {
                    temp.delete()
                    metaFile.delete()
                    if (!restarted) {
                        restarted = true
                        continue
                    }
                    throw IOException("server rejected resume request")
                }
                if (code != 200 && code != 206) throw IOException("HTTP $code")
                var writeStart = 0L
                var total: Long? = null
                if (code == 206) {
                    val range = EngineUpdate.parseContentRange(response.contentRange)
                    val wrong = start == 0L || range == null || range.start != start ||
                        (range.total != null && range.end != range.total - 1) ||
                        (response.contentLength != null &&
                            range.end - range.start + 1 != response.contentLength) ||
                        (meta?.totalBytes != null && range.total != null &&
                            meta.totalBytes != range.total) ||
                        (meta?.etag != null && response.etag != null &&
                            response.etag != meta.etag)
                    if (wrong) {
                        temp.delete()
                        metaFile.delete()
                        if (!restarted) {
                            restarted = true
                            continue
                        }
                        throw IOException("server sent an unexpected range")
                    }
                    writeStart = start
                    total = range.total ?: meta?.totalBytes
                        ?: response.contentLength?.let { start + it }
                } else {
                    temp.delete()
                    total = response.contentLength?.takeIf { it > 0 }
                }
                writeMeta(Meta(asset.tag, response.etag ?: meta?.etag, total))
                var written = writeStart
                var lastPercent = -1
                var sentUnknown = false
                response.body.use { input ->
                    RandomAccessFile(temp, "rw").use { raf ->
                        raf.setLength(writeStart)
                        raf.seek(writeStart)
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            raf.write(buffer, 0, read)
                            written += read
                            if (total != null && total > 0) {
                                val pct = ((written * 100) / total).toInt().coerceIn(0, 100)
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
                if (total != null && written != total) {
                    temp.delete()
                    metaFile.delete()
                    throw IOException("download ended early")
                }
                if (EngineUpdate.sha256(temp) != expectedSha256) {
                    temp.delete()
                    metaFile.delete()
                    throw IOException("downloaded file failed its checksum")
                }
                return temp
            } finally {
                runCatching { response.body.close() }
            }
        }
    }

    private fun readMeta(): Meta? {
        if (!metaFile.exists()) return null
        return runCatching {
            val obj = JSONObject(metaFile.readText())
            Meta(
                tag = obj.getString("tag"),
                etag = obj.optString("etag", "").takeIf { it.isNotBlank() },
                totalBytes = if (obj.has("totalBytes") && !obj.isNull("totalBytes")) {
                    obj.optLong("totalBytes").takeIf { it >= 0 }
                } else {
                    null
                },
            )
        }.getOrNull()
    }

    private fun writeMeta(meta: Meta) {
        metaFile.parentFile?.mkdirs()
        val obj = JSONObject().apply {
            put("tag", meta.tag)
            put("etag", meta.etag ?: JSONObject.NULL)
            put("totalBytes", meta.totalBytes ?: JSONObject.NULL)
        }
        metaFile.writeText(obj.toString())
    }
}
