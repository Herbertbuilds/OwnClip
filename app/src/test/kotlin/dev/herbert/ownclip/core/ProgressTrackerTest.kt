package dev.herbert.ownclip.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTrackerTest {

    private val dest = "[download] Destination: /cache/video.f137.mp4"

    @Test
    fun singleStreamScalesToNinety() {
        val tracker = ProgressTracker(twoStream = false)
        assertNotNull(tracker.onLine(0f, 0, dest))
        val vite = tracker.onLine(50f, 38, "[download]  50.0% of 10.00MiB at 1.00MiB/s ETA 00:38")!!
        assertEquals("video", vite.stage)
        assertEquals(45f, vite.progress, 0.001f)
        assertEquals(38L, vite.etaSeconds)

        val end = tracker.onLine(100f, 0, "[download] 100% of 10.00MiB")!!
        assertEquals(90f, end.progress, 0.001f)
    }

    @Test
    fun progressNeverDecreases() {
        val tracker = ProgressTracker(twoStream = false)
        tracker.onLine(60f, 10, "[download] 60%")!!
        val lower = tracker.onLine(20f, 10, "[download] 20%")!!
        assertEquals(54f, lower.progress, 0.001f)
    }

    @Test
    fun twoStreamsCombineVideoAndAudio() {
        val tracker = ProgressTracker(twoStream = true)
        tracker.onLine(0f, 0, dest)
        val first = tracker.onLine(50f, 20, "[download] 50% video")!!
        assertEquals("video", first.stage)
        assertEquals(22f, first.progress, 0.001f)

        val secondDest = tracker.onLine(0f, 0, "[download] Destination: /cache/audio.f140.m4a")!!
        assertEquals("audio", secondDest.stage)
        assertEquals(45f, secondDest.progress, 0.001f)

        val second = tracker.onLine(50f, 5, "[download] 50% audio")!!
        assertEquals("audio", second.stage)
        assertEquals(67f, second.progress, 0.001f)

        val end = tracker.onLine(100f, 0, "[download] 100% audio")!!
        assertEquals(90f, end.progress, 0.001f)
    }

    @Test
    fun mergerLineMovesToMergingStage() {
        val tracker = ProgressTracker(twoStream = true)
        tracker.onLine(100f, 0, "[download] 100% audio")!!
        val merged = tracker.onLine(0f, 0, "[Merger] Merging formats into \"x.mp4\"")!!
        assertEquals("merging", merged.stage)
        assertEquals(92f, merged.progress, 0.001f)
        assertTrue(merged.merging)
    }

    @Test
    fun savingStage() {
        val tracker = ProgressTracker(twoStream = false)
        val saved = tracker.saving()
        assertEquals("saving", saved.stage)
        assertEquals(97f, saved.progress, 0.001f)
        assertFalse(saved.merging)
    }
}
