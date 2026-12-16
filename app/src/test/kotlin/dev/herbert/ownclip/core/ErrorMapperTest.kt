package dev.herbert.ownclip.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorMapperTest {

    @Test
    fun unsupportedUrl() {
        val mapped = ErrorMapper.map("ERROR: Unsupported URL: https://x")
        assertEquals("This link isn't supported yet.", mapped.title)
    }

    @Test
    fun liveStream() {
        assertEquals(
            "Live streams aren't supported yet.",
            ErrorMapper.map("Live event will begin in 3 hours").title,
        )
    }

    @Test
    fun botCheckIsExtractorError() {
        val mapped = ErrorMapper.map("Sign in to confirm you're not a bot")
        assertEquals("The platform refused this link.", mapped.title)
        assertTrue(mapped.isExtractor)
    }

    @Test
    fun privateVideoIsNotExtractorError() {
        val mapped = ErrorMapper.map("Private video. Sign in if you've been granted access")
        assertEquals("This video isn't publicly accessible.", mapped.title)
        assertFalse(mapped.isExtractor)
    }

    @Test
    fun unavailableVideoIsNotExtractorError() {
        val mapped = ErrorMapper.map("ERROR: [youtube] aaaaaaaaaaa: This video is unavailable")
        assertEquals("This video isn't available.", mapped.title)
        assertFalse(mapped.isExtractor)
    }

    @Test
    fun networkFailure() {
        assertEquals(
            "Couldn't reach the platform. Check your connection.",
            ErrorMapper.map("Unable to download webpage: timed out").title,
        )
    }

    @Test
    fun forbiddenIsExtractorError() {
        val mapped = ErrorMapper.map("HTTP Error 403: Forbidden")
        assertEquals("The platform refused this link.", mapped.title)
        assertTrue(mapped.isExtractor)
    }

    @Test
    fun noSpace() {
        assertEquals("Not enough free space.", ErrorMapper.map("No space left on device").title)
    }

    @Test
    fun playlistRejectionPassesThrough() {
        val mapped = ErrorMapper.map("Only single-video links are supported.")
        assertEquals("Only single-video links are supported.", mapped.title)
        assertFalse(mapped.isExtractor)
    }

    @Test
    fun blankGivesGenericFailure() {
        val mapped = ErrorMapper.map("   ")
        assertEquals("Download failed.", mapped.title)
        assertEquals("No further details.", mapped.detail)
    }

    @Test
    fun unknownKeepsLastLinesAsDetail() {
        val raw = (1..12).joinToString("\n") { "line $it" }
        val mapped = ErrorMapper.map(raw)
        assertEquals("Download failed.", mapped.title)
        val detailLines = mapped.detail.lines()
        assertEquals(8, detailLines.size)
        assertEquals("line 5", detailLines.first())
        assertEquals("line 12", detailLines.last())
    }

    @Test
    fun detailIsCappedAt600Chars() {
        val raw = "x".repeat(2000)
        val mapped = ErrorMapper.map(raw)
        assertTrue(mapped.detail.length <= 600)
        assertEquals(600, mapped.detail.length)
    }

    @Test
    fun detailDropsBlankLines() {
        val mapped = ErrorMapper.map("ERROR: Unsupported URL\n\n\nmore")
        assertEquals("ERROR: Unsupported URL\nmore", mapped.detail)
    }
}
