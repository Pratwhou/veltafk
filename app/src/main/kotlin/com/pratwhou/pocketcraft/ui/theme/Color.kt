package com.pratwhou.pocketcraft.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 6 Built-In Flagship VeltLauncher Themes:
 * 1. Stealth OLED (Pitch Black + Pure White + Ice Mint)
 * 2. Crimson Noir (Obsidian + Liquid Crimson + Champagne Gold)
 * 3. Glacier Pro (Midnight Navy + Electric Cobalt + Sky Cyan)
 * 4. Molten Forge (Matte Carbon + Molten Orange + Amber)
 * 5. Obsidian Prism (Cosmic Indigo + Electric Violet + Cyan)
 * 6. Frosted Pearl (Clean Daylight Pearl + Royal Violet)
 */
@Immutable
data class VeltPalette(
    val id: String,
    val label: String,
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

val StealthOledPalette = VeltPalette(
    id = "stealth",
    label = "Stealth OLED",
    isDark = true,
    canvas = Color(0xFF050507),
    surface1 = Color(0xFF101114),
    surface2 = Color(0xFF181A1F),
    surface3 = Color(0xFF23262E),
    hairline = Color(0xFF242730),
    hairlineStrong = Color(0xFF3A3F4D),
    inkPrimary = Color(0xFFFFFFFF),
    inkSecondary = Color(0xFF9CA3AF),
    inkMuted = Color(0xFF6B7280),
    accent = Color(0xFFFFFFFF),
    accentBg = Color(0xFF22242B),
    accentInk = Color(0xFF050507),
    online = Color(0xFF00F5A0),
    onlineBg = Color(0xFF08291E),
    danger = Color(0xFFFF3B5C),
    dangerBg = Color(0xFF301019),
    dangerInk = Color(0xFFFF7A90),
    java = Color(0xFF60A5FA),
    javaBg = Color(0xFF0F2138),
    bedrock = Color(0xFFFBBF24),
    bedrockBg = Color(0xFF2E220C)
)

val CrimsonNoirPalette = VeltPalette(
    id = "noir",
    label = "Crimson Noir",
    isDark = true,
    canvas = Color(0xFF070609),
    surface1 = Color(0xFF121016),
    surface2 = Color(0xFF1B1721),
    surface3 = Color(0xFF272130),
    hairline = Color(0xFF33202A),
    hairlineStrong = Color(0xFF572B3B),
    inkPrimary = Color(0xFFFFF7F9),
    inkSecondary = Color(0xFFB8A9B2),
    inkMuted = Color(0xFF766873),
    accent = Color(0xFFFF2E54),
    accentBg = Color(0xFF33111C),
    accentInk = Color(0xFFFFFFFF),
    online = Color(0xFFF5B942),
    onlineBg = Color(0xFF2E230E),
    danger = Color(0xFFFF2E54),
    dangerBg = Color(0xFF36101B),
    dangerInk = Color(0xFFFF7A95),
    java = Color(0xFFF5B942),
    javaBg = Color(0xFF2D220D),
    bedrock = Color(0xFFFF6B8B),
    bedrockBg = Color(0xFF331522)
)

val GlacierProPalette = VeltPalette(
    id = "glacier",
    label = "Glacier Pro",
    isDark = true,
    canvas = Color(0xFF050914),
    surface1 = Color(0xFF0D1526),
    surface2 = Color(0xFF15213A),
    surface3 = Color(0xFF1E2F52),
    hairline = Color(0xFF1E3254),
    hairlineStrong = Color(0xFF315185),
    inkPrimary = Color(0xFFF0F7FF),
    inkSecondary = Color(0xFF94A9C9),
    inkMuted = Color(0xFF5F7599),
    accent = Color(0xFF3B82F6),
    accentBg = Color(0xFF13264A),
    accentInk = Color(0xFFFFFFFF),
    online = Color(0xFF38BDF8),
    onlineBg = Color(0xFF0B293D),
    danger = Color(0xFFF43F5E),
    dangerBg = Color(0xFF31121E),
    dangerInk = Color(0xFFFF8BA0),
    java = Color(0xFF38BDF8),
    javaBg = Color(0xFF0D2338),
    bedrock = Color(0xFF818CF8),
    bedrockBg = Color(0xFF1D1E42)
)

val MoltenForgePalette = VeltPalette(
    id = "forge",
    label = "Molten Forge",
    isDark = true,
    canvas = Color(0xFF090807),
    surface1 = Color(0xFF151210),
    surface2 = Color(0xFF201B17),
    surface3 = Color(0xFF2E2620),
    hairline = Color(0xFF3A291E),
    hairlineStrong = Color(0xFF63412B),
    inkPrimary = Color(0xFFFFF9F5),
    inkSecondary = Color(0xFFB8ABA2),
    inkMuted = Color(0xFF786B62),
    accent = Color(0xFFFF6B00),
    accentBg = Color(0xFF361D0B),
    accentInk = Color(0xFFFFFFFF),
    online = Color(0xFFFFB800),
    onlineBg = Color(0xFF332609),
    danger = Color(0xFFEF4444),
    dangerBg = Color(0xFF331414),
    dangerInk = Color(0xFFFF8585),
    java = Color(0xFFFFB800),
    javaBg = Color(0xFF30240A),
    bedrock = Color(0xFFFB7185),
    bedrockBg = Color(0xFF33151E)
)

val DarkVeltPalette = VeltPalette(
    id = "prism",
    label = "Obsidian Prism",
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
    id = "pearl",
    label = "Frosted Pearl",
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

val AllVeltPalettes: List<VeltPalette> = listOf(
    StealthOledPalette,
    CrimsonNoirPalette,
    GlacierProPalette,
    MoltenForgePalette,
    DarkVeltPalette,
    LightVeltPalette
)

fun veltPaletteById(id: String?, fallbackDark: Boolean = true): VeltPalette {
    val clean = id?.trim()?.lowercase().orEmpty()
    return AllVeltPalettes.firstOrNull { it.id == clean }
        ?: if (fallbackDark) StealthOledPalette else LightVeltPalette
}

val LocalVeltPalette = staticCompositionLocalOf { StealthOledPalette }
