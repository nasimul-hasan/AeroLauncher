package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AeroDarkColorScheme = darkColorScheme(
    primary = SkyAccent,
    onPrimary = OnSkyAccent,
    secondary = SkyAccentDark,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextSecondary,
    error = DangerCoral,
    outline = ObsidianBorder
)

@Composable
fun AeroLauncherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AeroDarkColorScheme,
        typography = AeroTypography,
        content = content
    )
}
