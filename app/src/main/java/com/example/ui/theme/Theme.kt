package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val AeroDarkColorScheme = darkColorScheme(
    primary = SkyAccent,
    onPrimary = OnSkyAccent,
    primaryContainer = SkyAccentDark,
    onPrimaryContainer = TextPrimary,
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

/**
 * Applies Android 12+ (API 31+) Material You Dynamic Color (`dynamicDarkColorScheme` /
 * `dynamicLightColorScheme`) so Settings, App Drawer, Expanded Folders, Context Menus,
 * and Widget Picker automatically adapt their accent palette to the user's wallpaper,
 * while preserving crisp dark readability on top of live wallpapers.
 */
@Composable
fun AeroLauncherTheme(
    dynamicColorEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = if (dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamic = if (darkTheme) {
            dynamicDarkColorScheme(context)
        } else {
            // Pull wallpaper-derived Material You accents from dynamicLightColorScheme / dark
            // while keeping dark glass surfaces legible over translucent launcher overlays.
            val lightDyn = dynamicLightColorScheme(context)
            val darkDyn = dynamicDarkColorScheme(context)
            darkDyn.copy(
                primary = darkDyn.primary,
                primaryContainer = darkDyn.primaryContainer,
                secondary = lightDyn.primary
            )
        }
        dynamic.copy(
            background = ObsidianBg,
            surface = ObsidianSurface,
            surfaceVariant = ObsidianCard,
            onBackground = TextPrimary,
            onSurface = TextPrimary,
            onSurfaceVariant = TextSecondary
        )
    } else {
        AeroDarkColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AeroTypography,
        content = content
    )
}
