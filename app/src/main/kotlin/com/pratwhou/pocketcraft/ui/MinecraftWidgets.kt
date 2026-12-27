package com.pratwhou.pocketcraft.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pratwhou.pocketcraft.model.ChatSpan
import com.pratwhou.pocketcraft.model.InventorySlot
import com.pratwhou.pocketcraft.model.OpenContainer
import com.pratwhou.pocketcraft.model.ServerFormPrompt
import com.pratwhou.pocketcraft.protocol.MinecraftCatalog
import com.pratwhou.pocketcraft.protocol.MinecraftCatalog.ItemVisualKind
import com.pratwhou.pocketcraft.protocol.MinecraftChatFormatter
import com.pratwhou.pocketcraft.ui.theme.VeltTheme

/**
 * Renders true Minecraft in-game RGB / legacy / Bedrock material color spans with
 * theme-aware luminance adaptation so colors stay crisp on both Carbon Obsidian and Paper.
 */
@Composable
fun rememberStyledMinecraftText(
    plain: String,
    spans: List<ChatSpan>,
    defaultColor: Color,
    isDark: Boolean
): AnnotatedString = remember(plain, spans, defaultColor, isDark) {
    buildAnnotatedString {
        if (spans.isEmpty()) {
            append(plain)
        } else {
            for (span in spans) {
                val resolvedColor = if (span.colorRgb != null) {
                    val adapted = MinecraftChatFormatter.adaptColorForTheme(span.colorRgb, isDark)
                    Color(0xFF000000L or adapted.toLong())
                } else {
                    defaultColor
                }
                val decorations = mutableListOf<TextDecoration>()
                if (span.underlined) decorations.add(TextDecoration.Underline)
                if (span.strikethrough) decorations.add(TextDecoration.LineThrough)
                val start = length
                append(span.text)
                addStyle(
                    style = SpanStyle(
                        color = resolvedColor,
                        fontWeight = if (span.bold) FontWeight.Bold else null,
                        fontStyle = if (span.italic) FontStyle.Italic else null,
                        textDecoration = if (decorations.isNotEmpty()) TextDecoration.combine(decorations) else null
                    ),
                    start = start,
                    end = length
                )
            }
        }
    }
}

/**
 * Redesigned authentic VeltLauncher "VL Emerald Crest" vector brand mark.
 * Drawn directly in Compose Canvas — zero raster assets, razor-sharp at any DPI.
 */
@Composable
fun VeltLogoMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val sx = size.width / 108f
        val sy = size.height / 108f
        fun poly(color: Color, vararg pts: Pair<Float, Float>) {
            val p = Path()
            pts.forEachIndexed { idx, (x, y) ->
                if (idx == 0) p.moveTo(x * sx, y * sy) else p.lineTo(x * sx, y * sy)
            }
            p.close()
            drawPath(p, color = color)
        }
        drawRect(Color(0xFF141619))
        poly(Color(0xFF3A414F), 20f to 10f, 88f to 10f, 98f to 20f, 98f to 88f, 88f to 98f, 20f to 98f, 10f to 88f, 10f to 20f)
        poly(Color(0xFF1E2228), 23f to 13f, 85f to 13f, 95f to 23f, 95f to 85f, 85f to 95f, 23f to 95f, 13f to 85f, 13f to 23f)
        poly(Color(0xFF47B840), 26f to 10f, 82f to 10f, 77f to 15f, 31f to 15f)
        poly(Color(0xFF0D0F12), 28f to 35f, 39.5f to 35f, 54.5f to 71f, 69.5f to 35f, 81f to 35f, 64.5f to 75f, 82f to 75f, 78.5f to 83.5f, 49f to 83.5f)
        poly(Color(0xFFF3F3EE), 26f to 33f, 37.5f to 33f, 53f to 69f, 68.5f to 33f, 80f to 33f, 62.8f to 72.5f, 80f to 72.5f, 76.5f to 81f, 47.5f to 81f)
        poly(Color(0xFF47B840), 53f to 19.5f, 65.5f to 34.5f, 58.8f to 34.5f, 53f to 27.6f, 47.2f to 34.5f, 40.5f to 34.5f)
        poly(Color(0xFF66D45E), 53f to 19.5f, 65.5f to 34.5f, 62.2f to 34.5f, 53f to 23.5f, 43.8f to 34.5f, 40.5f to 34.5f)
        poly(Color(0xFF47B840), 53f to 38f, 58.5f to 44.5f, 53f to 51f, 47.5f to 44.5f)
        poly(Color(0xFF66D45E), 53f to 38f, 58.5f to 44.5f, 53f to 44.5f)
        poly(Color(0xFFE8B339), 53f to 16f, 55.4f to 19f, 53f to 22f, 50.6f to 19f)
    }
}

/**
 * Ultra-lightweight procedural pixel-art Minecraft item icon drawn on a virtual 8×8 grid.
 * Zero PNG/WebP assets — keeps APK footprint tiny while looking unmistakably Minecrafty.
 */
@Composable
fun MinecraftItemIcon(
    name: String,
    enchanted: Boolean = false,
    material: String = "",
    modifier: Modifier = Modifier,
    headTextureUrl: String = ""
) {
    val realTex = rememberMinecraftTexture(name = name, material = material, headTextureUrl = headTextureUrl)
    if (realTex != null) {
        val fq = if (realTex.width > 32) FilterQuality.Low else FilterQuality.None
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Image(
                bitmap = realTex,
                contentDescription = null,
                filterQuality = fq,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            if (enchanted) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x30A855FF))
                )
            }
        }
        return
    }
    val spec = remember(name, material) { MinecraftCatalog.classifyItem(name, material) }
    val p = remember(spec.primaryRgb) { Color(0xFF000000L or spec.primaryRgb.toLong()) }
    val s = remember(spec.secondaryRgb) { Color(0xFF000000L or spec.secondaryRgb.toLong()) }
    val handle = remember { Color(0xFF7D5631) }
    val outline = remember { Color(0xFF1A1916) }
    val glint = remember { Color(0xFFD0A2FF) }
    val highlight = remember { Color(0x66FFFFFF) }
    val shadow = remember { Color(0x44000000) }

    Canvas(modifier = modifier) {
        val u = size.minDimension / 8f
        val offX = (size.width - u * 8f) / 2f
        val offY = (size.height - u * 8f) / 2f

        fun px(x: Int, y: Int, w: Int = 1, h: Int = 1, col: Color) {
            drawRect(
                color = col,
                topLeft = Offset(offX + x * u, offY + y * u),
                size = Size(w * u + 0.35f, h * u + 0.35f)
            )
        }

        when (spec.kind) {
            ItemVisualKind.SWORD -> {
                px(6, 0, 2, 2, p)
                px(5, 1, 2, 2, p)
                px(4, 2, 2, 2, p)
                px(3, 3, 2, 2, p)
                px(6, 0, 1, 1, highlight)
                px(1, 3, 1, 1, s); px(2, 4, 2, 1, s); px(4, 5, 1, 1, s)
                px(1, 5, 2, 2, handle)
                px(0, 6, 2, 2, outline)
                px(0, 7, 1, 1, s)
            }
            ItemVisualKind.PICKAXE -> {
                px(1, 1, 5, 1, p); px(5, 2, 2, 1, p); px(6, 3, 1, 3, p)
                px(2, 1, 3, 1, highlight)
                px(4, 2, 1, 1, handle); px(3, 3, 1, 1, handle)
                px(2, 4, 1, 1, handle); px(1, 5, 1, 1, handle); px(0, 6, 1, 2, handle)
            }
            ItemVisualKind.AXE -> {
                px(2, 1, 3, 1, p); px(3, 2, 3, 2, p); px(4, 4, 2, 1, p)
                px(2, 1, 2, 1, highlight)
                px(3, 3, 1, 1, handle); px(2, 4, 1, 1, handle); px(1, 5, 1, 2, handle); px(0, 6, 1, 2, handle)
            }
            ItemVisualKind.SHOVEL -> {
                px(5, 0, 3, 3, p); px(5, 0, 1, 1, highlight)
                px(4, 3, 1, 1, handle); px(3, 4, 1, 1, handle); px(2, 5, 1, 1, handle); px(1, 6, 1, 2, handle)
            }
            ItemVisualKind.HOE -> {
                px(2, 1, 4, 2, p); px(2, 1, 3, 1, highlight)
                px(4, 3, 1, 1, handle); px(3, 4, 1, 1, handle); px(2, 5, 1, 1, handle); px(1, 6, 1, 2, handle)
            }
            ItemVisualKind.BOW -> {
                px(2, 0, 2, 1, handle); px(4, 1, 1, 1, handle); px(5, 2, 1, 4, handle)
                px(4, 6, 1, 1, handle); px(2, 7, 2, 1, handle)
                px(2, 1, 1, 6, Color(0xFFDCD8CE))
                px(3, 3, 2, 1, s)
            }
            ItemVisualKind.HELMET -> {
                px(1, 2, 6, 4, p); px(2, 1, 4, 1, p)
                px(2, 1, 3, 1, highlight)
                px(2, 4, 4, 2, Color(0xFF1F1E1B))
                px(3, 3, 2, 1, s)
            }
            ItemVisualKind.CHESTPLATE -> {
                px(0, 1, 3, 2, p); px(5, 1, 3, 2, p)
                px(1, 2, 6, 5, p); px(2, 2, 4, 1, highlight)
                px(3, 1, 2, 1, Color(0xFF1F1E1B))
                px(2, 6, 4, 1, shadow)
            }
            ItemVisualKind.LEGGINGS -> {
                px(1, 1, 6, 2, p)
                px(1, 3, 2, 4, p); px(5, 3, 2, 4, p)
                px(2, 1, 4, 1, highlight)
                px(1, 6, 2, 1, shadow); px(5, 6, 2, 1, shadow)
            }
            ItemVisualKind.BOOTS -> {
                px(0, 4, 3, 3, p); px(5, 4, 3, 3, p)
                px(1, 2, 2, 2, p); px(5, 2, 2, 2, p)
                px(0, 6, 3, 1, shadow); px(5, 6, 3, 1, shadow)
            }
            ItemVisualKind.SHIELD -> {
                px(1, 0, 6, 6, handle); px(2, 1, 4, 4, Color(0xFFC0C4CA))
                px(2, 6, 4, 1, handle); px(3, 7, 2, 1, handle)
                px(1, 0, 6, 1, Color(0xFFC0C4CA))
            }
            ItemVisualKind.TOTEM -> {
                px(2, 0, 4, 3, p); px(1, 3, 6, 2, p); px(2, 5, 4, 3, p)
                px(2, 1, 1, 1, s); px(5, 1, 1, 1, s)
                px(3, 3, 2, 2, highlight)
            }
            ItemVisualKind.APPLE -> {
                px(3, 0, 2, 1, handle); px(5, 0, 1, 1, Color(0xFF47A036))
                px(2, 1, 4, 1, p); px(1, 2, 6, 4, p); px(2, 6, 4, 1, p)
                px(2, 2, 1, 2, highlight); px(5, 5, 1, 1, shadow)
            }
            ItemVisualKind.FOOD -> {
                px(1, 2, 6, 4, p); px(2, 1, 4, 1, p); px(2, 6, 4, 1, shadow)
                px(2, 2, 2, 1, highlight); px(4, 4, 2, 1, s)
            }
            ItemVisualKind.POTION -> {
                px(3, 0, 2, 1, handle); px(2, 1, 4, 1, Color(0xFFD6E4EC))
                px(3, 2, 2, 1, Color(0xFFD6E4EC))
                px(1, 3, 6, 4, Color(0xFFD6E4EC))
                px(2, 4, 4, 3, p); px(2, 7, 4, 1, Color(0xFFD6E4EC))
                px(2, 4, 1, 2, highlight)
            }
            ItemVisualKind.PEARL -> {
                px(2, 1, 4, 6, p); px(1, 2, 6, 4, p)
                px(2, 2, 2, 2, Color(0xFF6CF0D6))
                px(5, 5, 1, 1, shadow)
            }
            ItemVisualKind.INGOT -> {
                px(1, 3, 6, 3, p); px(2, 2, 4, 1, p)
                px(2, 2, 3, 1, highlight); px(1, 5, 6, 1, shadow)
            }
            ItemVisualKind.GEM -> {
                px(3, 0, 2, 1, p); px(2, 1, 4, 2, p); px(1, 3, 6, 2, p)
                px(2, 5, 4, 2, p); px(3, 7, 2, 1, s)
                px(2, 2, 2, 2, highlight)
            }
            ItemVisualKind.BOOK -> {
                px(1, 1, 6, 6, p); px(2, 2, 4, 4, Color(0xFFEFEAE0))
                px(1, 1, 1, 6, s); px(3, 3, 2, 1, s); px(3, 5, 2, 1, s)
            }
            ItemVisualKind.CHEST -> {
                px(1, 1, 6, 6, p); px(1, 3, 6, 1, outline)
                px(3, 3, 2, 2, Color(0xFFD8D8DC))
                px(1, 1, 6, 1, highlight); px(1, 6, 6, 1, shadow)
                px(2, 2, 4, 1, s)
            }
            ItemVisualKind.TORCH -> {
                px(3, 3, 2, 5, handle)
                px(3, 1, 2, 2, p); px(3, 0, 2, 1, Color(0xFFFFF0A6))
            }
            ItemVisualKind.BUCKET -> {
                px(1, 2, 6, 5, Color(0xFFB5BAC2)); px(2, 6, 4, 1, Color(0xFF7D838C))
                px(2, 1, 4, 2, s); px(1, 2, 1, 3, highlight)
            }
            ItemVisualKind.COMPASS -> {
                px(2, 1, 4, 6, Color(0xFFA8AEB8)); px(1, 2, 6, 4, Color(0xFFA8AEB8))
                px(2, 2, 4, 4, Color(0xFF28282C))
                px(3, 2, 2, 2, p); px(3, 4, 1, 1, Color(0xFFEFEAE0))
            }
            ItemVisualKind.GLASS_PANE -> {
                px(0, 0, 8, 8, p.copy(alpha = 0.28f))
                px(0, 0, 8, 1, s.copy(alpha = 0.45f))
                px(0, 0, 1, 8, s.copy(alpha = 0.45f))
                px(7, 0, 1, 8, Color(0x28000000))
                px(0, 7, 8, 1, Color(0x28000000))
            }
            ItemVisualKind.BARRIER -> {
                px(0, 0, 8, 1, p); px(0, 7, 8, 1, p)
                px(0, 0, 1, 8, p); px(7, 0, 1, 8, p)
                px(1, 1, 2, 2, p); px(2, 2, 2, 2, p); px(3, 3, 2, 2, p); px(4, 4, 2, 2, p); px(5, 5, 2, 2, p)
                px(5, 1, 2, 2, p); px(4, 2, 2, 2, p); px(2, 4, 2, 2, p); px(1, 5, 2, 2, p)
            }
            ItemVisualKind.ARROW -> {
                px(6, 0, 2, 2, Color(0xFFCED4DA)); px(5, 1, 2, 1, Color(0xFF9AA3AD))
                px(4, 2, 1, 1, handle); px(3, 3, 1, 1, handle); px(2, 4, 1, 1, handle)
                px(1, 5, 2, 1, Color(0xFFF3F3EE)); px(0, 6, 2, 2, Color(0xFFDCD8CE))
            }
            ItemVisualKind.BLOCK -> {
                // Crisp 3D-beveled Minecraft block cube
                px(1, 1, 6, 6, p)
                px(1, 1, 6, 2, s)
                px(1, 1, 6, 1, highlight)
                px(1, 6, 6, 1, shadow)
                px(6, 1, 1, 6, shadow)
            }
            ItemVisualKind.GENERIC -> {
                px(2, 2, 4, 4, p); px(2, 2, 4, 1, highlight); px(5, 5, 1, 1, shadow)
            }
        }

        if (enchanted) {
            px(6, 0, 1, 1, glint)
            px(0, 0, 1, 1, glint.copy(alpha = 0.75f))
            px(7, 1, 1, 1, glint.copy(alpha = 0.75f))
        }
    }
}

/**
 * Interactive Bedrock Modal/Simple Server Form dialog (sent via ModalFormRequestPacket).
 */
@Composable
fun ServerFormDialog(
    form: ServerFormPrompt,
    onSelect: (responseJson: String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = VeltTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface1,
        shape = RoundedCornerShape(3.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = form.title,
                    color = c.inkPrimary,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "SERVER FORM #${form.formId}",
                    color = c.inkMuted,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (form.content.isNotBlank()) {
                    Text(
                        text = form.content,
                        color = c.inkSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
                form.buttons.forEachIndexed { idx, label ->
                    if (idx == 0) {
                        Button(
                            onClick = { onSelect(if (form.isModal) "true" else idx.toString()) },
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                            shape = RoundedCornerShape(2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onSelect(if (form.isModal) "false" else idx.toString()) },
                            border = BorderStroke(1.dp, c.hairlineStrong),
                            shape = RoundedCornerShape(2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, color = c.inkPrimary, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Dismiss", color = c.inkSecondary, fontSize = 12.sp)
            }
        }
    )
}

/**
 * Classic Minecraft 10-Heart + 10-Drumstick pixel-art vitals strip (zero bitmaps).
 */
@Composable
fun MinecraftVitalsBar(
    health: Float,
    maxHealth: Float,
    food: Int,
    modifier: Modifier = Modifier
) {
    val heartUnits = ((health / maxHealth.coerceAtLeast(1f)) * 20f).coerceIn(0f, 20f)
    val foodUnits = food.coerceIn(0, 20)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 10 Minecraft Hearts (left)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 10) {
                val fill = (heartUnits - i * 2f).coerceIn(0f, 2f)
                Canvas(modifier = Modifier.size(13.dp)) {
                    val u = size.minDimension / 9f
                    fun px(x: Int, y: Int, w: Int = 1, h: Int = 1, col: Color) {
                        drawRect(col, Offset(x * u, y * u), Size(w * u + 0.3f, h * u + 0.3f))
                    }
                    val outline = Color(0xFF151515)
                    val empty = Color(0xFF3A3434)
                    val red = Color(0xFFE52521)
                    val redDark = Color(0xFFB31917)
                    val shine = Color(0xFFFFA0A0)

                    // Outer black heart silhouette
                    px(1, 0, 2, 1, outline); px(6, 0, 2, 1, outline)
                    px(0, 1, 1, 3, outline); px(3, 1, 1, 1, outline); px(5, 1, 1, 1, outline); px(8, 1, 1, 3, outline)
                    px(4, 2, 1, 1, outline)
                    px(1, 4, 1, 1, outline); px(7, 4, 1, 1, outline)
                    px(2, 5, 1, 1, outline); px(6, 5, 1, 1, outline)
                    px(3, 6, 1, 1, outline); px(5, 6, 1, 1, outline)
                    px(4, 7, 1, 1, outline)

                    // Empty base interior
                    px(1, 1, 2, 3, empty); px(5, 1, 3, 3, empty); px(3, 2, 2, 2, empty)
                    px(2, 4, 5, 1, empty); px(3, 5, 3, 1, empty); px(4, 6, 1, 1, empty)

                    // Filled left half
                    if (fill >= 0.5f) {
                        px(1, 1, 2, 3, red); px(3, 2, 1, 2, red)
                        px(2, 4, 2, 1, redDark); px(3, 5, 1, 1, redDark)
                        px(4, 2, 1, 4, if (fill >= 1.5f) red else empty)
                        px(4, 6, 1, 1, if (fill >= 1.5f) redDark else empty)
                        px(2, 2, 1, 1, shine)
                    }
                    // Filled right half
                    if (fill >= 1.5f) {
                        px(5, 1, 3, 3, red); px(4, 2, 1, 2, red)
                        px(4, 4, 3, 1, redDark); px(4, 5, 2, 1, redDark); px(4, 6, 1, 1, redDark)
                    }
                }
            }
        }

        // 10 Minecraft Hunger Drumsticks (right)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 10) {
                val fill = (foodUnits - (9 - i) * 2).coerceIn(0, 2)
                Canvas(modifier = Modifier.size(13.dp)) {
                    val u = size.minDimension / 9f
                    fun px(x: Int, y: Int, w: Int = 1, h: Int = 1, col: Color) {
                        drawRect(col, Offset(x * u, y * u), Size(w * u + 0.3f, h * u + 0.3f))
                    }
                    val outline = Color(0xFF151515)
                    val empty = Color(0xFF3A3530)
                    val meat = Color(0xFFC4783A)
                    val meatDark = Color(0xFF8C4E22)
                    val shine = Color(0xFFE6A86E)
                    val bone = Color(0xFFE8DFD0)

                    // Drumstick outline
                    px(1, 1, 4, 1, outline); px(0, 2, 1, 3, outline); px(5, 2, 1, 2, outline)
                    px(1, 5, 3, 1, outline); px(4, 4, 2, 1, outline)
                    // Bone handle
                    px(5, 5, 2, 1, outline); px(6, 6, 2, 2, outline)
                    px(5, 5, 1, 1, if (fill > 0) bone else empty)
                    px(6, 6, 1, 1, if (fill > 0) bone else empty)
                    // Meat body
                    px(1, 2, 4, 2, empty); px(1, 4, 3, 1, empty)
                    if (fill >= 1) {
                        px(1, 2, 2, 2, meat); px(1, 4, 2, 1, meatDark)
                        px(2, 2, 1, 1, shine)
                    }
                    if (fill >= 2) {
                        px(3, 2, 2, 2, meat); px(3, 4, 1, 1, meatDark)
                    }
                }
            }
        }
    }
}

/**
 * Authentic in-game Minecraft Chest GUI dialog for /shop, /tpa, /ah, /warps, /kits, etc.
 * Features full-width beveled chest container, recessed square slots, quiet filler glass panes,
 * dark-purple in-game item tooltips with colored lore, 1-TAP / PEEK toggle, and optional MY INV drawer.
 */
@Composable
fun MinecraftBevelPanel(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .background(Color(0xFFC6C6C6))
            .border(2.dp, Color(0xFF111111))
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val o = 2.dp.toPx()
            val b = 2.5.dp.toPx()
            // Top & Left crisp white highlight bevel
            drawRect(Color(0xFFFFFFFF), Offset(o, o), Size(size.width - o * 2, b))
            drawRect(Color(0xFFFFFFFF), Offset(o, o), Size(b, size.height - o * 2))
            // Bottom & Right dark stone shadow bevel
            drawRect(Color(0xFF555555), Offset(o, size.height - o - b), Size(size.width - o * 2, b))
            drawRect(Color(0xFF555555), Offset(size.width - o - b, o), Size(b, size.height - o * 2))
        }
        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            content()
        }
    }
}

@Composable
fun MinecraftStoneButton(
    text: String,
    active: Boolean = false,
    danger: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = when {
        danger -> Color(0xFFA04343)
        active -> Color(0xFF6B8E5E)
        else -> Color(0xFF9E9E9E)
    }
    val hi = when {
        danger -> Color(0xFFD97C7C)
        active -> Color(0xFF9AD188)
        else -> Color(0xFFDADADA)
    }
    val sh = when {
        danger -> Color(0xFF5D2121)
        active -> Color(0xFF3E5935)
        else -> Color(0xFF555555)
    }
    Box(
        modifier = modifier
            .background(bg)
            .border(1.dp, Color(0xFF1A1A1A))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val o = 1.dp.toPx()
            val b = 1.5.dp.toPx()
            drawRect(hi, Offset(o, o), Size(size.width - o * 2, b))
            drawRect(hi, Offset(o, o), Size(b, size.height - o * 2))
            drawRect(sh, Offset(o, size.height - o - b), Size(size.width - o * 2, b))
            drawRect(sh, Offset(size.width - o - b, o), Size(b, size.height - o * 2))
        }
        Box(modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
            Text(
                text = text,
                color = Color(0xFF282828),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset(x = 0.8.dp, y = 0.8.dp)
            )
            Text(
                text = text,
                color = Color(0xFFFFFFFF),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun MinecraftTooltipBox(
    item: InventorySlot,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    footerContent: (@Composable () -> Unit)? = null
) {
    val itemTitle = rememberStyledMinecraftText(
        plain = MinecraftCatalog.sanitizeUiText(item.name).ifBlank { "Item" },
        spans = item.displaySpans,
        defaultColor = Color(0xFFFFFFFF),
        isDark = true
    )
    val borderBrush = Brush.verticalGradient(
        listOf(Color(0xFF5000FF), Color(0xFF28007F))
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xF0100010), RoundedCornerShape(2.dp))
            .border(1.5.dp, Color(0xFF0A000E), RoundedCornerShape(2.dp))
            .padding(1.5.dp)
            .border(1.5.dp, borderBrush, RoundedCornerShape(1.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 190.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = itemTitle,
                color = Color(0xFFFFFFFF),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Color(0xFFAAAAAA),
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            for (i in item.lore.indices) {
                val linePlain = item.lore[i]
                val lineSpans = item.loreSpans.getOrNull(i).orEmpty()
                val styledLore = rememberStyledMinecraftText(
                    plain = linePlain,
                    spans = lineSpans,
                    defaultColor = Color(0xFFAA00AA),
                    isDark = true
                )
                Text(styledLore, fontSize = 10.5.sp, lineHeight = 13.5.sp)
            }
            if (item.maxDamage > 0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Durability: ${item.maxDamage - item.damage} / ${item.maxDamage}",
                    color = if ((item.maxDamage - item.damage).toFloat() / item.maxDamage > 0.3f) Color(0xFFAAAAAA) else Color(0xFFFF5555),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (footerContent != null) {
                Spacer(Modifier.height(5.dp))
                footerContent()
            }
        }
    }
}

/**
 * 1-to-1 authentic vanilla Minecraft Chest GUI for /shop, /tpa, /ah, /warps, /kits, etc.
 * Features classic #C6C6C6 beveled frame, zero-gap #8B8B8B recessed square slots,
 * real 3D 1.21.11 renders & custom player heads, drop-shadowed stack counts,
 * purple gradient-bordered scrollable tooltips with ALL lore lines, and always-visible Java inventory.
 */
@Composable
fun ServerContainerDialog(
    container: OpenContainer,
    onClickSlot: (slot: Int, rightClick: Boolean, shiftClick: Boolean) -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    playerInventory: Map<Int, InventorySlot> = emptyMap(),
    isBedrock: Boolean = false
) {
    var oneTap by remember(container.containerId) { mutableStateOf(true) }
    var showPlayerInv by remember(container.containerId) { mutableStateOf(true) }
    var selectedSlot by remember(container.containerId) { mutableStateOf<Int?>(null) }

    val slotBg = Color(0xFF8B8B8B)
    val slotTop = Color(0xFF373737)
    val slotBot = Color(0xFFFFFFFF)

    val titleStyled = rememberStyledMinecraftText(
        plain = MinecraftCatalog.sanitizeUiText(container.title).ifBlank { "Chest" },
        spans = container.titleSpans,
        defaultColor = Color(0xFF404040),
        isDark = false
    )

    Dialog(
        onDismissRequest = onMinimize,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MinecraftBevelPanel(modifier = Modifier.fillMaxWidth(0.96f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Classic Minecraft Chest header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = titleStyled,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isBedrock && playerInventory.isNotEmpty()) {
                            MinecraftStoneButton(
                                text = "INV",
                                active = showPlayerInv,
                                onClick = { showPlayerInv = !showPlayerInv }
                            )
                        }
                        MinecraftStoneButton(
                            text = if (oneTap) "TAP" else "PEEK",
                            active = oneTap,
                            onClick = { oneTap = !oneTap }
                        )
                        MinecraftStoneButton(
                            text = "×",
                            danger = true,
                            onClick = onClose
                        )
                    }
                }

                // Zero-gap 9-column authentic Minecraft Chest slot grid
                val rows = ((container.slotCount.coerceAtLeast(9)) + 8) / 9
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            for (col in 0..8) {
                                val sIdx = r * 9 + col
                                if (sIdx < container.slotCount) {
                                    val item = container.slots[sIdx]
                                    val isFiller = item != null && MinecraftCatalog.isFillerSlot(item)
                                    val isSel = selectedSlot == sIdx && !isFiller
                                    MinecraftChestSlot(
                                        item = item,
                                        isFiller = isFiller,
                                        isSelected = isSel,
                                        slotBg = slotBg,
                                        slotTop = slotTop,
                                        slotBot = slotBot,
                                        accentColor = Color(0xFFFFFFFF),
                                        modifier = Modifier.weight(1f).aspectRatio(1f),
                                        onClick = {
                                            if (item != null && !isFiller) {
                                                selectedSlot = sIdx
                                                if (oneTap) {
                                                    onClickSlot(sIdx, false, false)
                                                }
                                            }
                                        }
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f).aspectRatio(1f))
                                }
                            }
                        }
                    }
                }

                // Authentic dark-purple tooltip directly below chest grid (ALL lore lines, scrollable!)
                val selItem = selectedSlot?.let { container.slots[it] }?.takeUnless { MinecraftCatalog.isFillerSlot(it) }
                if (selItem != null) {
                    MinecraftTooltipBox(
                        item = selItem,
                        footerContent = if (!oneTap) {
                            {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MinecraftStoneButton("Left Click", active = true) { onClickSlot(selItem.slot, false, false) }
                                    MinecraftStoneButton("Shift Click") { onClickSlot(selItem.slot, false, true) }
                                    MinecraftStoneButton("Right Click") { onClickSlot(selItem.slot, true, false) }
                                }
                            }
                        } else null
                    )
                }

                // Classic always-visible Player Inventory inside Java Chest GUIs (just like real Minecraft!)
                if (!isBedrock && showPlayerInv) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Inventory",
                        color = Color(0xFF404040),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        for (r in 0..2) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                                for (col in 0..8) {
                                    val pIdx = 9 + r * 9 + col
                                    val item = playerInventory[pIdx]
                                    val containerClickIdx = container.slotCount + (pIdx - 9)
                                    MinecraftChestSlot(
                                        item = item,
                                        isFiller = false,
                                        isSelected = false,
                                        slotBg = slotBg,
                                        slotTop = slotTop,
                                        slotBot = slotBot,
                                        accentColor = Color(0xFFFFFFFF),
                                        modifier = Modifier.weight(1f).aspectRatio(1f),
                                        onClick = {
                                            if (item != null) onClickSlot(containerClickIdx, false, false)
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            for (col in 0..8) {
                                val pIdx = 36 + col
                                val item = playerInventory[pIdx]
                                val containerClickIdx = container.slotCount + (pIdx - 9)
                                MinecraftChestSlot(
                                    item = item,
                                    isFiller = false,
                                    isSelected = false,
                                    slotBg = slotBg,
                                    slotTop = slotTop,
                                    slotBot = slotBot,
                                    accentColor = Color(0xFFFFFFFF),
                                    modifier = Modifier.weight(1f).aspectRatio(1f),
                                    onClick = {
                                        if (item != null) onClickSlot(containerClickIdx, false, false)
                                    }
                                )
                            }
                        }
                    }
                }

                // Minimal classic footer strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (oneTap) "Tap item to click" else "PEEK: tap to inspect",
                        color = Color(0xFF404040),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    MinecraftStoneButton("Minimize", onClick = onMinimize)
                }
            }
        }
    }
}

@Composable
fun MinecraftChestSlot(
    item: InventorySlot?,
    isFiller: Boolean,
    isSelected: Boolean,
    slotBg: Color = Color(0xFF8B8B8B),
    slotTop: Color = Color(0xFF373737),
    slotBot: Color = Color(0xFFFFFFFF),
    accentColor: Color = Color(0xFFFFFFFF),
    modifier: Modifier = Modifier,
    enabled: Boolean = item != null && !isFiller,
    dimmed: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .background(slotBg)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        // Authentic Minecraft recessed slot bevel (dark top-left #373737, white bottom-right #FFFFFF)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val b = 1.5.dp.toPx()
            drawRect(slotTop, Offset.Zero, Size(size.width, b))
            drawRect(slotTop, Offset.Zero, Size(b, size.height))
            drawRect(slotBot, Offset(0f, size.height - b), Size(size.width, b))
            drawRect(slotBot, Offset(size.width - b, 0f), Size(b, size.height))
            if (isSelected) {
                drawRect(Color(0x55FFFFFF), Offset(b, b), Size(size.width - b * 2, size.height - b * 2))
                val fb = 2.dp.toPx()
                drawRect(accentColor, Offset.Zero, Size(size.width, fb))
                drawRect(accentColor, Offset(0f, size.height - fb), Size(size.width, fb))
                drawRect(accentColor, Offset.Zero, Size(fb, size.height))
                drawRect(accentColor, Offset(size.width - fb, 0f), Size(fb, size.height))
            }
        }
        if (item != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (dimmed) 6.dp else 2.5.dp),
                contentAlignment = Alignment.Center
            ) {
                MinecraftItemIcon(
                    name = item.name,
                    enchanted = item.enchanted && !isFiller,
                    material = item.material,
                    headTextureUrl = item.headTextureUrl,
                    modifier = Modifier.fillMaxSize()
                )
                if (!isFiller && item.maxDamage > 0 && item.damage > 0) {
                    val frac = (1f - item.damage.toFloat() / item.maxDamage.toFloat()).coerceIn(0f, 1f)
                    val barColor = when {
                        frac > 0.5f -> Color(0xFF55FF55)
                        frac > 0.2f -> Color(0xFFFFFF55)
                        else -> Color(0xFFFF5555)
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(0.84f)
                            .height(2.5.dp)
                            .background(Color(0xFF000000))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .height(1.5.dp)
                                .background(barColor)
                        )
                    }
                }
                if (!isFiller && item.count > 1) {
                    // Authentic Minecraft stack count: white bold text with #3F3F3F drop-shadow, NO black box!
                    Box(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 1.dp, bottom = 0.dp)) {
                        Text(
                            text = "${item.count}",
                            color = Color(0xFF3F3F3F),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.offset(x = 1.dp, y = 1.dp)
                        )
                        Text(
                            text = "${item.count}",
                            color = Color(0xFFFFFFFF),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
