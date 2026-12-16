package dev.herbert.ownclip.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadFilesTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun outputTemplatePlacesFileInJobDir() {
        val dir = File(temp.root, "job-1")
        val template = DownloadFiles.outputTemplate(dir)
        assertTrue(template.startsWith(dir.absolutePath))
        assertTrue(template.endsWith("%(title).80s [%(id)s].%(ext)s"))
    }

    @Test
    fun findOutputFileIgnoresPartsAndPicksLargestMp4() {
        val dir = temp.newFolder("job")
        File(dir, "small.mp4").writeBytes(ByteArray(10))
        File(dir, "big.mp4").writeBytes(ByteArray(100))
        File(dir, "big.mp4.part").writeBytes(ByteArray(500))
        File(dir, "clip.ytdl").writeText("x")

        val found = DownloadFiles.findOutputFile(dir)
        assertEquals("big.mp4", found?.name)
    }

    @Test
    fun findOutputFileReturnsNullWhenEmpty() {
        val dir = temp.newFolder("empty")
        assertNull(DownloadFiles.findOutputFile(dir))
        assertNull(DownloadFiles.findOutputFile(File(temp.root, "missing")))
    }

    @Test
    fun cleanupOrphansRemovesOnlyUnkeptSubdirectories() {
        val root = temp.newFolder("downloads")
        val kept = File(root, "keep-me").apply { mkdirs() }
        val stale = File(root, "stale").apply { mkdirs() }
        File(stale, "partial.mp4").writeBytes(ByteArray(5))
        val looseFile = File(root, "notes.txt").apply { writeText("stay") }

        DownloadFiles.cleanupOrphans(root, setOf("keep-me"))

        assertTrue(kept.isDirectory)
        assertFalse(stale.exists())
        assertTrue(looseFile.isFile)
    }

    @Test
    fun deleteRecursivelyRemovesNestedFolder() {
        val dir = temp.newFolder("nested")
        val inner = File(dir, "a/b").apply { mkdirs() }
        File(inner, "f.txt").writeText("x")
        DownloadFiles.deleteRecursively(dir)
        assertFalse(dir.exists())
    }
}
