package dev.herbert.ownclip.engine

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EngineUpdateTest {

    @get:Rule
    val temp = TemporaryFolder()

    private data class Request(val url: String, val start: Long, val ifRange: String?)

    private class FakeFetcher(vararg responses: ReleaseResponse) : ReleaseFetcher {
        private val queue = ArrayDeque(responses.toList())
        val requests = mutableListOf<Request>()
        override suspend fun get(url: String, start: Long, ifRange: String?): ReleaseResponse {
            requests += Request(url, start, ifRange)
            return queue.removeFirst()
        }
    }

    private fun response(
        code: Int,
        body: ByteArray,
        contentLength: Long? = body.size.toLong(),
        contentRange: String? = null,
        etag: String? = null,
    ) = ReleaseResponse(code, contentLength, contentRange, etag, ByteArrayInputStream(body))

    @Test
    fun sha256ForPicksRightLineAndIgnoresOthers() {
        val sums = """
            # comment
            ${"a".repeat(64)}  yt-dlp.exe
            ${"b".repeat(64)}  yt-dlp
            ${"c".repeat(64)} *other.tar.gz
        """.trimIndent()
        assertEquals("b".repeat(64), EngineUpdate.sha256For(sums, "yt-dlp"))
        assertEquals("a".repeat(64), EngineUpdate.sha256For(sums, "yt-dlp.exe"))
        assertNull(EngineUpdate.sha256For(sums, "missing"))
        assertNull(EngineUpdate.sha256For("garbage", "yt-dlp"))
    }

    @Test
    fun sha256MatchesKnownFixture() {
        val file = File(temp.root, "abc.txt")
        file.writeBytes("abc".toByteArray())
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            EngineUpdate.sha256(file),
        )
    }

    @Test
    fun inspectRejectsVersionOnlyZipapp() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("__main__.py"))
            zip.write("hi".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("yt_dlp/version.py"))
            zip.write("__version__ = '2026.12.12'".toByteArray())
            zip.closeEntry()
        }
        val bytes = "#!/usr/bin/env python3\n".toByteArray() + out.toByteArray()
        assertNull(EngineVersion.inspect(ByteArrayInputStream(bytes)))
    }

    @Test
    fun inspectAcceptsFullZipappFixture() {
        val bytes = fullZipapp("2026.12.12")
        val info = EngineVersion.inspect(ByteArrayInputStream(bytes))
        assertEquals("2026.12.12", info?.version)
        assertTrue((info?.entryCount ?: 0) >= 100)
    }

    private fun fullZipapp(version: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("__main__.py"))
            zip.write("import yt_dlp\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("yt_dlp/YoutubeDL.py"))
            zip.write("# yt-dlp\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("yt_dlp/version.py"))
            zip.write("__version__ = '$version'\n".toByteArray())
            zip.closeEntry()
            for (i in 0 until 100) {
                zip.putNextEntry(ZipEntry("yt_dlp/mod_$i.py"))
                zip.write("\n".toByteArray())
                zip.closeEntry()
            }
        }
        return "#!/usr/bin/env python3\n".toByteArray() + out.toByteArray()
    }

    private fun asset() = EngineUpdate.releaseAsset("2026.12.12", EngineUpdate.ASSET_NAME)

    private fun downloader(root: File, expectedSha: String): Pair<EngineUpdateDownloader, File> {
        val dir = File(root, "engine-update/2026.12.12").apply { mkdirs() }
        val part = File(dir, "yt-dlp.part")
        val meta = File(dir, "yt-dlp.meta")
        return EngineUpdateDownloader(part, meta, asset(), expectedSha) to part
    }

    private fun seedMeta(dir: File, tag: String, etag: String, total: Long) {
        File(dir, "yt-dlp.meta").writeText(
            """{"tag":"$tag","etag":"$etag","totalBytes":$total}""",
        )
    }

    private fun sha(bytes: ByteArray): String {
        val f = File(temp.root, "sha.tmp")
        f.writeBytes(bytes)
        return EngineUpdate.sha256(f)
    }

    @Test
    fun parseContentRangeAcceptsSingleRangeAndRejectsMalformed() {
        assertEquals(ContentRange(5, 9, 10), EngineUpdate.parseContentRange("bytes 5-9/10"))
        assertEquals(ContentRange(0, 0, null), EngineUpdate.parseContentRange("bytes 0-0/*"))
        assertNull(EngineUpdate.parseContentRange(null))
        assertNull(EngineUpdate.parseContentRange("bytes 5-9/10, bytes 20-29/30"))
        assertNull(EngineUpdate.parseContentRange("prefix bytes 5-9/10"))
        assertNull(EngineUpdate.parseContentRange("bytes 9-5/10"))
        assertNull(EngineUpdate.parseContentRange("bytes 5-10/10"))
        assertNull(EngineUpdate.parseContentRange("bytes 5-9/10 trailing"))
    }

    @Test
    fun range206CorrectStartAppends() = runTest {
        val full = "helloworld".toByteArray()
        val (dl, part) = downloader(temp.root, sha(full))
        part.writeBytes("hello".toByteArray())
        seedMeta(part.parentFile!!, "2026.12.12", "etag1", 10)
        val fetcher = FakeFetcher(
            response(206, "world".toByteArray(), contentRange = "bytes 5-9/10", etag = "etag1"),
        )
        dl.download(fetcher) {}
        assertEquals("helloworld", part.readText())
        assertEquals(5L, fetcher.requests.single().start)
        assertEquals("etag1", fetcher.requests.single().ifRange)
    }

    @Test
    fun range206WrongStartRestartsFromZero() = runTest {
        val full = "helloworld".toByteArray()
        val (dl, part) = downloader(temp.root, sha(full))
        part.writeBytes("hello".toByteArray())
        seedMeta(part.parentFile!!, "2026.12.12", "etag1", 10)
        val fetcher = FakeFetcher(
            response(206, "he".toByteArray(), contentRange = "bytes 0-1/10", etag = "etag1"),
            response(200, full, etag = "etag1"),
        )
        dl.download(fetcher) {}
        assertEquals("helloworld", part.readText())
        assertEquals(listOf(5L, 0L), fetcher.requests.map { it.start })
    }

    @Test
    fun range416RestartsFromZero() = runTest {
        val full = "helloworld".toByteArray()
        val (dl, part) = downloader(temp.root, sha(full))
        part.writeBytes("hello".toByteArray())
        seedMeta(part.parentFile!!, "2026.12.12", "etag1", 10)
        val fetcher = FakeFetcher(
            response(416, ByteArray(0), contentLength = 0),
            response(200, full, etag = "etag1"),
        )
        dl.download(fetcher) {}
        assertEquals("helloworld", part.readText())
        assertEquals(listOf(5L, 0L), fetcher.requests.map { it.start })
    }

    @Test
    fun tagMismatchRestartsFromZero() = runTest {
        val full = "helloworld".toByteArray()
        val (dl, part) = downloader(temp.root, sha(full))
        part.writeBytes("stale".toByteArray())
        seedMeta(part.parentFile!!, "2025.01.01", "etag0", 5)
        val fetcher = FakeFetcher(response(200, full, etag = "etag1"))
        dl.download(fetcher) {}
        assertEquals("helloworld", part.readText())
        assertEquals(0L, fetcher.requests.single().start)
        assertNull(fetcher.requests.single().ifRange)
    }

    @Test
    fun shortContentLengthIsRejected() = runTest {
        val full = "helloworld".toByteArray()
        val (dl, part) = downloader(temp.root, sha(full))
        val fetcher = FakeFetcher(
            response(200, "hello".toByteArray(), contentLength = 10, etag = "etag1"),
        )
        try {
            dl.download(fetcher) {}
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertTrue(!part.exists())
    }

    @Test
    fun concurrentUpdatesRunDownloadOnce() = runTest {
        val mutex = kotlinx.coroutines.sync.Mutex()
        var version: String? = "2026.01.01"
        var downloadCount = 0
        val tagCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val block: suspend (dev.herbert.ownclip.engine.ReleaseAsset, String, (Int?) -> Unit) -> File = { _, _, _ ->
            downloadCount++
            started.complete(Unit)
            gate.await()
            File(temp.root, "asset").apply { writeText("ok") }
        }
        val first = async {
            runEngineUpdate(
                mutex = mutex,
                currentVersion = { version },
                readVersion = { version ?: "Bundled" },
                latestTag = { tagCalls.incrementAndGet(); "2026.12.12" },
                fetchSums = { "0".repeat(64) + "  yt-dlp\n" },
                download = block,
                readAssetVersion = { "2026.12.12" },
                install = { version = "2026.12.12" },
                deleteAsset = { it.delete() },
                onProgress = {},
            )
        }
        started.await()
        val second = async {
            runEngineUpdate(
                mutex = mutex,
                currentVersion = { version },
                readVersion = { version ?: "Bundled" },
                latestTag = { tagCalls.incrementAndGet(); "2026.12.12" },
                fetchSums = { "0".repeat(64) + "  yt-dlp\n" },
                download = block,
                readAssetVersion = { "2026.12.12" },
                install = { version = "2026.12.12" },
                deleteAsset = { it.delete() },
                onProgress = {},
            )
        }
        gate.complete(Unit)
        val a = first.await()
        val b = second.await()
        assertEquals(1, downloadCount)
        assertTrue(a.updated)
        assertTrue(!b.updated)
        assertEquals("2026.12.12", b.version)
    }

    @Test
    fun cancellationRethrowsWithoutInstallingAndKeepsTemp() = runTest {
        val full = "helloworld".toByteArray()
        val (dl, part) = downloader(temp.root, sha(full))
        val fetcher = object : ReleaseFetcher {
            override suspend fun get(url: String, start: Long, ifRange: String?): ReleaseResponse {
                val body = object : java.io.InputStream() {
                    private var first = true
                    override fun read(): Int = throw UnsupportedOperationException()
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (first) {
                            first = false
                            b[off] = 'h'.code.toByte()
                            return 1
                        }
                        throw kotlinx.coroutines.CancellationException("cancelled")
                    }
                }
                return ReleaseResponse(200, full.size.toLong(), null, "etag1", body)
            }
        }
        var installed = false
        try {
            runEngineUpdate(
                mutex = kotlinx.coroutines.sync.Mutex(),
                currentVersion = { "2026.01.01" },
                readVersion = { "2026.01.01" },
                latestTag = { "2026.12.12" },
                fetchSums = { EngineUpdate.sha256(File(temp.root, "sha.tmp").apply { writeBytes("helloworld".toByteArray()) }) + "  yt-dlp\n" },
                download = { _, _, progress -> dl.download(fetcher, progress) },
                readAssetVersion = { "2026.12.12" },
                install = { installed = true },
                deleteAsset = { it.delete() },
                onProgress = {},
            )
            fail("expected cancellation")
        } catch (e: kotlinx.coroutines.CancellationException) {
            assertEquals("cancelled", e.message)
        }
        assertTrue(!installed)
        assertTrue(part.exists())
    }

    @Test
    fun shaMismatchDeletesTempAndThrows() = runTest {
        val full = "helloworld".toByteArray()
        val (dl, part) = downloader(temp.root, "0".repeat(64))
        val fetcher = FakeFetcher(response(200, full, etag = "etag1"))
        try {
            dl.download(fetcher) {}
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertTrue(!part.exists())
        assertTrue(!File(part.parentFile, "yt-dlp.meta").exists())
    }
}
