package com.pratwhou.pocketcraft.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Obsidian Prism & Frosted Pearl palette:
 * - Dark: Deep OLED Midnight Obsidian + Electric Amethyst Violet & Prism Cyan glow
 * - Light: Frosted Pearl + Royal Violet & Ocean Cyan accents
 */
@Immutable
data class VeltPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val accent: Color,
    val accentBg: Color,
    val accentInk: Color,
    val online: Color,
    val onlineBg: Color,
    val danger: Color,
    val dangerBg: Color,
    val dangerInk: Color,
    val java: Color,
    val javaBg: Color,
    val bedrock: Color,
    val bedrockBg: Color
)

val DarkVeltPalette = VeltPalette(
    isDark = true,
    canvas = Color(0xFF090B12),
    surface1 = Color(0xFF111524),
    surface2 = Color(0xFF192036),
    surface3 = Color(0xFF232C47),
    hairline = Color(0xFF273152),
    hairlineStrong = Color(0xFF3F4E7C),
    inkPrimary = Color(0xFFF4F6FF),
    inkSecondary = Color(0xFFA7B2D0),
    inkMuted = Color(0xFF6B7699),
    accent = Color(0xFF8B5CF6),
    accentBg = Color(0xFF1E163A),
    accentInk = Color(0xFFFAF8FF),
    online = Color(0xFF22D3EE),
    onlineBg = Color(0xFF0D2835),
    danger = Color(0xFFF43F5E),
    dangerBg = Color(0xFF31121E),
    dangerInk = Color(0xFFFF8BA0),
    java = Color(0xFF38BDF8),
    javaBg = Color(0xFF0D2338),
    bedrock = Color(0xFFC084FC),
    bedrockBg = Color(0xFF25153A)
)

val LightVeltPalette = VeltPalette(
    isDark = false,
    canvas = Color(0xFFF3F5FB),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFE9EEF9),
    surface3 = Color(0xFFDCE3F4),
    hairline = Color(0xFFD0D9EE),
    hairlineStrong = Color(0xFF9EB0D6),
    inkPrimary = Color(0xFF121626),
    inkSecondary = Color(0xFF475272),
    inkMuted = Color(0xFF7B87A8),
    accent = Color(0xFF6D28D9),
    accentBg = Color(0xFFEDE9FE),
    accentInk = Color(0xFFFFFFFF),
    online = Color(0xFF0891B2),
    onlineBg = Color(0xFFCFFAFE),
    danger = Color(0xFFE11D48),
    dangerBg = Color(0xFFFFE4E6),
    dangerInk = Color(0xFFBE123C),
    java = Color(0xFF0284C7),
    javaBg = Color(0xFFE0F2FE),
    bedrock = Color(0xFF9333EA),
    bedrockBg = Color(0xFFF3E8FF)
)

val LocalVeltPalette = staticCompositionLocalOf { DarkVeltPalette }
