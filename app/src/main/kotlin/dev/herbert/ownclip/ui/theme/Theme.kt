package dev.herbert.ownclip.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalOwnClipColors = staticCompositionLocalOf { LightOwnClipColors }

private val LightColorScheme = lightColorScheme(
    primary = Color(LightTokens.primary),
    onPrimary = Color(LightTokens.onPrimary),
    primaryContainer = Color(LightTokens.primaryContainer),
    onPrimaryContainer = Color(LightTokens.onPrimaryContainer),
    secondary = Color(LightTokens.secondary),
    onSecondary = Color(LightTokens.onSecondary),
    secondaryContainer = Color(LightTokens.secondaryContainer),
    onSecondaryContainer = Color(LightTokens.onSecondaryContainer),
    tertiary = Color(LightTokens.tertiary),
    onTertiary = Color(LightTokens.onTertiary),
    tertiaryContainer = Color(LightTokens.tertiaryContainer),
    onTertiaryContainer = Color(LightTokens.onTertiaryContainer),
    error = Color(LightTokens.error),
    onError = Color(LightTokens.onError),
    errorContainer = Color(LightTokens.errorContainer),
    onErrorContainer = Color(LightTokens.onErrorContainer),
    background = Color(LightTokens.paper),
    onBackground = Color(LightTokens.ink),
    surface = Color(LightTokens.surface),
    onSurface = Color(LightTokens.ink),
    surfaceVariant = Color(LightTokens.surfaceAlt),
    onSurfaceVariant = Color(LightTokens.inkMuted),
    surfaceContainer = Color(LightTokens.paper),
    surfaceContainerLow = Color(LightTokens.paper),
    surfaceContainerLowest = Color(LightTokens.surface),
    surfaceContainerHigh = Color(LightTokens.surface),
    surfaceContainerHighest = Color(LightTokens.surfaceAlt),
    outline = Color(LightTokens.outline),
    outlineVariant = Color(LightTokens.outline),
    scrim = Color(0xFF000000),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(DarkTokens.primary),
    onPrimary = Color(DarkTokens.onPrimary),
    primaryContainer = Color(DarkTokens.primaryContainer),
    onPrimaryContainer = Color(DarkTokens.onPrimaryContainer),
    secondary = Color(DarkTokens.secondary),
    onSecondary = Color(DarkTokens.onSecondary),
    secondaryContainer = Color(DarkTokens.secondaryContainer),
    onSecondaryContainer = Color(DarkTokens.onSecondaryContainer),
    tertiary = Color(DarkTokens.tertiary),
    onTertiary = Color(DarkTokens.onTertiary),
    tertiaryContainer = Color(DarkTokens.tertiaryContainer),
    onTertiaryContainer = Color(DarkTokens.onTertiaryContainer),
    error = Color(DarkTokens.error),
    onError = Color(DarkTokens.onError),
    errorContainer = Color(DarkTokens.errorContainer),
    onErrorContainer = Color(DarkTokens.onErrorContainer),
    background = Color(DarkTokens.paper),
    onBackground = Color(DarkTokens.ink),
    surface = Color(DarkTokens.surface),
    onSurface = Color(DarkTokens.ink),
    surfaceVariant = Color(DarkTokens.surfaceAlt),
    onSurfaceVariant = Color(DarkTokens.inkMuted),
    surfaceContainer = Color(DarkTokens.paper),
    surfaceContainerLow = Color(DarkTokens.paper),
    surfaceContainerLowest = Color(DarkTokens.surface),
    surfaceContainerHigh = Color(DarkTokens.surface),
    surfaceContainerHighest = Color(DarkTokens.surfaceAlt),
    outline = Color(DarkTokens.outline),
    outlineVariant = Color(DarkTokens.outline),
    scrim = Color(0xFF000000),
)

@Composable
fun OwnClipTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extra = if (darkTheme) DarkOwnClipColors else LightOwnClipColors
    CompositionLocalProvider(
        LocalOwnClipColors provides extra,
        LocalTextStyle provides OwnClipTypography.bodyLarge,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OwnClipTypography,
            content = content,
        )
    }
}
