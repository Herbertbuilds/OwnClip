package dev.herbert.ownclip.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EngineVersionTest {

    @Test
    fun readsVersionFromZipappWithShebangPrefix() {
        val bytes = zipapp("2026.12.12")
        assertEquals("2026.12.12", EngineVersion.readFromZipapp(ByteArrayInputStream(bytes)))
    }

    @Test
    fun returnsNullWhenVersionEntryIsMissing() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("__main__.py"))
            zip.write("print('hi')".toByteArray())
            zip.closeEntry()
        }
        val bytes = "#!/usr/bin/env python3\n".toByteArray() + out.toByteArray()
        assertNull(EngineVersion.readFromZipapp(ByteArrayInputStream(bytes)))
    }

    @Test
    fun returnsNullForGarbageInput() {
        assertNull(EngineVersion.readFromZipapp(ByteArrayInputStream(ByteArray(1024))))
    }

    @Test
    fun comparesCalendarVersionsNumerically() {
        assertTrue(EngineVersion.isNewerVersion("2026.12.12", "2025.11.12"))
        assertTrue(EngineVersion.isNewerVersion("2026.01.02", "2025.12.31"))
        assertFalse(EngineVersion.isNewerVersion("2025.11.12", "2026.12.12"))
        assertFalse(EngineVersion.isNewerVersion("2026.12.12", "2026.12.12"))
    }

    @Test
    fun treatsMissingTrailingNumbersAsZero() {
        assertFalse(EngineVersion.isNewerVersion("2026.12", "2026.12.0"))
        assertTrue(EngineVersion.isNewerVersion("2026.12.1", "2026.12"))
    }

    @Test
    fun extractsTagFromReleaseRedirect() {
        assertEquals(
            "2026.12.12",
            EngineVersion.tagFromLocation(
                "https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12",
            ),
        )
        assertNull(EngineVersion.tagFromLocation("https://github.com/yt-dlp/yt-dlp/releases/latest"))
        assertNull(EngineVersion.tagFromLocation(null))
    }

    private fun zipapp(version: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("__main__.py"))
            zip.write("import yt_dlp\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("yt_dlp/version.py"))
            zip.write("__version__ = '$version'\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("yt_dlp/YoutubeDL.py"))
            zip.write("# yt-dlp\n".toByteArray())
            zip.closeEntry()
            for (i in 0 until 100) {
                zip.putNextEntry(ZipEntry("yt_dlp/mod_$i.py"))
                zip.write("\n".toByteArray())
                zip.closeEntry()
            }
        }
        return "#!/usr/bin/env python3\n".toByteArray() + out.toByteArray()
    }
}
