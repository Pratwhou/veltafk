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
import com.pratwhou.pocketcraft.model.PlayerStats
import com.pratwhou.pocketcraft.model.PocketCraftUiState
import com.pratwhou.pocketcraft.model.RadarEntity
import com.pratwhou.pocketcraft.model.SavedLicense
import com.pratwhou.pocketcraft.model.ServerEntry
import com.pratwhou.pocketcraft.protocol.EngineCallbacks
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
 */
object PocketCraftController {
    private val _uiState = MutableStateFlow(PocketCraftUiState())
    val uiState: StateFlow<PocketCraftUiState> = _uiState.asStateFlow()

    @Volatile private var appContext: Context? = null
    @Volatile private var store: ConfigStore? = null
    @Volatile private var authClient: MicrosoftAuthClient? = null
    @Volatile private var licenseClient: LicenseClient? = null
    @Volatile private var engine: MinecraftClientEngine? = null
    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var standaloneAuthJob: Job? = null
    private var heartbeatJob: Job? = null

    fun init(context: Context) {
        if (appContext != null) return
        val ctx = context.applicationContext
        appContext = ctx
        val cfgStore = ConfigStore(ctx)
        store = cfgStore
        val loadedConfig = cfgStore.loadConfig()
        val defaultAccount = loadedConfig.servers.firstOrNull()?.accountLabel ?: "main-account"
        val cachedUsername = cfgStore.loadAuthToken(defaultAccount)?.username
        val crashFile = java.io.File(ctx.filesDir, "last_crash.txt")
        val prevCrash = if (crashFile.exists()) {
            val txt = runCatching { crashFile.readText().take(900) }.getOrNull()
            runCatching { crashFile.delete() }
            txt
        } else null
        val savedLic = cfgStore.loadLicense()
        val licClient = LicenseClient(ctx)
        licenseClient = licClient
        val initialLicense = if (savedLic != null && savedLic.key.isNotBlank()) {
            LicenseUiState(
                licensed = false,
                key = savedLic.key,
                serverUrl = savedLic.serverUrl,
                lifetime = savedLic.lifetime,
                expiresAtMs = savedLic.expiresAtMs,
                durationLabel = savedLic.durationLabel,
                checking = true
            )
        } else {
            LicenseUiState()
        }
        _uiState.update {
            it.copy(
                license = initialLicense,
                config = loadedConfig,
                username = cachedUsername,
                lastError = prevCrash
            )
        }
        if (savedLic != null && savedLic.key.isNotBlank()) {
            activateLicense(savedLic.key, savedLic.serverUrl)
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

        val client = MicrosoftAuthClient(cfgStore)
        authClient = client
        engine = MinecraftClientEngine(
            context = ctx,
            authClient = client,
            callbacks = object : EngineCallbacks {
                override fun onStateChanged(state: ConnectionState, message: String, username: String?) {
                    _uiState.update { cur ->
                        val isFailure = state == ConnectionState.DISCONNECTED &&
                            message != "Disconnected" &&
                            message != "Disconnected by user"
                        cur.copy(
                            connectionState = state,
                            statusMessage = message,
                            lastError = if (isFailure) message else if (state == ConnectionState.ONLINE) null else cur.lastError,
                            username = username ?: cur.username,
                            activeServer = if (state == ConnectionState.DISCONNECTED) null else cur.activeServer,
                            players = if (state == ConnectionState.DISCONNECTED) emptyList() else cur.players
                        )
                    }
                    syncServiceState(state)
                }

                override fun onMsaCode(prompt: MsaCodePrompt?) {
                    _uiState.update { it.copy(msaPrompt = prompt) }
                }

                override fun onChat(line: ChatLine) {
                    _uiState.update { cur ->
                        val updated = (cur.chat + line).takeLast(180)
                        cur.copy(chat = updated)
                    }
                }

                override fun onLog(entry: LogEntry) {
                    appendLog(entry)
                }

                override fun onStats(stats: PlayerStats) {
                    _uiState.update { it.copy(stats = stats) }
                    PocketCraftService.updateLiveNotification(ctx, _uiState.value)
                }

                override fun onPlayers(players: List<OnlinePlayer>) {
                    _uiState.update { it.copy(players = players) }
                }

                override fun onEntities(entities: List<RadarEntity>) {
                    _uiState.update { it.copy(entities = entities) }
                }

                override fun onMinimap(grid: MinimapGrid) {
                    _uiState.update { it.copy(minimap = grid) }
                }

                override fun onInventory(slots: Map<Int, InventorySlot>) {
                    _uiState.update { it.copy(inventory = slots) }
                }

                override fun onAlert(title: String, message: String) {
                    PocketCraftService.postAlertNotification(ctx, title, message)
                }
            }
        )
        engine?.updateCommandLoops(loadedConfig.commandLoops)
    }

    private fun syncServiceState(state: ConnectionState) {
        val ctx = appContext ?: return
        try {
            if (state == ConnectionState.AUTHENTICATING || state == ConnectionState.CONNECTING || state == ConnectionState.ONLINE) {
                val intent = Intent(ctx, PocketCraftService::class.java)
                ContextCompat.startForegroundService(ctx, intent)
                PocketCraftService.updateLiveNotification(ctx, _uiState.value)
            } else if (state == ConnectionState.DISCONNECTED) {
                ctx.stopService(Intent(ctx, PocketCraftService::class.java))
            }
        } catch (_: Throwable) {
            // Keep session running in-process if OS restricts foreground start
        }
    }

    fun activateLicense(keyInput: String, serverUrlInput: String = LicenseClient.DEFAULT_LICENSE_SERVER) {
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

    fun enterFreeMode() {
        _uiState.update { it.copy(freeMode = true, license = it.license.copy(error = null)) }
    }

    fun openUpgradeScreen() {
        _uiState.update { it.copy(freeMode = false) }
    }

    fun deactivateLicense() {
        heartbeatJob?.cancel()
        disconnect()
        store?.clearLicense()
        _uiState.update {
            it.copy(
                freeMode = false,
                license = LicenseUiState(serverUrl = it.license.serverUrl)
            )
        }
    }

    private fun startLicenseHeartbeat() {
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
                    // Key was revoked or expired by owner — disconnect immediately and lock app!
                    disconnect()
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
        if (appContext == null) return
        if (!_uiState.value.license.licensed && !_uiState.value.freeMode) {
            _uiState.update { it.copy(lastError = "Activate a valid VeltLauncher key or continue in Free Mode.") }
            return
        }
        val cachedUser = store?.loadAuthToken(server.accountLabel)?.username
        _uiState.update {
            it.copy(
                activeServer = server,
                chat = emptyList(),
                players = emptyList(),
                lastError = null,
                username = cachedUser ?: it.username
            )
        }
        engine?.updateCommandLoops(_uiState.value.config.commandLoops)
        engine?.connect(server, _uiState.value.config.afk, forceFreshAuth = forceFreshAuth)
    }

    fun signInAccount(accountLabel: String = "main-account", forceFresh: Boolean = false) {
        val client = authClient ?: return
        standaloneAuthJob?.cancel()
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.AUTHENTICATING,
                statusMessage = "Starting Microsoft sign-in...",
                lastError = null
            )
        }
        syncServiceState(ConnectionState.AUTHENTICATING)
        standaloneAuthJob = authScope.launch {
            try {
                val auth = client.authenticate(
                    accountLabel = accountLabel,
                    forceRefresh = forceFresh,
                    onDeviceCode = { code ->
                        _uiState.update {
                            it.copy(
                                msaPrompt = code,
                                statusMessage = "Approve Microsoft code ${code.userCode}"
                            )
                        }
                    }
                )
                _uiState.update {
                    it.copy(
                        msaPrompt = null,
                        username = auth.username,
                        connectionState = ConnectionState.DISCONNECTED,
                        statusMessage = "Signed in as ${auth.username}",
                        lastError = null
                    )
                }
                syncServiceState(ConnectionState.DISCONNECTED)
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                _uiState.update {
                    it.copy(
                        msaPrompt = null,
                        connectionState = ConnectionState.DISCONNECTED,
                        statusMessage = msg,
                        lastError = msg
                    )
                }
                syncServiceState(ConnectionState.DISCONNECTED)
            }
        }
    }

    fun signOutAccount(accountLabel: String = "main-account") {
        standaloneAuthJob?.cancel()
        disconnect()
        store?.clearAuthToken(accountLabel)
        _uiState.update { it.copy(username = null, lastError = null, statusMessage = "Signed out of Microsoft account") }
    }

    fun clearLastError() {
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
        val srv = _uiState.value.activeServer
        if (srv != null) {
            store?.clearAuthToken(srv.accountLabel)
            connect(srv, forceFreshAuth = true)
        } else {
            store?.clearAuthToken("main-account")
            signInAccount("main-account", forceFresh = true)
        }
    }

    fun disconnect() {
        standaloneAuthJob?.cancel()
        _uiState.update { it.copy(msaPrompt = null) }
        engine?.disconnect("Disconnected by user")
    }

    fun sendChat(message: String) = engine?.sendChat(message)
    fun moveStep(forward: Float, strafe: Float, jump: Boolean = false) = engine?.moveStep(forward, strafe, jump)
    fun turn(deltaYaw: Float, deltaPitch: Float) = engine?.turn(deltaYaw, deltaPitch)
    fun swingArm() = engine?.swingArm()
    fun useItem() = engine?.useItem()
    fun dropItem(fullStack: Boolean = false) = engine?.dropItem(fullStack)
    fun swapHands() = engine?.swapHands()
    fun respawn() = engine?.respawn()

    fun toggleSneak() {
        val next = !_uiState.value.sneaking
        _uiState.update { it.copy(sneaking = next) }
        engine?.setSneaking(next)
    }

    fun selectHotbar(slot: Int) {
        val clamped = slot.coerceIn(0, 8)
        _uiState.update { it.copy(selectedHotbar = clamped) }
        engine?.selectHotbar(clamped)
    }

    fun toggleRadarPaused() {
        val next = !_uiState.value.radarPaused
        _uiState.update { it.copy(radarPaused = next) }
        engine?.setRadarPaused(next)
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
        engine?.updateCommandLoops(nextLoops)
    }

    fun toggleCommandLoop(id: String, enabled: Boolean) {
        val cur = _uiState.value.config
        val nextLoops = cur.commandLoops.map { if (it.id == id) it.copy(enabled = enabled) else it }
        val nextCfg = cur.copy(commandLoops = nextLoops)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
        engine?.updateCommandLoops(nextLoops)
    }

    fun deleteCommandLoop(id: String) {
        val cur = _uiState.value.config
        val nextLoops = cur.commandLoops.filterNot { it.id == id }
        val nextCfg = cur.copy(commandLoops = nextLoops)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
        engine?.updateCommandLoops(nextLoops)
    }

    fun updateAfk(transform: (AfkSettings) -> AfkSettings) {
        val cur = _uiState.value.config
        val nextAfk = transform(cur.afk)
        val nextCfg = cur.copy(afk = nextAfk)
        store?.saveConfig(nextCfg)
        _uiState.update { it.copy(config = nextCfg) }
        engine?.updateAfkSettings(nextAfk)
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
                        "Active AFK Session",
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
                        "AFK Safety & Keyword Alerts",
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

            val title = state.activeServer?.name ?: "VeltLauncher"
            val body = if (state.connectionState == ConnectionState.ONLINE) {
                "Online · HP ${state.stats.health.toInt()}/20 · Food ${state.stats.food}/20"
            } else {
                state.statusMessage
            }

            return NotificationCompat.Builder(context, CHANNEL_LIVE)
                .setSmallIcon(R.drawable.ic_stat_pocketcraft)
                .setContentTitle(title)
                .setContentText(body)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent)
                .addAction(0, "Disconnect", disconnectIntent)
                .build()
        }

        fun updateLiveNotification(context: Context, state: PocketCraftUiState) {
            if (state.connectionState == ConnectionState.DISCONNECTED) return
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
            PocketCraftController.disconnect()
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
