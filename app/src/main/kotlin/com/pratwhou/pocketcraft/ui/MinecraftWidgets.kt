package com.pratwhou.pocketcraft.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Color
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
 * Ultra-lightweight procedural pixel-art Minecraft item icon drawn on a virtual 8×8 grid.
 * Zero PNG/WebP assets — keeps APK footprint tiny while looking unmistakably Minecrafty.
 */
@Composable
fun MinecraftItemIcon(
    name: String,
    enchanted: Boolean = false,
    modifier: Modifier = Modifier
) {
    val spec = remember(name) { MinecraftCatalog.classifyItem(name) }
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
 * Auto-opening Minecraft Chest GUI modal for /tpa confirmations, /shop, /ah, /warps, /kits, etc.
 * Features 1-TAP CLICK mode (ON by default) so tapping a Green Glass / Accept slot fires immediately!
 */
@Composable
fun ServerContainerDialog(
    container: OpenContainer,
    onClickSlot: (slot: Int, rightClick: Boolean, shiftClick: Boolean) -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit
) {
    val c = VeltTheme.colors
    var oneTap by remember(container.containerId) { mutableStateOf(true) }
    var selectedSlot by remember(container.containerId) { mutableStateOf<Int?>(null) }
    val titleStyled = rememberStyledMinecraftText(
        plain = container.title,
        spans = container.titleSpans,
        defaultColor = c.inkPrimary,
        isDark = c.isDark
    )

    AlertDialog(
        onDismissRequest = onMinimize,
        containerColor = c.surface1,
        shape = RoundedCornerShape(3.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleStyled,
                        color = c.inkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "SERVER GUI #${container.containerId} · ${container.slotCount} SLOTS",
                        color = c.inkMuted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .clickable { oneTap = !oneTap },
                    color = if (oneTap) c.accentBg else c.surface2,
                    border = BorderStroke(1.dp, if (oneTap) c.accent else c.hairlineStrong),
                    shape = RoundedCornerShape(2.dp)
                ) {
                    Text(
                        text = if (oneTap) "1-TAP" else "INSPECT",
                        color = if (oneTap) c.accent else c.inkSecondary,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val rows = (container.slotCount + 8) / 9
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            for (col in 0..8) {
                                val sIdx = r * 9 + col
                                if (sIdx < container.slotCount) {
                                    val item = container.slots[sIdx]
                                    val isSel = selectedSlot == sIdx
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (isSel) c.accentBg else if (item != null) c.surface2 else c.canvas)
                                            .border(
                                                if (isSel) 1.5.dp else 1.dp,
                                                when {
                                                    isSel -> c.accent
                                                    item?.enchanted == true -> Color(0xFF9A5CC6)
                                                    else -> c.hairline
                                                },
                                                RoundedCornerShape(2.dp)
                                            )
                                            .clickable {
                                                selectedSlot = sIdx
                                                if (oneTap && item != null) {
                                                    onClickSlot(sIdx, false, false)
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (item != null) {
                                            Box(modifier = Modifier.fillMaxSize().padding(2.dp)) {
                                                MinecraftItemIcon(
                                                    name = item.name,
                                                    enchanted = item.enchanted,
                                                    modifier = Modifier.fillMaxSize().padding(1.dp)
                                                )
                                                if (item.count > 1) {
                                                    Text(
                                                        text = "${item.count}",
                                                        color = c.inkPrimary,
                                                        fontSize = 7.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = FontFamily.Monospace,
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .background(c.canvas.copy(alpha = 0.85f), RoundedCornerShape(1.dp))
                                                            .padding(horizontal = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                val item = selectedSlot?.let { container.slots[it] }
                if (item != null) {
                    val itemTitle = rememberStyledMinecraftText(
                        plain = item.name,
                        spans = item.displaySpans,
                        defaultColor = c.inkPrimary,
                        isDark = c.isDark
                    )
                    Surface(
                        color = c.canvas,
                        border = BorderStroke(1.dp, c.hairlineStrong),
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(itemTitle, color = c.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            item.lore.take(4).forEach { l ->
                                Text(l, color = c.inkSecondary, fontSize = 10.sp, lineHeight = 13.sp)
                            }
                            if (!oneTap) {
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "Click" to { onClickSlot(item.slot, false, false) },
                                        "Shift" to { onClickSlot(item.slot, false, true) },
                                        "Right" to { onClickSlot(item.slot, true, false) }
                                    ).forEach { (lbl, act) ->
                                        Surface(
                                            modifier = Modifier.clip(RoundedCornerShape(2.dp)).clickable(onClick = act),
                                            color = if (lbl == "Click") c.accentBg else c.surface2,
                                            border = BorderStroke(1.dp, if (lbl == "Click") c.accent else c.hairlineStrong),
                                            shape = RoundedCornerShape(2.dp)
                                        ) {
                                            Text(
                                                text = lbl,
                                                color = if (lbl == "Click") c.accent else c.inkPrimary,
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = if (oneTap) "Tap any item to click it immediately." else "Tap an item to inspect lore & click options.",
                        color = c.inkMuted,
                        fontSize = 10.5.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onMinimize) {
                Text("Minimize", color = c.inkSecondary, fontSize = 11.5.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = c.dangerInk, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(3.dp))
                Text("Close", color = c.dangerInk, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
