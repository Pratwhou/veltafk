package com.pratwhou.pocketcraft.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsMartialArts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratwhou.pocketcraft.BuildConfig
import com.pratwhou.pocketcraft.model.ConnectionState
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import com.pratwhou.pocketcraft.model.PocketCraftUiState
import com.pratwhou.pocketcraft.model.ServerEdition
import com.pratwhou.pocketcraft.model.ServerEntry
import com.pratwhou.pocketcraft.protocol.MinecraftCatalog
import com.pratwhou.pocketcraft.service.PocketCraftController
import com.pratwhou.pocketcraft.ui.theme.ActionFill
import com.pratwhou.pocketcraft.ui.theme.ActionInk
import com.pratwhou.pocketcraft.ui.theme.BedrockPurple
import com.pratwhou.pocketcraft.ui.theme.BedrockPurpleBg
import com.pratwhou.pocketcraft.ui.theme.CanvasBg
import com.pratwhou.pocketcraft.ui.theme.DangerBg
import com.pratwhou.pocketcraft.ui.theme.DangerInk
import com.pratwhou.pocketcraft.ui.theme.DangerRed
import com.pratwhou.pocketcraft.ui.theme.Hairline
import com.pratwhou.pocketcraft.ui.theme.HairlineStrong
import com.pratwhou.pocketcraft.ui.theme.InkMuted
import com.pratwhou.pocketcraft.ui.theme.InkPrimary
import com.pratwhou.pocketcraft.ui.theme.InkSecondary
import com.pratwhou.pocketcraft.ui.theme.JavaBlue
import com.pratwhou.pocketcraft.ui.theme.JavaBlueBg
import com.pratwhou.pocketcraft.ui.theme.SignalOnline
import com.pratwhou.pocketcraft.ui.theme.SignalOnlineBg
import com.pratwhou.pocketcraft.ui.theme.Surface1
import com.pratwhou.pocketcraft.ui.theme.Surface2
import com.pratwhou.pocketcraft.ui.theme.Surface3
import com.pratwhou.pocketcraft.ui.theme.WarmAmber
import com.pratwhou.pocketcraft.ui.theme.WarmAmberBg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class NavTab(val label: String, val icon: ImageVector) {
    CONNECT("Servers", Icons.Rounded.Dns),
    CHAT("Chat", Icons.Rounded.ChatBubbleOutline),
    CONTROLS("Controls", Icons.Rounded.Explore),
    AFK("AFK", Icons.Rounded.Inventory2)
}

@Composable
fun PocketCraftApp() {
    val context = LocalContext.current
    val state by PocketCraftController.uiState.collectAsState()
    var activeTab by remember { mutableStateOf(NavTab.CONNECT) }
    var showAddMacro by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var showPlayers by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (!BuildConfig.OWNER_EDITION && !state.license.licensed) {
            LicenseActivationScreen(state = state)
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                TopBar(
                    state = state,
                    onOpenPlayers = { showPlayers = true },
                    onOpenLogs = { showLogs = true }
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (activeTab) {
                        NavTab.CONNECT -> ConnectTab(state = state)
                        NavTab.CHAT -> ChatTab(state = state, onOpenAddMacro = { showAddMacro = true })
                        NavTab.CONTROLS -> ControlsTab(state = state)
                        NavTab.AFK -> InventoryAfkTab(state = state)
                    }
                }

                if (!BuildConfig.OWNER_EDITION && !state.license.adFree) {
                    AdMobBannerBar(onRemoveAds = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(VeltAdIds.DISCORD_INVITE_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    })
                }

                BottomNavBar(
                    activeTab = activeTab,
                    onSelect = { activeTab = it }
                )
            }
        }
    }

    if (showLogs) {
        LogsDialog(
            state = state,
            onClear = { PocketCraftController.clearLogs() },
            onDismiss = { showLogs = false }
        )
    }

    if (showPlayers) {
        PlayersDialog(
            state = state,
            onDismiss = { showPlayers = false }
        )
    }

    state.msaPrompt?.let { prompt ->
        MicrosoftSignInDialog(
            prompt = prompt,
            onRefresh = { PocketCraftController.refreshMsaCode() },
            onDismiss = { PocketCraftController.disconnect() }
        )
    }

    if (showAddMacro) {
        AddMacroDialog(
            onAdd = { cmd ->
                PocketCraftController.addMacro(cmd)
                showAddMacro = false
            },
            onDismiss = { showAddMacro = false }
        )
    }
}

/* ---------- Top Bar & Compact Telemetry Strip ---------- */

@Composable
private fun TopBar(
    state: PocketCraftUiState,
    onOpenPlayers: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val isActive = state.connectionState != ConnectionState.DISCONNECTED
    val dotColor = when (state.connectionState) {
        ConnectionState.ONLINE -> SignalOnline
        ConnectionState.DISCONNECTED -> InkMuted
        else -> WarmAmber
    }
    val hpFrac by animateFloatAsState(
        targetValue = (state.stats.health / state.stats.maxHealth.coerceAtLeast(1f)).coerceIn(0f, 1f),
        label = "hp"
    )
    val foodFrac by animateFloatAsState(
        targetValue = (state.stats.food / 20f).coerceIn(0f, 1f),
        label = "food"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface1)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = state.activeServer?.name ?: "VeltLauncher",
                            color = InkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        state.activeServer?.let { srv ->
                            EditionTag(srv.edition)
                        }
                    }
                    Text(
                        text = state.statusMessage,
                        color = InkSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenPlayers),
                    color = Surface2,
                    border = BorderStroke(1.dp, HairlineStrong),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (state.players.isEmpty()) "Players" else "Players (${state.players.size})",
                        color = if (state.players.isNotEmpty()) InkPrimary else InkSecondary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }

                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenLogs),
                    color = Surface2,
                    border = BorderStroke(1.dp, HairlineStrong),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (state.logs.isEmpty()) "Logs" else "Logs (${state.logs.size})",
                        color = InkSecondary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }

                if (isActive) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { PocketCraftController.disconnect() },
                        color = DangerBg,
                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PowerSettingsNew,
                                contentDescription = "Leave",
                                tint = DangerInk,
                                modifier = Modifier.size(13.dp)
                            )
                            Text("Leave", color = DangerInk, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // Compact Vitals + Coordinates Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CanvasBg)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CompactMeter(
                    modifier = Modifier.weight(1f),
                    label = "HP",
                    valueText = "${state.stats.health.toInt()}/${state.stats.maxHealth.toInt()}",
                    fraction = hpFrac,
                    color = DangerRed
                )
                CompactMeter(
                    modifier = Modifier.weight(1f),
                    label = "FOOD",
                    valueText = "${state.stats.food}/20",
                    fraction = foodFrac,
                    color = WarmAmber
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "XYZ  ${state.stats.x.toInt()}, ${state.stats.y.toInt()}, ${state.stats.z.toInt()}",
                    color = InkSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = state.username?.let { "@$it" } ?: "Not signed in",
                    color = if (state.username != null) InkPrimary else InkMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (state.sessions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Surface1)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.sessions.forEach { sess ->
                    val sDot = when (sess.connectionState) {
                        ConnectionState.ONLINE -> SignalOnline
                        ConnectionState.DISCONNECTED -> InkMuted
                        else -> WarmAmber
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { PocketCraftController.selectSession(sess.id) },
                        color = if (sess.selected) WarmAmberBg else Surface2,
                        border = BorderStroke(1.dp, if (sess.selected) WarmAmber else HairlineStrong),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 9.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(sDot)
                            )
                            Text(
                                text = "${sess.username ?: sess.server.accountLabel} · ${sess.server.name}",
                                color = if (sess.selected) WarmAmber else InkPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (sess.selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Disconnect account",
                                tint = InkMuted,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { PocketCraftController.disconnectSession(sess.id) }
                            )
                        }
                    }
                }
                if (state.sessions.size > 1) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { PocketCraftController.disconnectAll() },
                        color = DangerBg,
                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = "Leave All (${state.sessions.size})",
                            color = DangerInk,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = Hairline)
    }
}

@Composable
private fun CompactMeter(
    modifier: Modifier,
    label: String,
    valueText: String,
    fraction: Float,
    color: Color
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = InkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
            Text(valueText, color = InkPrimary, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Surface3)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun EditionTag(edition: ServerEdition) {
    val isJava = edition == ServerEdition.JAVA
    val fg = if (isJava) JavaBlue else BedrockPurple
    val bg = if (isJava) JavaBlueBg else BedrockPurpleBg
    Surface(
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(4.dp)
    ) {
        Text(
            text = if (isJava) "JAVA" else "BEDROCK",
            color = fg,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
        )
    }
}

/* ---------- TAB 1: SERVERS ---------- */

@Composable
private fun ConnectTab(state: PocketCraftUiState) {
    val context = LocalContext.current
    val pm = remember { context.getSystemService(PowerManager::class.java) }
    var batteryExempt by remember { mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var edition by remember { mutableStateOf(ServerEdition.JAVA) }
    var accountLabel by remember { mutableStateOf("main-account") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!batteryExempt) {
            Panel(borderColor = WarmAmber.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Prevent 30-Min Disconnects", color = WarmAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Allow unrestricted background battery so Android Doze doesn't drop your AFK session.",
                            color = InkSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Button(
                        onClick = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }
                            batteryExempt = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Multi-Account Microsoft Sign-In Manager
        SectionHeader(
            title = "MICROSOFT ACCOUNTS",
            trailing = if (state.config.accounts.isEmpty()) "Multi-Account" else "${state.config.accounts.size} saved"
        )
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Sign in multiple official Microsoft accounts and run them simultaneously.",
                    color = InkSecondary,
                    fontSize = 11.5.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlatInput(
                        modifier = Modifier.weight(1f),
                        value = accountLabel,
                        onValueChange = { accountLabel = it },
                        label = "Account Tag",
                        placeholder = "main, alt-1, alt-2"
                    )
                    Button(
                        onClick = {
                            val tag = accountLabel.trim().ifEmpty { "main-account" }
                            PocketCraftController.signInAccount(tag, edition)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("+ Sign In", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (state.config.accounts.isNotEmpty()) {
                    HorizontalDivider(thickness = 1.dp, color = Hairline)
                    state.config.accounts.forEach { acc ->
                        val matchingServer = state.config.servers.firstOrNull { it.edition == acc.edition }
                            ?: state.config.servers.firstOrNull()
                        val isAccLive = state.sessions.any {
                            it.server.accountLabel.equals(acc.label, ignoreCase = true) &&
                                it.server.edition == acc.edition &&
                                it.connectionState != ConnectionState.DISCONNECTED
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                EditionTag(acc.edition)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = acc.username ?: acc.label,
                                        color = InkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Tag: ${acc.label}",
                                        color = InkMuted,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (matchingServer != null) {
                                    Button(
                                        onClick = {
                                            if (isAccLive) {
                                                state.sessions.firstOrNull {
                                                    it.server.accountLabel.equals(acc.label, ignoreCase = true) &&
                                                        it.server.edition == acc.edition
                                                }?.let { PocketCraftController.disconnectSession(it.id) }
                                            } else {
                                                PocketCraftController.connectAccountToServer(acc.label, matchingServer)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isAccLive) DangerRed else Surface3,
                                            contentColor = if (isAccLive) Color.White else InkPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                        shape = RoundedCornerShape(7.dp)
                                    ) {
                                        Text(if (isAccLive) "Stop" else "Join", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    onClick = { PocketCraftController.signOutAccount(acc.label, acc.edition) }
                                ) {
                                    Text("Out", color = DangerInk, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    if (state.config.accounts.size >= 2 && state.config.servers.isNotEmpty()) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                var count = 0
                                state.config.accounts.forEach { acc ->
                                    val target = state.config.servers.firstOrNull { it.edition == acc.edition }
                                    if (target != null) {
                                        PocketCraftController.connectAccountToServer(acc.label, target)
                                        count++
                                    }
                                }
                                if (count == 0) {
                                    Toast.makeText(context, "Add a matching Java/Bedrock server first", Toast.LENGTH_SHORT).show()
                                }
                            },
                            border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Launch All Saved Accounts", color = WarmAmber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (state.username != null) {
                    Text(
                        text = "Signed in: @${state.username}",
                        color = SignalOnline,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Last Error Banner
        state.lastError?.let { errMsg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = DangerBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "CONNECTION ERROR",
                            color = DangerInk,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("VeltLauncher Error", errMsg))
                                    Toast.makeText(context, "Error copied", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("Copy", color = InkPrimary, fontSize = 11.5.sp)
                            }
                            TextButton(
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                onClick = { PocketCraftController.clearLastError() }
                            ) {
                                Text("Dismiss", color = InkSecondary, fontSize = 11.5.sp)
                            }
                        }
                    }
                    Text(
                        text = errMsg,
                        color = DangerInk,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Saved Servers Section
        SectionHeader(title = "SAVED SERVERS", trailing = "${state.config.servers.size}")

        if (state.config.servers.isEmpty()) {
            Panel {
                Text(
                    "No servers saved yet. Add a Java or Bedrock server below.",
                    color = InkSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.config.servers.forEach { srv ->
                    val matchingSession = state.sessions.firstOrNull {
                        it.server.id == srv.id &&
                            it.server.accountLabel.equals(srv.accountLabel, ignoreCase = true) &&
                            it.connectionState != ConnectionState.DISCONNECTED
                    }
                    val isCurrent = matchingSession != null
                    Panel(borderColor = if (isCurrent) SignalOnline.copy(alpha = 0.55f) else Hairline) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    EditionTag(srv.edition)
                                    Text(
                                        text = srv.name,
                                        color = InkPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${srv.host}:${srv.port}  ·  ${srv.accountLabel}",
                                    color = InkSecondary,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (matchingSession != null) PocketCraftController.disconnectSession(matchingSession.id)
                                        else PocketCraftController.connect(srv)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isCurrent) DangerRed else ActionFill,
                                        contentColor = if (isCurrent) Color.White else ActionInk
                                    ),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(7.dp)
                                ) {
                                    Text(
                                        text = if (isCurrent) "Leave" else "Connect",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                IconButton(onClick = { PocketCraftController.deleteServer(srv.id) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = InkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Add Server Section
        SectionHeader(title = "ADD SERVER", trailing = "Microsoft Auth")

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Segmented Java / Bedrock Selector
                EditionSegmentedControl(
                    selected = edition,
                    onSelect = { picked ->
                        edition = picked
                        if (picked == ServerEdition.JAVA && (port.isBlank() || port == "19132")) {
                            port = "25565"
                        } else if (picked == ServerEdition.BEDROCK && (port.isBlank() || port == "25565")) {
                            port = "19132"
                        }
                    }
                )

                if (edition == ServerEdition.BEDROCK) {
                    Text(
                        text = "Native Bedrock (RakNet UDP) connects live using your Xbox Live Microsoft account. Default port is 19132.",
                        color = BedrockPurple,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }

                FlatInput(
                    value = name,
                    onValueChange = { name = it },
                    label = "Server Name",
                    placeholder = "Survival SMP"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlatInput(
                        modifier = Modifier.weight(1.7f),
                        value = host,
                        onValueChange = { host = it },
                        label = "Address / IP",
                        placeholder = "play.server.net"
                    )
                    FlatInput(
                        modifier = Modifier.weight(1f),
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = if (edition == ServerEdition.JAVA) "Port (optional)" else "Port",
                        placeholder = if (edition == ServerEdition.JAVA) "25565" else "19132",
                        keyboardType = KeyboardType.Number
                    )
                }
                FlatInput(
                    value = accountLabel,
                    onValueChange = { accountLabel = it },
                    label = "Account Tag",
                    placeholder = "main-account"
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val cleanHost = host.trim()
                            if (cleanHost.isEmpty()) {
                                Toast.makeText(context, "Enter a server address", Toast.LENGTH_SHORT).show()
                                return@OutlinedButton
                            }
                            val defaultPort = if (edition == ServerEdition.JAVA) 25565 else 19132
                            val entry = ServerEntry(
                                name = name.trim().ifEmpty { cleanHost },
                                host = cleanHost,
                                port = port.toIntOrNull()?.coerceIn(1, 65535) ?: defaultPort,
                                edition = edition,
                                accountLabel = accountLabel.trim().ifEmpty { "main-account" }
                            )
                            PocketCraftController.saveServer(entry)
                            name = ""; host = ""
                        },
                        border = BorderStroke(1.dp, HairlineStrong),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Save", color = InkPrimary, fontWeight = FontWeight.Medium)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val cleanHost = host.trim()
                            if (cleanHost.isEmpty()) {
                                Toast.makeText(context, "Enter a server address", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            val defaultPort = if (edition == ServerEdition.JAVA) 25565 else 19132
                            val entry = ServerEntry(
                                name = name.trim().ifEmpty { cleanHost },
                                host = cleanHost,
                                port = port.toIntOrNull()?.coerceIn(1, 65535) ?: defaultPort,
                                edition = edition,
                                accountLabel = accountLabel.trim().ifEmpty { "main-account" }
                            )
                            PocketCraftController.saveServer(entry)
                            PocketCraftController.connect(entry)
                            name = ""; host = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Save & Connect", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EditionSegmentedControl(
    selected: ServerEdition,
    onSelect: (ServerEdition) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Surface2)
            .border(1.dp, Hairline, RoundedCornerShape(8.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        listOf(
            ServerEdition.JAVA to "Java Edition",
            ServerEdition.BEDROCK to "Bedrock Edition"
        ).forEach { (ed, title) ->
            val isSelected = selected == ed
            val activeAccent = if (ed == ServerEdition.JAVA) JavaBlue else BedrockPurple
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSelected) Surface3 else Color.Transparent)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) activeAccent.copy(alpha = 0.5f) else Color.Transparent,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .clickable { onSelect(ed) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    color = if (isSelected) InkPrimary else InkSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

/* ---------- TAB 2: CHAT ---------- */

@Composable
private fun ChatTab(state: PocketCraftUiState, onOpenAddMacro: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var tabBaseInput by remember { mutableStateOf("") }
    var tabCycleIndex by remember { mutableStateOf(-1) }
    var lastAppliedCompletion by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    fun applySuggestion(base: String, start: Int, length: Int, choice: String, appendSpace: Boolean = false): String {
        val safeStart = start.coerceIn(0, base.length)
        val safeEnd = (safeStart + length.coerceAtLeast(0)).coerceIn(safeStart, base.length)
        val suffix = if (appendSpace && !choice.endsWith(" ")) " " else ""
        return base.substring(0, safeStart) + choice + suffix + base.substring(safeEnd)
    }

    LaunchedEffect(state.chat.size) {
        if (state.chat.isNotEmpty()) {
            listState.animateScrollToItem(state.chat.lastIndex)
        }
    }

    LaunchedEffect(state.tabSuggestions, state.tabQuery) {
        if (tabCycleIndex == 0 && state.tabSuggestions.isNotEmpty() && state.tabQuery == tabBaseInput) {
            val applied = applySuggestion(tabBaseInput, state.tabStart, state.tabLength, state.tabSuggestions[0])
            lastAppliedCompletion = applied
            input = applied
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            color = Surface1,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Hairline)
        ) {
            if (state.chat.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Live chat appears here once connected.", color = InkMuted, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(state.chat, key = { it.id }) { line ->
                        val bg = if (line.keywordHit != null) WarmAmberBg else Color.Transparent
                        val color = when {
                            line.isError -> DangerInk
                            line.isSystem -> InkSecondary
                            else -> InkPrimary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .background(bg)
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = timeFmt.format(Date(line.timestampMs)),
                                color = InkMuted,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = line.plain,
                                color = color,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        }

        // Quick-Command Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.config.macros.forEach { cmd ->
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { PocketCraftController.sendChat(cmd) },
                        color = Surface2,
                        border = BorderStroke(1.dp, Hairline),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = cmd,
                            color = InkPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            Surface(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenAddMacro),
                color = Surface2,
                border = BorderStroke(1.dp, HairlineStrong),
                shape = RoundedCornerShape(6.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add command", tint = InkPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }

        // TAB Autocomplete Suggestion Chips
        if (state.tabSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.tabSuggestions.forEachIndexed { idx, suggestion ->
                    val isSel = idx == tabCycleIndex
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                val base = if (tabCycleIndex >= 0) tabBaseInput else input
                                val applied = applySuggestion(base, state.tabStart, state.tabLength, suggestion, appendSpace = true)
                                lastAppliedCompletion = applied
                                input = applied
                                tabBaseInput = applied
                                tabCycleIndex = -1
                                PocketCraftController.clearTabSuggestions()
                            },
                        color = if (isSel) WarmAmberBg else Surface2,
                        border = BorderStroke(1.dp, if (isSel) WarmAmber else HairlineStrong),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = suggestion,
                            color = if (isSel) WarmAmber else InkPrimary,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Grounded Input Bar with TAB Autocomplete Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Surface1)
                .border(1.dp, HairlineStrong, RoundedCornerShape(8.dp))
                .padding(start = 10.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { next ->
                    input = next
                    if (next != lastAppliedCompletion) {
                        lastAppliedCompletion = null
                        tabCycleIndex = -1
                        tabBaseInput = next
                        PocketCraftController.clearTabSuggestions()
                    }
                },
                placeholder = { Text("Message or /command...", color = InkMuted, fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = InkPrimary,
                    unfocusedTextColor = InkPrimary
                )
            )
            Surface(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        if (state.tabSuggestions.isNotEmpty() && tabCycleIndex >= 0) {
                            val nextIdx = (tabCycleIndex + 1) % state.tabSuggestions.size
                            tabCycleIndex = nextIdx
                            val applied = applySuggestion(tabBaseInput, state.tabStart, state.tabLength, state.tabSuggestions[nextIdx])
                            lastAppliedCompletion = applied
                            input = applied
                        } else {
                            tabBaseInput = input
                            tabCycleIndex = 0
                            PocketCraftController.requestTabComplete(input)
                        }
                    },
                color = if (state.tabSuggestions.isNotEmpty()) WarmAmberBg else Surface2,
                border = BorderStroke(1.dp, if (state.tabSuggestions.isNotEmpty()) WarmAmber else HairlineStrong),
                shape = RoundedCornerShape(6.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "TAB",
                        color = if (state.tabSuggestions.isNotEmpty()) WarmAmber else InkPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Surface(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        if (input.isNotBlank()) {
                            PocketCraftController.sendChat(input)
                            input = ""
                            lastAppliedCompletion = null
                            tabBaseInput = ""
                            tabCycleIndex = -1
                            PocketCraftController.clearTabSuggestions()
                        }
                    },
                color = ActionFill,
                shape = RoundedCornerShape(6.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Send, contentDescription = "Send", tint = ActionInk, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/* ---------- TAB 3: RADAR & CONTROLS ---------- */

@Composable
private fun ControlsTab(state: PocketCraftUiState) {
    var zoom by remember { mutableFloatStateOf(1f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 2D Minecraft Block-Color Minimap + Entity Radar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(225.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Surface1)
                .border(1.dp, Hairline, RoundedCornerShape(10.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val pxPerBlock = (minOf(size.width, size.height) / 34f) * zoom

                val grid = state.minimap
                if (grid.size > 0 && grid.colors.size == grid.size * grid.size) {
                    val half = grid.size / 2f
                    val fracX = (state.stats.x - kotlin.math.floor(state.stats.x)).toFloat()
                    val fracZ = (state.stats.z - kotlin.math.floor(state.stats.z)).toFloat()
                    val tileSize = pxPerBlock + 0.6f
                    for (gz in 0 until grid.size) {
                        val rowOff = gz * grid.size
                        val py = cy + ((gz - half) - fracZ) * pxPerBlock
                        if (py + tileSize < 0f || py > size.height) continue
                        for (gx in 0 until grid.size) {
                            val px = cx + ((gx - half) - fracX) * pxPerBlock
                            if (px + tileSize < 0f || px > size.width) continue
                            val argb = grid.colors[rowOff + gx]
                            drawRect(
                                color = Color(argb),
                                topLeft = Offset(px, py),
                                size = Size(tileSize, tileSize)
                            )
                        }
                    }
                    // Subtle Minecraft block grid lines when zoomed in
                    if (pxPerBlock >= 9f) {
                        val gridColor = Color.Black.copy(alpha = 0.14f)
                        for (i in 0..grid.size) {
                            val gx = cx + ((i - half) - fracX) * pxPerBlock
                            val gz = cy + ((i - half) - fracZ) * pxPerBlock
                            if (gx in 0f..size.width) drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), 0.7f)
                            if (gz in 0f..size.height) drawLine(gridColor, Offset(0f, gz), Offset(size.width, gz), 0.7f)
                        }
                    }
                } else {
                    listOf(4f, 8f, 12f, 16f).forEach { r ->
                        drawCircle(
                            color = SignalOnline.copy(alpha = 0.18f),
                            radius = r * pxPerBlock,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.1f)
                        )
                    }
                    drawLine(WarmAmber.copy(alpha = 0.22f), Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 1f)
                    drawLine(WarmAmber.copy(alpha = 0.22f), Offset(0f, cy), Offset(size.width, cy), strokeWidth = 1f)
                }

                state.entities.forEach { ent ->
                    val dx = (ent.x - state.stats.x).toFloat()
                    val dz = (ent.z - state.stats.z).toFloat()
                    val ex = cx + dx * pxPerBlock
                    val ez = cy + dz * pxPerBlock
                    if (ex in 0f..size.width && ez in 0f..size.height) {
                        val dotColor = when {
                            ent.isPlayer -> JavaBlue
                            ent.hostile -> DangerRed
                            else -> WarmAmber
                        }
                        drawCircle(Color.Black.copy(alpha = 0.7f), radius = if (ent.isPlayer) 7.5f else 5.5f, center = Offset(ex, ez))
                        drawCircle(dotColor, radius = if (ent.isPlayer) 5.5f else 3.8f, center = Offset(ex, ez))
                    }
                }

                rotate(degrees = state.stats.yaw + 180f, pivot = Offset(cx, cy)) {
                    val path = Path().apply {
                        moveTo(cx, cy - 11f)
                        lineTo(cx + 7.5f, cy + 8.5f)
                        lineTo(cx, cy + 4.5f)
                        lineTo(cx - 7.5f, cy + 8.5f)
                        close()
                    }
                    drawPath(path, color = WarmAmber, style = Stroke(width = 2.6f))
                    drawPath(path, color = InkPrimary)
                }
            }

            // Minimalist top map bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = CanvasBg.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, if (state.minimap.size > 0 && !state.radarPaused) SignalOnline.copy(alpha = 0.4f) else Hairline),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (state.radarPaused) WarmAmber else if (state.minimap.size > 0) SignalOnline else JavaBlue)
                        )
                        Text(
                            text = if (state.radarPaused) "PAUSED" else if (state.minimap.size > 0) "COLOR MAP · ${state.entities.size}" else "RADAR · ${state.entities.size}",
                            color = InkPrimary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    SmallMapButton("-") { zoom = (zoom - 0.25f).coerceAtLeast(0.6f) }
                    SmallMapButton("+") { zoom = (zoom + 0.25f).coerceAtMost(2.2f) }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { PocketCraftController.toggleRadarPaused() },
                        color = if (state.radarPaused) WarmAmberBg else CanvasBg.copy(alpha = 0.82f),
                        border = BorderStroke(1.dp, if (state.radarPaused) WarmAmber else HairlineStrong),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            if (state.radarPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (state.radarPaused) "Resume Map" else "Pause Map",
                            tint = if (state.radarPaused) WarmAmber else InkPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp).size(15.dp)
                        )
                    }
                }
            }

            // Minimal compass North indicator & live coordinates pill
            Text(
                text = "N",
                color = WarmAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 42.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CanvasBg.copy(alpha = 0.7f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
            Surface(
                color = CanvasBg.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, Hairline),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
            ) {
                Text(
                    text = "${state.stats.x.toInt()}, ${state.stats.y.toInt()}, ${state.stats.z.toInt()}",
                    color = InkSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // Minimalistic Movement Console
        Panel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Clean compact D-Pad (with center Sneak toggle — no duplicate buttons)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PadButton(Icons.Rounded.ArrowUpward, "Forward") { PocketCraftController.moveStep(1f, 0f) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PadButton(Icons.Rounded.ArrowBack, "Left") { PocketCraftController.moveStep(0f, -1f) }
                        PadButton(Icons.Rounded.Shield, "Sneak", active = state.sneaking) {
                            PocketCraftController.toggleSneak()
                        }
                        PadButton(Icons.Rounded.ArrowForward, "Right") { PocketCraftController.moveStep(0f, 1f) }
                    }
                    PadButton(Icons.Rounded.ArrowDownward, "Back") { PocketCraftController.moveStep(-1f, 0f) }
                }

                // Streamlined Look + Jump + Single-Row Quick Actions
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        LookChip(Modifier.weight(1f), "↺") { PocketCraftController.turn(-22f, 0f) }
                        LookChip(Modifier.weight(1f), "↑") { PocketCraftController.turn(0f, -15f) }
                        LookChip(Modifier.weight(1f), "↓") { PocketCraftController.turn(0f, 15f) }
                        LookChip(Modifier.weight(1f), "↻") { PocketCraftController.turn(22f, 0f) }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ActionTile(Modifier.weight(1f), "Jump", WarmAmberBg, WarmAmber) {
                            PocketCraftController.moveStep(0f, 0f, jump = true)
                        }
                        if (state.stats.health <= 0f) {
                            ActionTile(Modifier.weight(1f), "Respawn", SignalOnlineBg, SignalOnline) {
                                PocketCraftController.respawn()
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        ActionTile(Modifier.weight(1f), "Hit", DangerBg, DangerInk) {
                            PocketCraftController.swingArm()
                        }
                        ActionTile(Modifier.weight(1f), "Use", WarmAmberBg, WarmAmber) {
                            PocketCraftController.useItem()
                        }
                        ActionTile(Modifier.weight(1f), "Swap", JavaBlueBg, JavaBlue) {
                            PocketCraftController.swapHands()
                        }
                        ActionTile(Modifier.weight(1f), "Drop", Surface2, InkSecondary) {
                            PocketCraftController.dropItem(fullStack = false)
                        }
                    }
                }
            }
        }

        // 9-Slot Hotbar with Live Item Name
        Panel {
            val activeHotbarItem = state.inventory[36 + state.selectedHotbar]
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("HOTBAR", color = InkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp)
                    Text(
                        text = activeHotbarItem?.let { "${it.name} (x${it.count})" } ?: "Empty hand",
                        color = if (activeHotbarItem != null) InkPrimary else InkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in 0..8) {
                        val slot = state.inventory[36 + i]
                        val selected = state.selectedHotbar == i
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) WarmAmberBg else CanvasBg)
                                .border(1.dp, if (selected) WarmAmber else Hairline, RoundedCornerShape(8.dp))
                                .clickable { PocketCraftController.selectHotbar(i) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (slot != null) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = MinecraftCatalog.shortLabel(slot.name),
                                        color = InkPrimary,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "x${slot.count}",
                                        color = InkSecondary,
                                        fontSize = 8.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            } else {
                                Text(
                                    text = "${i + 1}",
                                    color = InkMuted,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ---------- TAB 4: INVENTORY & AFK ---------- */

@Composable
private fun InventoryAfkTab(state: PocketCraftUiState) {
    val context = LocalContext.current
    var keywordsText by remember(state.config.afk.keywords) {
        mutableStateOf(state.config.afk.keywords.joinToString(", "))
    }
    var selectedSlot by remember { mutableStateOf<Int?>(null) }
    var loopCmd by remember { mutableStateOf("") }
    var loopAmount by remember { mutableStateOf("60") }
    var loopUnit by remember { mutableStateOf("sec") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionHeader(title = "INVENTORY", trailing = "${state.inventory.size} items")

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val inspected = selectedSlot?.let { state.inventory[it] }
                if (inspected != null) {
                    Surface(
                        color = Surface2,
                        border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inspected.name, color = InkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Text("Slot ${inspected.slot} · Count x${inspected.count}", color = InkSecondary, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                            }
                            if (inspected.slot in 36..44) {
                                TextButton(onClick = {
                                    PocketCraftController.selectHotbar(inspected.slot - 36)
                                    PocketCraftController.useItem()
                                }) {
                                    Text("Use", color = WarmAmber, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                for (row in 0..3) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (col in 0..8) {
                            val slotIdx = if (row < 3) 9 + row * 9 + col else 36 + col
                            val item = state.inventory[slotIdx]
                            val isSel = selectedSlot == slotIdx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSel) Surface3 else if (item != null) Surface2 else CanvasBg)
                                    .border(1.dp, if (isSel) WarmAmber else if (row == 3) HairlineStrong else Hairline, RoundedCornerShape(6.dp))
                                    .clickable {
                                        selectedSlot = slotIdx
                                        if (row == 3) PocketCraftController.selectHotbar(col)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (item != null) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = MinecraftCatalog.shortLabel(item.name),
                                            color = InkPrimary,
                                            fontSize = 7.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "x${item.count}",
                                            color = InkSecondary,
                                            fontSize = 7.5.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val nonEmpty = state.inventory.values.sortedBy { it.slot }
                if (nonEmpty.isNotEmpty()) {
                    HorizontalDivider(thickness = 1.dp, color = Hairline, modifier = Modifier.padding(top = 4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        nonEmpty.take(12).forEach { slot ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { selectedSlot = slot.slot }
                                    .padding(horizontal = 4.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = slot.name,
                                    color = InkPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "x${slot.count}",
                                    color = InkSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        "Connect to a server to inspect your inventory items by name.",
                        color = InkMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        SectionHeader(title = "COMMAND LOOPER", trailing = "${state.config.commandLoops.count { it.enabled }} active")

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Automatically repeat any slash command or chat message on any custom time gap while connected.",
                    color = InkSecondary,
                    fontSize = 11.5.sp
                )
                FlatInput(
                    value = loopCmd,
                    onValueChange = { loopCmd = it },
                    label = "Command or Message",
                    placeholder = "/sell all  or  /feed"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlatInput(
                        modifier = Modifier.weight(1f),
                        value = loopAmount,
                        onValueChange = { loopAmount = it.filter { ch -> ch.isDigit() } },
                        label = "Every",
                        placeholder = "60",
                        keyboardType = KeyboardType.Number
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("sec", "min", "hr").forEach { unit ->
                            val sel = loopUnit == unit
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { loopUnit = unit },
                                color = if (sel) ActionFill else Surface2,
                                border = BorderStroke(1.dp, if (sel) ActionFill else HairlineStrong),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = unit.uppercase(),
                                    color = if (sel) ActionInk else InkSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            val amt = loopAmount.toIntOrNull()?.coerceAtLeast(1) ?: 60
                            val sec = when (loopUnit) {
                                "hr" -> amt * 3600
                                "min" -> amt * 60
                                else -> amt
                            }
                            if (loopCmd.isNotBlank()) {
                                PocketCraftController.addCommandLoop(loopCmd, sec)
                                loopCmd = ""
                                Toast.makeText(context, "Added command loop", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Add", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (state.config.commandLoops.isNotEmpty()) {
                    HorizontalDivider(thickness = 1.dp, color = Hairline)
                    state.config.commandLoops.forEach { loop ->
                        val gapLabel = when {
                            loop.intervalSec % 3600 == 0 -> "Every ${loop.intervalSec / 3600}h"
                            loop.intervalSec % 60 == 0 -> "Every ${loop.intervalSec / 60}m"
                            else -> "Every ${loop.intervalSec}s"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    loop.command,
                                    color = InkPrimary,
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(gapLabel, color = InkSecondary, fontSize = 11.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = loop.enabled,
                                    onCheckedChange = { PocketCraftController.toggleCommandLoop(loop.id, it) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = ActionInk,
                                        checkedTrackColor = ActionFill,
                                        uncheckedThumbColor = InkSecondary,
                                        uncheckedTrackColor = Surface2,
                                        uncheckedBorderColor = HairlineStrong
                                    )
                                )
                                IconButton(onClick = { PocketCraftController.deleteCommandLoop(loop.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete loop", tint = InkMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        SectionHeader(title = "AFK AUTOMATION", trailing = "24/7 Service")

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AfkToggleRow(
                    title = "Auto-Reconnect",
                    subtitle = "Rejoin automatically after disconnects",
                    checked = state.config.afk.autoReconnect,
                    onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(autoReconnect = v) } }
                )
                if (BuildConfig.OWNER_EDITION) {
                    HorizontalDivider(thickness = 1.dp, color = Hairline)
                    AfkToggleRow(
                        title = "Auto-Welcome (/welcome)",
                        subtitle = "Automatically send /welcome whenever chat says 'welcome'",
                        checked = state.config.afk.autoWelcome,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(autoWelcome = v) } }
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = Hairline)
                AfkToggleRow(
                    title = "Low-HP Auto-Disconnect",
                    subtitle = "Leave immediately if health drops below limit",
                    checked = state.config.afk.lowHpDisconnect,
                    onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(lowHpDisconnect = v) } }
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Health Limit", color = InkSecondary, fontSize = 11.5.sp)
                        Text(
                            "${state.config.afk.lowHpThreshold} HP (${state.config.afk.lowHpThreshold / 2f} hearts)",
                            color = DangerInk,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Slider(
                        value = state.config.afk.lowHpThreshold.toFloat(),
                        onValueChange = { v -> PocketCraftController.updateAfk { it.copy(lowHpThreshold = v.toInt()) } },
                        valueRange = 1f..19f,
                        steps = 17,
                        colors = SliderDefaults.colors(
                            thumbColor = DangerRed,
                            activeTrackColor = DangerRed,
                            inactiveTrackColor = Surface3
                        )
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = Hairline)

                AfkToggleRow(
                    title = "Keyword Alert",
                    subtitle = "Notify when chat contains trigger words",
                    checked = state.config.afk.keywordAlert,
                    onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(keywordAlert = v) } }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FlatInput(
                        modifier = Modifier.weight(1f),
                        value = keywordsText,
                        onValueChange = { keywordsText = it },
                        label = "Keywords (comma separated)",
                        placeholder = "admin, mod, whisper"
                    )
                    Button(
                        onClick = {
                            val list = keywordsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            PocketCraftController.updateAfk { it.copy(keywords = list) }
                            Toast.makeText(context, "Saved ${list.size} keyword(s)", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        SectionHeader(
            title = "ACCESS LICENSE",
            trailing = when {
                BuildConfig.OWNER_EDITION -> "Owner Edition"
                state.license.licensed -> state.license.durationLabel ?: "Active"
                else -> "Locked"
            }
        )

        Panel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (BuildConfig.OWNER_EDITION) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "OWNER EDITION · UNLIMITED",
                            color = WarmAmber,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Keyless · Ad-Free · Multi-Account · Auto-Welcome",
                            color = SignalOnline,
                            fontSize = 11.5.sp
                        )
                    }
                } else if (state.license.licensed) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = state.license.key,
                            color = InkPrimary,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                        val tierTag = if (state.license.adFree) "Ad-Free" else "With Ads"
                        val expiryText = when {
                            state.license.lifetime -> "Lifetime · $tierTag"
                            state.license.expiresAtMs != null -> {
                                val remMin = ((state.license.expiresAtMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                                if (remMin < 60) "${remMin}m remaining · $tierTag"
                                else if (remMin < 2880) "${remMin / 60}h ${remMin % 60}m remaining · $tierTag"
                                else "${remMin / 1440}d ${(remMin % 1440) / 60}h remaining · $tierTag"
                            }
                            else -> "${state.license.durationLabel ?: "Active"} · $tierTag"
                        }
                        Text(expiryText, color = SignalOnline, fontSize = 11.5.sp)
                    }
                    TextButton(onClick = { PocketCraftController.deactivateLicense() }) {
                        Text("Switch Key", color = DangerInk, fontSize = 12.sp)
                    }
                } else {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Free Version (With Ads)", color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Buy an Ad-Free Pro key in our Discord", color = InkSecondary, fontSize = 11.5.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { PocketCraftController.openUpgradeScreen() }) {
                            Text("Enter Key", color = InkSecondary, fontSize = 11.5.sp)
                        }
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(VeltAdIds.DISCORD_INVITE_URL))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Buy Ad-Free", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

/* ---------- License Activation Screen ---------- */

@Composable
private fun LicenseActivationScreen(state: PocketCraftUiState) {
    val context = LocalContext.current
    var keyInput by remember(state.license.key) { mutableStateOf(state.license.key) }
    var serverUrl by remember(state.license.serverUrl) { mutableStateOf(state.license.serverUrl) }
    var showAdvanced by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Panel(borderColor = HairlineStrong) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF121316))
                            .border(1.dp, WarmAmber.copy(alpha = 0.45f), RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val sx = size.width / 108f
                            val sy = size.height / 108f
                            val vl = Path().apply {
                                moveTo(26f * sx, 32f * sy)
                                lineTo(37.5f * sx, 32f * sy)
                                lineTo(53.5f * sx, 70f * sy)
                                lineTo(69.5f * sx, 32f * sy)
                                lineTo(81f * sx, 32f * sy)
                                lineTo(63.5f * sx, 73.5f * sy)
                                lineTo(81f * sx, 73.5f * sy)
                                lineTo(77.5f * sx, 82f * sy)
                                lineTo(48f * sx, 82f * sy)
                                close()
                            }
                            drawPath(vl, Color(0xFFF2F1EE))
                            val chev = Path().apply {
                                moveTo(53.5f * sx, 18.5f * sy)
                                lineTo(65f * sx, 33.5f * sy)
                                lineTo(58.6f * sx, 33.5f * sy)
                                lineTo(53.5f * sx, 26.8f * sy)
                                lineTo(48.4f * sx, 33.5f * sy)
                                lineTo(42f * sx, 33.5f * sy)
                                close()
                            }
                            drawPath(chev, WarmAmber)
                            val dia = Path().apply {
                                moveTo(53.5f * sx, 37.5f * sy)
                                lineTo(57.6f * sx, 43f * sy)
                                lineTo(53.5f * sx, 48.5f * sy)
                                lineTo(49.4f * sx, 43f * sy)
                                close()
                            }
                            drawPath(dia, WarmAmber)
                        }
                    }
                    Column {
                        Text("VeltLauncher", color = InkPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Enter your access key to continue", color = InkSecondary, fontSize = 12.sp)
                    }
                }

                FlatInput(
                    value = keyInput,
                    onValueChange = { keyInput = it.uppercase() },
                    label = "Access Key",
                    placeholder = "VELT-XXXX-XXXX-XXXX"
                )

                state.license.error?.let { err ->
                    Surface(
                        color = DangerBg,
                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = DangerInk,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Button(
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    enabled = !state.license.checking,
                    onClick = { PocketCraftController.activateLicense(keyInput, serverUrl) },
                    colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (state.license.checking) "Verifying Key..." else "Activate Ad-Free Pro",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }

                OutlinedButton(
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(VeltAdIds.DISCORD_INVITE_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Get an Access Key (Join Discord)",
                        color = WarmAmber,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }

                TextButton(
                    modifier = Modifier.align(Alignment.End),
                    onClick = { showAdvanced = !showAdvanced }
                ) {
                    Text(
                        text = if (showAdvanced) "Hide Server URL" else "License Server URL",
                        color = InkMuted,
                        fontSize = 11.5.sp
                    )
                }

                if (showAdvanced) {
                    FlatInput(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = "License Server URL",
                        placeholder = "https://veltafk-license.onrender.com"
                    )
                }
            }
        }
    }
}

/* ---------- Dialogs & Shared Primitives ---------- */

@Composable
private fun MicrosoftSignInDialog(
    prompt: MsaCodePrompt,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var copied by remember(prompt.userCode) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        shape = RoundedCornerShape(12.dp),
        title = {
            Text("Microsoft Sign-In", color = InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Copy the code below, open Microsoft's sign-in page, and approve your Minecraft account.",
                    color = InkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CanvasBg)
                        .border(1.dp, HairlineStrong, RoundedCornerShape(8.dp))
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = prompt.userCode,
                        color = InkPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 4.sp
                    )
                }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Microsoft Code", prompt.userCode))
                        copied = true
                        Toast.makeText(context, "Code ${prompt.userCode} copied", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (copied) "Copied" else "Copy Code", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(prompt.verificationUri))
                        context.startActivity(intent)
                    },
                    border = BorderStroke(1.dp, HairlineStrong),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Open Sign-In Page", color = InkPrimary)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(15.dp))
                }

                TextButton(modifier = Modifier.fillMaxWidth(), onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Get New Code", color = InkSecondary)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = InkSecondary)
            }
        }
    )
}

@Composable
private fun LogsDialog(
    state: PocketCraftUiState,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.logs.size) {
        if (state.logs.isNotEmpty()) {
            listState.animateScrollToItem(state.logs.lastIndex)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        shape = RoundedCornerShape(12.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Live Logs", color = InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("${state.logs.size} events", color = InkMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        },
        text = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                color = CanvasBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, Hairline)
            ) {
                if (state.logs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No events logged yet.", color = InkMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(state.logs, key = { it.id }) { entry ->
                            val tagColor = when (entry.level) {
                                "ERR", "DISC" -> DangerInk
                                "WARN" -> WarmAmber
                                "DNS", "NET" -> JavaBlue
                                "AUTH" -> SignalOnline
                                else -> InkSecondary
                            }
                            Text(
                                text = "[${timeFmt.format(Date(entry.timestampMs))}] ${entry.level}  ${entry.message}",
                                color = tagColor,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val dump = state.logs.joinToString("\n") {
                        "[${timeFmt.format(Date(it.timestampMs))}] ${it.level} ${it.message}"
                    }
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("VeltLauncher Logs", dump))
                    Toast.makeText(context, "Logs copied", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Copy", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onClear) { Text("Clear", color = InkSecondary) }
                TextButton(onClick = onDismiss) { Text("Close", color = InkPrimary) }
            }
        }
    )
}

@Composable
private fun PlayersDialog(
    state: PocketCraftUiState,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(state.players, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) state.players
        else state.players.filter {
            it.name.lowercase().contains(q) || (it.displayName?.lowercase()?.contains(q) == true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        shape = RoundedCornerShape(12.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Online Players (${state.players.size})",
                    color = InkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                state.activeServer?.let { srv ->
                    Text(
                        srv.host,
                        color = InkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.players.size > 6) {
                    FlatInput(
                        value = query,
                        onValueChange = { query = it },
                        label = "Filter",
                        placeholder = "Search player name..."
                    )
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = if (state.connectionState != ConnectionState.ONLINE) {
                            "Connect to a server to view the live player list."
                        } else {
                            "No matching players found."
                        },
                        color = InkMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.uuid }) { player ->
                            val isSelf = state.username != null && player.name.equals(state.username, ignoreCase = true)
                            val pingColor = when {
                                player.pingMs <= 0 -> InkMuted
                                player.pingMs < 110 -> SignalOnline
                                player.pingMs < 240 -> WarmAmber
                                else -> DangerRed
                            }
                            Surface(
                                color = if (isSelf) Surface2 else CanvasBg,
                                border = BorderStroke(1.dp, if (isSelf) WarmAmber.copy(alpha = 0.45f) else Hairline),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = (player.displayName ?: player.name) + if (isSelf) " (You)" else "",
                                            color = InkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelf) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (player.displayName != null && !player.displayName.equals(player.name, ignoreCase = true)) {
                                            Text(
                                                text = player.name,
                                                color = InkMuted,
                                                fontSize = 10.5.sp,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (player.pingMs > 0) "${player.pingMs}ms" else "—",
                                        color = pingColor,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = InkPrimary, fontWeight = FontWeight.Medium)
            }
        }
    )
}

@Composable
private fun AddMacroDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var cmd by remember { mutableStateOf("/") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        shape = RoundedCornerShape(12.dp),
        title = { Text("Add Quick Command", color = InkPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            FlatInput(value = cmd, onValueChange = { cmd = it }, label = "Command", placeholder = "/home base")
        },
        confirmButton = {
            Button(
                onClick = { onAdd(cmd) },
                colors = ButtonDefaults.buttonColors(containerColor = ActionFill, contentColor = ActionInk),
                shape = RoundedCornerShape(8.dp)
            ) { Text("Add", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = InkSecondary) }
        }
    )
}

@Composable
private fun BottomNavBar(activeTab: NavTab, onSelect: (NavTab) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface1)
    ) {
        HorizontalDivider(thickness = 1.dp, color = Hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            NavTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (selected) WarmAmber else Color.Transparent)
                    )
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) WarmAmber else InkMuted,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = tab.label,
                        color = if (selected) InkPrimary else InkMuted,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = InkMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        )
        if (trailing != null) {
            Text(
                text = trailing,
                color = InkMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun Panel(
    borderColor: Color = Hairline,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Surface1,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.padding(14.dp)) { content() }
    }
}

@Composable
private fun FlatInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.5.sp) },
        placeholder = { Text(placeholder, color = InkMuted, fontSize = 12.5.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ActionFill,
            unfocusedBorderColor = HairlineStrong,
            focusedLabelColor = InkPrimary,
            unfocusedLabelColor = InkSecondary,
            focusedTextColor = InkPrimary,
            unfocusedTextColor = InkPrimary,
            focusedContainerColor = CanvasBg,
            unfocusedContainerColor = CanvasBg
        )
    )
}

@Composable
private fun PadButton(icon: ImageVector, desc: String, active: Boolean = false, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = if (active) WarmAmberBg else Surface2,
        border = BorderStroke(1.dp, if (active) WarmAmber else Hairline),
        shape = RoundedCornerShape(12.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = desc,
                tint = if (active) WarmAmber else InkPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LookChip(modifier: Modifier, label: String, onClick: () -> Unit) {
    Surface(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = Surface2,
        border = BorderStroke(1.dp, Hairline),
        shape = RoundedCornerShape(10.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = InkSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ActionTile(
    modifier: Modifier,
    label: String,
    bg: Color,
    fg: Color,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(label, color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SmallMapButton(text: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        color = CanvasBg.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, HairlineStrong),
        shape = RoundedCornerShape(6.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun AfkToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = InkSecondary, fontSize = 11.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ActionInk,
                checkedTrackColor = ActionFill,
                uncheckedThumbColor = InkSecondary,
                uncheckedTrackColor = Surface2,
                uncheckedBorderColor = HairlineStrong
            )
        )
    }
}
