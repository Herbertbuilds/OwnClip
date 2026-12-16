package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.FormatInfo
import dev.herbert.ownclip.data.Orientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityPlannerTest {

    private fun format(
        width: Int,
        height: Int,
        vcodec: String? = "avc1.640028",
        acodec: String? = null,
        ext: String? = "mp4",
        note: String? = null,
        size: Long? = null,
        approx: Long? = null,
    ) = FormatInfo(width, height, vcodec, acodec, ext, note, size, approx)

    private fun audio(size: Long? = null, approx: Long? = null) =
        FormatInfo(0, 0, "none", "mp4a.40.2", "m4a", null, size, approx)

    @Test
    fun landscapePlanUsesHeightCaps() {
        val plan = QualityPlanner.plan(listOf(format(1920, 1080)))
        assertEquals(Orientation.LANDSCAPE, plan.orientation)
        assertEquals(1080, plan.sourceMaxShortSide)
        assertEquals(listOf("Best", "1080p", "720p", "480p"), plan.options.map { it.label })
        assertTrue(plan.options[1].formatSelector.contains("[height<=1080]"))
        assertTrue(plan.options[2].formatSelector.contains("[height<=720]"))
        assertTrue(plan.options[3].formatSelector.contains("[height<=480]"))
    }

    @Test
    fun portraitPlanUsesWidthCapsAndKeepsFrameShape() {
        val plan = QualityPlanner.plan(listOf(format(1080, 1920)))
        assertEquals(Orientation.PORTRAIT, plan.orientation)
        assertEquals(1080, plan.sourceMaxShortSide)
        assertEquals(listOf("Best", "1080p", "720p", "480p"), plan.options.map { it.label })
        val selector = plan.options[1].formatSelector
        assertTrue(selector.contains("[width<=1080]"))
        assertTrue(!selector.contains("[height<=1080]"))
        assertTrue(selector.endsWith("best[ext=mp4][width<=1080]"))
        assertTrue(!selector.endsWith("/best"))
    }

    @Test
    fun smallPortraitSourceOffersOnlyCapsItCanReach() {
        val plan = QualityPlanner.plan(listOf(format(720, 1280)))
        assertEquals(Orientation.PORTRAIT, plan.orientation)
        assertEquals(listOf("Best", "720p", "480p"), plan.options.map { it.label })
    }

    @Test
    fun fourKPortraitCapsAt1080p() {
        val plan = QualityPlanner.plan(listOf(format(2160, 3840)))
        assertEquals(Orientation.PORTRAIT, plan.orientation)
        assertEquals(2160, plan.sourceMaxShortSide)
        assertEquals(listOf("Best", "1080p", "720p", "480p"), plan.options.map { it.label })
        assertEquals(QualityPlanner.SELECTOR_BEST, plan.options[0].formatSelector)
    }

    @Test
    fun squareFrameIsTreatedAsLandscape() {
        val plan = QualityPlanner.plan(listOf(format(1080, 1080)))
        assertEquals(Orientation.LANDSCAPE, plan.orientation)
        assertTrue(plan.options[1].formatSelector.contains("[height<=1080]"))
    }

    @Test
    fun audioAndStoryboardsAreNotVideo() {
        val plan = QualityPlanner.plan(
            listOf(
                audio(5_000_000),
                format(160, 90, ext = "mhtml", note = "storyboard"),
                format(0, 0),
            ),
        )
        assertEquals(listOf("Best"), plan.options.map { it.label })
        assertEquals(0, plan.sourceMaxShortSide)
    }

    @Test
    fun estimatesAddVideoAndAudioForCappedQuality() {
        val formats = listOf(
            format(1920, 1080, size = 90_000_000),
            format(1280, 720, size = 40_000_000),
            audio(size = 5_000_000),
        )
        val plan = QualityPlanner.plan(formats)
        assertEquals(45_000_000L, plan.options.first { it.label == "720p" }.estimatedBytes)
        assertEquals(95_000_000L, plan.options.first { it.label == "Best" }.estimatedBytes)
    }

    @Test
    fun estimateFallsBackToApproxSize() {
        val plan = QualityPlanner.plan(
            listOf(
                format(1280, 720, size = null, approx = 30_000_000),
                audio(size = 4_000_000),
            ),
        )
        assertEquals(34_000_000L, plan.options.first { it.label == "Best" }.estimatedBytes)
    }

    @Test
    fun estimateIsNullWhenAudioSizeUnknownButSeparateAudioExists() {
        val plan = QualityPlanner.plan(
            listOf(
                format(1280, 720, size = 30_000_000),
                audio(size = null, approx = null),
            ),
        )
        assertNull(plan.options.first { it.label == "Best" }.estimatedBytes)
    }

    @Test
    fun estimateUsesVideoSizeAloneWhenNoSeparateAudio() {
        val plan = QualityPlanner.plan(listOf(format(1280, 720, size = 30_000_000, acodec = "mp4a.40.2")))
        assertEquals(30_000_000L, plan.options.first { it.label == "Best" }.estimatedBytes)
    }
}
