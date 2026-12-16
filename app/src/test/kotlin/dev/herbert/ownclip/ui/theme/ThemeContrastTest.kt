package dev.herbert.ownclip.ui.theme

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {

    private fun contrast(a: Long, b: Long): Double {
        fun channel(hex: Long, shift: Int): Double {
            val c = ((hex shr shift) and 0xFF).toInt() / 255.0
            return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        fun luminance(hex: Long) =
            0.2126 * channel(hex, 16) + 0.7152 * channel(hex, 8) + 0.0722 * channel(hex, 0)
        val l1 = luminance(a)
        val l2 = luminance(b)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertContrast(label: String, fg: Long, bg: Long) {
        val ratio = contrast(fg, bg)
        assertTrue("$label contrast $ratio < 4.5", ratio >= 4.5)
    }

    @Test
    fun lightPaletteTextPairsMeetWcagAa() {
        assertContrast("onPrimary/primary", LightTokens.onPrimary, LightTokens.primary)
        assertContrast(
            "onPrimaryContainer/primaryContainer",
            LightTokens.onPrimaryContainer,
            LightTokens.primaryContainer,
        )
        assertContrast("ink/paper", LightTokens.ink, LightTokens.paper)
        assertContrast("inkMuted/paper", LightTokens.inkMuted, LightTokens.paper)
        assertContrast("inkMuted/surface", LightTokens.inkMuted, LightTokens.surface)
        assertContrast(
            "onWarningContainer/warningContainer",
            LightTokens.onWarningContainer,
            LightTokens.warningContainer,
        )
        assertContrast(
            "onErrorContainer/errorContainer",
            LightTokens.onErrorContainer,
            LightTokens.errorContainer,
        )
        assertContrast("error/paper", LightTokens.error, LightTokens.paper)
        assertContrast("tertiary/paper", LightTokens.tertiary, LightTokens.paper)
    }

    @Test
    fun darkPaletteTextPairsMeetWcagAa() {
        assertContrast("onPrimary/primary", DarkTokens.onPrimary, DarkTokens.primary)
        assertContrast(
            "onPrimaryContainer/primaryContainer",
            DarkTokens.onPrimaryContainer,
            DarkTokens.primaryContainer,
        )
        assertContrast("ink/paper", DarkTokens.ink, DarkTokens.paper)
        assertContrast("inkMuted/paper", DarkTokens.inkMuted, DarkTokens.paper)
        assertContrast("inkMuted/surface", DarkTokens.inkMuted, DarkTokens.surface)
        assertContrast(
            "onWarningContainer/warningContainer",
            DarkTokens.onWarningContainer,
            DarkTokens.warningContainer,
        )
        assertContrast(
            "onErrorContainer/errorContainer",
            DarkTokens.onErrorContainer,
            DarkTokens.errorContainer,
        )
        assertContrast("error/paper", DarkTokens.error, DarkTokens.paper)
        assertContrast("tertiary/paper", DarkTokens.tertiary, DarkTokens.paper)
    }

    @Test
    fun lightAndDarkPaperDiffer() {
        assertNotEquals(LightTokens.paper, DarkTokens.paper)
    }

    @Test
    fun sourceSwatchesArePairwiseDistinctInEachTheme() {
        val light = listOf(
            LightSourceColors.youtube,
            LightSourceColors.tiktok,
            LightSourceColors.instagram,
            LightSourceColors.other,
        )
        assertEqualsSize(4, light.toSet().size)
        val dark = listOf(
            DarkSourceColors.youtube,
            DarkSourceColors.tiktok,
            DarkSourceColors.instagram,
            DarkSourceColors.other,
        )
        assertEqualsSize(4, dark.toSet().size)
    }

    private fun assertEqualsSize(expected: Int, actual: Int) {
        assertTrue("expected $expected distinct colours, got $actual", actual == expected)
    }
}
