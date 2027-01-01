package com.pratwhou.pocketcraft.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val VeltDarkColorScheme = darkColorScheme(
    primary = DarkVeltPalette.accent,
    onPrimary = DarkVeltPalette.accentInk,
    secondary = DarkVeltPalette.java,
    onSecondary = DarkVeltPalette.canvas,
    background = DarkVeltPalette.canvas,
    onBackground = DarkVeltPalette.inkPrimary,
    surface = DarkVeltPalette.surface1,
    onSurface = DarkVeltPalette.inkPrimary,
    surfaceVariant = DarkVeltPalette.surface2,
    onSurfaceVariant = DarkVeltPalette.inkSecondary,
    error = DarkVeltPalette.danger,
    onError = DarkVeltPalette.accentInk,
    outline = DarkVeltPalette.hairlineStrong
)

private val VeltLightColorScheme = lightColorScheme(
    primary = LightVeltPalette.accent,
    onPrimary = LightVeltPalette.accentInk,
    secondary = LightVeltPalette.java,
    onSecondary = LightVeltPalette.surface1,
    background = LightVeltPalette.canvas,
    onBackground = LightVeltPalette.inkPrimary,
    surface = LightVeltPalette.surface1,
    onSurface = LightVeltPalette.inkPrimary,
    surfaceVariant = LightVeltPalette.surface2,
    onSurfaceVariant = LightVeltPalette.inkSecondary,
    error = LightVeltPalette.danger,
    onError = LightVeltPalette.accentInk,
    outline = LightVeltPalette.hairlineStrong
)

object VeltTheme {
    val colors: VeltPalette
        @Composable get() = LocalVeltPalette.current
}

@Composable
fun PocketCraftTheme(
    darkTheme: Boolean = true,
    themeId: String? = null,
    content: @Composable () -> Unit
) {
    val palette = veltPaletteById(themeId, fallbackDark = darkTheme)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentInk,
            secondary = palette.java,
            onSecondary = palette.canvas,
            background = palette.canvas,
            onBackground = palette.inkPrimary,
            surface = palette.surface1,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.inkSecondary,
            error = palette.danger,
            onError = palette.accentInk,
            outline = palette.hairlineStrong
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentInk,
            secondary = palette.java,
            onSecondary = palette.surface1,
            background = palette.canvas,
            onBackground = palette.inkPrimary,
            surface = palette.surface1,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.inkSecondary,
            error = palette.danger,
            onError = palette.accentInk,
            outline = palette.hairlineStrong
        )
    }
    CompositionLocalProvider(LocalVeltPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
