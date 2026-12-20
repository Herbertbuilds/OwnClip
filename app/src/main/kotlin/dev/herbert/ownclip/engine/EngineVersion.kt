package dev.herbert.ownclip.engine

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Summary of a validated yt-dlp zipapp. */
internal data class ZipappInfo(val version: String, val entryCount: Int)

/** Pure helpers for reading and comparing yt-dlp release zipapps. */
internal object EngineVersion {

    private const val PREFIX_SCAN_BYTES = 512
    private const val MIN_ENTRIES = 100
    private val VERSION_REGEX = Regex("""__version__\s*=\s*['"]([^'"]+)['"]""")
    private val TAG_IN_LOCATION = Regex("""/releases/tag/([^/?#]+)""")

    /**
     * Opens a zipapp, reads its version and counts entries. A real yt-dlp
     * zipapp has `__main__.py`, `yt_dlp/YoutubeDL.py` and 100+ entries.
     */
    fun inspect(input: InputStream): ZipappInfo? {
        return try {
            val buffered = BufferedInputStream(input)
            buffered.mark(PREFIX_SCAN_BYTES)
            val head = ByteArray(PREFIX_SCAN_BYTES)
            var read = 0
            while (read < head.size) {
                val n = buffered.read(head, read, head.size - read)
                if (n < 0) break
                read += n
            }
            buffered.reset()
            var start = -1
            for (i in 0..read - 4) {
                if (head[i] == 0x50.toByte() && head[i + 1] == 0x4b.toByte() &&
                    head[i + 2] == 0x03.toByte() && head[i + 3] == 0x04.toByte()
                ) {
                    start = i
                    break
                }
            }
            if (start < 0) return null
            var remaining = start.toLong()
            while (remaining > 0) {
                val skipped = buffered.skip(remaining)
                if (skipped <= 0) {
                    if (buffered.read() < 0) return null
                    remaining -= 1
                } else {
                    remaining -= skipped
                }
            }
            ZipInputStream(buffered).use { zip ->
                var version: String? = null
                var count = 0
                var hasMain = false
                var hasYoutubeDl = false
                var entry = zip.nextEntry
                while (entry != null) {
                    count++
                    when (entry.name) {
                        "__main__.py" -> hasMain = true
                        "yt_dlp/YoutubeDL.py" -> hasYoutubeDl = true
                        "yt_dlp/version.py" -> {
                            val text = zip.readBytes().toString(Charsets.UTF_8)
                            version = VERSION_REGEX.find(text)?.groupValues?.get(1)
                        }
                    }
                    entry = zip.nextEntry
                }
                if (version == null || count < MIN_ENTRIES || !hasMain || !hasYoutubeDl) {
                    null
                } else {
                    ZipappInfo(version, count)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun readFromZipapp(input: InputStream): String? = inspect(input)?.version

    fun isNewerVersion(candidate: String, current: String): Boolean {
        val a = versionNumbers(candidate)
        val b = versionNumbers(current)
        if (a.isEmpty() || b.isEmpty()) return candidate != current
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun tagFromLocation(location: String?): String? =
        location?.let { TAG_IN_LOCATION.find(it)?.groupValues?.get(1) }

    private fun versionNumbers(version: String): List<Long> =
        Regex("""\d+""").findAll(version).map { it.value.toLongOrNull() ?: 0L }.toList()
}
