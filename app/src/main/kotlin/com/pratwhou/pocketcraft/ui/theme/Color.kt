package com.pratwhou.pocketcraft.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Classic Minecraft-inspired UI palette:
 * - Dark: Deepslate / Obsidian Minecraft GUI + Emerald Grass Green accent
 * - Light: Classic Minecraft Stone GUI (#C6C6C6) + Play-button Grass Green accent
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
    canvas = Color(0xFF141619),
    surface1 = Color(0xFF1E2228),
    surface2 = Color(0xFF282D36),
    surface3 = Color(0xFF343B47),
    hairline = Color(0xFF3A414F),
    hairlineStrong = Color(0xFF5A6375),
    inkPrimary = Color(0xFFF3F3EE),
    inkSecondary = Color(0xFFB0B6C0),
    inkMuted = Color(0xFF777E8C),
    accent = Color(0xFF47B840),
    accentBg = Color(0xFF1A3319),
    accentInk = Color(0xFF0E140E),
    online = Color(0xFF55FF55),
    onlineBg = Color(0xFF162C1A),
    danger = Color(0xFFE53935),
    dangerBg = Color(0xFF311819),
    dangerInk = Color(0xFFFF7A75),
    java = Color(0xFF55AAFF),
    javaBg = Color(0xFF162536),
    bedrock = Color(0xFFE8B339),
    bedrockBg = Color(0xFF2E2514)
)

val LightVeltPalette = VeltPalette(
    isDark = false,
    canvas = Color(0xFFC6C6C6),
    surface1 = Color(0xFFDCDCD8),
    surface2 = Color(0xFFB4B4B0),
    surface3 = Color(0xFFA0A09C),
    hairline = Color(0xFF8B8B8B),
    hairlineStrong = Color(0xFF555555),
    inkPrimary = Color(0xFF1D1E20),
    inkSecondary = Color(0xFF42454A),
    inkMuted = Color(0xFF63676E),
    accent = Color(0xFF3C8527),
    accentBg = Color(0xFFC9DEC3),
    accentInk = Color(0xFFF8FBF7),
    online = Color(0xFF2A7A22),
    onlineBg = Color(0xFFC9E3C6),
    danger = Color(0xFFC62828),
    dangerBg = Color(0xFFE8C9C9),
    dangerInk = Color(0xFF991B1B),
    java = Color(0xFF1B5FA8),
    javaBg = Color(0xFFC9DCEF),
    bedrock = Color(0xFF94610F),
    bedrockBg = Color(0xFFEADBC2)
)

val LocalVeltPalette = staticCompositionLocalOf { DarkVeltPalette }
