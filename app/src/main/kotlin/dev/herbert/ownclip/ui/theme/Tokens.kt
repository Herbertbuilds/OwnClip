package dev.herbert.ownclip.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Every colour literal in the app lives in this file.
 * Sources: DESIGN.md (palette tables, light and dark).
 */
object LightTokens {
    const val paper = 0xFFF3F1E9
    const val surface = 0xFFFBFAF5
    const val surfaceAlt = 0xFFE8E5D9
    const val ink = 0xFF1C1F1A
    const val inkMuted = 0xFF5A5F55
    const val outline = 0xFFCFCBBD

    const val primary = 0xFF2447D8
    const val onPrimary = 0xFFFFFFFF
    const val primaryContainer = 0xFFDCE2FF
    const val onPrimaryContainer = 0xFF0A1A5C

    const val secondary = 0xFF555B50
    const val onSecondary = 0xFFFFFFFF
    const val secondaryContainer = 0xFFE2E1D4
    const val onSecondaryContainer = 0xFF1A1D17

    const val tertiary = 0xFF1F6848
    const val onTertiary = 0xFFFFFFFF
    const val tertiaryContainer = 0xFFD2EFDF
    const val onTertiaryContainer = 0xFF06301E

    const val error = 0xFFB3261E
    const val onError = 0xFFFFFFFF
    const val errorContainer = 0xFFF9DEDC
    const val onErrorContainer = 0xFF410E0B

    const val warningInk = 0xFF7A5600
    const val warningContainer = 0xFFFBE7BE
    const val onWarningContainer = 0xFF3A2A05
    const val warningMark = 0xFFE09A1B
}

object DarkTokens {
    const val paper = 0xFF121511
    const val surface = 0xFF1B201A
    const val surfaceAlt = 0xFF252C23
    const val ink = 0xFFEFEEE4
    const val inkMuted = 0xFFB3B8AC
    const val outline = 0xFF3A4336

    const val primary = 0xFFAAB9FF
    const val onPrimary = 0xFF0D1C62
    const val primaryContainer = 0xFF26399A
    const val onPrimaryContainer = 0xFFDCE2FF

    const val secondary = 0xFFC2C5B7
    const val onSecondary = 0xFF2B2F27
    const val secondaryContainer = 0xFF3A4035
    const val onSecondaryContainer = 0xFFE2E1D4

    const val tertiary = 0xFF8AD6AF
    const val onTertiary = 0xFF043824
    const val tertiaryContainer = 0xFF135038
    const val onTertiaryContainer = 0xFFCBF4DE

    const val error = 0xFFFFB4AB
    const val onError = 0xFF690005
    const val errorContainer = 0xFF93000A
    const val onErrorContainer = 0xFFFFDAD6

    const val warningInk = 0xFFF3C36B
    const val warningContainer = 0xFF4A3812
    const val onWarningContainer = 0xFFFFE2A6
    const val warningMark = 0xFFE8A52A
}

object LightSourceColors {
    const val youtube = 0xFFC8322B
    const val tiktok = 0xFF1F8A8A
    const val instagram = 0xFFA33FA8
    const val other = 0xFF6C7466
}

object DarkSourceColors {
    const val youtube = 0xFFFF6B62
    const val tiktok = 0xFF5BCBCB
    const val instagram = 0xFFD991E0
    const val other = 0xFFA8B2A2
}

@Immutable
data class SourceColors(
    val youtube: Color,
    val tiktok: Color,
    val instagram: Color,
    val other: Color,
)

@Immutable
data class ExtraColors(
    val warningInk: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningMark: Color,
    val source: SourceColors,
)

val LightOwnClipColors = ExtraColors(
    warningInk = Color(LightTokens.warningInk),
    warningContainer = Color(LightTokens.warningContainer),
    onWarningContainer = Color(LightTokens.onWarningContainer),
    warningMark = Color(LightTokens.warningMark),
    source = SourceColors(
        youtube = Color(LightSourceColors.youtube),
        tiktok = Color(LightSourceColors.tiktok),
        instagram = Color(LightSourceColors.instagram),
        other = Color(LightSourceColors.other),
    ),
)

val DarkOwnClipColors = ExtraColors(
    warningInk = Color(DarkTokens.warningInk),
    warningContainer = Color(DarkTokens.warningContainer),
    onWarningContainer = Color(DarkTokens.onWarningContainer),
    warningMark = Color(DarkTokens.warningMark),
    source = SourceColors(
        youtube = Color(DarkSourceColors.youtube),
        tiktok = Color(DarkSourceColors.tiktok),
        instagram = Color(DarkSourceColors.instagram),
        other = Color(DarkSourceColors.other),
    ),
)
