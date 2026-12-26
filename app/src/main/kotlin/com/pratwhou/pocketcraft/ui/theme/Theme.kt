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
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkVeltPalette else LightVeltPalette
    val colorScheme = if (darkTheme) VeltDarkColorScheme else VeltLightColorScheme
    CompositionLocalProvider(LocalVeltPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
