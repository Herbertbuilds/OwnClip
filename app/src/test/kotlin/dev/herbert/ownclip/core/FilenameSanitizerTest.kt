package dev.herbert.ownclip.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun stripsIllegalCharactersAndCollapsesSpaces() {
        assertEquals("My weird title", FilenameSanitizer.sanitize("My / weird: title?"))
    }

    @Test
    fun stripsTrailingMp4() {
        assertEquals("Holiday clip", FilenameSanitizer.sanitize("Holiday clip.mp4"))
        assertEquals("Holiday clip", FilenameSanitizer.sanitize("Holiday clip.MP4"))
    }

    @Test
    fun blankBecomesVideo() {
        assertEquals("video", FilenameSanitizer.sanitize(""))
        assertEquals("video", FilenameSanitizer.sanitize("   "))
        assertEquals("video", FilenameSanitizer.sanitize("\u0001\u0002 / ?"))
    }

    @Test
    fun truncatesLongTitles() {
        val long = "a".repeat(150)
        assertEquals(100, FilenameSanitizer.sanitize(long).length)
    }

    @Test
    fun uniqueNameAvoidsCollisions() {
        assertEquals(
            "My video.mp4",
            FilenameSanitizer.uniqueName("My video", emptySet()),
        )
        assertEquals(
            "My video (2).mp4",
            FilenameSanitizer.uniqueName("My video", setOf("My video.mp4")),
        )
        assertEquals(
            "My video (3).mp4",
            FilenameSanitizer.uniqueName("My video", setOf("My video.mp4", "My video (2).mp4")),
        )
    }
}
