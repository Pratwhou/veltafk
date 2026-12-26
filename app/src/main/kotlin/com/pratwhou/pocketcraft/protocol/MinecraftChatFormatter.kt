package com.pratwhou.pocketcraft.protocol

import com.pratwhou.pocketcraft.model.ChatSpan
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.TranslatableComponent
import net.kyori.adventure.text.format.TextDecoration

/**
 * Unified Minecraft chat formatting & color parser for both Java (Adventure Components,
 * 24-bit hex RGB, Bungee hex) and Bedrock (classic §0–§f + extended material §g–§v).
 * Produces lightweight merged [ChatSpan] lists so Compose renders true in-game colors.
 */
object MinecraftChatFormatter {

    private val STRIP_REGEX = Regex(
        "§x(§[0-9a-f]){6}|§#[0-9a-f]{6}|§[0-9a-z]",
        RegexOption.IGNORE_CASE
    )

    private val CLASSIC_COLORS: Map<Char, Int> = mapOf(
        '0' to 0x000000,
        '1' to 0x0000AA,
        '2' to 0x00AA00,
        '3' to 0x00AAAA,
        '4' to 0xAA0000,
        '5' to 0xAA00AA,
        '6' to 0xFFAA00,
        '7' to 0xAAAAAA,
        '8' to 0x555555,
        '9' to 0x5555FF,
        'a' to 0x55FF55,
        'b' to 0x55FFFF,
        'c' to 0xFF5555,
        'd' to 0xFF55FF,
        'e' to 0xFFFF55,
        'f' to 0xFFFFFF
    )

    private val BEDROCK_MATERIAL_COLORS: Map<Char, Int> = mapOf(
        'g' to 0xDDD605,
        'h' to 0xE3D4D1,
        'i' to 0xCECACA,
        'j' to 0x443A3B,
        'm' to 0x971607,
        'n' to 0xB4684D,
        'p' to 0xDEB12D,
        'q' to 0x47A036,
        's' to 0x2CBAA8,
        't' to 0x21497B,
        'u' to 0x9A5CC6,
        'v' to 0xEB7114
    )

    private val TRANSLATION_TEMPLATES: Map<String, String> = mapOf(
        "chat.type.text" to "<%1\$s> %2\$s",
        "chat.type.announcement" to "[%1\$s] %2\$s",
        "chat.type.emote" to "* %1\$s %2\$s",
        "chat.type.admin" to "[%1\$s: %2\$s]",
        "multiplayer.player.joined" to "%1\$s joined the game",
        "multiplayer.player.left" to "%1\$s left the game",
        "commands.message.display.incoming" to "%1\$s whispers to you: %2\$s",
        "commands.message.display.outgoing" to "You whisper to %1\$s: %2\$s"
    )

    fun legacyCodeToRgb(ch: Char, bedrockPalette: Boolean = true): Int? {
        val lc = ch.lowercaseChar()
        CLASSIC_COLORS[lc]?.let { return it }
        if (bedrockPalette) {
            return BEDROCK_MATERIAL_COLORS[lc]
        }
        // On Java, g/h/i/j/p/q/s/t/u/v are still stripped cleanly if leaked by a proxy
        return when (lc) {
            'm', 'n' -> null // handled as strikethrough / underline on Java
            else -> BEDROCK_MATERIAL_COLORS[lc]
        }
    }

    fun stripCodes(text: String): String = text.replace(STRIP_REGEX, "")

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private fun parseHex6(s: String, start: Int): Int? {
        if (start + 6 > s.length) return null
        var value = 0
        for (i in 0 until 6) {
            val d = hexDigit(s[start + i])
            if (d < 0) return null
            value = (value shl 4) or d
        }
        return value
    }

    private fun parseBungeeHex(s: String, start: Int): Int? {
        // Expects: §x§R§R§G§G§B§B starting at '§' before 'x' (14 chars total)
        if (start + 14 > s.length) return null
        if (s[start] != '§' || s[start + 1].lowercaseChar() != 'x') return null
        var value = 0
        for (i in 0 until 6) {
            val secPos = start + 2 + i * 2
            if (s[secPos] != '§') return null
            val d = hexDigit(s[secPos + 1])
            if (d < 0) return null
            value = (value shl 4) or d
        }
        return value
    }

    fun parseLegacy(
        raw: String,
        initialColorRgb: Int? = null,
        initialBold: Boolean = false,
        initialItalic: Boolean = false,
        initialUnderlined: Boolean = false,
        initialStrikethrough: Boolean = false,
        bedrockPalette: Boolean = false
    ): List<ChatSpan> {
        if (raw.isEmpty()) return emptyList()
        val out = ArrayList<ChatSpan>(4)
        var color = initialColorRgb
        var bold = initialBold
        var italic = initialItalic
        var underlined = initialUnderlined
        var strikethrough = initialStrikethrough
        val buf = StringBuilder()

        fun flush() {
            if (buf.isNotEmpty()) {
                appendMerged(out, ChatSpan(buf.toString(), color, bold, italic, underlined, strikethrough))
                buf.setLength(0)
            }
        }

        var i = 0
        val len = raw.length
        while (i < len) {
            val ch = raw[i]
            if (ch == '§' && i + 1 < len) {
                val next = raw[i + 1].lowercaseChar()
                if (next == 'x') {
                    val rgb = parseBungeeHex(raw, i)
                    if (rgb != null) {
                        flush()
                        color = rgb
                        bold = false; italic = false; underlined = false; strikethrough = false
                        i += 14
                        continue
                    }
                } else if (next == '#') {
                    val rgb = parseHex6(raw, i + 2)
                    if (rgb != null) {
                        flush()
                        color = rgb
                        bold = false; italic = false; underlined = false; strikethrough = false
                        i += 8
                        continue
                    }
                } else if (next == 'r') {
                    flush()
                    color = null
                    bold = false; italic = false; underlined = false; strikethrough = false
                    i += 2
                    continue
                } else if (next == 'l') {
                    flush(); bold = true; i += 2; continue
                } else if (next == 'o') {
                    flush(); italic = true; i += 2; continue
                } else if (next == 'k') {
                    // Obfuscated text: skip code cleanly without leaking §k
                    i += 2; continue
                } else if (next == 'n' && !bedrockPalette) {
                    flush(); underlined = true; i += 2; continue
                } else if (next == 'm' && !bedrockPalette) {
                    flush(); strikethrough = true; i += 2; continue
                } else {
                    val rgb = legacyCodeToRgb(next, bedrockPalette = bedrockPalette)
                    if (rgb != null) {
                        flush()
                        color = rgb
                        bold = false; italic = false; underlined = false; strikethrough = false
                        i += 2
                        continue
                    }
                    if (next in '0'..'9' || next in 'a'..'z') {
                        // Strip unknown § code cleanly so raw characters never leak
                        i += 2
                        continue
                    }
                }
            }
            buf.append(ch)
            i++
        }
        flush()
        return out
    }

    fun fromAdventure(component: Component?): Pair<String, List<ChatSpan>> {
        if (component == null) return "" to emptyList()
        val out = ArrayList<ChatSpan>(8)

        fun resolveDeco(state: TextDecoration.State, inherited: Boolean): Boolean = when (state) {
            TextDecoration.State.TRUE -> true
            TextDecoration.State.FALSE -> false
            else -> inherited
        }

        fun walk(
            node: Component,
            inhColor: Int?,
            inhBold: Boolean,
            inhItalic: Boolean,
            inhUnderlined: Boolean,
            inhStrike: Boolean
        ) {
            val style = node.style()
            val curColor = style.color()?.value() ?: inhColor
            val curBold = resolveDeco(style.decoration(TextDecoration.BOLD), inhBold)
            val curItalic = resolveDeco(style.decoration(TextDecoration.ITALIC), inhItalic)
            val curUnderlined = resolveDeco(style.decoration(TextDecoration.UNDERLINED), inhUnderlined)
            val curStrike = resolveDeco(style.decoration(TextDecoration.STRIKETHROUGH), inhStrike)

            when (node) {
                is TextComponent -> {
                    val content = node.content()
                    if (content.isNotEmpty()) {
                        val parsed = parseLegacy(
                            raw = content,
                            initialColorRgb = curColor,
                            initialBold = curBold,
                            initialItalic = curItalic,
                            initialUnderlined = curUnderlined,
                            initialStrikethrough = curStrike,
                            bedrockPalette = false
                        )
                        parsed.forEach { appendMerged(out, it) }
                    }
                }
                is TranslatableComponent -> {
                    val key = node.key()
                    val template = TRANSLATION_TEMPLATES[key] ?: node.fallback()
                    val args = node.arguments()
                    if (!template.isNullOrEmpty()) {
                        var cursor = 0
                        var seqIdx = 0
                        val placeholderRegex = Regex("%(?:(\\d+)\\$)?s")
                        for (match in placeholderRegex.findAll(template)) {
                            if (match.range.first > cursor) {
                                val lit = template.substring(cursor, match.range.first)
                                parseLegacy(lit, curColor, curBold, curItalic, curUnderlined, curStrike, false)
                                    .forEach { appendMerged(out, it) }
                            }
                            val argIdx = match.groupValues[1].toIntOrNull()?.minus(1) ?: seqIdx++
                            val argComp = args.getOrNull(argIdx)?.asComponent()
                            if (argComp != null) {
                                walk(argComp, curColor, curBold, curItalic, curUnderlined, curStrike)
                            }
                            cursor = match.range.last + 1
                        }
                        if (cursor < template.length) {
                            val tail = template.substring(cursor)
                            parseLegacy(tail, curColor, curBold, curItalic, curUnderlined, curStrike, false)
                                .forEach { appendMerged(out, it) }
                        }
                    } else if (args.isNotEmpty()) {
                        args.forEachIndexed { idx, arg ->
                            if (idx > 0) appendMerged(out, ChatSpan(" ", curColor, curBold, curItalic, curUnderlined, curStrike))
                            walk(arg.asComponent(), curColor, curBold, curItalic, curUnderlined, curStrike)
                        }
                    } else {
                        appendMerged(out, ChatSpan(key, curColor, curBold, curItalic, curUnderlined, curStrike))
                    }
                }
            }

            for (child in node.children()) {
                walk(child, curColor, curBold, curItalic, curUnderlined, curStrike)
            }
        }

        return try {
            walk(component, null, false, false, false, false)
            val plain = out.joinToString("") { it.text }
            plain to out
        } catch (_: Throwable) {
            val fallback = stripCodes(component.toString())
            fallback to listOf(ChatSpan(fallback))
        }
    }

    fun mergeSpans(spans: List<ChatSpan>): List<ChatSpan> {
        if (spans.size <= 1) return spans
        val merged = ArrayList<ChatSpan>(spans.size)
        for (s in spans) appendMerged(merged, s)
        return merged
    }

    private fun appendMerged(list: MutableList<ChatSpan>, next: ChatSpan) {
        if (next.text.isEmpty()) return
        val last = list.lastOrNull()
        if (last != null &&
            last.colorRgb == next.colorRgb &&
            last.bold == next.bold &&
            last.italic == next.italic &&
            last.underlined == next.underlined &&
            last.strikethrough == next.strikethrough
        ) {
            list[list.lastIndex] = last.copy(text = last.text + next.text)
        } else {
            list.add(next)
        }
    }

    /**
     * Preserves true Minecraft color identity while guaranteeing readability on both
     * Carbon Obsidian (#151513 dark surface) and Warm Archival Paper (#FBF8F3 light surface).
     */
    fun adaptColorForTheme(rgb: Int, isDark: Boolean): Int {
        var r = (rgb shr 16) and 0xFF
        var g = (rgb shr 8) and 0xFF
        var b = rgb and 0xFF
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        if (isDark) {
            if (luma < 65f) {
                if (luma < 10f) {
                    // Pure black (§0) -> subtle cool charcoal-slate on dark surface
                    return 0x8A8A86
                }
                val boost = (92f / luma).coerceIn(1.0f, 3.2f)
                r = (r * boost).toInt().coerceIn(55, 255)
                g = (g * boost).toInt().coerceIn(55, 255)
                b = (b * boost).toInt().coerceIn(55, 255)
            }
        } else {
            if (luma > 180f) {
                val scale = if (luma > 235f) 0.56f else 0.66f
                // Keep warm tones slightly darker for paper contrast
                r = (r * scale).toInt().coerceIn(0, 200)
                g = (g * scale).toInt().coerceIn(0, 185)
                b = (b * scale).toInt().coerceIn(0, 205)
            }
        }
        return (r shl 16) or (g shl 8) or b
    }
}
