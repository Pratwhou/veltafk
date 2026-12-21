package com.pratwhou.pocketcraft.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VeltLauncherColorScheme = darkColorScheme(
    primary = ActionFill,
    onPrimary = ActionInk,
    secondary = JavaBlue,
    onSecondary = CanvasBg,
    background = CanvasBg,
    onBackground = InkPrimary,
    surface = Surface1,
    onSurface = InkPrimary,
    surfaceVariant = Surface2,
    onSurfaceVariant = InkSecondary,
    error = DangerRed,
    onError = InkPrimary,
    outline = HairlineStrong
)

@Composable
fun PocketCraftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VeltLauncherColorScheme,
        content = content
    )
}
