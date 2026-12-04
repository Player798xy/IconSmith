package com.iconsmith.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val StudioAmoledColorScheme = darkColorScheme(
    primary = InkPrimary,
    onPrimary = AmoledBlack,
    primaryContainer = SurfaceHigh,
    onPrimaryContainer = InkPrimary,
    secondary = StudioAccentRed,
    onSecondary = InkPrimary,
    secondaryContainer = StudioAccentRedTint,
    onSecondaryContainer = InkPrimary,
    tertiary = StatusGreen,
    onTertiary = AmoledBlack,
    tertiaryContainer = StatusGreenTint,
    onTertiaryContainer = StatusGreen,
    background = AmoledBlack,
    onBackground = InkPrimary,
    surface = SurfaceLow,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceContainer,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = SurfaceLow,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHigh,
    outline = HairlineDivider,
    outlineVariant = HairlineDivider,
    error = StudioAccentRed,
    onError = InkPrimary,
)

@Composable
fun IconSmithTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = StudioAmoledColorScheme,
        typography = Typography,
        content = content,
    )
}
