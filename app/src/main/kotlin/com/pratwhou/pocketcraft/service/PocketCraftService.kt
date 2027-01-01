package com.pratwhou.pocketcraft.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pratwhou.pocketcraft.BuildConfig
import com.pratwhou.pocketcraft.MainActivity
import com.pratwhou.pocketcraft.R
import com.pratwhou.pocketcraft.auth.LicenseClient
import com.pratwhou.pocketcraft.auth.MicrosoftAuthClient
import com.pratwhou.pocketcraft.auth.RemoteConfigClient
import com.pratwhou.pocketcraft.data.ConfigStore
import com.pratwhou.pocketcraft.model.AfkSettings
import com.pratwhou.pocketcraft.model.ChatLine
import com.pratwhou.pocketcraft.model.CommandLoop
import com.pratwhou.pocketcraft.model.ConnectionState
import com.pratwhou.pocketcraft.model.InventorySlot
import com.pratwhou.pocketcraft.model.LicenseUiState
import com.pratwhou.pocketcraft.model.LogEntry
import com.pratwhou.pocketcraft.model.MinimapGrid
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import com.pratwhou.pocketcraft.model.OnlinePlayer
import com.pratwhou.pocketcraft.model.OpenContainer
import com.pratwhou.pocketcraft.model.PendingTpaPrompt
import com.pratwhou.pocketcraft.model.PlayerStats
import com.pratwhou.pocketcraft.model.PocketCraftUiState
import com.pratwhou.pocketcraft.model.RadarEntity
import com.pratwhou.pocketcraft.model.SavedAccount
import com.pratwhou.pocketcraft.model.SavedLicense
import com.pratwhou.pocketcraft.model.ServerEdition
import com.pratwhou.pocketcraft.model.ServerEntry
import com.pratwhou.pocketcraft.model.ServerFormPrompt
import com.pratwhou.pocketcraft.model.SessionSummary
import com.pratwhou.pocketcraft.protocol.BedrockClientEngine
import com.pratwhou.pocketcraft.protocol.EngineCallbacks
import com.pratwhou.pocketcraft.protocol.MinecraftCatalog
import com.pratwhou.pocketcraft.protocol.MinecraftClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Process-wide controller bridging Compose UI and the 24/7 ForegroundService.
 * Supports unlimited simultaneous Java & Bedrock account sessions.
 */
object PocketCraftController {
    private class SessionRecord(
        val id: String,
        val server: ServerEntry,
        val engine: MinecraftClientEngine,
        var connectionState: ConnectionState = ConnectionState.CONNECTING,
        var connectedAtMs: Long? = null,
        var afkStopJob: Job? = null,
        var lastKickAlertAtMs: Long = 0L,
        var lastAutoReplyAtMs: Long = 0L,
        var statusMessage: String = "Connecting to ${server.host}:${server.port}...",
        var lastError: String? = null,
        var username: String? = null,
        var msaPrompt: MsaCodePrompt? = null,
        var stats: PlayerStats = PlayerStats(),
        var chat: List<ChatLine> = emptyList(),
        var players: List<OnlinePlayer> = emptyList(),
        var entities: List<RadarEntity> = emptyList(),
        var minimap: MinimapGrid = MinimapGrid(),
        var mapSliceMode: Boolean = true,
        var inventory: Map<Int, InventorySlot> = emptyMap(),
        var openContainer: OpenContainer? = null,
        var serverForm: ServerFormPrompt? = null,
        var pendingTpa: PendingTpaPrompt? = null,
        var selectedHotbar: Int = 0,
        var radarPaused: Boolean = false,
        var sneaking: Boolean = false,
        var tabSuggestions: List<String> = emptyList(),
        var tabStart: Int = 0,
        var tabLength: Int = 0,
        var tabQuery: String = ""
    )

    private val _uiState = MutableStateFlow(PocketCraftUiState())
    val uiState: StateFlow<PocketCraftUiState> = _uiState.asStateFlow()

    private val sessionsLock = Any()
    private val sessions = LinkedHashMap<String, SessionRecord>()
    private var activeSessionId: String? = null

    @Volatile private var appContext: Context? = null
    @Volatile private var store: ConfigStore? = null
    @Volatile private var authClient: MicrosoftAuthClient? = null
    @Volatile private var licenseClient: LicenseClient? = null
    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var standaloneAuthJob: Job? = null
    private var heartbeatJob: Job? = null

    private fun sessionKeyFor(server: ServerEntry): String {
        val label = server.accountLabel.trim().lowercase().ifBlank { "main-account" }
        val host = server.host.trim().lowercase()
        return "${server.edition.name}:$label@$host:${server.port}"
    }

    private fun activeSessionLocked(): SessionRecord? {
        val id = activeSessionId
        if (id != null) {
            val found = sessions[id]
            if (found != null) return found
        }
        val first = sessions.values.firstOrNull()
        activeSessionId = first?.id
        return first
    }

    private fun currentEngine(): MinecraftClientEngine? = synchronized(sessionsLock) {
        activeSessionLocked()?.engine
    }

    private fun upsertSavedAccount(label: String, edition: ServerEdition, username: String?) {
        val cleanLabel = label.trim().ifBlank { return }
        val cur = _uiState.value.config
        val filtered = cur.accounts.filterNot {
            it.edition == edition && it.label.equals(cleanLabel, ignoreCase = true)
        }
        val existing = cur.accounts.firstOrNull {
            it.edition == edition && it.label.equals(cleanLabel, ignoreCase = true)
        }
        val nextAcc = SavedAccount(
            label = cleanLabel,
            edition = edition,
            username = username ?: existing?.username ?: cleanLabel
        )
        val nextCfg = cur.copy(accounts = listOf(nextAcc) + filtered)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
    }

    private fun publishStateLocked(ctx: Context? = appContext) {
        val selected = activeSessionLocked()
        val summaries = sessions.values.map { rec ->
            SessionSummary(
                id = rec.id,
                server = rec.server,
                connectionState = rec.connectionState,
                statusMessage = rec.statusMessage,
                username = rec.username ?: rec.server.accountLabel,
                health = rec.stats.health,
                food = rec.stats.food,
                pingMs = rec.stats.pingMs,
                connectedAtMs = rec.connectedAtMs,
                selected = rec.id == selected?.id
            )
        }
        val anyActive = sessions.values.any {
            it.connectionState == ConnectionState.AUTHENTICATING ||
                it.connectionState == ConnectionState.CONNECTING ||
                it.connectionState == ConnectionState.ONLINE ||
                it.connectionState == ConnectionState.RECONNECTING
        }

        _uiState.update { cur ->
            if (selected != null) {
                cur.copy(
                    activeSessionId = selected.id,
                    sessions = summaries,
                    connectionState = selected.connectionState,
                    connectedAtMs = selected.connectedAtMs,
                    statusMessage = selected.statusMessage,
                    lastError = selected.lastError,
                    activeServer = selected.server,
                    username = selected.username ?: cur.username,
                    msaPrompt = selected.msaPrompt ?: cur.msaPrompt.takeIf { standaloneAuthJob?.isActive == true },
                    stats = selected.stats,
                    chat = selected.chat,
                    tabSuggestions = selected.tabSuggestions,
                    tabStart = selected.tabStart,
                    tabLength = selected.tabLength,
                    tabQuery = selected.tabQuery,
                    players = selected.players,
                    entities = selected.entities,
                    minimap = selected.minimap,
                    mapSliceMode = selected.mapSliceMode,
                    inventory = selected.inventory,
                    openContainer = selected.openContainer,
                    serverForm = selected.serverForm,
                    pendingTpa = selected.pendingTpa,
                    selectedHotbar = selected.selectedHotbar,
                    radarPaused = selected.radarPaused,
                    sneaking = selected.sneaking
                )
            } else {
                cur.copy(
                    activeSessionId = null,
                    sessions = emptyList(),
                    connectionState = if (standaloneAuthJob?.isActive == true) cur.connectionState else ConnectionState.DISCONNECTED,
                    connectedAtMs = null,
                    statusMessage = if (standaloneAuthJob?.isActive == true) cur.statusMessage else "Idle — pick a server to connect",
                    activeServer = null,
                    msaPrompt = cur.msaPrompt.takeIf { standaloneAuthJob?.isActive == true },
                    stats = PlayerStats(),
                    chat = emptyList(),
                    tabSuggestions = emptyList(),
                    tabStart = 0,
                    tabLength = 0,
                    tabQuery = "",
                    players = emptyList(),
                    entities = emptyList(),
                    minimap = MinimapGrid(),
                    mapSliceMode = true,
                    inventory = emptyMap(),
                    openContainer = null,
                    serverForm = null,
                    pendingTpa = null,
                    selectedHotbar = 0,
                    radarPaused = false,
                    sneaking = false
                )
            }
        }

        if (ctx != null) {
            syncServiceState(ctx, anyActive || standaloneAuthJob?.isActive == true)
        }
    }

    fun init(context: Context) {
        if (appContext != null) return
        val ctx = context.applicationContext
        appContext = ctx
        MinecraftCatalog.init(ctx)
        val cfgStore = ConfigStore(ctx)
        store = cfgStore
        val loadedConfig = cfgStore.loadConfig()
        val defaultAccount = loadedConfig.accounts.firstOrNull()?.label
            ?: loadedConfig.servers.firstOrNull()?.accountLabel
            ?: "main-account"
        val cachedUsername = loadedConfig.accounts.firstOrNull()?.username
            ?: cfgStore.loadAuthToken(defaultAccount)?.username
        val crashFile = java.io.File(ctx.filesDir, "last_crash.txt")
        val prevCrash = if (crashFile.exists()) {
            val txt = runCatching { crashFile.readText().take(900) }.getOrNull()
            runCatching { crashFile.delete() }
            txt
        } else null

        val licClient = LicenseClient(ctx)
        licenseClient = licClient

        val initialLicense = if (BuildConfig.OWNER_EDITION) {
            LicenseUiState(
                licensed = true,
                key = "OWNER-EDITION",
                serverUrl = LicenseClient.DEFAULT_LICENSE_SERVER,
                lifetime = true,
                adFree = true,
                durationLabel = "Owner Edition",
                checking = false,
                error = null
            )
        } else {
            val savedLic = cfgStore.loadLicense()
            if (savedLic != null && savedLic.key.isNotBlank()) {
                LicenseUiState(
                    licensed = false,
                    key = savedLic.key,
                    serverUrl = savedLic.serverUrl,
                    lifetime = savedLic.lifetime,
                    adFree = savedLic.adFree,
                    expiresAtMs = savedLic.expiresAtMs,
                    durationLabel = savedLic.durationLabel,
                    checking = true
                )
            } else {
                LicenseUiState()
            }
        }

        _uiState.update {
            it.copy(
                license = initialLicense,
                config = loadedConfig,
                username = cachedUsername,
                lastError = prevCrash
            )
        }

        if (!BuildConfig.OWNER_EDITION) {
            val savedLic = cfgStore.loadLicense()
            if (savedLic != null && savedLic.key.isNotBlank()) {
                activateLicense(savedLic.key, savedLic.serverUrl)
            }
        }

        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = java.io.StringWriter()
                throwable.printStackTrace(java.io.PrintWriter(sw))
                crashFile.writeText("Crash on ${thread.name}: ${throwable.javaClass.simpleName}: ${throwable.message}\n${sw.toString().take(800)}")
            }
            prevHandler?.uncaughtException(thread, throwable)
        }

        authClient = MicrosoftAuthClient(cfgStore)
        startRemoteConfigPolling()
    }

    private fun startRemoteConfigPolling() {
        authScope.launch(Dispatchers.IO) {
            while (isActive) {
                val url = _uiState.value.license.serverUrl.ifBlank { LicenseClient.DEFAULT_LICENSE_SERVER }
                val fetched = RemoteConfigClient.fetch(url)
                if (fetched != null) {
                    _uiState.update { cur ->
                        val bannerChanged = cur.remoteConfig?.bannerText != fetched.bannerText
                        cur.copy(
                            remoteConfig = fetched,
                            remoteBannerDismissed = if (bannerChanged) false else cur.remoteBannerDismissed
                        )
                    }
                }
                delay(15 * 60_000L)
            }
        }
    }

    fun dismissRemoteBanner() {
        _uiState.update { it.copy(remoteBannerDismissed = true) }
    }

    fun dismissOtaUpdate() {
        _uiState.update { it.copy(otaUpdateDismissed = true, otaError = null) }
    }

    fun startOtaUpdate(context: Context) {
        val url = _uiState.value.remoteConfig?.apkDownloadUrl?.trim().orEmpty()
        if (url.isBlank()) return
        if (_uiState.value.otaDownloadProgress != null) return
        _uiState.update { it.copy(otaDownloadProgress = 0, otaError = null) }
        authScope.launch(Dispatchers.IO) {
            val res = RemoteConfigClient.downloadAndInstallApk(context.applicationContext, url) { pct ->
                _uiState.update { it.copy(otaDownloadProgress = pct) }
            }
            if (res.isSuccess) {
                _uiState.update { it.copy(otaDownloadProgress = null, otaError = null) }
            } else {
                _uiState.update {
                    it.copy(
                        otaDownloadProgress = null,
                        otaError = res.exceptionOrNull()?.message ?: "Update download failed"
                    )
                }
            }
        }
    }

    private fun syncServiceState(ctx: Context, keepAlive: Boolean) {
        try {
            if (keepAlive) {
                val intent = Intent(ctx, PocketCraftService::class.java)
                ContextCompat.startForegroundService(ctx, intent)
                PocketCraftService.updateLiveNotification(ctx, _uiState.value)
            } else {
                ctx.stopService(Intent(ctx, PocketCraftService::class.java))
            }
        } catch (_: Throwable) {
            // Keep sessions running in-process if OS restricts foreground start
        }
    }

    fun activateLicense(keyInput: String, serverUrlInput: String = LicenseClient.DEFAULT_LICENSE_SERVER) {
        if (BuildConfig.OWNER_EDITION) return
        val client = licenseClient ?: return
        val cleanKey = keyInput.trim().uppercase()
        val cleanUrl = serverUrlInput.trim().trimEnd('/').ifBlank { LicenseClient.DEFAULT_LICENSE_SERVER }
        if (cleanKey.isBlank()) {
            _uiState.update { it.copy(license = it.license.copy(error = "Enter your VeltLauncher access key.")) }
            return
        }
        _uiState.update {
            it.copy(license = it.license.copy(key = cleanKey, serverUrl = cleanUrl, checking = true, error = null))
        }
        authScope.launch {
            val res = client.activate(
                serverUrl = cleanUrl,
                key = cleanKey,
                appVersion = BuildConfig.VERSION_NAME,
                mcUsername = _uiState.value.username
            )
            if (res.valid) {
                store?.saveLicense(
                    SavedLicense(
                        key = res.key,
                        serverUrl = cleanUrl,
                        lifetime = res.lifetime,
                        adFree = res.adFree,
                        expiresAtMs = res.expiresAtMs,
                        durationLabel = res.durationLabel
                    )
                )
                _uiState.update {
                    it.copy(
                        freeMode = false,
                        license = LicenseUiState(
                            licensed = true,
                            key = res.key,
                            serverUrl = cleanUrl,
                            lifetime = res.lifetime,
                            adFree = res.adFree,
                            expiresAtMs = res.expiresAtMs,
                            durationLabel = res.durationLabel,
                            checking = false,
                            error = null
                        )
                    )
                }
                startLicenseHeartbeat()
            } else {
                if (!res.networkError) {
                    store?.clearLicense()
                }
                _uiState.update {
                    it.copy(
                        license = it.license.copy(
                            licensed = false,
                            checking = false,
                            error = res.reason ?: "Invalid license key."
                        )
                    )
                }
            }
        }
    }

    fun openUpgradeScreen() {
        if (BuildConfig.OWNER_EDITION) return
        _uiState.update { it.copy(freeMode = false) }
    }

    fun deactivateLicense() {
        if (BuildConfig.OWNER_EDITION) return
        heartbeatJob?.cancel()
        disconnectAll()
        store?.clearLicense()
        _uiState.update {
            it.copy(
                freeMode = false,
                license = LicenseUiState(serverUrl = it.license.serverUrl)
            )
        }
    }

    private fun startLicenseHeartbeat() {
        if (BuildConfig.OWNER_EDITION) return
        heartbeatJob?.cancel()
        heartbeatJob = authScope.launch {
            while (isActive) {
                delay(60_000L)
                val cur = _uiState.value
                val lic = cur.license
                if (!lic.licensed || lic.key.isBlank()) break
                val res = licenseClient?.heartbeat(
                    serverUrl = lic.serverUrl,
                    key = lic.key,
                    mcUsername = cur.username,
                    serverHost = cur.activeServer?.host,
                    connectionState = cur.connectionState.name
                ) ?: continue
                if (res.valid) {
                    _uiState.update {
                        it.copy(
                            license = it.license.copy(
                                lifetime = res.lifetime,
                                adFree = res.adFree,
                                expiresAtMs = res.expiresAtMs,
                                durationLabel = res.durationLabel
                            )
                        )
                    }
                } else if (!res.networkError) {
                    disconnectAll()
                    store?.clearLicense()
                    _uiState.update {
                        it.copy(
                            license = it.license.copy(
                                licensed = false,
                                checking = false,
                                error = res.reason ?: "Your VeltLauncher key expired or was revoked."
                            )
                        )
                    }
                    break
                }
            }
        }
    }

    fun connect(server: ServerEntry, forceFreshAuth: Boolean = false) {
        val ctx = appContext ?: return
        val client = authClient ?: return
        if (!BuildConfig.OWNER_EDITION && !_uiState.value.license.licensed) {
            _uiState.update { it.copy(lastError = "Activate a valid VeltLauncher key to connect.") }
            return
        }

        val key = sessionKeyFor(server)
        val cachedUser = store?.loadAuthToken(server.accountLabel)?.username
        val afkCfg = _uiState.value.config.afk
        val loopsCfg = _uiState.value.config.commandLoops

        var oldEngine: MinecraftClientEngine? = null
        lateinit var rec: SessionRecord
        val eng = MinecraftClientEngine(
            context = ctx,
            authClient = client,
            callbacks = object : EngineCallbacks {
                override fun onStateChanged(state: ConnectionState, message: String, username: String?) {
                    synchronized(sessionsLock) {
                        val prevConnectedAt = rec.connectedAtMs
                        val isFailure = state == ConnectionState.DISCONNECTED &&
                            message != "Disconnected" &&
                            message != "Disconnected by user" &&
                            !message.startsWith("Restarting")
                        val isUnexpectedDrop = prevConnectedAt != null &&
                            (isFailure || state == ConnectionState.RECONNECTING)
                        rec.connectionState = state
                        rec.statusMessage = message
                        if (isFailure) rec.lastError = message
                        else if (state == ConnectionState.ONLINE) {
                            rec.lastError = null
                            if (rec.connectedAtMs == null) {
                                rec.connectedAtMs = System.currentTimeMillis()
                                val afkJoin = _uiState.value.config.afk
                                val joinCmd = afkJoin.autoJoinCommand.trim()
                                if (afkJoin.autoJoinEnabled && joinCmd.isNotEmpty()) {
                                    val delayMs = afkJoin.autoJoinDelaySec.coerceIn(1, 30) * 1000L
                                    authScope.launch {
                                        kotlinx.coroutines.delay(delayMs)
                                        val stillOnline = synchronized(sessionsLock) {
                                            sessions[rec.id]?.connectionState == ConnectionState.ONLINE
                                        }
                                        if (stillOnline) {
                                            rec.engine.sendChat(joinCmd)
                                            appendLog(LogEntry(level = "AFK", message = "[${rec.server.accountLabel}] Auto-Join sent: $joinCmd"))
                                        }
                                    }
                                }
                                rec.afkStopJob?.cancel()
                                val limitMin = afkJoin.afkTimerMinutes
                                if (limitMin > 0) {
                                    rec.afkStopJob = authScope.launch {
                                        kotlinx.coroutines.delay(limitMin * 60_000L)
                                        val stillLive = synchronized(sessionsLock) {
                                            sessions[rec.id]?.connectionState == ConnectionState.ONLINE
                                        }
                                        if (stillLive) {
                                            appendLog(LogEntry(level = "AFK", message = "[${rec.server.accountLabel}] AFK timer reached (${limitMin}m) — disconnecting"))
                                            disconnectSession(rec.id)
                                        }
                                    }
                                }
                            }
                        }
                        if (username != null) {
                            rec.username = username
                            upsertSavedAccount(rec.server.accountLabel, rec.server.edition, username)
                        }
                        if (state == ConnectionState.DISCONNECTED || state == ConnectionState.RECONNECTING) {
                            rec.connectedAtMs = null
                            rec.afkStopJob?.cancel()
                            rec.afkStopJob = null
                        }
                        if (state == ConnectionState.DISCONNECTED) {
                            rec.players = emptyList()
                            rec.msaPrompt = null
                            rec.openContainer = null
                            rec.serverForm = null
                            rec.pendingTpa = null
                        }
                        if (isUnexpectedDrop) {
                            val nowMs = System.currentTimeMillis()
                            val afkNow = _uiState.value.config.afk
                            if (afkNow.discordKickDm &&
                                afkNow.discordVerified &&
                                afkNow.discordNotifyTarget.isNotBlank() &&
                                nowMs - rec.lastKickAlertAtMs >= 15_000L
                            ) {
                                rec.lastKickAlertAtMs = nowMs
                                val durSec = ((nowMs - prevConnectedAt) / 1000L).coerceAtLeast(0L)
                                val licNow = _uiState.value.license
                                val keyStr = if (BuildConfig.OWNER_EDITION) "OWNER-EDITION" else licNow.key
                                val mcName = rec.username ?: rec.server.accountLabel
                                val hostStr = "${rec.server.host}:${rec.server.port}"
                                val edName = if (rec.server.edition == ServerEdition.BEDROCK) "Bedrock" else "Java"
                                val willReconnect = state == ConnectionState.RECONNECTING || afkNow.autoReconnect
                                if (keyStr.isNotBlank()) {
                                    authScope.launch {
                                        licenseClient?.reportKickEvent(
                                            serverUrl = licNow.serverUrl,
                                            key = keyStr,
                                            discordTarget = afkNow.discordNotifyTarget,
                                            mcUsername = mcName,
                                            serverHost = hostStr,
                                            edition = edName,
                                            reason = message,
                                            sessionDurationSec = durSec,
                                            autoReconnect = willReconnect
                                        )
                                    }
                                }
                            }
                        }
                        publishStateLocked(ctx)
                    }
                }

                override fun onMsaCode(prompt: MsaCodePrompt?) {
                    synchronized(sessionsLock) {
                        rec.msaPrompt = prompt
                        publishStateLocked(ctx)
                    }
                }

                override fun onChat(line: ChatLine) {
                    synchronized(sessionsLock) {
                        rec.chat = (rec.chat + line).takeLast(180)
                        val afkAuto = _uiState.value.config.afk
                        val trig = afkAuto.autoReplyTrigger.trim()
                        val resp = afkAuto.autoReplyResponse.trim()
                        if (!line.isSystem && !line.isError && afkAuto.autoReplyEnabled && trig.isNotEmpty() && resp.isNotEmpty()) {
                            val plain = line.plain
                            val selfName = rec.username ?: rec.server.accountLabel
                            val isSelfEcho = selfName.isNotBlank() && (
                                plain.startsWith("<$selfName>", ignoreCase = true) ||
                                    plain.startsWith("$selfName:", ignoreCase = true) ||
                                    plain.contains(resp, ignoreCase = true)
                                )
                            val nowMs = System.currentTimeMillis()
                            if (!isSelfEcho && plain.contains(trig, ignoreCase = true) && nowMs - rec.lastAutoReplyAtMs >= 15_000L) {
                                rec.lastAutoReplyAtMs = nowMs
                                authScope.launch {
                                    kotlinx.coroutines.delay(900L)
                                    rec.engine.sendChat(resp)
                                    appendLog(LogEntry(level = "AUTO-REPLY", message = "[${rec.server.accountLabel}] Matched \"$trig\" -> $resp"))
                                }
                            }
                        }
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }

                override fun onLog(entry: LogEntry) {
                    appendLog(entry.copy(message = "[${rec.server.accountLabel}] ${entry.message}"))
                }

                override fun onStats(stats: PlayerStats) {
                    synchronized(sessionsLock) {
                        rec.stats = stats
                        if (activeSessionId == rec.id) {
                            publishStateLocked(ctx)
                        } else {
                            PocketCraftService.updateLiveNotification(ctx, _uiState.value)
                        }
                    }
                }

                override fun onPlayers(players: List<OnlinePlayer>) {
                    synchronized(sessionsLock) {
                        rec.players = players
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }

                override fun onEntities(entities: List<RadarEntity>) {
                    synchronized(sessionsLock) {
                        rec.entities = entities
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }

                override fun onMinimap(grid: MinimapGrid) {
                    synchronized(sessionsLock) {
                        rec.minimap = grid
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }

                override fun onInventory(slots: Map<Int, InventorySlot>) {
                    synchronized(sessionsLock) {
                        rec.inventory = slots
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }

                override fun onOpenContainer(container: OpenContainer?) {
                    synchronized(sessionsLock) {
                        rec.openContainer = container
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }

                override fun onServerForm(form: ServerFormPrompt?) {
                    synchronized(sessionsLock) {
                        rec.serverForm = form
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }

                override fun onPendingTpa(prompt: PendingTpaPrompt?) {
                    synchronized(sessionsLock) {
                        rec.pendingTpa = prompt
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                    if (prompt != null) {
                        PocketCraftService.postAlertNotification(
                            ctx,
                            "[${rec.server.accountLabel}] TPA Request",
                            "${prompt.requester} wants to teleport to you"
                        )
                    }
                }

                override fun onAlert(title: String, message: String) {
                    PocketCraftService.postAlertNotification(ctx, "[${rec.server.accountLabel}] $title", message)
                }

                override fun onTabSuggestions(query: String, start: Int, length: Int, suggestions: List<String>) {
                    synchronized(sessionsLock) {
                        rec.tabQuery = query
                        rec.tabStart = start
                        rec.tabLength = length
                        rec.tabSuggestions = suggestions
                        if (activeSessionId == rec.id) publishStateLocked(ctx)
                    }
                }
            }
        )

        rec = SessionRecord(
            id = key,
            server = server,
            engine = eng,
            connectionState = ConnectionState.CONNECTING,
            statusMessage = "Connecting ${server.accountLabel} to ${server.host}:${server.port}...",
            username = cachedUser ?: server.accountLabel
        )

        synchronized(sessionsLock) {
            oldEngine = sessions.remove(key)?.engine
            sessions[key] = rec
            activeSessionId = key
            publishStateLocked(ctx)
        }

        runCatching { oldEngine?.disconnect("Restarting session...") }
        eng.updateCommandLoops(loopsCfg)
        eng.connect(server, afkCfg, forceFreshAuth = forceFreshAuth)
    }

    fun connectAccountToServer(accountLabel: String, server: ServerEntry) {
        connect(server.copy(accountLabel = accountLabel.trim().ifBlank { server.accountLabel }))
    }

    fun selectSession(sessionId: String) {
        synchronized(sessionsLock) {
            if (sessions.containsKey(sessionId)) {
                activeSessionId = sessionId
                publishStateLocked()
            }
        }
    }

    fun disconnectSession(sessionId: String) {
        val removedEngine: MinecraftClientEngine?
        synchronized(sessionsLock) {
            removedEngine = sessions.remove(sessionId)?.engine
            if (activeSessionId == sessionId) {
                activeSessionId = sessions.keys.firstOrNull()
            }
            publishStateLocked()
        }
        runCatching { removedEngine?.disconnect("Disconnected by user") }
    }

    fun disconnectAll() {
        standaloneAuthJob?.cancel()
        val engines: List<MinecraftClientEngine>
        synchronized(sessionsLock) {
            engines = sessions.values.map { it.engine }
            sessions.clear()
            activeSessionId = null
            publishStateLocked()
        }
        engines.forEach { runCatching { it.disconnect("Disconnected by user") } }
        _uiState.update { it.copy(msaPrompt = null, connectionState = ConnectionState.DISCONNECTED, statusMessage = "Idle — pick a server to connect") }
    }

    fun verifyDiscordDmTarget(target: String, onResult: (Boolean, String) -> Unit) {
        val cleanTarget = target.trim()
        if (cleanTarget.isEmpty()) {
            onResult(false, "Enter your Discord username or User ID first.")
            return
        }
        val st = _uiState.value
        val keyStr = if (BuildConfig.OWNER_EDITION) "OWNER-EDITION" else st.license.key
        if (keyStr.isBlank()) {
            onResult(false, "Activate a license key first.")
            return
        }
        authScope.launch(Dispatchers.IO) {
            val (ok, msg) = licenseClient?.reportKickEvent(
                serverUrl = st.license.serverUrl,
                key = keyStr,
                discordTarget = cleanTarget,
                mcUsername = st.username ?: st.activeServer?.accountLabel ?: "VeltLauncher",
                serverHost = st.activeServer?.let { "${it.host}:${it.port}" } ?: "Verification Check",
                edition = if (st.activeServer?.edition == ServerEdition.BEDROCK) "Bedrock" else "Java",
                reason = "Discord DM verification successful! Kick alerts are now enabled and can be toggled off anytime in AFK -> ALERTS.",
                sessionDurationSec = 0L,
                autoReconnect = st.config.afk.autoReconnect
            ) ?: (false to "License client unavailable")
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (ok) {
                    updateAfk {
                        it.copy(
                            discordNotifyTarget = cleanTarget,
                            discordVerified = true,
                            discordVerifiedTarget = cleanTarget,
                            discordKickDm = true
                        )
                    }
                    onResult(true, msg)
                } else {
                    updateAfk {
                        it.copy(
                            discordNotifyTarget = cleanTarget,
                            discordVerified = false,
                            discordVerifiedTarget = "",
                            discordKickDm = false
                        )
                    }
                    onResult(false, "Verification failed: $msg")
                }
            }
        }
    }

    fun disconnect() {
        if (standaloneAuthJob?.isActive == true) {
            standaloneAuthJob?.cancel()
            _uiState.update { it.copy(msaPrompt = null, connectionState = ConnectionState.DISCONNECTED, statusMessage = "Sign-in cancelled") }
            val anyLive = synchronized(sessionsLock) { sessions.isNotEmpty() }
            appContext?.let { syncServiceState(it, anyLive) }
            return
        }
        val curId = synchronized(sessionsLock) { activeSessionId }
        if (curId != null) {
            disconnectSession(curId)
        } else {
            _uiState.update { it.copy(msaPrompt = null) }
        }
    }

    private var lastStandaloneAuthLabel: String = "main-account"
    private var lastStandaloneAuthEdition: ServerEdition = ServerEdition.JAVA

    fun signInAccount(accountLabel: String = "main-account", edition: ServerEdition = ServerEdition.JAVA, forceFresh: Boolean = false) {
        val cleanLabel = accountLabel.trim().ifBlank { if (edition == ServerEdition.BEDROCK) "bedrock-main" else "java-main" }
        lastStandaloneAuthLabel = cleanLabel
        lastStandaloneAuthEdition = edition
        if (forceFresh) {
            if (edition == ServerEdition.BEDROCK) {
                appContext?.let { BedrockClientEngine.clearBedrockAuthToken(it, cleanLabel) }
            } else {
                store?.clearAuthToken(cleanLabel)
            }
        }
        standaloneAuthJob?.cancel()
        val edLabel = if (edition == ServerEdition.BEDROCK) "Bedrock / Xbox Live" else "Java Microsoft"
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.AUTHENTICATING,
                statusMessage = "Starting $edLabel sign-in for $cleanLabel...",
                lastError = null
            )
        }
        appContext?.let { syncServiceState(it, true) }
        standaloneAuthJob = authScope.launch(Dispatchers.IO) {
            try {
                val signedInName = if (edition == ServerEdition.BEDROCK) {
                    val ctx = appContext ?: throw IllegalStateException("App context not ready")
                    BedrockClientEngine.authenticateStandalone(
                        context = ctx,
                        accountLabel = cleanLabel,
                        forceFresh = forceFresh,
                        onDeviceCode = { code ->
                            _uiState.update {
                                it.copy(
                                    msaPrompt = code.copy(edition = ServerEdition.BEDROCK),
                                    statusMessage = "Approve Bedrock Xbox Live code ${code.userCode} ($cleanLabel)"
                                )
                            }
                        }
                    )
                } else {
                    val client = authClient ?: throw IllegalStateException("Java auth client not ready")
                    val auth = client.authenticate(
                        accountLabel = cleanLabel,
                        forceRefresh = forceFresh,
                        onDeviceCode = { code ->
                            _uiState.update {
                                it.copy(
                                    msaPrompt = code.copy(edition = ServerEdition.JAVA),
                                    statusMessage = "Approve Java Microsoft code ${code.userCode} ($cleanLabel)"
                                )
                            }
                        }
                    )
                    auth.username
                }
                upsertSavedAccount(cleanLabel, edition, signedInName)
                val anyLive = synchronized(sessionsLock) { sessions.isNotEmpty() }
                _uiState.update {
                    it.copy(
                        msaPrompt = null,
                        username = signedInName,
                        connectionState = if (anyLive) it.connectionState else ConnectionState.DISCONNECTED,
                        statusMessage = "Signed in (${edition.name}) as $signedInName ($cleanLabel)",
                        lastError = null
                    )
                }
                appContext?.let { syncServiceState(it, anyLive) }
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                val anyLive = synchronized(sessionsLock) { sessions.isNotEmpty() }
                _uiState.update {
                    it.copy(
                        msaPrompt = null,
                        connectionState = if (anyLive) it.connectionState else ConnectionState.DISCONNECTED,
                        statusMessage = msg,
                        lastError = msg
                    )
                }
                appContext?.let { syncServiceState(it, anyLive) }
            }
        }
    }

    fun signOutAccount(accountLabel: String = "main-account", edition: ServerEdition? = null) {
        val cleanLabel = accountLabel.trim().ifBlank { "main-account" }
        if (edition == null || edition == ServerEdition.JAVA) {
            store?.clearAuthToken(cleanLabel)
        }
        if (edition == null || edition == ServerEdition.BEDROCK) {
            appContext?.let { BedrockClientEngine.clearBedrockAuthToken(it, cleanLabel) }
        }
        val cur = _uiState.value.config
        val nextAccounts = cur.accounts.filterNot {
            it.label.equals(cleanLabel, ignoreCase = true) && (edition == null || it.edition == edition)
        }
        val nextCfg = cur.copy(accounts = nextAccounts)
        store?.saveConfig(nextCfg)
        val matchingSessionIds = synchronized(sessionsLock) {
            sessions.values.filter {
                it.server.accountLabel.equals(cleanLabel, ignoreCase = true) &&
                    (edition == null || it.server.edition == edition)
            }.map { it.id }
        }
        matchingSessionIds.forEach { disconnectSession(it) }
        _uiState.update {
            it.copy(
                config = nextCfg,
                username = nextAccounts.firstOrNull()?.username,
                lastError = null,
                statusMessage = "Signed out $cleanLabel"
            )
        }
    }

    fun clearLastError() {
        synchronized(sessionsLock) {
            activeSessionLocked()?.lastError = null
        }
        _uiState.update { it.copy(lastError = null) }
    }

    fun appendLog(entry: LogEntry) {
        _uiState.update { cur ->
            cur.copy(logs = (cur.logs + entry).takeLast(250))
        }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList()) }
    }

    fun refreshMsaCode() {
        val srv = synchronized(sessionsLock) { activeSessionLocked()?.server }
        if (srv != null && standaloneAuthJob?.isActive != true) {
            if (srv.edition == ServerEdition.BEDROCK) {
                appContext?.let { BedrockClientEngine.clearBedrockAuthToken(it, srv.accountLabel) }
            } else {
                store?.clearAuthToken(srv.accountLabel)
            }
            connect(srv, forceFreshAuth = true)
        } else {
            val lbl = lastStandaloneAuthLabel
            val ed = lastStandaloneAuthEdition
            if (ed == ServerEdition.BEDROCK) {
                appContext?.let { BedrockClientEngine.clearBedrockAuthToken(it, lbl) }
            } else {
                store?.clearAuthToken(lbl)
            }
            signInAccount(lbl, ed, forceFresh = true)
        }
    }

    fun requestTabComplete(input: String) {
        currentEngine()?.requestTabComplete(input)
    }

    fun clearTabSuggestions() {
        synchronized(sessionsLock) {
            activeSessionLocked()?.let {
                it.tabSuggestions = emptyList()
                it.tabQuery = ""
                it.tabStart = 0
                it.tabLength = 0
            }
        }
        _uiState.update { it.copy(tabSuggestions = emptyList(), tabQuery = "", tabStart = 0, tabLength = 0) }
    }

    fun sendChat(message: String) = currentEngine()?.sendChat(message)
    fun setMovementInput(forward: Float, strafe: Float) = currentEngine()?.setMovementInput(forward, strafe)
    fun moveStep(forward: Float, strafe: Float, jump: Boolean = false) = currentEngine()?.moveStep(forward, strafe, jump)
    fun turn(deltaYaw: Float, deltaPitch: Float) = currentEngine()?.turn(deltaYaw, deltaPitch)
    fun swingArm() = currentEngine()?.swingArm()
    fun useItem() = currentEngine()?.useItem()
    fun dropItem(fullStack: Boolean = false) = currentEngine()?.dropItem(fullStack)
    fun swapHands() = currentEngine()?.swapHands()
    fun respawn() = currentEngine()?.respawn()

    fun toggleSneak() {
        synchronized(sessionsLock) {
            val rec = activeSessionLocked() ?: return
            val next = !rec.sneaking
            rec.sneaking = next
            rec.engine.setSneaking(next)
            publishStateLocked()
        }
    }

    fun selectHotbar(slot: Int) {
        val clamped = slot.coerceIn(0, 8)
        synchronized(sessionsLock) {
            val rec = activeSessionLocked() ?: return
            rec.selectedHotbar = clamped
            rec.engine.selectHotbar(clamped)
            publishStateLocked()
        }
    }

    fun toggleRadarPaused() {
        synchronized(sessionsLock) {
            val rec = activeSessionLocked() ?: return
            val next = !rec.radarPaused
            rec.radarPaused = next
            rec.engine.setRadarPaused(next)
            publishStateLocked()
        }
    }

    fun toggleMapSliceMode() {
        synchronized(sessionsLock) {
            val rec = activeSessionLocked() ?: return
            val next = !rec.mapSliceMode
            rec.mapSliceMode = next
            rec.engine.setMapSliceMode(next)
            publishStateLocked()
        }
    }

    fun clickContainerSlot(containerId: Int, slot: Int, rightClick: Boolean = false, shiftClick: Boolean = false) {
        currentEngine()?.clickContainerSlot(containerId, slot, rightClick, shiftClick)
    }

    fun swapInventorySlots(slotA: Int, slotB: Int) {
        currentEngine()?.swapInventorySlots(slotA, slotB)
    }

    fun dropContainerSlot(containerId: Int, slot: Int, fullStack: Boolean = false) {
        currentEngine()?.dropContainerSlot(containerId, slot, fullStack)
    }

    fun closeContainer(containerId: Int) {
        synchronized(sessionsLock) {
            activeSessionLocked()?.openContainer = null
            publishStateLocked()
        }
        currentEngine()?.closeContainer(containerId)
    }

    fun submitServerForm(formId: Int, responseJson: String?) {
        synchronized(sessionsLock) {
            activeSessionLocked()?.serverForm = null
            publishStateLocked()
        }
        currentEngine()?.submitServerForm(formId, responseJson)
    }

    fun dismissPendingTpa() {
        synchronized(sessionsLock) {
            activeSessionLocked()?.pendingTpa = null
            publishStateLocked()
        }
    }

    fun respondTpa(accept: Boolean) {
        dismissPendingTpa()
        currentEngine()?.sendChat(if (accept) "/tpaccept" else "/tpdeny")
    }

    fun saveServer(entry: ServerEntry) {
        val cur = _uiState.value.config
        val nextServers = listOf(entry) + cur.servers.filterNot { it.id == entry.id }
        val nextCfg = cur.copy(servers = nextServers)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
    }

    fun deleteServer(id: String) {
        val cur = _uiState.value.config
        val nextCfg = cur.copy(servers = cur.servers.filterNot { it.id == id })
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
    }

    fun addMacro(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) return
        val cur = _uiState.value.config
        if (cur.macros.contains(trimmed)) return
        val nextCfg = cur.copy(macros = cur.macros + trimmed)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
    }

    fun deleteMacro(cmd: String) {
        val cur = _uiState.value.config
        val nextCfg = cur.copy(macros = cur.macros.filterNot { it == cmd })
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
    }

    fun addCommandLoop(command: String, intervalSec: Int) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        val cur = _uiState.value.config
        val nextLoops = cur.commandLoops + CommandLoop(command = trimmed, intervalSec = intervalSec.coerceAtLeast(1), enabled = true)
        val nextCfg = cur.copy(commandLoops = nextLoops)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
        synchronized(sessionsLock) { sessions.values.forEach { it.engine.updateCommandLoops(nextLoops) } }
    }

    fun toggleCommandLoop(id: String, enabled: Boolean) {
        val cur = _uiState.value.config
        val nextLoops = cur.commandLoops.map { if (it.id == id) it.copy(enabled = enabled) else it }
        val nextCfg = cur.copy(commandLoops = nextLoops)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
        synchronized(sessionsLock) { sessions.values.forEach { it.engine.updateCommandLoops(nextLoops) } }
    }

    fun deleteCommandLoop(id: String) {
        val cur = _uiState.value.config
        val nextLoops = cur.commandLoops.filterNot { it.id == id }
        val nextCfg = cur.copy(commandLoops = nextLoops)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
        synchronized(sessionsLock) { sessions.values.forEach { it.engine.updateCommandLoops(nextLoops) } }
    }

    fun updateAfk(transform: (AfkSettings) -> AfkSettings) {
        val cur = _uiState.value.config
        val nextAfk = transform(cur.afk)
        val nextCfg = cur.copy(afk = nextAfk)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
        synchronized(sessionsLock) { sessions.values.forEach { it.engine.updateAfkSettings(nextAfk) } }
    }

    fun setTheme(themeId: String) {
        val cleanId = themeId.trim().lowercase().ifBlank { "stealth" }
        val cur = _uiState.value.config
        val nextCfg = cur.copy(themeId = cleanId, darkMode = cleanId != "pearl")
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
    }

    fun toggleDarkMode() {
        val cur = _uiState.value.config
        val nextId = if (cur.themeId == "pearl") "stealth" else "pearl"
        setTheme(nextId)
    }
}

class PocketCraftService : Service() {

    companion object {
        const val CHANNEL_LIVE = "pocketcraft_live"
        const val CHANNEL_ALERTS = "pocketcraft_alerts"
        const val NOTIF_ID_LIVE = 1001
        const val ACTION_DISCONNECT = "com.pratwhou.pocketcraft.ACTION_DISCONNECT"

        fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_LIVE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_LIVE,
                        "Active Session",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Keeps VeltLauncher connected 24/7 in the background"
                    }
                )
            }
            if (nm.getNotificationChannel(CHANNEL_ALERTS) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ALERTS,
                        "Safety & Keyword Alerts",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Low-HP Auto-Disconnect and Chat Keyword Alerts"
                    }
                )
            }
        }

        fun buildLiveNotification(context: Context, state: PocketCraftUiState): Notification {
            ensureChannels(context)
            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val disconnectIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, PocketCraftService::class.java).setAction(ACTION_DISCONNECT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val liveCount = state.sessions.size
            val onlineCount = state.sessions.count { it.connectionState == ConnectionState.ONLINE }
            val title = when {
                liveCount > 1 -> "VeltLauncher · $onlineCount/$liveCount accounts online"
                else -> state.activeServer?.name ?: "VeltLauncher"
            }
            val body = when {
                liveCount > 1 -> state.sessions.joinToString(" · ") { it.username ?: it.server.accountLabel }.take(80)
                state.connectionState == ConnectionState.ONLINE -> {
                    val elapsed = state.connectedAtMs?.let {
                        val s = ((System.currentTimeMillis() - it) / 1000L).coerceAtLeast(0L)
                        val h = s / 3600L
                        val m = (s % 3600L) / 60L
                        if (h > 0L) " · ${h}h ${m}m" else " · ${m}m"
                    }.orEmpty()
                    "Online$elapsed · HP ${state.stats.health.toInt()}/20 · Food ${state.stats.food}/20"
                }
                else -> state.statusMessage
            }

            return NotificationCompat.Builder(context, CHANNEL_LIVE)
                .setSmallIcon(R.drawable.ic_stat_pocketcraft)
                .setContentTitle(title)
                .setContentText(body)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent)
                .addAction(0, if (liveCount > 1) "Disconnect All" else "Disconnect", disconnectIntent)
                .build()
        }

        fun updateLiveNotification(context: Context, state: PocketCraftUiState) {
            if (state.sessions.isEmpty() && state.connectionState == ConnectionState.DISCONNECTED) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIF_ID_LIVE, buildLiveNotification(context, state))
        }

        fun postAlertNotification(context: Context, title: String, message: String) {
            ensureChannels(context)
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_stat_pocketcraft)
                .setContentTitle(title)
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt() + 2000, notif)
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        PocketCraftController.init(applicationContext)
        ensureChannels(this)
        acquireLocks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            PocketCraftController.disconnectAll()
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = buildLiveNotification(this, PocketCraftController.uiState.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID_LIVE, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID_LIVE, notif)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireLocks() {
        try {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VeltLauncher::AfkWakeLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION")
            wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "VeltLauncher::WifiLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {
        }
    }
}
