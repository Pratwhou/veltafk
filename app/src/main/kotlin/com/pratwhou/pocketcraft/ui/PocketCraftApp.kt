package com.pratwhou.pocketcraft.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import com.pratwhou.pocketcraft.BuildConfig
import com.pratwhou.pocketcraft.model.ConnectionState
import com.pratwhou.pocketcraft.model.InventorySlot
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import com.pratwhou.pocketcraft.model.OpenContainer
import com.pratwhou.pocketcraft.model.PocketCraftUiState
import com.pratwhou.pocketcraft.model.ServerEdition
import com.pratwhou.pocketcraft.model.ServerEntry
import com.pratwhou.pocketcraft.protocol.MinecraftCatalog
import com.pratwhou.pocketcraft.service.PocketCraftController
import com.pratwhou.pocketcraft.ui.theme.AllVeltPalettes
import com.pratwhou.pocketcraft.ui.theme.VeltTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class NavTab(val label: String, val icon: ImageVector) {
    // Placeholder for actual enum values
}
    CONNECT("SERVERS", Icons.Rounded.Dns),
    CHAT("CHAT", Icons.Rounded.ChatBubbleOutline),
    CONTROLS("MAP", Icons.Rounded.Explore),
    INVENTORY("INV", Icons.Rounded.Inventory2),
    AFK("AFK", Icons.Rounded.Shield)
}

@Composable
fun PocketCraftApp() {
    val c = VeltTheme.colors
    val context = LocalContext.current
    val state by PocketCraftController.uiState.collectAsState()
    var activeTab by remember { mutableStateOf(NavTab.CONNECT) }
    var showAddMacro by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var showPlayers by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var minimizedContainerId by remember { mutableIntStateOf(-1) }

    LaunchedEffect(state.openContainer?.containerId) {
        val cid = state.openContainer?.containerId
        if (cid == null) minimizedContainerId = -1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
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
                    onOpenLogs = { showLogs = true },
                    onOpenThemes = { showThemePicker = true }
                )

                val liveBanner = state.remoteConfig?.bannerText?.trim().orEmpty()
                if (liveBanner.isNotEmpty() && !state.remoteBannerDismissed) {
                    val bannerUrl = state.remoteConfig?.bannerUrl?.trim().orEmpty()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = bannerUrl.isNotEmpty()) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(bannerUrl))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                        color = c.accentBg,
                        border = BorderStroke(1.dp, c.accent.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = liveBanner,
                                color = c.inkPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss banner",
                                tint = c.inkSecondary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { PocketCraftController.dismissRemoteBanner() }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 32 }) togetherWith
                                fadeOut(tween(140))
                        },
                        label = "mainTabTransition"
                    ) { tab ->
                        when (tab) {
                            NavTab.CONNECT -> ConnectTab(state = state)
                            NavTab.CHAT -> ChatTab(
                                state = state,
                                onOpenAddMacro = { showAddMacro = true },
                                onJumpToInventory = {
                                    minimizedContainerId = -1
                                    activeTab = NavTab.INVENTORY
                                }
                            )
                            NavTab.CONTROLS -> ControlsTab(state = state)
                            NavTab.INVENTORY -> InventoryTab(
                                state = state,
                                onExpandContainer = { minimizedContainerId = -1 }
                            )
                            NavTab.AFK -> AfkTab(state = state)
                        }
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

    if (showThemePicker) {
        ThemePickerDialog(
            currentThemeId = c.id,
            onSelect = { id ->
                PocketCraftController.setTheme(id)
                showThemePicker = false
            },
            onDismiss = { showThemePicker = false }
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

    // Auto-open interactive Minecraft Chest GUI over ANY screen (e.g. incoming /tpa GUI, /shop, /ah)
    val openContainer = state.openContainer
    if (openContainer != null && openContainer.containerId != minimizedContainerId) {
        ServerContainerDialog(
            container = openContainer,
            onClickSlot = { slot, right, shift ->
                PocketCraftController.clickContainerSlot(openContainer.containerId, slot, right, shift)
            },
            onMinimize = { minimizedContainerId = openContainer.containerId },
            onClose = {
                minimizedContainerId = -1
                PocketCraftController.closeContainer(openContainer.containerId)
            },
            playerInventory = state.inventory,
            isBedrock = state.activeServer?.edition == ServerEdition.BEDROCK
        )
    }

    state.serverForm?.let { form ->
        ServerFormDialog(
            form = form,
            onSelect = { json -> PocketCraftController.submitServerForm(form.formId, json) },
            onDismiss = { PocketCraftController.submitServerForm(form.formId, null) }
        )
    }

    val rc = state.remoteConfig
    if (rc != null &&
        rc.latestVersionCode > BuildConfig.VERSION_CODE &&
        rc.apkDownloadUrl.isNotBlank() &&
        (!state.otaUpdateDismissed || rc.forceUpdate)
    ) {
        val dlPct = state.otaDownloadProgress
        AlertDialog(
            onDismissRequest = { if (!rc.forceUpdate && dlPct == null) PocketCraftController.dismissOtaUpdate() },
            containerColor = c.surface1,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Update Available — v${rc.latestVersionName.ifBlank { rc.latestVersionCode.toString() }}",
                    color = c.inkPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = rc.changelog.ifBlank { "A newer version of VeltLauncher is ready to install. Your servers, accounts, and license key stay untouched." },
                        color = c.inkSecondary,
                        fontSize = 12.5.sp
                    )
                    if (dlPct != null) {
                        Text(
                            text = "Downloading update... $dlPct%",
                            color = c.accent,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    state.otaError?.let { err ->
                        Text(text = err, color = c.dangerInk, fontSize = 11.5.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = dlPct == null,
                    onClick = { PocketCraftController.startOtaUpdate(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(if (dlPct != null) "Downloading..." else "Update Now", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                if (!rc.forceUpdate && dlPct == null) {
                    TextButton(onClick = { PocketCraftController.dismissOtaUpdate() }) {
                        Text("Later", color = c.inkSecondary)
                    }
                }
            }
        )
    }
}

/* ---------- Top Bar & Compact Telemetry Strip ---------- */

@Composable
private fun TopBar(
    state: PocketCraftUiState,
    onOpenPlayers: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenThemes: () -> Unit
) {
    val c = VeltTheme.colors
    val isActive = state.connectionState != ConnectionState.DISCONNECTED
    val dotColor = when (state.connectionState) {
        ConnectionState.ONLINE -> c.online
        ConnectionState.DISCONNECTED -> c.inkMuted
        else -> c.accent
    }
    val hpFrac by animateFloatAsState(
        targetValue = (state.stats.health / state.stats.maxHealth.coerceAtLeast(1f)).coerceIn(0f, 1f),
        label = "hp"
    )
    val foodFrac by animateFloatAsState(
        targetValue = (state.stats.food / 20f).coerceIn(0f, 1f),
        label = "food"
    )

    val aurora = rememberInfiniteTransition(label = "aurora")
    val pulseScale by aurora.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )
    val pulseAlpha by aurora.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseAlpha"
    )
    val shimmerShift by aurora.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerShift"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        c.surface1,
                        c.surface1.copy(alpha = 0.98f)
                    )
                )
            )
    ) {
        // Living Prism Aurora Top Accent Strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            c.accent.copy(alpha = 0.45f + 0.55f * shimmerShift),
                            c.online.copy(alpha = 0.95f),
                            c.bedrock.copy(alpha = 0.9f - 0.4f * shimmerShift)
                        )
                    )
                )
        )
        // Row 1: VL Crest + Server Name + Theme Toggle + Leave
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                VeltLogoMark(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, c.accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                )
                Box(
                    modifier = Modifier.size(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.connectionState == ConnectionState.ONLINE) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(c.online.copy(alpha = pulseAlpha))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
                Text(
                    text = state.activeServer?.name ?: "VeltLauncher",
                    color = c.inkPrimary,
                    fontSize = 16.5.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenThemes),
                    color = c.surface2,
                    border = BorderStroke(1.dp, c.accent.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(c.accent)
                        )
                        Text(
                            text = c.label.substringBefore(" ").uppercase(),
                            color = c.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.4.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (isActive) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .clickable { PocketCraftController.disconnect() },
                        color = c.dangerBg,
                        border = BorderStroke(1.dp, c.danger.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PowerSettingsNew,
                                contentDescription = "Leave",
                                tint = c.dangerInk,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                "Leave",
                                color = c.dangerInk,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Row 2: Crisp horizontal Edition pill + Live Session Timer + Status + PLR + LOG (never wraps in portrait!)
        val context = LocalContext.current
        val connectedAt = state.connectedAtMs
        var elapsedSec by remember(connectedAt) {
            mutableStateOf(
                if (connectedAt != null) ((System.currentTimeMillis() - connectedAt) / 1000L).coerceAtLeast(0L) else 0L
            )
        }
        LaunchedEffect(connectedAt, state.connectionState) {
            if (connectedAt != null && state.connectionState == ConnectionState.ONLINE) {
                while (true) {
                    elapsedSec = ((System.currentTimeMillis() - connectedAt) / 1000L).coerceAtLeast(0L)
                    kotlinx.coroutines.delay(1000L)
                }
            } else {
                elapsedSec = 0L
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            state.activeServer?.let { srv ->
                EditionTag(srv.edition)
            }
            if (connectedAt != null && state.connectionState == ConnectionState.ONLINE) {
                val hrs = elapsedSec / 3600L
                val mins = (elapsedSec % 3600L) / 60L
                val secs = elapsedSec % 60L
                val timerText = if (hrs > 0L) String.format("%dh %02dm", hrs, mins) else String.format("%02d:%02d", mins, secs)
                Surface(
                    color = c.onlineBg,
                    border = BorderStroke(1.dp, c.online.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "● $timerText",
                        color = c.online,
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = state.statusMessage,
                color = c.inkSecondary,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenPlayers),
                color = c.surface2,
                border = BorderStroke(1.dp, c.hairlineStrong),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = if (state.players.isEmpty()) "PLR" else "PLR ${state.players.size}",
                    color = if (state.players.isNotEmpty()) c.inkPrimary else c.inkSecondary,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenLogs),
                color = c.surface2,
                border = BorderStroke(1.dp, c.hairlineStrong),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = if (state.logs.isEmpty()) "LOG" else "LOG ${state.logs.size}",
                    color = c.inkSecondary,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
        }

        // Minecraft Pixel Hearts & Hunger Bar + Tappable Coordinates (smoothly expands while active!)
        AnimatedVisibility(
            visible = isActive,
            enter = expandVertically(tween(260)) + fadeIn(tween(220)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.canvas)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MinecraftVitalsBar(
                    health = state.stats.health,
                    maxHealth = state.stats.maxHealth,
                    food = state.stats.food
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val coordStr = "${state.stats.x.toInt()}, ${state.stats.y.toInt()}, ${state.stats.z.toInt()}"
                    Text(
                        text = "HP ${state.stats.health.toInt()}/${state.stats.maxHealth.toInt()} · FOOD ${state.stats.food}/20 · $coordStr ⧉",
                        color = c.inkSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Minecraft Coordinates", coordStr))
                            Toast.makeText(context, "Copied coords: $coordStr", Toast.LENGTH_SHORT).show()
                        }
                    )
                    Text(
                        text = state.username?.let { "@$it" } ?: "Connecting...",
                        color = if (state.username != null) c.inkPrimary else c.inkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (state.sessions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.surface1)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.sessions.forEach { sess ->
                    val sDot = when (sess.connectionState) {
                        ConnectionState.ONLINE -> c.online
                        ConnectionState.DISCONNECTED -> c.inkMuted
                        else -> c.accent
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .clickable { PocketCraftController.selectSession(sess.id) },
                        color = if (sess.selected) c.accentBg else c.surface2,
                        border = BorderStroke(1.dp, if (sess.selected) c.accent else c.hairlineStrong),
                        shape = RoundedCornerShape(2.dp)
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
                            val sessTimer = if (sess.connectionState == ConnectionState.ONLINE && sess.connectedAtMs != null) {
                                val es = ((System.currentTimeMillis() - sess.connectedAtMs) / 1000L).coerceAtLeast(0L)
                                val eh = es / 3600L
                                val em = (es % 3600L) / 60L
                                val ec = es % 60L
                                if (eh > 0L) " · ${eh}h${String.format("%02d", em)}m" else " · ${String.format("%02d:%02d", em, ec)}"
                            } else ""
                            Text(
                                text = "${sess.username ?: sess.server.accountLabel} · ${sess.server.name}$sessTimer",
                                color = if (sess.selected) c.accent else c.inkPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (sess.selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Disconnect account",
                                tint = c.inkMuted,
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
                            .clip(RoundedCornerShape(2.dp))
                            .clickable { PocketCraftController.disconnectAll() },
                        color = c.dangerBg,
                        border = BorderStroke(1.dp, c.danger.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = "Leave All (${state.sessions.size})",
                            color = c.dangerInk,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = c.hairline)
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
    val c = VeltTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = c.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
            Text(valueText, color = c.inkPrimary, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(c.surface3)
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
    val c = VeltTheme.colors
    val isJava = edition == ServerEdition.JAVA
    val fg = if (isJava) c.java else c.bedrock
    val bg = if (isJava) c.javaBg else c.bedrockBg
    Surface(
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(3.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(fg)
            )
            Text(
                text = if (isJava) "JAVA" else "BEDROCK",
                color = fg,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/* ---------- TAB 1: SERVERS ---------- */

@Composable
private fun ConnectTab(state: PocketCraftUiState) {
    val c = VeltTheme.colors
    val context = LocalContext.current
    val pm = remember { context.getSystemService(PowerManager::class.java) }
    var batteryExempt by remember { mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var edition by remember { mutableStateOf(ServerEdition.JAVA) }
    var accountLabel by remember { mutableStateOf("main-account") }
    var javaTag by remember { mutableStateOf("java-main") }
    var bedrockTag by remember { mutableStateOf("bedrock-main") }
    var connectPage by remember { mutableIntStateOf(0) } // 0 = SERVERS, 1 = JAVA LOGIN, 2 = BEDROCK LOGIN
    var showAddServer by remember(state.config.servers.isEmpty()) {
        mutableStateOf(state.config.servers.isEmpty())
    }

    val javaAccounts = remember(state.config.accounts) {
        state.config.accounts.filter { it.edition == ServerEdition.JAVA }
    }
    val bedrockAccounts = remember(state.config.accounts) {
        state.config.accounts.filter { it.edition == ServerEdition.BEDROCK }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Clean 3-Tab Pill Switcher with live counts: SERVERS | JAVA | BEDROCK
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(c.surface1)
                .border(1.dp, c.hairlineStrong, RoundedCornerShape(10.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(0, "SERVERS (${state.config.servers.size})", c.accent),
                Triple(1, "JAVA (${javaAccounts.size})", c.java),
                Triple(2, "BEDROCK (${bedrockAccounts.size})", c.bedrock)
            ).forEach { (idx, label, col) ->
                val active = connectPage == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (active) col.copy(alpha = 0.18f) else Color.Transparent)
                        .border(
                            1.dp,
                            if (active) col.copy(alpha = 0.85f) else Color.Transparent,
                            RoundedCornerShape(7.dp)
                        )
                        .clickable { connectPage = idx }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) col else c.inkSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (connectPage == 1 || connectPage == 2) {
            val isBedrockPage = connectPage == 2
            val pageEdition = if (isBedrockPage) ServerEdition.BEDROCK else ServerEdition.JAVA
            val accentCol = if (isBedrockPage) c.bedrock else c.java
            val accentBgCol = if (isBedrockPage) c.bedrockBg else c.javaBg
            val pageAccounts = if (isBedrockPage) bedrockAccounts else javaAccounts
            val tagValue = if (isBedrockPage) bedrockTag else javaTag
            val onTagChange: (String) -> Unit = { v ->
                if (isBedrockPage) bedrockTag = v else javaTag = v
            }

            // Dedicated Edition Login Header Card
            Panel(borderColor = accentCol.copy(alpha = 0.65f)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (isBedrockPage) "BEDROCK / POCKET LOGIN" else "JAVA EDITION LOGIN",
                                color = accentCol,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = if (isBedrockPage) "Official Xbox Live Device-Code Auth" else "Official Microsoft Java Profile Auth",
                                color = c.inkSecondary,
                                fontSize = 11.sp
                            )
                        }
                        EditionTag(pageEdition)
                    }

                    Text(
                        text = if (isBedrockPage) {
                            "Sign into your Bedrock / Pocket Edition (Xbox Live) account here. Tokens are stored separately from Java, so the same Microsoft email works cleanly on both editions."
                        } else {
                            "Sign into your Minecraft Java Edition Microsoft account here. Tokens are stored separately from Bedrock, so the same Microsoft email works cleanly on both editions."
                        },
                        color = c.inkSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )

                    FlatInput(
                        modifier = Modifier.fillMaxWidth(),
                        value = tagValue,
                        onValueChange = onTagChange,
                        label = if (isBedrockPage) "Bedrock Account Tag" else "Java Account Tag",
                        placeholder = if (isBedrockPage) "bedrock-main, pe-alt" else "java-main, java-alt"
                    )

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val fallback = if (isBedrockPage) "bedrock-main" else "java-main"
                            val clean = tagValue.trim().ifEmpty { fallback }
                            PocketCraftController.signInAccount(clean, pageEdition, forceFresh = false)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentCol,
                            contentColor = if (c.isDark) Color(0xFF0E1013) else Color(0xFFFFFFFF)
                        ),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = if (isBedrockPage) "+ Sign In Bedrock (Xbox Live)" else "+ Sign In Java (Microsoft)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            state.lastError?.let { errMsg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = c.dangerBg,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.dp, c.danger.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("LOGIN ERROR", color = c.dangerInk, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp)
                            TextButton(
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                onClick = { PocketCraftController.clearLastError() }
                            ) {
                                Text("Dismiss", color = c.inkSecondary, fontSize = 11.5.sp)
                            }
                        }
                        Text(text = errMsg, color = c.dangerInk, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            SectionHeader(
                title = if (isBedrockPage) "SAVED BEDROCK ACCOUNTS" else "SAVED JAVA ACCOUNTS",
                trailing = "${pageAccounts.size} saved"
            )

            Panel {
                if (pageAccounts.isEmpty()) {
                    Text(
                        text = if (isBedrockPage) {
                            "No Bedrock accounts signed in yet. Tap '+ Sign In Bedrock (Xbox Live)' above to add one."
                        } else {
                            "No Java accounts signed in yet. Tap '+ Sign In Java (Microsoft)' above to add one."
                        },
                        color = c.inkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        pageAccounts.forEachIndexed { idx, acc ->
                            if (idx > 0) HorizontalDivider(thickness = 1.dp, color = c.hairline)
                            val matchingServer = state.config.servers.firstOrNull { it.edition == pageEdition }
                            val isAccLive = state.sessions.any {
                                it.server.accountLabel.equals(acc.label, ignoreCase = true) &&
                                    it.server.edition == pageEdition &&
                                    it.connectionState != ConnectionState.DISCONNECTED
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = acc.username ?: acc.label,
                                        color = c.inkPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Tag: ${acc.label}",
                                        color = c.inkMuted,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (matchingServer != null) {
                                        Button(
                                            onClick = {
                                                if (isAccLive) {
                                                    state.sessions.firstOrNull {
                                                        it.server.accountLabel.equals(acc.label, ignoreCase = true) &&
                                                            it.server.edition == pageEdition
                                                    }?.let { PocketCraftController.disconnectSession(it.id) }
                                                } else {
                                                    PocketCraftController.connectAccountToServer(acc.label, matchingServer)
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isAccLive) c.danger else accentBgCol,
                                                contentColor = if (isAccLive) Color(0xFFFBF8F3) else accentCol
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                            shape = RoundedCornerShape(2.dp)
                                        ) {
                                            Text(if (isAccLive) "Stop" else "Join", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    TextButton(
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        onClick = { PocketCraftController.signInAccount(acc.label, pageEdition, forceFresh = true) }
                                    ) {
                                        Text("Re-Auth", color = c.inkSecondary, fontSize = 10.5.sp)
                                    }
                                    TextButton(
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        onClick = { PocketCraftController.signOutAccount(acc.label, pageEdition) }
                                    ) {
                                        Text("Out", color = c.dangerInk, fontSize = 10.5.sp)
                                    }
                                }
                            }
                        }

                        if (pageAccounts.size >= 2 && state.config.servers.any { it.edition == pageEdition }) {
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    val target = state.config.servers.firstOrNull { it.edition == pageEdition }
                                    if (target != null) {
                                        pageAccounts.forEach { acc ->
                                            PocketCraftController.connectAccountToServer(acc.label, target)
                                        }
                                    }
                                },
                                border = BorderStroke(1.dp, accentCol.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(2.dp)
                            ) {
                                Text(
                                    text = if (isBedrockPage) "Launch All Bedrock Accounts" else "Launch All Java Accounts",
                                    color = accentCol,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    edition = pageEdition
                    port = if (isBedrockPage) "19132" else "25565"
                    accountLabel = pageAccounts.firstOrNull()?.label ?: tagValue.trim().ifEmpty {
                        if (isBedrockPage) "bedrock-main" else "java-main"
                    }
                    connectPage = 0
                },
                border = BorderStroke(1.dp, c.hairlineStrong),
                shape = RoundedCornerShape(2.dp)
            ) {
                Text(
                    text = if (isBedrockPage) "Go to Servers & Add Bedrock Server ->" else "Go to Servers & Add Java Server ->",
                    color = c.inkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
        } else {
        if (!batteryExempt) {
            Panel(borderColor = c.accent.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Prevent 30-Min Disconnects", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Allow unrestricted background battery so Android Doze doesn't drop your AFK session.",
                            color = c.inkSecondary,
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
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                        shape = RoundedCornerShape(2.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Quick Overview Strip (replaces duplicate Java/Bedrock shortcut cards)
        val liveCount = state.sessions.count { it.connectionState != ConnectionState.DISCONNECTED }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = c.surface1,
            border = BorderStroke(1.dp, c.hairline),
            shape = RoundedCornerShape(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (liveCount > 0) "$liveCount Session${if (liveCount == 1) "" else "s"} Active" else "Ready to AFK",
                        color = if (liveCount > 0) c.online else c.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${state.config.accounts.size} accounts · Unlimited multi-account",
                        color = c.inkSecondary,
                        fontSize = 11.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.config.servers.size >= 2) {
                        OutlinedButton(
                            onClick = {
                                if (liveCount > 0) PocketCraftController.disconnectAll()
                                else state.config.servers.forEach { PocketCraftController.connect(it) }
                            },
                            border = BorderStroke(1.dp, if (liveCount > 0) c.danger.copy(alpha = 0.6f) else c.accent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (liveCount > 0) "Leave All" else "Join All",
                                color = if (liveCount > 0) c.dangerInk else c.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Button(
                        onClick = { showAddServer = !showAddServer },
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (showAddServer) "Close" else "+ Server",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Last Error Banner
        state.lastError?.let { errMsg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = c.dangerBg,
                shape = RoundedCornerShape(3.dp),
                border = BorderStroke(1.dp, c.danger.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "CONNECTION ERROR",
                            color = c.dangerInk,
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
                                Text("Copy", color = c.inkPrimary, fontSize = 11.5.sp)
                            }
                            TextButton(
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                onClick = { PocketCraftController.clearLastError() }
                            ) {
                                Text("Dismiss", color = c.inkSecondary, fontSize = 11.5.sp)
                            }
                        }
                    }
                    Text(
                        text = errMsg,
                        color = c.dangerInk,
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
                    color = c.inkSecondary,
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
                    Panel(borderColor = if (isCurrent) c.online.copy(alpha = 0.55f) else c.hairline) {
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
                                        color = c.inkPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${srv.host}:${srv.port}  ·  ${srv.accountLabel}",
                                    color = c.inkSecondary,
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
                                        containerColor = if (isCurrent) c.danger else c.accent,
                                        contentColor = if (isCurrent) Color(0xFFFBF8F3) else c.accentInk
                                    ),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(2.dp)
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
                                        tint = c.inkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Add Server Section (smooth spring animation!)
        AnimatedVisibility(
            visible = showAddServer,
            enter = expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) + fadeIn(tween(220)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(140))
        ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        color = c.bedrock,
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
                val editionAccounts = if (edition == ServerEdition.BEDROCK) bedrockAccounts else javaAccounts
                if (editionAccounts.isNotEmpty()) {
                    val chipAccent = if (edition == ServerEdition.BEDROCK) c.bedrock else c.java
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        editionAccounts.forEach { acc ->
                            val picked = accountLabel.equals(acc.label, ignoreCase = true)
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .clickable { accountLabel = acc.label },
                                color = if (picked) chipAccent.copy(alpha = 0.18f) else c.surface2,
                                border = BorderStroke(1.dp, if (picked) chipAccent else c.hairline),
                                shape = RoundedCornerShape(2.dp)
                            ) {
                                Text(
                                    text = acc.username?.let { "$it (${acc.label})" } ?: acc.label,
                                    color = if (picked) chipAccent else c.inkSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (picked) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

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
                        border = BorderStroke(1.dp, c.hairlineStrong),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text("Save", color = c.inkPrimary, fontWeight = FontWeight.Medium)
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
                            showAddServer = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Save & Connect", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        }
        }
        Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EditionSegmentedControl(
    selected: ServerEdition,
    onSelect: (ServerEdition) -> Unit
) {
    val c = VeltTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(c.surface2)
            .border(1.dp, c.hairline, RoundedCornerShape(2.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        listOf(
            ServerEdition.JAVA to "Java Edition",
            ServerEdition.BEDROCK to "Bedrock Edition"
        ).forEach { (ed, title) ->
            val isSelected = selected == ed
            val activeAccent = if (ed == ServerEdition.JAVA) c.java else c.bedrock
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isSelected) c.surface3 else Color.Transparent)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) activeAccent.copy(alpha = 0.5f) else Color.Transparent,
                        shape = RoundedCornerShape(2.dp)
                    )
                    .clickable { onSelect(ed) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    color = if (isSelected) c.inkPrimary else c.inkSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

/* ---------- TAB 2: CHAT ---------- */

@Composable
private fun ChatTab(
    state: PocketCraftUiState,
    onOpenAddMacro: () -> Unit,
    onJumpToInventory: () -> Unit
) {
    val c = VeltTheme.colors
    var input by remember { mutableStateOf("") }
    var tabBaseInput by remember { mutableStateOf("") }
    var tabCycleIndex by remember { mutableStateOf(-1) }
    var lastAppliedCompletion by remember { mutableStateOf<String?>(null) }
    var sentHistory by remember { mutableStateOf(listOf<String>()) }
    var historyIndex by remember { mutableIntStateOf(-1) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val displayedChat = remember(state.chat, searchQuery, showSearch) {
        val q = if (showSearch) searchQuery.trim() else ""
        if (q.isEmpty()) state.chat else state.chat.filter { it.plain.contains(q, ignoreCase = true) }
    }

    fun applySuggestion(base: String, start: Int, length: Int, choice: String, appendSpace: Boolean = false): String {
        val safeStart = start.coerceIn(0, base.length)
        val safeEnd = (safeStart + length.coerceAtLeast(0)).coerceIn(safeStart, base.length)
        val cleanChoice = if (safeStart > 0 && base[safeStart - 1] == '/' && choice.startsWith("/")) {
            choice.removePrefix("/")
        } else {
            choice
        }
        val suffix = if (appendSpace && !cleanChoice.endsWith(" ")) " " else ""
        return base.substring(0, safeStart) + cleanChoice + suffix + base.substring(safeEnd)
    }

    fun submitInput() {
        val trimmed = input.trim()
        if (trimmed.isNotEmpty()) {
            PocketCraftController.sendChat(trimmed)
            if (sentHistory.firstOrNull() != trimmed) {
                sentHistory = (listOf(trimmed) + sentHistory).take(40)
            }
            historyIndex = -1
            input = ""
            lastAppliedCompletion = null
            tabBaseInput = ""
            tabCycleIndex = -1
            PocketCraftController.clearTabSuggestions()
        }
    }

    LaunchedEffect(displayedChat.size) {
        if (displayedChat.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(displayedChat.lastIndex)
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ChatCraft-style Compact Chat Utility Bar (Search + Timestamps + Auto-Reply badge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            showSearch = !showSearch
                            if (!showSearch) searchQuery = ""
                        },
                    color = if (showSearch) c.accentBg else c.surface2,
                    border = BorderStroke(1.dp, if (showSearch) c.accent else c.hairlineStrong),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "Search chat",
                            tint = if (showSearch) c.accent else c.inkSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (showSearch && searchQuery.isNotBlank()) "SEARCH (${displayedChat.size})" else "SEARCH",
                            color = if (showSearch) c.accent else c.inkSecondary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                val showTime = state.config.afk.chatTimestamps
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            PocketCraftController.updateAfk { it.copy(chatTimestamps = !it.chatTimestamps) }
                        },
                    color = if (showTime) c.accentBg else c.surface2,
                    border = BorderStroke(1.dp, if (showTime) c.accent else c.hairlineStrong),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (showTime) "TIME: ON" else "TIME: OFF",
                        color = if (showTime) c.accent else c.inkSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            if (state.config.afk.autoReplyEnabled && state.config.afk.autoReplyTrigger.isNotBlank()) {
                Surface(
                    color = c.onlineBg,
                    border = BorderStroke(1.dp, c.online.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "AUTO-REPLY ON",
                        color = c.online,
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showSearch,
            enter = expandVertically(tween(180)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
        ) {
            FlatInput(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "Filter chat messages",
                placeholder = "Type player name or keyword..."
            )
        }

        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            color = c.surface1,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, c.hairline)
        ) {
            if (displayedChat.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (showSearch && searchQuery.isNotBlank()) "No messages match \"$searchQuery\"." else "Live chat appears here once connected.",
                        color = c.inkMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(displayedChat, key = { it.id }) { line ->
                        val bg = if (line.keywordHit != null) c.accentBg else Color.Transparent
                        val color = when {
                            line.isError -> c.dangerInk
                            line.isSystem -> c.inkSecondary
                            else -> c.inkPrimary
                        }
                        val styledText = rememberStyledMinecraftText(
                            plain = line.plain,
                            spans = if (line.isError) emptyList() else line.spans,
                            defaultColor = color,
                            isDark = c.isDark
                        )
                        val chatCtx = LocalContext.current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .background(bg)
                                .clickable {
                                    val cm = chatCtx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("chat", line.plain))
                                    Toast.makeText(chatCtx, "Copied message", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (state.config.afk.chatTimestamps) {
                                Text(
                                    text = timeFmt.format(Date(line.timestampMs)),
                                    color = c.inkMuted,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Text(
                                text = styledText,
                                color = color,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        }

        // 1-Tap Incoming TPA Request Bar
        state.pendingTpa?.let { tpa ->
            Surface(
                color = c.accentBg,
                border = BorderStroke(1.dp, c.accent),
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TPA FROM ${tpa.requester}",
                            color = c.inkPrimary,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tpa.rawText,
                            color = c.inkSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.clip(RoundedCornerShape(2.dp)).clickable { PocketCraftController.respondTpa(true) },
                            color = c.accent,
                            shape = RoundedCornerShape(2.dp)
                        ) {
                            Text("ACCEPT", color = c.accentInk, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                        Surface(
                            modifier = Modifier.clip(RoundedCornerShape(2.dp)).clickable { PocketCraftController.respondTpa(false) },
                            color = c.dangerBg,
                            border = BorderStroke(1.dp, c.danger),
                            shape = RoundedCornerShape(2.dp)
                        ) {
                            Text("DENY", color = c.dangerInk, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                    }
                }
            }
        }

        // Live Server Menu Banner (jumps straight to interactive Chest GUI)
        state.openContainer?.let { container ->
            val menuTitle = rememberStyledMinecraftText(
                plain = container.title,
                spans = container.titleSpans,
                defaultColor = c.inkPrimary,
                isDark = c.isDark
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(2.dp))
                    .clickable(onClick = onJumpToInventory),
                color = c.accentBg,
                border = BorderStroke(1.dp, c.accent),
                shape = RoundedCornerShape(2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Inventory2,
                            contentDescription = null,
                            tint = c.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = menuTitle,
                            color = c.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "OPEN GUI ->",
                        color = c.accent,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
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
                val argCommands = setOf("/tpa", "/tpahere", "/msg", "/tell", "/w", "/whisper", "/pay", "/tp")
                state.config.macros.forEach { cmd ->
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .clickable {
                                val normalized = cmd.trim()
                                if (normalized.lowercase() in argCommands) {
                                    val prefill = "$normalized "
                                    input = prefill
                                    lastAppliedCompletion = null
                                    tabBaseInput = prefill
                                    tabCycleIndex = -1
                                    PocketCraftController.requestTabComplete(prefill)
                                } else {
                                    PocketCraftController.sendChat(cmd)
                                }
                            },
                        color = c.surface2,
                        border = BorderStroke(1.dp, c.hairline),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = cmd,
                            color = c.inkPrimary,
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
                    .clip(RoundedCornerShape(2.dp))
                    .clickable(onClick = onOpenAddMacro),
                color = c.surface2,
                border = BorderStroke(1.dp, c.hairlineStrong),
                shape = RoundedCornerShape(2.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add command", tint = c.inkPrimary, modifier = Modifier.size(16.dp))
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
                            .clip(RoundedCornerShape(2.dp))
                            .clickable {
                                val base = if (tabCycleIndex >= 0) tabBaseInput else input
                                val applied = applySuggestion(base, state.tabStart, state.tabLength, suggestion, appendSpace = true)
                                lastAppliedCompletion = applied
                                input = applied
                                tabBaseInput = applied
                                tabCycleIndex = -1
                                PocketCraftController.clearTabSuggestions()
                            },
                        color = if (isSel) c.accentBg else c.surface2,
                        border = BorderStroke(1.dp, if (isSel) c.accent else c.hairlineStrong),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = suggestion,
                            color = if (isSel) c.accent else c.inkPrimary,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Grounded Input Bar with Chat History Arrows (↑/↓) + TAB Autocomplete + Send
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(c.surface1)
                .border(1.dp, c.hairlineStrong, RoundedCornerShape(10.dp))
                .padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Up / Down Sent Command History Buttons (ChatCraft parity)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Surface(
                    modifier = Modifier
                        .size(width = 24.dp, height = 18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = sentHistory.isNotEmpty()) {
                            val nextIdx = (historyIndex + 1).coerceAtMost(sentHistory.lastIndex)
                            historyIndex = nextIdx
                            input = sentHistory[nextIdx]
                        },
                    color = c.surface2,
                    border = BorderStroke(1.dp, c.hairline),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = "Previous command",
                            tint = if (sentHistory.isNotEmpty()) c.inkPrimary else c.inkMuted,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .size(width = 24.dp, height = 18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = historyIndex >= 0) {
                            if (historyIndex > 0) {
                                historyIndex -= 1
                                input = sentHistory[historyIndex]
                            } else {
                                historyIndex = -1
                                input = ""
                            }
                        },
                    color = c.surface2,
                    border = BorderStroke(1.dp, c.hairline),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.ArrowDownward,
                            contentDescription = "Next command",
                            tint = if (historyIndex >= 0) c.inkPrimary else c.inkMuted,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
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
                placeholder = { Text("Message or /command...", color = c.inkMuted, fontSize = 13.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitInput() }),
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = c.inkPrimary,
                    unfocusedTextColor = c.inkPrimary
                )
            )
            Surface(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(2.dp))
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
                color = if (state.tabSuggestions.isNotEmpty()) c.accentBg else c.surface2,
                border = BorderStroke(1.dp, if (state.tabSuggestions.isNotEmpty()) c.accent else c.hairlineStrong),
                shape = RoundedCornerShape(2.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "TAB",
                        color = if (state.tabSuggestions.isNotEmpty()) c.accent else c.inkPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Surface(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .clickable { submitInput() },
                color = c.accent,
                shape = RoundedCornerShape(2.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Send, contentDescription = "Send", tint = c.accentInk, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/* ---------- TAB 3: RADAR & CONTROLS ---------- */

@Composable
private fun ControlsTab(state: PocketCraftUiState) {
    val c = VeltTheme.colors
    var zoom by remember { mutableFloatStateOf(1.25f) }
    val namePaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            typeface = android.graphics.Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    val strokePaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            typeface = android.graphics.Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 5f
            color = android.graphics.Color.argb(220, 14, 14, 13)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Simplistic, Blocky, ChatCraft-Style Minecraft Terrain Map + Entity Radar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(268.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF111316))
                .border(1.dp, c.hairlineStrong, RoundedCornerShape(3.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val pxPerBlock = (minOf(size.width, size.height) / 30f) * zoom

                val grid = state.minimap
                if (grid.size > 0 && grid.colors.size == grid.size * grid.size) {
                    val hasTypes = grid.cellTypes.size == grid.colors.size
                    val half = grid.size / 2f
                    val fracX = (state.stats.x - kotlin.math.floor(state.stats.x)).toFloat()
                    val fracZ = (state.stats.z - kotlin.math.floor(state.stats.z)).toFloat()
                    val tileSize = ceil(pxPerBlock.toDouble()).toFloat() + 0.4f
                    val wallOutline = Color(0xFF141619)
                    val gridLine = Color.Black.copy(alpha = 0.18f)

                    for (gz in 0 until grid.size) {
                        val rowOff = gz * grid.size
                        val py = cy + ((gz - half) - fracZ) * pxPerBlock
                        if (py + tileSize < 0f || py > size.height) continue
                        for (gx in 0 until grid.size) {
                            val px = cx + ((gx - half) - fracX) * pxPerBlock
                            if (px + tileSize < 0f || px > size.width) continue
                            val idx = rowOff + gx
                            val argb = grid.colors[idx]
                            drawRect(
                                color = Color(argb),
                                topLeft = Offset(px, py),
                                size = Size(tileSize, tileSize)
                            )
                            if (hasTypes && grid.cellTypes[idx] == MinecraftCatalog.CELL_WALL && pxPerBlock >= 6f) {
                                drawRect(
                                    color = wallOutline,
                                    topLeft = Offset(px, py),
                                    size = Size(pxPerBlock, pxPerBlock),
                                    style = Stroke(width = 1.4f)
                                )
                            }
                        }
                    }

                    if (pxPerBlock >= 8f) {
                        for (i in 0..grid.size) {
                            val gx = cx + ((i - half) - fracX) * pxPerBlock
                            val gz = cy + ((i - half) - fracZ) * pxPerBlock
                            if (gx in 0f..size.width) drawLine(gridLine, Offset(gx, 0f), Offset(gx, size.height), 0.8f)
                            if (gz in 0f..size.height) drawLine(gridLine, Offset(0f, gz), Offset(size.width, gz), 0.8f)
                        }
                    }
                } else {
                    // Clean blocky coordinate grid while chunks load
                    val gridStep = (pxPerBlock * 2f).coerceAtLeast(16f)
                    val gridCol = Color.White.copy(alpha = 0.06f)
                    var gx = cx % gridStep
                    while (gx < size.width) {
                        drawLine(gridCol, Offset(gx, 0f), Offset(gx, size.height), 1f)
                        gx += gridStep
                    }
                    var gz = cy % gridStep
                    while (gz < size.height) {
                        drawLine(gridCol, Offset(0f, gz), Offset(size.width, gz), 1f)
                        gz += gridStep
                    }
                    listOf(4f, 8f, 12f).forEach { r ->
                        drawRect(
                            color = c.hairlineStrong.copy(alpha = 0.45f),
                            topLeft = Offset(cx - r * pxPerBlock, cy - r * pxPerBlock),
                            size = Size(r * 2f * pxPerBlock, r * 2f * pxPerBlock),
                            style = Stroke(width = 1f)
                        )
                    }
                    drawLine(c.accent.copy(alpha = 0.35f), Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 1f)
                    drawLine(c.accent.copy(alpha = 0.35f), Offset(0f, cy), Offset(size.width, cy), strokeWidth = 1f)
                }

                // Blocky Minecraft square markers + nearby player usernames
                var labelsDrawn = 0
                val sortedEntities = state.entities.sortedByDescending { it.isPlayer }
                sortedEntities.forEach { ent ->
                    val dx = (ent.x - state.stats.x).toFloat()
                    val dz = (ent.z - state.stats.z).toFloat()
                    val ex = cx + dx * pxPerBlock
                    val ez = cy + dz * pxPerBlock
                    if (ex in 4f..(size.width - 4f) && ez in 4f..(size.height - 4f)) {
                        val halfBox = if (ent.isPlayer) 6.5f else 4.5f
                        val dotColor = when {
                            ent.isPlayer -> Color(0xFF55AAFF)
                            ent.hostile -> Color(0xFFEB5B34)
                            else -> Color(0xFFE5C13A)
                        }
                        drawRect(
                            color = Color.Black.copy(alpha = 0.85f),
                            topLeft = Offset(ex - halfBox - 2f, ez - halfBox - 2f),
                            size = Size((halfBox + 2f) * 2f, (halfBox + 2f) * 2f)
                        )
                        drawRect(
                            color = dotColor,
                            topLeft = Offset(ex - halfBox, ez - halfBox),
                            size = Size(halfBox * 2f, halfBox * 2f)
                        )
                        if (ent.isPlayer && labelsDrawn < 6 && ent.name.isNotBlank()) {
                            labelsDrawn++
                            val labelY = (ez - halfBox - 7f).coerceAtLeast(24f)
                            namePaint.color = android.graphics.Color.rgb(239, 235, 226)
                            val label = ent.name.take(14)
                            drawContext.canvas.nativeCanvas.drawText(label, ex, labelY, strokePaint)
                            drawContext.canvas.nativeCanvas.drawText(label, ex, labelY, namePaint)
                        }
                    }
                }

                // Crisp blocky player arrow
                rotate(degrees = state.stats.yaw + 180f, pivot = Offset(cx, cy)) {
                    val path = Path().apply {
                        moveTo(cx, cy - 12f)
                        lineTo(cx + 8f, cy + 9f)
                        lineTo(cx, cy + 4.5f)
                        lineTo(cx - 8f, cy + 9f)
                        close()
                    }
                    drawPath(path, color = Color.Black, style = Stroke(width = 4.2f))
                    drawPath(path, color = c.accent)
                }
            }

            // Minimalist top map bar with SLICE/TOP toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = Color(0xCC0E0E0D),
                        border = BorderStroke(1.dp, if (state.minimap.size > 0 && !state.radarPaused) c.online.copy(alpha = 0.5f) else c.hairline),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (state.radarPaused) c.accent else if (state.minimap.size > 0) c.online else c.java)
                            )
                            Text(
                                text = if (state.radarPaused) "PAUSED" else "${if (state.mapSliceMode) "FLOOR" else "TOP"} · ${state.entities.size}",
                                color = Color(0xFFEFEBE2),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .clickable { PocketCraftController.toggleMapSliceMode() },
                        color = Color(0xCC0E0E0D),
                        border = BorderStroke(1.dp, c.accent.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = if (state.mapSliceMode) "TOP" else "FLOOR",
                            color = c.accent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    SmallMapButton("-") { zoom = (zoom - 0.25f).coerceAtLeast(0.75f) }
                    SmallMapButton("+") { zoom = (zoom + 0.25f).coerceAtMost(2.4f) }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .clickable { PocketCraftController.toggleRadarPaused() },
                        color = if (state.radarPaused) c.accentBg else Color(0xCC0E0E0D),
                        border = BorderStroke(1.dp, if (state.radarPaused) c.accent else c.hairlineStrong),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Icon(
                            if (state.radarPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (state.radarPaused) "Resume Map" else "Pause Map",
                            tint = if (state.radarPaused) c.accent else Color(0xFFEFEBE2),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp).size(15.dp)
                        )
                    }
                }
            }

            // Minimal compass North indicator & bottom legends
            Text(
                text = "N",
                color = c.accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 42.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xAA0E0E0D))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
            Surface(
                color = Color(0xCC0E0E0D),
                border = BorderStroke(1.dp, Color(0x44FFFFFF)),
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
            ) {
                Text(
                    text = "${state.stats.x.toInt()}, ${state.stats.y.toInt()}, ${state.stats.z.toInt()}",
                    color = Color(0xFFEFEBE2),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Surface(
                color = Color(0xCC0E0E0D),
                border = BorderStroke(1.dp, Color(0x44FFFFFF)),
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
            ) {
                Text(
                    text = "FLOOR · WALL · PLR · MOB",
                    color = Color(0xFFAAA499),
                    fontSize = 8.5.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }

        // Minimalistic Movement Console (Hold D-Pad for smooth 20 TPS vanilla walking!)
        Panel {
            var activeMoveDir by remember { mutableStateOf<String?>(null) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("CONTROLS", color = c.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp)
                    Surface(
                        color = if (activeMoveDir != null) c.accentBg else c.surface2,
                        border = BorderStroke(1.dp, if (activeMoveDir != null) c.accent else c.hairline),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = if (activeMoveDir != null) "MOVING $activeMoveDir" else "HOLD TO WALK",
                            color = if (activeMoveDir != null) c.accent else c.inkMuted,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HoldPadButton(Icons.Rounded.ArrowUpward, "Forward") { held ->
                            activeMoveDir = if (held) "FWD" else null
                            PocketCraftController.setMovementInput(if (held) 1f else 0f, 0f)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HoldPadButton(Icons.Rounded.ArrowBack, "Left") { held ->
                                activeMoveDir = if (held) "LEFT" else null
                                PocketCraftController.setMovementInput(0f, if (held) -1f else 0f)
                            }
                            PadButton(Icons.Rounded.Shield, "Sneak", active = state.sneaking) {
                                PocketCraftController.toggleSneak()
                            }
                            HoldPadButton(Icons.Rounded.ArrowForward, "Right") { held ->
                                activeMoveDir = if (held) "RIGHT" else null
                                PocketCraftController.setMovementInput(0f, if (held) 1f else 0f)
                            }
                        }
                        HoldPadButton(Icons.Rounded.ArrowDownward, "Back") { held ->
                            activeMoveDir = if (held) "BACK" else null
                            PocketCraftController.setMovementInput(if (held) -1f else 0f, 0f)
                        }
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
                            ActionTile(Modifier.weight(1f), "Jump", c.accentBg, c.accent) {
                                PocketCraftController.moveStep(0f, 0f, jump = true)
                            }
                            if (state.stats.health <= 0f) {
                                ActionTile(Modifier.weight(1f), "Respawn", c.onlineBg, c.online) {
                                    PocketCraftController.respawn()
                                }
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            ActionTile(Modifier.weight(1f), "Hit", c.dangerBg, c.dangerInk) {
                                PocketCraftController.swingArm()
                            }
                            ActionTile(Modifier.weight(1f), "Use", c.accentBg, c.accent) {
                                PocketCraftController.useItem()
                            }
                            ActionTile(Modifier.weight(1f), "Swap", c.javaBg, c.java) {
                                PocketCraftController.swapHands()
                            }
                            ActionTile(Modifier.weight(1f), "Drop", c.surface2, c.inkSecondary) {
                                PocketCraftController.dropItem(fullStack = false)
                            }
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
                    Text("HOTBAR", color = c.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp)
                    Text(
                        text = activeHotbarItem?.let { "${it.name} (x${it.count})" } ?: "Empty hand",
                        color = if (activeHotbarItem != null) c.inkPrimary else c.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Classic vanilla Minecraft 9-Slot Hotbar (#8B8B8B recessed, zero gap, white selection frame)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    for (i in 0..8) {
                        val slot = state.inventory[36 + i]
                        val selected = state.selectedHotbar == i
                        MinecraftChestSlot(
                            item = slot,
                            isFiller = false,
                            isSelected = selected,
                            enabled = true,
                            modifier = Modifier.weight(1f).aspectRatio(1f),
                            onClick = { PocketCraftController.selectHotbar(i) }
                        )
                    }
                }
            }
        }
    }
}

/* ---------- TAB 4: DEDICATED MINECRAFT INVENTORY ---------- */

@Composable
private fun InventoryTab(
    state: PocketCraftUiState,
    onExpandContainer: () -> Unit
) {
    val c = VeltTheme.colors
    var selectedSlot by remember { mutableStateOf<Int?>(null) }
    var swapMode by remember { mutableStateOf(false) }
    var swapSourceSlot by remember { mutableStateOf<Int?>(null) }
    var invSearch by remember { mutableStateOf("") }
    val isJava = state.activeServer?.edition != ServerEdition.BEDROCK

    fun handlePlayerSlotTap(slotIdx: Int) {
        if (swapMode) {
            val src = swapSourceSlot
            if (src == null) {
                swapSourceSlot = slotIdx
                selectedSlot = slotIdx
            } else {
                if (src != slotIdx) {
                    PocketCraftController.swapInventorySlots(src, slotIdx)
                }
                swapSourceSlot = null
                selectedSlot = slotIdx
            }
        } else {
            selectedSlot = slotIdx
            if (slotIdx in 36..44) PocketCraftController.selectHotbar(slotIdx - 36)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live Server Menu Banner if open & minimized
        state.openContainer?.let { container ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(2.dp))
                    .clickable(onClick = onExpandContainer),
                color = c.accentBg,
                border = BorderStroke(1.dp, c.accent),
                shape = RoundedCornerShape(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MENU OPEN: ${container.title}",
                        color = c.inkPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text("OPEN ->", color = c.accent, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Authentic vanilla Minecraft #C6C6C6 Inventory Panel
        MinecraftBevelPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Inventory",
                        color = Color(0xFF404040),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MinecraftStoneButton(
                            text = "INSPECT",
                            active = !swapMode,
                            onClick = { swapMode = false; swapSourceSlot = null }
                        )
                        MinecraftStoneButton(
                            text = "SWAP",
                            active = swapMode,
                            onClick = { swapMode = true; swapSourceSlot = null }
                        )
                    }
                }

                if (swapMode) {
                    Text(
                        text = if (swapSourceSlot == null) "Tap a slot to pick up, then tap another slot to swap." else "Selected slot #$swapSourceSlot — tap destination slot to swap!",
                        color = Color(0xFF3F3F3F),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // Armor + Offhand Row (authentic recessed #8B8B8B slots)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(0.dp), modifier = Modifier.weight(1f)) {
                        listOf(5 to "H", 6 to "C", 7 to "L", 8 to "B", 45 to "O").forEach { (slotId, placeholder) ->
                            val eqItem = state.inventory[slotId]
                            val isSel = selectedSlot == slotId
                            Box(modifier = Modifier.weight(1f).aspectRatio(1f)) {
                                MinecraftChestSlot(
                                    item = eqItem,
                                    isFiller = false,
                                    isSelected = isSel,
                                    enabled = true,
                                    modifier = Modifier.fillMaxSize(),
                                    onClick = { selectedSlot = slotId }
                                )
                                if (eqItem == null) {
                                    Text(
                                        placeholder,
                                        color = Color(0xFF555555),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                            }
                        }
                    }
                }

                val needle = invSearch.trim().lowercase()
                // Zero-gap 9x3 Main Backpack
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    for (row in 0..2) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            for (col in 0..8) {
                                val slotIdx = 9 + row * 9 + col
                                val item = state.inventory[slotIdx]
                                val matches = needle.isEmpty() || (item != null && (item.name.lowercase().contains(needle) || item.lore.any { it.lowercase().contains(needle) }))
                                InventoryTileCell(
                                    modifier = Modifier.weight(1f),
                                    item = item,
                                    selected = selectedSlot == slotIdx || swapSourceSlot == slotIdx,
                                    dimmed = needle.isNotEmpty() && !matches,
                                    isHotbarRow = false,
                                    onClick = { handlePlayerSlotTap(slotIdx) }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                // Separated zero-gap 9-Slot Hotbar
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    for (col in 0..8) {
                        val slotIdx = 36 + col
                        val item = state.inventory[slotIdx]
                        val matches = needle.isEmpty() || (item != null && (item.name.lowercase().contains(needle) || item.lore.any { it.lowercase().contains(needle) }))
                        InventoryTileCell(
                            modifier = Modifier.weight(1f),
                            item = item,
                            selected = selectedSlot == slotIdx || swapSourceSlot == slotIdx || (!swapMode && state.selectedHotbar == col),
                            dimmed = needle.isNotEmpty() && !matches,
                            isHotbarRow = true,
                            onClick = { handlePlayerSlotTap(slotIdx) }
                        )
                    }
                }

                // Authentic dark-purple Minecraft Tooltip Box when a slot is selected
                val inspected = selectedSlot?.let { state.inventory[it] }
                if (inspected != null) {
                    val sLabel = when (inspected.slot) {
                        in 5..8 -> "ARMOR"
                        45 -> "OFFHAND"
                        in 36..44 -> "HOTBAR #${inspected.slot - 35}"
                        else -> "BAG #${inspected.slot}"
                    }
                    ItemInspectorCard(
                        item = inspected,
                        slotLabel = sLabel,
                        actions = listOfNotNull(
                            if (inspected.slot in 36..44) "Use" to {
                                PocketCraftController.selectHotbar(inspected.slot - 36)
                                PocketCraftController.useItem()
                            } else null,
                            if (isJava) "Shift-Move" to { PocketCraftController.clickContainerSlot(0, inspected.slot, false, true) } else null,
                            if (isJava) "Swap Hand" to {
                                if (inspected.slot in 36..44) PocketCraftController.selectHotbar(inspected.slot - 36)
                                PocketCraftController.swapHands()
                            } else null,
                            if (inspected.slot in 9..44) "Drop 1" to { PocketCraftController.dropContainerSlot(0, inspected.slot, false) } else null,
                            if (inspected.slot in 9..44) "Drop All" to { PocketCraftController.dropContainerSlot(0, inspected.slot, true) } else null
                        )
                    )
                }

                if (state.inventory.isEmpty()) {
                    Text(
                        "Connect to a Java or Bedrock server to inspect items, armor, lore, and live chest menus.",
                        color = Color(0xFF404040),
                        fontSize = 11.sp
                    )
                }
            }
        }

        FlatInput(
            value = invSearch,
            onValueChange = { invSearch = it },
            label = "Filter Inventory",
            placeholder = "Search item name or lore..."
        )
        Spacer(Modifier.height(8.dp))
    }
}

/* ---------- TAB 5: AFK, LOOPS & SETTINGS ---------- */

@Composable
private fun AfkTab(state: PocketCraftUiState) {
    val c = VeltTheme.colors
    val context = LocalContext.current
    var afkSubTab by remember { mutableIntStateOf(0) } // 0 = AUTOMATION, 1 = COMMANDS, 2 = ALERTS
    var keywordsText by remember(state.config.afk.keywords) {
        mutableStateOf(state.config.afk.keywords.joinToString(", "))
    }
    var discordTargetText by remember(state.config.afk.discordNotifyTarget) {
        mutableStateOf(state.config.afk.discordNotifyTarget)
    }
    var autoJoinCmdText by remember(state.config.afk.autoJoinCommand) {
        mutableStateOf(state.config.afk.autoJoinCommand)
    }
    var autoReplyTriggerText by remember(state.config.afk.autoReplyTrigger) {
        mutableStateOf(state.config.afk.autoReplyTrigger)
    }
    var autoReplyResponseText by remember(state.config.afk.autoReplyResponse) {
        mutableStateOf(state.config.afk.autoReplyResponse)
    }
    var testingDm by remember { mutableStateOf(false) }
    var loopCmd by remember { mutableStateOf("") }
    var loopAmount by remember { mutableStateOf("60") }
    var loopUnit by remember { mutableStateOf("sec") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Prominent Live AFK Session Timer + Auto-Stop Countdown Card
        val afkConnectedAt = state.connectedAtMs
        val isOnlineNow = afkConnectedAt != null && state.connectionState == ConnectionState.ONLINE
        var afkElapsedSec by remember(afkConnectedAt, isOnlineNow) {
            mutableStateOf(
                if (isOnlineNow && afkConnectedAt != null) ((System.currentTimeMillis() - afkConnectedAt) / 1000L).coerceAtLeast(0L) else 0L
            )
        }
        LaunchedEffect(afkConnectedAt, isOnlineNow) {
            if (isOnlineNow && afkConnectedAt != null) {
                while (true) {
                    afkElapsedSec = ((System.currentTimeMillis() - afkConnectedAt) / 1000L).coerceAtLeast(0L)
                    kotlinx.coroutines.delay(1000L)
                }
            } else {
                afkElapsedSec = 0L
            }
        }
        val tHrs = afkElapsedSec / 3600L
        val tMins = (afkElapsedSec % 3600L) / 60L
        val tSecs = afkElapsedSec % 60L
        val clockStr = String.format("%02d:%02d:%02d", tHrs, tMins, tSecs)
        val limitMin = state.config.afk.afkTimerMinutes

        val ringProgress = if (!isOnlineNow) {
            0f
        } else if (limitMin > 0) {
            (afkElapsedSec.toFloat() / (limitMin * 60f)).coerceIn(0.03f, 1f)
        } else {
            1f
        }
        val animRing by animateFloatAsState(
            targetValue = ringProgress,
            animationSpec = tween(420),
            label = "afkRing"
        )

        Panel(borderColor = if (isOnlineNow) c.online.copy(alpha = 0.6f) else c.hairlineStrong) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Circular Ring AFK Progress Gauge
                    Box(
                        modifier = Modifier.size(66.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeW = 5.5.dp.toPx()
                            val inset = strokeW / 2f
                            val arcSize = Size(size.width - strokeW, size.height - strokeW)
                            drawArc(
                                color = c.surface3,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                            if (animRing > 0f) {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        colors = listOf(c.accent, c.online, c.accent)
                                    ),
                                    startAngle = -90f,
                                    sweepAngle = 360f * animRing,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                            }
                        }
                        Text(
                            text = if (!isOnlineNow) "IDLE" else if (limitMin > 0) "${(animRing * 100).toInt()}%" else "LIVE",
                            color = if (isOnlineNow) c.online else c.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "AFK SESSION TIMER",
                            color = if (isOnlineNow) c.online else c.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp
                        )
                        Text(
                            text = clockStr,
                            color = if (isOnlineNow) c.online else c.inkPrimary,
                            fontSize = 24.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isOnlineNow) {
                                "Online on ${state.activeServer?.name ?: "server"}"
                            } else {
                                "Offline — connect to start timer"
                            },
                            color = c.inkSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = c.hairline)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Auto-Leave Timer",
                            color = c.inkSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        val remText = if (limitMin <= 0) {
                            "Unlimited"
                        } else if (isOnlineNow) {
                            val remSec = (limitMin * 60L - afkElapsedSec).coerceAtLeast(0L)
                            String.format("Leaves in %02d:%02d:%02d", remSec / 3600L, (remSec % 3600L) / 60L, remSec % 60L)
                        } else {
                            "Auto-leave after ${limitMin / 60}h"
                        }
                        Text(
                            text = remText,
                            color = if (limitMin > 0) c.accent else c.inkMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0 to "OFF", 60 to "1h", 120 to "2h", 240 to "4h", 360 to "6h", 480 to "8h", 720 to "12h").forEach { (mins, label) ->
                            val picked = limitMin == mins
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        PocketCraftController.updateAfk { it.copy(afkTimerMinutes = mins) }
                                    },
                                color = if (picked) c.accent else c.surface2,
                                border = BorderStroke(1.dp, if (picked) c.accent else c.hairlineStrong),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (picked) c.accentInk else c.inkSecondary,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Clean 3-Section AFK Sub-Tab Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(c.surface1)
                .border(1.dp, c.hairlineStrong, RoundedCornerShape(10.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                0 to "AUTOMATION",
                1 to "COMMANDS (${state.config.commandLoops.count { it.enabled }})",
                2 to "ALERTS"
            ).forEach { (idx, label) ->
                val active = afkSubTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (active) c.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .border(1.dp, if (active) c.accent.copy(alpha = 0.85f) else Color.Transparent, RoundedCornerShape(7.dp))
                        .clickable { afkSubTab = idx }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) c.accent else c.inkSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (afkSubTab == 1) {
            SectionHeader(title = "COMMAND LOOPER", trailing = "${state.config.commandLoops.count { it.enabled }} active")

            Panel {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Repeat any slash command or chat message on a custom timer while connected.",
                        color = c.inkSecondary,
                        fontSize = 11.5.sp
                    )
                    // 1-Tap Quick Command Presets
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("/sell all", "/feed", "/fix all", "/is", "/spawn", "/bal").forEach { preset ->
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { loopCmd = preset },
                                color = c.surface2,
                                border = BorderStroke(1.dp, c.hairlineStrong),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = preset,
                                    color = c.inkPrimary,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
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
                                    color = if (sel) c.accent else c.surface2,
                                    border = BorderStroke(1.dp, if (sel) c.accent else c.hairlineStrong),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = unit.uppercase(),
                                        color = if (sel) c.accentInk else c.inkSecondary,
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
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Add", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (state.config.commandLoops.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = c.hairline)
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
                                        color = c.inkPrimary,
                                        fontSize = 12.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(gapLabel, color = c.inkSecondary, fontSize = 11.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = loop.enabled,
                                        onCheckedChange = { PocketCraftController.toggleCommandLoop(loop.id, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = c.accentInk,
                                            checkedTrackColor = c.accent,
                                            uncheckedThumbColor = c.inkSecondary,
                                            uncheckedTrackColor = c.surface2,
                                            uncheckedBorderColor = c.hairlineStrong
                                        )
                                    )
                                    IconButton(onClick = { PocketCraftController.deleteCommandLoop(loop.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete loop", tint = c.inkMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (afkSubTab == 0) {
            SectionHeader(title = "AFK AUTOMATION", trailing = "24/7 Service")

            Panel {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AfkToggleRow(
                        title = "Auto-Reconnect",
                        subtitle = "Rejoin automatically after disconnects",
                        checked = state.config.afk.autoReconnect,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(autoReconnect = v) } }
                    )
                    HorizontalDivider(thickness = 1.dp, color = c.hairline)
                    AfkToggleRow(
                        title = "Anti-AFK Movement",
                        subtitle = "Gentle head turn + arm swing every 45s",
                        checked = state.config.afk.antiAfk,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(antiAfk = v) } }
                    )
                    HorizontalDivider(thickness = 1.dp, color = c.hairline)
                    AfkToggleRow(
                        title = "Auto-Join Command",
                        subtitle = "Run a command automatically after joining or reconnecting",
                        checked = state.config.afk.autoJoinEnabled,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(autoJoinEnabled = v) } }
                    )
                    if (state.config.afk.autoJoinEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FlatInput(
                                modifier = Modifier.weight(1f),
                                value = autoJoinCmdText,
                                onValueChange = { autoJoinCmdText = it },
                                label = "Command on Join",
                                placeholder = "/server skyblock  or  /warp afk"
                            )
                            Button(
                                onClick = {
                                    PocketCraftController.updateAfk { it.copy(autoJoinCommand = autoJoinCmdText.trim()) }
                                    Toast.makeText(context, "Saved Auto-Join command", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("Save", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Run Delay After Join", color = c.inkSecondary, fontSize = 11.5.sp)
                                Text(
                                    "${state.config.afk.autoJoinDelaySec}s",
                                    color = c.accent,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Slider(
                                value = state.config.afk.autoJoinDelaySec.toFloat(),
                                onValueChange = { v -> PocketCraftController.updateAfk { it.copy(autoJoinDelaySec = v.toInt()) } },
                                valueRange = 1f..15f,
                                steps = 13,
                                colors = SliderDefaults.colors(
                                    thumbColor = c.accent,
                                    activeTrackColor = c.accent,
                                    inactiveTrackColor = c.surface3
                                )
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = c.hairline)
                    AfkToggleRow(
                        title = "Chat Auto-Responder",
                        subtitle = "Reply automatically when chat matches a phrase (15s cooldown)",
                        checked = state.config.afk.autoReplyEnabled,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(autoReplyEnabled = v) } }
                    )
                    if (state.config.afk.autoReplyEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlatInput(
                                value = autoReplyTriggerText,
                                onValueChange = { autoReplyTriggerText = it },
                                label = "When chat contains",
                                placeholder = "e.g. are you afk  or  welcome"
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                FlatInput(
                                    modifier = Modifier.weight(1f),
                                    value = autoReplyResponseText,
                                    onValueChange = { autoReplyResponseText = it },
                                    label = "Auto-Reply Message",
                                    placeholder = "e.g. nope, just farming!"
                                )
                                Button(
                                    onClick = {
                                        PocketCraftController.updateAfk {
                                            it.copy(
                                                autoReplyTrigger = autoReplyTriggerText.trim(),
                                                autoReplyResponse = autoReplyResponseText.trim()
                                            )
                                        }
                                        Toast.makeText(context, "Saved Auto-Responder rule", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text("Save", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    if (BuildConfig.OWNER_EDITION) {
                        HorizontalDivider(thickness = 1.dp, color = c.hairline)
                        AfkToggleRow(
                            title = "Auto-Eat",
                            subtitle = "Automatically eat hotbar food when hunger drops <= 14",
                            checked = state.config.afk.autoEat,
                            onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(autoEat = v) } }
                        )
                        HorizontalDivider(thickness = 1.dp, color = c.hairline)
                        AfkToggleRow(
                            title = "Auto-Welcome (/welcome)",
                            subtitle = "Automatically send /welcome whenever chat says 'welcome'",
                            checked = state.config.afk.autoWelcome,
                            onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(autoWelcome = v) } }
                        )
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
                                color = c.accent,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Keyless · Ad-Free · Unlimited Accounts · Owner Tools",
                                color = c.online,
                                fontSize = 11.5.sp
                            )
                        }
                    } else if (state.license.licensed) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = state.license.key,
                                color = c.inkPrimary,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                            val tierTag = if (state.license.adFree) "Ad-Free · 2 Devices" else "With Ads"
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
                            Text(expiryText, color = c.online, fontSize = 11.5.sp)
                        }
                        TextButton(onClick = { PocketCraftController.deactivateLicense() }) {
                            Text("Switch Key", color = c.dangerInk, fontSize = 12.sp)
                        }
                    } else {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Free Version (With Ads)", color = c.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Buy an Ad-Free Pro key in our Discord", color = c.inkSecondary, fontSize = 11.5.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { PocketCraftController.openUpgradeScreen() }) {
                                Text("Enter Key", color = c.inkSecondary, fontSize = 11.5.sp)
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
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("Buy Ad-Free", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        } else {
            val isTargetVerified = state.config.afk.discordVerified &&
                state.config.afk.discordVerifiedTarget.isNotBlank() &&
                state.config.afk.discordVerifiedTarget.equals(discordTargetText.trim(), ignoreCase = true)

            SectionHeader(
                title = "DISCORD KICK DM ALERTS",
                trailing = when {
                    isTargetVerified && state.config.afk.discordKickDm -> "VERIFIED · ON"
                    isTargetVerified -> "VERIFIED · OFF"
                    else -> "NOT VERIFIED"
                }
            )

            Panel(borderColor = if (isTargetVerified && state.config.afk.discordKickDm) c.online.copy(alpha = 0.55f) else c.hairline) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your Discord username or User ID and tap Verify. The bot sends a test DM to confirm your account—only then can Kick DM Alerts be turned on.",
                        color = c.inkSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                    FlatInput(
                        modifier = Modifier.fillMaxWidth(),
                        value = discordTargetText,
                        onValueChange = { next ->
                            discordTargetText = next
                            if (!next.trim().equals(state.config.afk.discordVerifiedTarget, ignoreCase = true) && state.config.afk.discordVerified) {
                                PocketCraftController.updateAfk {
                                    it.copy(
                                        discordNotifyTarget = next.trim(),
                                        discordVerified = false,
                                        discordKickDm = false
                                    )
                                }
                            }
                        },
                        label = "Discord Username or User ID",
                        placeholder = "e.g. pratwhou or 1506397142170861581"
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !testingDm && discordTargetText.trim().isNotEmpty(),
                        onClick = {
                            testingDm = true
                            PocketCraftController.verifyDiscordDmTarget(discordTargetText.trim()) { _, msg ->
                                testingDm = false
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isTargetVerified) c.online else c.accent,
                            contentColor = c.accentInk
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = when {
                                testingDm -> "Sending Verification Test DM..."
                                isTargetVerified -> "✓ Verified (${state.config.afk.discordVerifiedTarget}) · Re-test DM"
                                else -> "Verify Discord & Send Test DM"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = c.hairline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Enable Kick DM Alerts",
                                color = if (isTargetVerified) c.inkPrimary else c.inkMuted,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (isTargetVerified) {
                                    "Toggle ON/OFF anytime — sends kick reason, server & time online"
                                } else {
                                    "Verify your Discord above first to unlock this switch"
                                },
                                color = c.inkSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        Switch(
                            checked = isTargetVerified && state.config.afk.discordKickDm,
                            enabled = isTargetVerified,
                            onCheckedChange = { v ->
                                if (isTargetVerified) {
                                    PocketCraftController.updateAfk { it.copy(discordKickDm = v) }
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = c.accentInk,
                                checkedTrackColor = c.online,
                                uncheckedThumbColor = c.inkSecondary,
                                uncheckedTrackColor = c.surface2,
                                uncheckedBorderColor = c.hairlineStrong
                            )
                        )
                    }
                }
            }

            SectionHeader(title = "SAFETY & PROXIMITY LOGS")

            Panel {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AfkToggleRow(
                        title = "Low-HP Auto-Disconnect",
                        subtitle = "Leave immediately if health drops below limit",
                        checked = state.config.afk.lowHpDisconnect,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(lowHpDisconnect = v) } }
                    )

                    if (state.config.afk.lowHpDisconnect) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Health Limit", color = c.inkSecondary, fontSize = 11.5.sp)
                                Text(
                                    "${state.config.afk.lowHpThreshold} HP (${state.config.afk.lowHpThreshold / 2f} hearts)",
                                    color = c.dangerInk,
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
                                    thumbColor = c.danger,
                                    activeTrackColor = c.danger,
                                    inactiveTrackColor = c.surface3
                                )
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = c.hairline)

                    AfkToggleRow(
                        title = "Log Nearby Players",
                        subtitle = "Log players entering, staying in, or leaving radar range",
                        checked = state.config.afk.logNearbyPlayers,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(logNearbyPlayers = v) } }
                    )

                    if (state.config.afk.logNearbyPlayers) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Nearby Log Radius", color = c.inkSecondary, fontSize = 11.5.sp)
                                Text(
                                    "${state.config.afk.nearbyLogRadius}m",
                                    color = c.accent,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Slider(
                                value = state.config.afk.nearbyLogRadius.toFloat(),
                                onValueChange = { v -> PocketCraftController.updateAfk { it.copy(nearbyLogRadius = v.toInt()) } },
                                valueRange = 4f..48f,
                                steps = 43,
                                colors = SliderDefaults.colors(
                                    thumbColor = c.accent,
                                    activeTrackColor = c.accent,
                                    inactiveTrackColor = c.surface3
                                )
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = c.hairline)

                    AfkToggleRow(
                        title = "Log Interactions",
                        subtitle = "Log damage, whispers, TPA requests, and opened server menus",
                        checked = state.config.afk.logInteractions,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(logInteractions = v) } }
                    )

                    HorizontalDivider(thickness = 1.dp, color = c.hairline)

                    AfkToggleRow(
                        title = "Keyword Alert",
                        subtitle = "Notify when chat contains trigger words",
                        checked = state.config.afk.keywordAlert,
                        onCheckedChange = { v -> PocketCraftController.updateAfk { it.copy(keywordAlert = v) } }
                    )

                    if (state.config.afk.keywordAlert) {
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
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("Save", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun InventoryTileCell(
    modifier: Modifier,
    item: InventorySlot?,
    selected: Boolean,
    dimmed: Boolean,
    isHotbarRow: Boolean,
    onClick: () -> Unit
) {
    MinecraftChestSlot(
        item = item,
        isFiller = false,
        isSelected = selected,
        enabled = true,
        dimmed = dimmed,
        modifier = modifier.aspectRatio(1f),
        onClick = onClick
    )
}

@Composable
private fun ItemInspectorCard(
    item: InventorySlot,
    slotLabel: String,
    actions: List<Pair<String, () -> Unit>>
) {
    MinecraftTooltipBox(
        item = item,
        subtitle = "$slotLabel · x${item.count}" + if (item.enchanted) " · Enchanted" else "",
        footerContent = if (actions.isNotEmpty()) {
            {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    actions.forEach { (label, act) ->
                        MinecraftStoneButton(text = label, active = label == "Use", onClick = act)
                    }
                }
            }
        } else null
    )
}

/* ---------- License Activation Screen ---------- */

@Composable
private fun LicenseActivationScreen(state: PocketCraftUiState) {
    val c = VeltTheme.colors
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
        Panel(borderColor = c.hairlineStrong) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(c.canvas)
                            .border(1.dp, c.accent.copy(alpha = 0.45f), RoundedCornerShape(3.dp)),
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
                            drawPath(vl, c.inkPrimary)
                            val chev = Path().apply {
                                moveTo(53.5f * sx, 18.5f * sy)
                                lineTo(65f * sx, 33.5f * sy)
                                lineTo(58.6f * sx, 33.5f * sy)
                                lineTo(53.5f * sx, 26.8f * sy)
                                lineTo(48.4f * sx, 33.5f * sy)
                                lineTo(42f * sx, 33.5f * sy)
                                close()
                            }
                            drawPath(chev, c.accent)
                            val dia = Path().apply {
                                moveTo(53.5f * sx, 37.5f * sy)
                                lineTo(57.6f * sx, 43f * sy)
                                lineTo(53.5f * sx, 48.5f * sy)
                                lineTo(49.4f * sx, 43f * sy)
                                close()
                            }
                            drawPath(dia, c.accent)
                        }
                    }
                    Column {
                        Text("VeltLauncher", color = c.inkPrimary, fontSize = 22.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp)
                        Text("ENTER ACCESS KEY TO CONTINUE", color = c.inkSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace, letterSpacing = 0.7.sp)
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
                        color = c.dangerBg,
                        border = BorderStroke(1.dp, c.danger.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = c.dangerInk,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Button(
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    enabled = !state.license.checking,
                    onClick = { PocketCraftController.activateLicense(keyInput, serverUrl) },
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                    shape = RoundedCornerShape(2.dp)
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
                    border = BorderStroke(1.dp, c.accent.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(2.dp)
                ) {
                    Text(
                        text = "Get an Access Key (Join Discord)",
                        color = c.accent,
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
                        color = c.inkMuted,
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
    val c = VeltTheme.colors
    val context = LocalContext.current
    var copied by remember(prompt.userCode) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface1,
        shape = RoundedCornerShape(3.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (prompt.edition == ServerEdition.BEDROCK) "Bedrock / Xbox Live Sign-In" else "Java Microsoft Sign-In",
                    color = c.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                EditionTag(prompt.edition)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (prompt.edition == ServerEdition.BEDROCK) {
                        "Copy the code below, open Microsoft's sign-in page, and approve your Bedrock / Xbox Live account."
                    } else {
                        "Copy the code below, open Microsoft's sign-in page, and approve your Minecraft Java account."
                    },
                    color = c.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(2.dp))
                        .background(c.canvas)
                        .border(1.dp, c.hairlineStrong, RoundedCornerShape(2.dp))
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = prompt.userCode,
                        color = c.inkPrimary,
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
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                    shape = RoundedCornerShape(2.dp)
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
                    border = BorderStroke(1.dp, c.hairlineStrong),
                    shape = RoundedCornerShape(2.dp)
                ) {
                    Text("Open Sign-In Page", color = c.inkPrimary)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = c.inkPrimary, modifier = Modifier.size(15.dp))
                }

                TextButton(modifier = Modifier.fillMaxWidth(), onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = c.inkSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Get New Code", color = c.inkSecondary)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = c.inkSecondary)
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
    val c = VeltTheme.colors
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val listState = rememberLazyListState()
    var filterMode by remember { mutableStateOf("ALL") }

    val displayedLogs = remember(state.logs, filterMode) {
        when (filterMode) {
            "INTERACT" -> state.logs.filter { it.level == "INTERACT" }
            "NET" -> state.logs.filter { it.level in setOf("NET", "DNS", "ERR", "WARN", "DISC", "AUTH", "MOVE") }
            else -> state.logs
        }
    }

    LaunchedEffect(displayedLogs.size) {
        if (displayedLogs.isNotEmpty()) {
            listState.animateScrollToItem(displayedLogs.lastIndex)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface1,
        shape = RoundedCornerShape(3.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Live Logs", color = c.inkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("${displayedLogs.size}/${state.logs.size}", color = c.inkMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Quick Nearby & Interaction toggles right inside Logs!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val nearbyOn = state.config.afk.logNearbyPlayers
                    val interactOn = state.config.afk.logInteractions
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(2.dp))
                            .clickable { PocketCraftController.updateAfk { it.copy(logNearbyPlayers = !it.logNearbyPlayers) } },
                        color = if (nearbyOn) c.accentBg else c.surface2,
                        border = BorderStroke(1.dp, if (nearbyOn) c.accent else c.hairline),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = if (nearbyOn) "NEARBY ${state.config.afk.nearbyLogRadius}m: ON" else "NEARBY: OFF",
                            color = if (nearbyOn) c.accent else c.inkMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(2.dp))
                            .clickable { PocketCraftController.updateAfk { it.copy(logInteractions = !it.logInteractions) } },
                        color = if (interactOn) c.accentBg else c.surface2,
                        border = BorderStroke(1.dp, if (interactOn) c.accent else c.hairline),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = if (interactOn) "INTERACT: ON" else "INTERACT: OFF",
                            color = if (interactOn) c.accent else c.inkMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf("ALL" to "ALL", "INTERACT" to "NEARBY / INTERACT", "NET" to "NET / MOVE").forEach { (key, lbl) ->
                        val active = filterMode == key
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(2.dp))
                                .clickable { filterMode = key },
                            color = if (active) c.surface3 else c.canvas,
                            border = BorderStroke(1.dp, if (active) c.accent else c.hairline),
                            shape = RoundedCornerShape(2.dp)
                        ) {
                            Text(
                                text = lbl,
                                color = if (active) c.inkPrimary else c.inkMuted,
                                fontSize = 8.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp),
                    color = c.canvas,
                    shape = RoundedCornerShape(2.dp),
                    border = BorderStroke(1.dp, c.hairline)
                ) {
                    if (displayedLogs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (filterMode == "INTERACT") "No nearby players or interactions yet." else "No events logged yet.",
                                color = c.inkMuted,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(displayedLogs, key = { it.id }) { entry ->
                                val tagColor = when (entry.level) {
                                    "ERR", "DISC" -> c.dangerInk
                                    "WARN" -> Color(0xFFE8B339)
                                    "INTERACT" -> c.accent
                                    "MOVE" -> c.java
                                    "DNS", "NET" -> c.java
                                    "AUTH" -> c.online
                                    else -> c.inkSecondary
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
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                shape = RoundedCornerShape(2.dp)
            ) {
                Text("Copy", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onClear) { Text("Clear", color = c.inkSecondary) }
                TextButton(onClick = onDismiss) { Text("Close", color = c.inkPrimary) }
            }
        }
    )
}

@Composable
private fun PlayersDialog(
    state: PocketCraftUiState,
    onDismiss: () -> Unit
) {
    val c = VeltTheme.colors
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
        containerColor = c.surface1,
        shape = RoundedCornerShape(3.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Online Players (${state.players.size})",
                    color = c.inkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                state.activeServer?.let { srv ->
                    Text(
                        srv.host,
                        color = c.inkMuted,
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
                        color = c.inkMuted,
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
                                player.pingMs <= 0 -> c.inkMuted
                                player.pingMs < 110 -> c.online
                                player.pingMs < 240 -> c.accent
                                else -> c.danger
                            }
                            Surface(
                                color = if (isSelf) c.surface2 else c.canvas,
                                border = BorderStroke(1.dp, if (isSelf) c.accent.copy(alpha = 0.45f) else c.hairline),
                                shape = RoundedCornerShape(2.dp),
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
                                            color = c.inkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelf) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (player.displayName != null && !player.displayName.equals(player.name, ignoreCase = true)) {
                                            Text(
                                                text = player.name,
                                                color = c.inkMuted,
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
                                if (!isSelf) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp, end = 10.dp, bottom = 7.dp),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        listOf("/tpa", "/tpahere").forEach { cmd ->
                                            Surface(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .clickable {
                                                        PocketCraftController.sendChat("$cmd ${player.name}")
                                                        onDismiss()
                                                    },
                                                color = c.accentBg,
                                                border = BorderStroke(1.dp, c.accent.copy(alpha = 0.6f)),
                                                shape = RoundedCornerShape(2.dp)
                                            ) {
                                                Text(
                                                    text = cmd,
                                                    color = c.accent,
                                                    fontSize = 9.5.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = c.inkPrimary, fontWeight = FontWeight.Medium)
            }
        }
    )
}

@Composable
private fun AddMacroDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    val c = VeltTheme.colors
    var cmd by remember { mutableStateOf("/") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface1,
        shape = RoundedCornerShape(3.dp),
        title = { Text("Add Quick Command", color = c.inkPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            FlatInput(value = cmd, onValueChange = { cmd = it }, label = "Command", placeholder = "/home base")
        },
        confirmButton = {
            Button(
                onClick = { onAdd(cmd) },
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                shape = RoundedCornerShape(2.dp)
            ) { Text("Add", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = c.inkSecondary) }
        }
    )
}

@Composable
private fun ThemePickerDialog(
    currentThemeId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = VeltTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface1,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                Column {
                    Text(
                        "APPEARANCE THEMES",
                        color = c.inkPrimary,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Instant live switching · 6 flagship palettes",
                        color = c.inkSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AllVeltPalettes.forEach { pal ->
                    val selected = pal.id == currentThemeId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(pal.id) },
                        color = if (selected) pal.accent.copy(alpha = 0.14f) else c.surface2,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) pal.accent else c.hairlineStrong
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(pal.canvas, pal.accent, pal.online).forEach { swatch ->
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                                .border(1.dp, c.hairlineStrong, CircleShape)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = pal.label,
                                        color = c.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (pal.isDark) "Dark OLED" else "Light Mode",
                                        color = c.inkSecondary,
                                        fontSize = 10.5.sp
                                    )
                                }
                            }
                            if (selected) {
                                Surface(
                                    color = pal.accent,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "ACTIVE",
                                        color = pal.accentInk,
                                        fontSize = 9.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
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
                Text("Close", color = c.accent, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun BottomNavBar(activeTab: NavTab, onSelect: (NavTab) -> Unit) {
    val c = VeltTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.canvas)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = c.surface1.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, c.hairlineStrong),
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                NavTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) c.accent.copy(alpha = 0.18f) else Color.Transparent,
                        animationSpec = tween(220),
                        label = "navBg"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) c.accent else c.inkMuted,
                        animationSpec = tween(220),
                        label = "navTint"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.16f else 1.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                        label = "navScale"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(pillBg)
                            .clickable { onSelect(tab) }
                            .padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = iconTint,
                            modifier = Modifier.size(19.dp).scale(iconScale)
                        )
                        Text(
                            text = tab.label,
                            color = iconTint,
                            fontSize = 9.5.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.4.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, trailing: String? = null) {
    val c = VeltTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(c.accent)
            )
            Text(
                text = title,
                color = c.inkSecondary,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.0.sp
            )
        }
        if (trailing != null) {
            Text(
                text = trailing.uppercase(),
                color = c.inkMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@Composable
private fun Panel(
    borderColor: Color? = null,
    content: @Composable () -> Unit
) {
    val c = VeltTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = c.surface1,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor ?: c.hairline)
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            c.surface2.copy(alpha = if (c.isDark) 0.22f else 0.12f),
                            Color.Transparent
                        )
                    )
                )
                .padding(14.dp)
        ) { content() }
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
    val c = VeltTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.5.sp) },
        placeholder = { Text(placeholder, color = c.inkMuted, fontSize = 12.5.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accent,
            unfocusedBorderColor = c.hairlineStrong,
            focusedLabelColor = c.inkPrimary,
            unfocusedLabelColor = c.inkSecondary,
            focusedTextColor = c.inkPrimary,
            unfocusedTextColor = c.inkPrimary,
            focusedContainerColor = c.canvas,
            unfocusedContainerColor = c.canvas
        )
    )
}

@Composable
private fun HoldPadButton(icon: ImageVector, desc: String, onHoldChanged: (Boolean) -> Unit) {
    val c = VeltTheme.colors
    val haptic = LocalHapticFeedback.current
    val latestOnHold by rememberUpdatedState(onHoldChanged)
    var pressed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (pressed) {
                pressed = false
                latestOnHold(false)
            }
        }
    }

    Surface(
        modifier = Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(3.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnHold(true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                        latestOnHold(false)
                    }
                }
            },
        color = if (pressed) c.accentBg else c.surface2,
        border = BorderStroke(if (pressed) 1.5.dp else 1.dp, if (pressed) c.accent else c.hairlineStrong),
        shape = RoundedCornerShape(3.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = desc,
                tint = if (pressed) c.accent else c.inkPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun PadButton(icon: ImageVector, desc: String, active: Boolean = false, onClick: () -> Unit) {
    val c = VeltTheme.colors
    Surface(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(3.dp))
            .clickable(onClick = onClick),
        color = if (active) c.accentBg else c.surface2,
        border = BorderStroke(1.dp, if (active) c.accent else c.hairline),
        shape = RoundedCornerShape(3.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = desc,
                tint = if (active) c.accent else c.inkPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LookChip(modifier: Modifier, label: String, onClick: () -> Unit) {
    val c = VeltTheme.colors
    Surface(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(3.dp))
            .clickable(onClick = onClick),
        color = c.surface2,
        border = BorderStroke(1.dp, c.hairline),
        shape = RoundedCornerShape(3.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = c.inkSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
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
    val c = VeltTheme.colors
    Surface(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(3.dp))
            .clickable(onClick = onClick),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(3.dp)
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
    val c = VeltTheme.colors
    Surface(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(2.dp))
            .clickable(onClick = onClick),
        color = c.canvas.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, c.hairlineStrong),
        shape = RoundedCornerShape(2.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, color = c.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun AfkToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val c = VeltTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = c.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = c.inkSecondary, fontSize = 11.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.accentInk,
                checkedTrackColor = c.accent,
                uncheckedThumbColor = c.inkSecondary,
                uncheckedTrackColor = c.surface2,
                uncheckedBorderColor = c.hairlineStrong
            )
        )
    }
}
