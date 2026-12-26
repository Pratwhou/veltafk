package com.pratwhou.pocketcraft.protocol

import android.content.Context
import com.pratwhou.pocketcraft.BuildConfig
import com.pratwhou.pocketcraft.auth.MicrosoftAuthClient
import com.pratwhou.pocketcraft.model.AfkSettings
import com.pratwhou.pocketcraft.model.ChatLine
import com.pratwhou.pocketcraft.model.ChatSpan
import com.pratwhou.pocketcraft.model.CommandLoop
import com.pratwhou.pocketcraft.model.ConnectionState
import com.pratwhou.pocketcraft.model.InventorySlot
import com.pratwhou.pocketcraft.model.LogEntry
import com.pratwhou.pocketcraft.model.MinimapGrid
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import com.pratwhou.pocketcraft.model.OnlinePlayer
import com.pratwhou.pocketcraft.model.OpenContainer
import com.pratwhou.pocketcraft.model.PendingTpaPrompt
import com.pratwhou.pocketcraft.model.PlayerStats
import com.pratwhou.pocketcraft.model.RadarEntity
import com.pratwhou.pocketcraft.model.ServerEdition
import com.pratwhou.pocketcraft.model.ServerEntry
import com.pratwhou.pocketcraft.model.ServerFormPrompt
import io.netty.buffer.Unpooled
import org.cloudburstmc.math.vector.Vector3i
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import okhttp3.OkHttpClient
import okhttp3.Request
import org.geysermc.mcprotocollib.auth.GameProfile
import org.geysermc.mcprotocollib.network.BuiltinFlags
import org.geysermc.mcprotocollib.network.ClientSession
import org.geysermc.mcprotocollib.network.Session
import org.geysermc.mcprotocollib.network.event.session.ConnectedEvent
import org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter
import org.geysermc.mcprotocollib.network.factory.ClientNetworkSessionFactory
import org.geysermc.mcprotocollib.network.packet.Packet
import org.geysermc.mcprotocollib.protocol.MinecraftProtocol
import org.geysermc.mcprotocollib.protocol.codec.MinecraftTypes
import org.geysermc.mcprotocollib.protocol.data.game.ClientCommand
import org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntryAction
import org.geysermc.mcprotocollib.protocol.data.game.ResourcePackStatus
import org.geysermc.mcprotocollib.protocol.data.game.command.CommandNode
import org.geysermc.mcprotocollib.protocol.data.game.command.CommandParser
import org.geysermc.mcprotocollib.protocol.data.game.command.CommandType
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection
import org.geysermc.mcprotocollib.protocol.data.game.entity.`object`.Direction
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.HandPreference
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerAction
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerSpawnInfo
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType
import org.geysermc.mcprotocollib.protocol.data.game.inventory.ClickItemAction
import org.geysermc.mcprotocollib.protocol.data.game.inventory.ContainerActionType
import org.geysermc.mcprotocollib.protocol.data.game.inventory.ContainerType
import org.geysermc.mcprotocollib.protocol.data.game.inventory.DropItemAction
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PositionElement
import org.geysermc.mcprotocollib.protocol.data.game.inventory.ShiftClickItemAction
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes
import org.geysermc.mcprotocollib.protocol.data.game.setting.ChatVisibility
import org.geysermc.mcprotocollib.protocol.data.game.setting.ParticleStatus
import org.geysermc.mcprotocollib.protocol.data.game.setting.SkinPart
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundPingPacket
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundResourcePackPushPacket
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundClientInformationPacket
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundCustomPayloadPacket
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundPongPacket
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundResourcePackPacket
import org.geysermc.mcprotocollib.protocol.packet.configuration.clientbound.ClientboundFinishConfigurationPacket
import org.geysermc.mcprotocollib.protocol.packet.configuration.clientbound.ClientboundRegistryDataPacket
import org.geysermc.mcprotocollib.protocol.packet.configuration.clientbound.ClientboundSelectKnownPacks
import org.geysermc.mcprotocollib.protocol.packet.configuration.serverbound.ServerboundSelectKnownPacks
import org.geysermc.mcprotocollib.protocol.packet.cookie.clientbound.ClientboundCookieRequestPacket
import org.geysermc.mcprotocollib.protocol.packet.cookie.serverbound.ServerboundCookieResponsePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundCommandSuggestionsPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundCommandsPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundDisguisedChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoRemovePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoUpdatePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundRespawnPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundSystemChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundAddEntityPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundMoveEntityPosPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundMoveEntityPosRotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundRemoveEntitiesPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundTeleportEntityPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundPlayerPositionPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundSetHealthPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerClosePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetContentPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetSlotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundOpenScreenPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundBlockUpdatePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundChunkBatchFinishedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelChunkWithLightPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSectionBlocksUpdatePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetActionBarTextPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatCommandPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatCommandSignedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundClientCommandPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundClientTickEndPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundCommandSuggestionPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundPlayerLoadedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClickPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClosePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundAcceptTeleportationPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundChunkBatchReceivedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundPlayerInputPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosRotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerRotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerStatusOnlyPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundPlayerActionPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSetCarriedItemPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSwingPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemPacket
import java.time.Instant
import java.util.BitSet
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

interface EngineCallbacks {
    fun onStateChanged(state: ConnectionState, message: String, username: String? = null)
    fun onMsaCode(prompt: MsaCodePrompt?)
    fun onChat(line: ChatLine)
    fun onLog(entry: LogEntry)
    fun onStats(stats: PlayerStats)
    fun onPlayers(players: List<OnlinePlayer>)
    fun onEntities(entities: List<RadarEntity>)
    fun onMinimap(grid: MinimapGrid)
    fun onInventory(slots: Map<Int, InventorySlot>)
    fun onOpenContainer(container: OpenContainer?)
    fun onServerForm(form: ServerFormPrompt?)
    fun onPendingTpa(prompt: PendingTpaPrompt?)
    fun onAlert(title: String, message: String)
    fun onTabSuggestions(query: String, start: Int, length: Int, suggestions: List<String>)
}

class MinecraftClientEngine(
    private val context: Context,
    private val authClient: MicrosoftAuthClient,
    private val callbacks: EngineCallbacks
) {
    private val bedrockEngine = BedrockClientEngine(context, callbacks)
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        val msg = throwable.message ?: throwable.javaClass.simpleName
        callbacks.onMsaCode(null)
        callbacks.onChat(ChatLine(plain = "Error: $msg", isSystem = true, isError = true))
        callbacks.onStateChanged(ConnectionState.DISCONNECTED, msg)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    @Volatile private var session: ClientSession? = null
    @Volatile private var currentServer: ServerEntry? = null
    @Volatile private var afkSettings: AfkSettings = AfkSettings()
    @Volatile private var commandLoops: List<CommandLoop> = emptyList()
    @Volatile private var manualDisconnect = false
    @Volatile private var lowHpTriggered = false
    @Volatile private var radarPaused = false
    @Volatile private var sneaking = false
    @Volatile private var actionSeq = 1

    private class ChunkColumn(val minSectionY: Int, val sections: Array<ChunkSection?>)

    private var stats = PlayerStats()
    private val tabPlayers = ConcurrentHashMap<UUID, OnlinePlayer>()
    private val entities = ConcurrentHashMap<Int, RadarEntity>()
    private val chunkColumns = ConcurrentHashMap<Long, ChunkColumn>()
    private val javaAirStates = ConcurrentHashMap.newKeySet<Int>().apply { add(0) }
    private val nearbySeenPlayers = ConcurrentHashMap<Int, Long>()
    private val dimensionSpecs = ConcurrentHashMap<Int, Pair<Int, Int>>()
    private val inventory = ConcurrentHashMap<Int, InventorySlot>()
    private val openContainerSlots = ConcurrentHashMap<Int, InventorySlot>()
    @Volatile private var biomeBits: Int = 6
    @Volatile private var dimensionMinY: Int = -64
    @Volatile private var dimensionHeight: Int = 384
    @Volatile private var mapSliceMode: Boolean = true
    @Volatile private var inventoryStateId: Int = 0
    @Volatile private var openContainerId: Int = -1
    @Volatile private var openContainerTitle: String = ""
    @Volatile private var openContainerTitleSpans: List<ChatSpan> = emptyList()
    @Volatile private var openContainerSlotCount: Int = 0
    @Volatile private var openContainerStateId: Int = 0
    @Volatile private var lastAutoEatMs: Long = 0L

    private var connectJob: Job? = null
    private var moveJob: Job? = null
    private var antiAfkJob: Job? = null
    private var radarJob: Job? = null
    private var tickJob: Job? = null
    private var reconnectJob: Job? = null
    private val loopJobs = mutableListOf<Job>()
    private var antiAfkSign = 1f
    private val tickLock = Any()
    @Volatile private var positionReminder: Int = 0
    @Volatile private var lastSentX: Double = Double.NaN
    @Volatile private var lastSentY: Double = Double.NaN
    @Volatile private var lastSentZ: Double = Double.NaN
    @Volatile private var lastSentYaw: Float = Float.NaN
    @Volatile private var lastSentPitch: Float = Float.NaN
    @Volatile private var lastSentOnGround: Boolean = false
    @Volatile private var pendingSwing: Boolean = false
    @Volatile private var pendingInputDirty: Boolean = false
    @Volatile private var inputActiveSent: Boolean = false
    @Volatile private var queuedWalkTicks: Int = 0
    @Volatile private var queuedWalkDx: Double = 0.0
    @Volatile private var queuedWalkDz: Double = 0.0
    @Volatile private var queuedInputForward: Float = 0f
    @Volatile private var queuedInputStrafe: Float = 0f
    @Volatile private var queuedJumpTicks: Int = 0
    @Volatile private var queuedJumpBaseY: Double = 0.0
    @Volatile private var queuedJumpVy: Double = 0.0
    @Volatile private var sentPlayerLoaded = false
    @Volatile private var commandNodes: Array<CommandNode> = emptyArray()
    @Volatile private var rootCommandIndex: Int = 0
    private val tabTxCounter = AtomicInteger(1)
    @Volatile private var lastTabTxId: Int = 0
    @Volatile private var lastTabQuery: String = ""
    @Volatile private var lastLocalTabMatches: List<String> = emptyList()
    @Volatile private var currentUsername: String = ""
    @Volatile private var lastAutoWelcomeMs: Long = 0L
    @Volatile private var lastActionBarText: String = ""
    private val srvHttp = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()
    private val srvJson = Json { ignoreUnknownKeys = true }

    private fun log(level: String, msg: String) {
        callbacks.onLog(LogEntry(level = level, message = msg))
    }

    /**
     * Resolves _minecraft._tcp.<host> SRV records over DNS-over-HTTPS (1.1.1.1 / 8.8.8.8)
     * so servers behind Cloudflare web proxies (like orio.gg, Hypixel, etc.) connect to their real Minecraft host/port.
     */
    private fun resolveMinecraftSrv(host: String, port: Int): Pair<String, Int> {
        if (port != 25565 || host.matches(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$")) || host.contains(":")) {
            return host to port
        }
        val srvName = "_minecraft._tcp.$host"
        val urls = listOf(
            "https://1.1.1.1/dns-query?name=$srvName&type=SRV",
            "https://8.8.8.8/resolve?name=$srvName&type=SRV"
        )
        for (url in urls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-json")
                    .get()
                    .build()
                srvHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) continue
                    val body = resp.body?.string().orEmpty()
                    val answers = srvJson.parseToJsonElement(body).jsonObject["Answer"]?.jsonArray ?: continue
                    for (elem in answers) {
                        val obj = elem.jsonObject
                        val type = obj["type"]?.jsonPrimitive?.intOrNull
                        val data = obj["data"]?.jsonPrimitive?.content?.trim() ?: continue
                        // SRV record type = 33, format: "<priority> <weight> <port> <target>."
                        if (type == 33) {
                            val parts = data.split(Regex("\\s+"))
                            if (parts.size >= 4) {
                                val targetPort = parts[2].toIntOrNull() ?: continue
                                val targetHost = parts[3].trimEnd('.')
                                if (targetHost.isNotBlank() && targetPort in 1..65535) {
                                    log("DNS", "SRV $srvName -> $targetHost:$targetPort")
                                    return targetHost to targetPort
                                }
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                log("WARN", "SRV lookup error (${e.javaClass.simpleName}): ${e.message}")
            }
        }
        log("DNS", "No SRV record for $host — using $host:$port directly")
        return host to port
    }

    fun updateAfkSettings(settings: AfkSettings) {
        afkSettings = settings
        bedrockEngine.updateAfkSettings(settings)
    }

    fun updateCommandLoops(loops: List<CommandLoop>) {
        commandLoops = loops
        bedrockEngine.updateCommandLoops(loops)
        if (session?.isConnected == true) {
            restartCommandLoopJobs()
        }
    }

    private fun restartCommandLoopJobs() {
        synchronized(loopJobs) {
            loopJobs.forEach { it.cancel() }
            loopJobs.clear()
            for (loop in commandLoops) {
                if (!loop.enabled || loop.command.isBlank()) continue
                val delayMs = loop.intervalSec.coerceAtLeast(1) * 1000L
                val job = scope.launch {
                    delay(delayMs)
                    while (isActive && session?.isConnected == true) {
                        sendChat(loop.command)
                        log("LOOP", "Ran '${loop.command}' (every ${loop.intervalSec}s)")
                        delay(delayMs)
                    }
                }
                loopJobs.add(job)
            }
        }
    }

    fun setRadarPaused(paused: Boolean) {
        radarPaused = paused
        bedrockEngine.setRadarPaused(paused)
        if (!paused && session?.isConnected == true) {
            callbacks.onEntities(entities.values.toList())
            emitMinimap()
        }
    }

    fun setMapSliceMode(slice: Boolean) {
        mapSliceMode = slice
        bedrockEngine.setMapSliceMode(slice)
        if (session?.isConnected == true) {
            emitMinimap()
        }
    }

    fun connect(server: ServerEntry, settings: AfkSettings, forceFreshAuth: Boolean = false) {
        disconnectInternal("Switching servers...", isManual = false)
        bedrockEngine.disconnect("Switching servers...")
        manualDisconnect = false
        lowHpTriggered = false
        currentServer = server
        afkSettings = settings
        entities.clear()
        tabPlayers.clear()
        chunkColumns.clear()
        javaAirStates.clear()
        javaAirStates.add(0)
        nearbySeenPlayers.clear()
        dimensionSpecs.clear()
        biomeBits = 6
        dimensionMinY = -64
        dimensionHeight = 384
        commandNodes = emptyArray()
        rootCommandIndex = 0
        lastLocalTabMatches = emptyList()
        lastActionBarText = ""
        openContainerId = -1
        openContainerSlots.clear()
        openContainerTitle = ""
        openContainerTitleSpans = emptyList()
        openContainerSlotCount = 0
        callbacks.onPlayers(emptyList())
        callbacks.onEntities(emptyList())
        callbacks.onMinimap(MinimapGrid())
        callbacks.onOpenContainer(null)
        callbacks.onServerForm(null)
        callbacks.onPendingTpa(null)
        callbacks.onTabSuggestions("", 0, 0, emptyList())
        inventory.clear()
        callbacks.onInventory(emptyMap())
        stats = PlayerStats()
        resetTickState()

        if (server.edition == ServerEdition.BEDROCK) {
            bedrockEngine.setMapSliceMode(mapSliceMode)
            bedrockEngine.setRadarPaused(radarPaused)
            bedrockEngine.updateCommandLoops(commandLoops)
            bedrockEngine.connect(server, settings, forceFreshAuth = forceFreshAuth)
            return
        }

        connectJob = scope.launch {
            try {
                callbacks.onStateChanged(ConnectionState.AUTHENTICATING, "Signing into Microsoft account...")
                val auth = authClient.authenticate(
                    accountLabel = server.accountLabel,
                    forceRefresh = forceFreshAuth,
                    onDeviceCode = { code ->
                        callbacks.onMsaCode(code)
                        callbacks.onStateChanged(
                            ConnectionState.AUTHENTICATING,
                            "Approve Microsoft code ${code.userCode}"
                        )
                    }
                )
                callbacks.onMsaCode(null)
                sentPlayerLoaded = false
                currentUsername = auth.username
                log("AUTH", "Authenticated as ${auth.username} (${auth.uuid})")

                val (resolvedHost, resolvedPort) = resolveMinecraftSrv(server.host, server.port)
                callbacks.onStateChanged(
                    ConnectionState.CONNECTING,
                    "Connecting to $resolvedHost:$resolvedPort...",
                    auth.username
                )
                log("NET", "Opening TCP session to $resolvedHost:$resolvedPort (protocol 1.21.11)")

                val profile = GameProfile(auth.uuid, auth.username)
                val protocol = MinecraftProtocol(profile, auth.accessToken)
                val tcp: ClientSession = ClientNetworkSessionFactory.factory()
                    .setAddress(resolvedHost, resolvedPort)
                    .setProtocol(protocol)
                    .create()
                tcp.setFlag(BuiltinFlags.ATTEMPT_SRV_RESOLVE, false)
                tcp.setFlag(BuiltinFlags.READ_TIMEOUT, 60)
                tcp.setFlag(BuiltinFlags.WRITE_TIMEOUT, 30)
                session = tcp

                tcp.addListener(object : SessionAdapter() {
                    override fun connected(event: ConnectedEvent) {
                        log("NET", "TCP connected — starting Minecraft login & configuration")
                    }

                    override fun packetReceived(session: Session, packet: Packet) {
                        handlePacket(session, packet, auth.username)
                    }

                    override fun disconnected(event: DisconnectedEvent) {
                        stopLoops()
                        val reasonText = componentToPlain(event.reason).ifBlank {
                            event.cause?.message ?: "Connection closed"
                        }
                        log("DISC", "Disconnected: $reasonText" + (event.cause?.let { " (${it.javaClass.simpleName})" } ?: ""))
                        callbacks.onChat(
                            ChatLine(
                                plain = "Disconnected: $reasonText",
                                isSystem = true,
                                isError = !manualDisconnect
                            )
                        )

                        if (manualDisconnect || lowHpTriggered) {
                            val msg = if (lowHpTriggered) "Low-HP safety disconnect" else "Disconnected"
                            callbacks.onStateChanged(ConnectionState.DISCONNECTED, msg)
                            return
                        }

                        if (afkSettings.autoReconnect) {
                            val delaySec = afkSettings.reconnectDelaySec.coerceIn(3, 120)
                            callbacks.onStateChanged(
                                ConnectionState.RECONNECTING,
                                "Reconnecting in ${delaySec}s ($reasonText)"
                            )
                            reconnectJob?.cancel()
                            reconnectJob = scope.launch {
                                delay(delaySec * 1000L)
                                val srv = currentServer
                                if (!manualDisconnect && !lowHpTriggered && srv != null) {
                                    connect(srv, afkSettings, forceFreshAuth = false)
                                }
                            }
                        } else {
                            callbacks.onStateChanged(ConnectionState.DISCONNECTED, reasonText)
                        }
                    }
                })

                tcp.connect(true)
            } catch (e: Throwable) {
                callbacks.onMsaCode(null)
                val msg = e.message ?: e.javaClass.simpleName
                callbacks.onChat(ChatLine(plain = "Error: $msg", isSystem = true, isError = true))
                callbacks.onStateChanged(ConnectionState.DISCONNECTED, msg)
            }
        }
    }

    fun disconnect(reason: String = "Disconnected by user") {
        manualDisconnect = true
        disconnectInternal(reason, isManual = true)
        bedrockEngine.disconnect(reason)
        callbacks.onMsaCode(null)
        callbacks.onStateChanged(ConnectionState.DISCONNECTED, reason)
    }

    private fun disconnectInternal(reason: String, isManual: Boolean) {
        if (isManual) manualDisconnect = true
        connectJob?.cancel()
        reconnectJob?.cancel()
        stopLoops()
        val old = session
        session = null
        try {
            old?.disconnect(reason)
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun startLoops() {
        stopLoops()
        radarJob = scope.launch {
            while (isActive) {
                delay(500L)
                if (!radarPaused && session?.isConnected == true) {
                    val entList = entities.values.toList()
                    callbacks.onEntities(entList)
                    logNearbyInteractions(entList)
                    emitMinimap()
                }
            }
        }
        antiAfkJob = scope.launch {
            while (isActive) {
                delay(45_000L)
                if (afkSettings.antiAfk && session?.isConnected == true && sentPlayerLoaded) {
                    antiAfkSign = -antiAfkSign
                    turn(antiAfkSign * 8f, 0f)
                    swingArm()
                    log("AFK", "Anti-AFK nudge sent")
                }
            }
        }
        restartCommandLoopJobs()
        tickJob = scope.launch {
            var nextTickAt = System.currentTimeMillis() + 50L
            while (isActive) {
                val now = System.currentTimeMillis()
                val sleepMs = nextTickAt - now
                if (sleepMs > 0L) {
                    delay(sleepMs)
                }
                val after = System.currentTimeMillis()
                nextTickAt = if (after - nextTickAt > 250L) after + 50L else nextTickAt + 50L
                val s = session
                if (s?.isConnected == true && sentPlayerLoaded) {
                    runJavaClientTick(s)
                }
            }
        }
    }

    private fun resetTickState() {
        synchronized(tickLock) {
            positionReminder = 0
            lastSentX = Double.NaN
            lastSentY = Double.NaN
            lastSentZ = Double.NaN
            lastSentYaw = Float.NaN
            lastSentPitch = Float.NaN
            lastSentOnGround = false
            pendingSwing = false
            pendingInputDirty = false
            inputActiveSent = false
            queuedWalkTicks = 0
            queuedWalkDx = 0.0
            queuedWalkDz = 0.0
            queuedInputForward = 0f
            queuedInputStrafe = 0f
            queuedJumpTicks = 0
            queuedJumpBaseY = 0.0
            queuedJumpVy = 0.0
        }
    }

    private fun isGroundBelow(x: Double, y: Double, z: Double): Boolean {
        val bx = floor(x).toInt()
        val by = floor(y - 0.05).toInt()
        val bz = floor(z).toInt()
        val col = chunkColumns[chunkKey(bx shr 4, bz shr 4)] ?: return false
        val state = getJavaBlockAt(col, bx and 15, by, bz and 15)
        return !isPassableJava(state)
    }

    private fun runJavaClientTick(s: Session) {
        var updatedStats: PlayerStats? = null
        try {
            synchronized(tickLock) {
                if (!s.isConnected || !sentPlayerLoaded) return
                var jumpOnGround: Boolean? = null

                if (queuedJumpTicks > 0) {
                    if (!inputActiveSent) {
                        s.send(
                            ServerboundPlayerInputPacket(
                                queuedInputForward > 0f,
                                queuedInputForward < 0f,
                                queuedInputStrafe < 0f,
                                queuedInputStrafe > 0f,
                                true,
                                sneaking,
                                false
                            )
                        )
                        inputActiveSent = true
                    }
                    var curY = stats.y + queuedJumpVy
                    queuedJumpVy = (queuedJumpVy - 0.08) * 0.98
                    queuedJumpTicks--
                    val landed = curY <= queuedJumpBaseY || queuedJumpTicks <= 0
                    if (landed) {
                        curY = queuedJumpBaseY
                        queuedJumpTicks = 0
                    }
                    jumpOnGround = landed
                    stats = stats.copy(y = curY)
                    updatedStats = stats
                    if (queuedJumpTicks == 0) {
                        queuedInputForward = 0f
                        queuedInputStrafe = 0f
                        s.send(ServerboundPlayerInputPacket(false, false, false, false, false, sneaking, false))
                        inputActiveSent = false
                    }
                } else if (queuedWalkTicks > 0) {
                    if (!inputActiveSent) {
                        s.send(
                            ServerboundPlayerInputPacket(
                                queuedInputForward > 0f,
                                queuedInputForward < 0f,
                                queuedInputStrafe < 0f,
                                queuedInputStrafe > 0f,
                                false,
                                sneaking,
                                false
                            )
                        )
                        inputActiveSent = true
                    }
                    stats = stats.copy(x = stats.x + queuedWalkDx, z = stats.z + queuedWalkDz)
                    updatedStats = stats
                    queuedWalkTicks--
                    if (queuedWalkTicks <= 0) {
                        queuedWalkTicks = 0
                        queuedInputForward = 0f
                        queuedInputStrafe = 0f
                        s.send(ServerboundPlayerInputPacket(false, false, false, false, false, sneaking, false))
                        inputActiveSent = false
                    }
                } else if (pendingInputDirty) {
                    pendingInputDirty = false
                    s.send(ServerboundPlayerInputPacket(false, false, false, false, false, sneaking, false))
                }

                // Exact Vanilla 1.21.11 LocalPlayer.sendPosition() protocol cadence:
                // Sends Pos at least every 20 ticks (prevents BadPacketsE noReminderTicks > 20),
                // avoids duplicate Rot packets (BadPacketsA), and ends every tick with ClientTickEnd.
                positionReminder++
                val cur = stats
                val posChanged = lastSentX.isNaN() ||
                    abs(cur.x - lastSentX) > 1e-4 ||
                    abs(cur.y - lastSentY) > 1e-4 ||
                    abs(cur.z - lastSentZ) > 1e-4
                val rotChanged = lastSentYaw.isNaN() ||
                    abs(cur.yaw - lastSentYaw) > 1e-4f ||
                    abs(cur.pitch - lastSentPitch) > 1e-4f
                val sendPos = posChanged || positionReminder >= 20
                val sendRot = rotChanged
                val onGroundNow = jumpOnGround ?: isGroundBelow(cur.x, cur.y, cur.z)
                val statusChanged = onGroundNow != lastSentOnGround

                if (sendPos && sendRot) {
                    s.send(ServerboundMovePlayerPosRotPacket(onGroundNow, false, cur.x, cur.y, cur.z, cur.yaw, cur.pitch))
                } else if (sendPos) {
                    s.send(ServerboundMovePlayerPosPacket(onGroundNow, false, cur.x, cur.y, cur.z))
                } else if (sendRot) {
                    s.send(ServerboundMovePlayerRotPacket(onGroundNow, false, cur.yaw, cur.pitch))
                } else if (statusChanged) {
                    s.send(ServerboundMovePlayerStatusOnlyPacket(onGroundNow, false))
                }

                if (sendPos) {
                    lastSentX = cur.x
                    lastSentY = cur.y
                    lastSentZ = cur.z
                    positionReminder = 0
                }
                if (sendRot) {
                    lastSentYaw = cur.yaw
                    lastSentPitch = cur.pitch
                }
                lastSentOnGround = onGroundNow

                if (pendingSwing) {
                    pendingSwing = false
                    s.send(ServerboundSwingPacket(Hand.MAIN_HAND))
                }

                s.send(ServerboundClientTickEndPacket.INSTANCE)
            }
        } catch (_: Throwable) {
        }
        updatedStats?.let { callbacks.onStats(it) }
    }

    private fun stopLoops() {
        moveJob?.cancel()
        antiAfkJob?.cancel()
        radarJob?.cancel()
        tickJob?.cancel()
        moveJob = null
        antiAfkJob = null
        radarJob = null
        tickJob = null
        synchronized(loopJobs) {
            loopJobs.forEach { it.cancel() }
            loopJobs.clear()
        }
    }

    private fun handlePacket(sess: Session, packet: Packet, username: String) {
        when (packet) {
            is ClientboundPingPacket -> {
                try {
                    sess.send(ServerboundPongPacket(packet.id))
                } catch (_: Throwable) {
                }
            }

            is ClientboundSelectKnownPacks -> {
                log("PKT", "Config: SelectKnownPacks (${packet.knownPacks.size}) -> sending vanilla brand + info + ack")
                try {
                    val brandBytes = byteArrayOf(7, 'v'.code.toByte(), 'a'.code.toByte(), 'n'.code.toByte(), 'i'.code.toByte(), 'l'.code.toByte(), 'l'.code.toByte(), 'a'.code.toByte())
                    sess.send(ServerboundCustomPayloadPacket(Key.key("minecraft", "brand"), brandBytes))
                    sess.send(
                        ServerboundClientInformationPacket(
                            "en_us",
                            6,
                            ChatVisibility.FULL,
                            true,
                            SkinPart.VALUES.toList(),
                            HandPreference.RIGHT_HAND,
                            false,
                            true,
                            ParticleStatus.MINIMAL
                        )
                    )
                    sess.send(ServerboundSelectKnownPacks(emptyList()))
                } catch (e: Throwable) {
                    log("WARN", "SelectKnownPacks reply failed: ${e.message}")
                }
            }

            is ClientboundResourcePackPushPacket -> {
                log("PKT", "Config: ResourcePackPush (required=${packet.isRequired}) -> accepting")
                try {
                    sess.send(ServerboundResourcePackPacket(packet.id, ResourcePackStatus.ACCEPTED))
                    sess.send(ServerboundResourcePackPacket(packet.id, ResourcePackStatus.DOWNLOADED))
                    sess.send(ServerboundResourcePackPacket(packet.id, ResourcePackStatus.SUCCESSFULLY_LOADED))
                } catch (e: Throwable) {
                    log("WARN", "ResourcePack reply failed: ${e.message}")
                }
            }

            is ClientboundCookieRequestPacket -> {
                log("PKT", "Config: CookieRequest (${packet.key}) -> sending empty response")
                try {
                    sess.send(ServerboundCookieResponsePacket(packet.key, null))
                } catch (e: Throwable) {
                    log("WARN", "CookieResponse failed: ${e.message}")
                }
            }

            is ClientboundRegistryDataPacket -> {
                val regName = packet.registry?.value().orEmpty()
                if (regName == "worldgen/biome" || regName.endsWith("/biome") || regName == "biome") {
                    val count = packet.entries.size.coerceAtLeast(1)
                    var bits = 0
                    var v = count - 1
                    while (v > 0) {
                        bits++
                        v = v ushr 1
                    }
                    biomeBits = bits.coerceIn(4, 10)
                    log("PKT", "Registry biome entries=$count -> biomeBits=$biomeBits")
                } else if (regName == "dimension_type") {
                    packet.entries.forEachIndexed { idx, entry ->
                        val data = entry.data
                        val minY = data?.getInt("min_y", -64) ?: -64
                        val h = data?.getInt("height", 384) ?: 384
                        dimensionSpecs[idx] = minY to h
                    }
                    log("PKT", "Registry dimension_type loaded (${dimensionSpecs.size} entries)")
                }
            }

            is ClientboundFinishConfigurationPacket -> {
                log("PKT", "Config finished -> entering PLAY state")
            }

            is ClientboundLoginPacket -> {
                currentUsername = username
                applySpawnDimension(packet.commonPlayerSpawnInfo)
                log("PKT", "ClientboundLoginPacket received (dimY=$dimensionMinY..${dimensionMinY + dimensionHeight - 1}) — sending client settings")
                try {
                    sess.send(
                        ServerboundClientInformationPacket(
                            "en_us",
                            6,
                            ChatVisibility.FULL,
                            true,
                            SkinPart.VALUES.toList(),
                            HandPreference.RIGHT_HAND,
                            false,
                            true,
                            ParticleStatus.MINIMAL
                        )
                    )
                } catch (e: Throwable) {
                    log("WARN", "ClientInformation send failed: ${e.message}")
                }
                callbacks.onStateChanged(ConnectionState.ONLINE, "Connected as $username", username)
                callbacks.onChat(ChatLine(plain = "Joined server as $username", isSystem = true))
                startLoops()
            }

            is ClientboundRespawnPacket -> {
                applySpawnDimension(packet.commonPlayerSpawnInfo)
                sentPlayerLoaded = false
                resetTickState()
                chunkColumns.clear()
                entities.clear()
                openContainerId = -1
                openContainerSlots.clear()
                callbacks.onMinimap(MinimapGrid())
                callbacks.onEntities(emptyList())
                callbacks.onOpenContainer(null)
                log("PKT", "Respawn/world switch (dimY=$dimensionMinY..${dimensionMinY + dimensionHeight - 1})")
            }

            is ClientboundCommandsPacket -> {
                commandNodes = packet.nodes ?: emptyArray()
                rootCommandIndex = packet.firstNodeIndex
                log("PKT", "Loaded command tree (${commandNodes.size} nodes) for TAB autocomplete")
            }

            is ClientboundCommandSuggestionsPacket -> {
                if (packet.transactionId == lastTabTxId) {
                    val serverMatches = packet.matches?.filterNotNull().orEmpty()
                    val merged = LinkedHashSet<String>()
                    serverMatches.forEach { merged.add(it) }
                    lastLocalTabMatches.forEach { candidate ->
                        if (merged.none { it.equals(candidate, ignoreCase = true) }) {
                            merged.add(candidate)
                        }
                    }
                    callbacks.onTabSuggestions(
                        lastTabQuery,
                        packet.start,
                        packet.length,
                        merged.take(24)
                    )
                }
            }

            is ClientboundChunkBatchFinishedPacket -> {
                try {
                    sess.send(ServerboundChunkBatchReceivedPacket(4.0f))
                    if (!radarPaused) emitMinimap()
                } catch (_: Throwable) {
                }
            }

            is ClientboundLevelChunkWithLightPacket -> {
                decodeChunkColumn(packet.x, packet.z, packet.chunkData)
            }

            is ClientboundBlockUpdatePacket -> {
                val entry = packet.entry
                val p = entry.position
                setBlockInColumns(p.x, p.y, p.z, entry.block)
            }

            is ClientboundSectionBlocksUpdatePacket -> {
                for (entry in packet.entries) {
                    val p = entry.position
                    setBlockInColumns(p.x, p.y, p.z, entry.block)
                }
            }

            is ClientboundSetHealthPacket -> {
                val prevHp = stats.health
                val newHp = packet.health.coerceAtLeast(0f)
                val newFood = packet.food.coerceIn(0, 20)
                stats = stats.copy(
                    health = newHp,
                    food = newFood,
                    saturation = packet.saturation
                )
                callbacks.onStats(stats)
                if (newHp < prevHp - 0.1f && sentPlayerLoaded) {
                    val dmg = prevHp - newHp
                    val attacker = entities.values
                        .filter { distSq(it.x, it.z, stats.x, stats.z) <= 36.0 }
                        .minByOrNull { distSq(it.x, it.z, stats.x, stats.z) }
                    val by = attacker?.let { " (nearest: ${it.name})" } ?: ""
                    log("INTERACT", "Took ${String.format("%.1f", dmg)} HP damage -> ${String.format("%.1f", newHp)} HP$by")
                }
                checkLowHp()
                maybeAutoEat()
            }

            is ClientboundPlayerPositionPacket -> {
                val rel = packet.relatives.orEmpty()
                val pos = packet.position
                val newX = if (PositionElement.X in rel) stats.x + pos.x else pos.x
                val newY = if (PositionElement.Y in rel) stats.y + pos.y else pos.y
                val newZ = if (PositionElement.Z in rel) stats.z + pos.z else pos.z
                val newYaw = if (PositionElement.Y_ROT in rel) stats.yaw + packet.yRot else packet.yRot
                val newPitch = (if (PositionElement.X_ROT in rel) stats.pitch + packet.xRot else packet.xRot).coerceIn(-90f, 90f)
                stats = stats.copy(
                    x = newX,
                    y = newY,
                    z = newZ,
                    yaw = newYaw,
                    pitch = newPitch
                )
                callbacks.onStats(stats)
                try {
                    synchronized(tickLock) {
                        sess.send(ServerboundAcceptTeleportationPacket(packet.id))
                        // Vanilla Minecraft ALWAYS sends onGround=false on teleport confirmation
                        sess.send(ServerboundMovePlayerPosRotPacket(false, false, newX, newY, newZ, newYaw, newPitch))
                        lastSentX = newX
                        lastSentY = newY
                        lastSentZ = newZ
                        lastSentYaw = newYaw
                        lastSentPitch = newPitch
                        lastSentOnGround = false
                        positionReminder = 0
                        queuedWalkTicks = 0
                        queuedJumpTicks = 0
                        inputActiveSent = false
                        if (!sentPlayerLoaded) {
                            sentPlayerLoaded = true
                            sess.send(ServerboundPlayerLoadedPacket.INSTANCE)
                            log("PKT", "Spawn confirmed at (${newX.toInt()}, ${newY.toInt()}, ${newZ.toInt()}) — sent PlayerLoaded")
                        }
                    }
                } catch (e: Throwable) {
                    log("WARN", "Position ack failed: ${e.message}")
                }
            }

            is ClientboundSystemChatPacket -> {
                val (rawPlain, rawSpans) = componentToRich(packet.content)
                val text = rawPlain.trim()
                if (packet.isOverlay) {
                    if (text.isNotEmpty() && text != lastActionBarText) {
                        lastActionBarText = text
                        val actionSpans = listOf(ChatSpan("[Action] ", colorRgb = 0xEB5B34, bold = true)) + rawSpans
                        emitIncomingChat("[Action] $text", MinecraftChatFormatter.mergeSpans(actionSpans))
                    }
                } else if (text.isNotEmpty()) {
                    emitIncomingChat(text, rawSpans)
                }
            }

            is ClientboundSetActionBarTextPacket -> {
                val (rawPlain, rawSpans) = componentToRich(packet.text)
                val text = rawPlain.trim()
                if (text.isNotEmpty() && text != lastActionBarText) {
                    lastActionBarText = text
                    val actionSpans = listOf(ChatSpan("[Action] ", colorRgb = 0xEB5B34, bold = true)) + rawSpans
                    emitIncomingChat("[Action] $text", MinecraftChatFormatter.mergeSpans(actionSpans))
                }
            }

            is ClientboundDisguisedChatPacket -> {
                val (senderPlain, senderSpans) = componentToRich(packet.name)
                val (msgPlain, msgSpans) = componentToRich(packet.message)
                val sender = senderPlain.trim()
                val msg = msgPlain.trim()
                if (msg.isNotEmpty()) {
                    if (sender.isNotEmpty()) {
                        val combined = MinecraftChatFormatter.mergeSpans(
                            listOf(ChatSpan("<")) + senderSpans + listOf(ChatSpan("> ")) + msgSpans
                        )
                        emitIncomingChat("<$sender> $msg", combined)
                    } else {
                        emitIncomingChat(msg, msgSpans)
                    }
                }
            }

            is ClientboundOpenScreenPacket -> {
                val (titlePlain, titleSpans) = componentToRich(packet.title)
                val title = titlePlain.trim().ifBlank { "Menu" }
                val slotCount = containerSlotCount(packet.type)
                openContainerId = packet.containerId
                openContainerTitle = title
                openContainerTitleSpans = titleSpans
                openContainerSlotCount = slotCount
                openContainerSlots.clear()
                emitOpenContainer()
                log("PKT", "Server opened screen #${packet.containerId} ($slotCount slots): $title")
                val menuSpans = MinecraftChatFormatter.mergeSpans(
                    listOf(ChatSpan("[Menu] ", colorRgb = 0x7AB8F5, bold = true)) + titleSpans.ifEmpty { listOf(ChatSpan(title)) }
                )
                callbacks.onChat(ChatLine(plain = "[Menu] $title", spans = menuSpans, isSystem = true))
            }

            is ClientboundContainerClosePacket -> {
                if (packet.containerId == openContainerId || openContainerId != -1) {
                    openContainerId = -1
                    openContainerSlots.clear()
                    callbacks.onOpenContainer(null)
                    log("PKT", "Server closed screen #${packet.containerId}")
                }
            }

            is ClientboundPlayerChatPacket -> {
                val unsigned = packet.unsignedContent
                if (unsigned != null) {
                    val (plain, spans) = componentToRich(unsigned)
                    val clean = plain.trim()
                    if (clean.isNotEmpty()) {
                        emitIncomingChat(clean, spans)
                        return
                    }
                }
                val raw = packet.content.orEmpty()
                val spans = MinecraftChatFormatter.parseLegacy(raw, bedrockPalette = false)
                val clean = MinecraftChatFormatter.stripCodes(raw).trim()
                if (clean.isNotEmpty()) emitIncomingChat(clean, spans)
            }

            is ClientboundPlayerInfoUpdatePacket -> {
                val actions = packet.actions
                for (entry in packet.entries) {
                    val id = entry.profileId ?: continue
                    val existing = tabPlayers[id]
                    var name = existing?.name ?: entry.profile?.name ?: id.toString().take(8)
                    var displayName = existing?.displayName
                    var pingMs = existing?.pingMs ?: 0
                    var listed = existing?.listed ?: true

                    if (actions.contains(PlayerListEntryAction.ADD_PLAYER)) {
                        entry.profile?.name?.takeIf { it.isNotBlank() }?.let { name = it }
                        listed = entry.isListed
                        pingMs = entry.latency
                        entry.displayName?.let {
                            val plain = componentToPlain(it).trim()
                            if (plain.isNotEmpty()) displayName = plain
                        }
                    }
                    if (actions.contains(PlayerListEntryAction.UPDATE_LISTED)) {
                        listed = entry.isListed
                    }
                    if (actions.contains(PlayerListEntryAction.UPDATE_LATENCY)) {
                        pingMs = entry.latency
                    }
                    if (actions.contains(PlayerListEntryAction.UPDATE_DISPLAY_NAME)) {
                        displayName = entry.displayName?.let { componentToPlain(it).trim().ifBlank { null } }
                    }

                    tabPlayers[id] = OnlinePlayer(
                        uuid = id.toString(),
                        name = name,
                        displayName = displayName,
                        pingMs = pingMs,
                        listed = listed
                    )
                }
                emitPlayers()
            }

            is ClientboundPlayerInfoRemovePacket -> {
                for (id in packet.profileIds) {
                    tabPlayers.remove(id)
                }
                emitPlayers()
            }

            is ClientboundAddEntityPacket -> {
                val type = packet.type
                if (type == EntityType.ITEM || type == EntityType.EXPERIENCE_ORB || type == EntityType.ARROW) return
                val isPlayer = type == EntityType.PLAYER
                val resolvedName = if (isPlayer) {
                    tabPlayers[packet.uuid]?.name?.takeIf { it.isNotBlank() } ?: "Player"
                } else {
                    type.name.lowercase().replace('_', ' ')
                }
                entities[packet.entityId] = RadarEntity(
                    id = packet.entityId,
                    name = resolvedName,
                    isPlayer = isPlayer,
                    hostile = !isPlayer && isLikelyHostile(resolvedName),
                    x = packet.x,
                    y = packet.y,
                    z = packet.z
                )
            }

            is ClientboundMoveEntityPosPacket -> {
                entities[packet.entityId]?.let { cur ->
                    entities[packet.entityId] = cur.copy(
                        x = cur.x + packet.moveX,
                        y = cur.y + packet.moveY,
                        z = cur.z + packet.moveZ
                    )
                }
            }

            is ClientboundMoveEntityPosRotPacket -> {
                entities[packet.entityId]?.let { cur ->
                    entities[packet.entityId] = cur.copy(
                        x = cur.x + packet.moveX,
                        y = cur.y + packet.moveY,
                        z = cur.z + packet.moveZ
                    )
                }
            }

            is ClientboundTeleportEntityPacket -> {
                entities[packet.id]?.let { cur ->
                    val p = packet.position
                    entities[packet.id] = cur.copy(x = p.x, y = p.y, z = p.z)
                }
            }

            is ClientboundRemoveEntitiesPacket -> {
                for (id in packet.entityIds) {
                    entities.remove(id)
                }
            }

            is ClientboundContainerSetContentPacket -> {
                val items = packet.items ?: emptyArray()
                if (packet.containerId == 0) {
                    inventoryStateId = packet.stateId
                    inventory.clear()
                    items.forEachIndexed { idx, stack ->
                        if (stack != null && stack.amount > 0) {
                            inventory[idx] = extractInventorySlot(idx, stack)
                        }
                    }
                    callbacks.onInventory(inventory.toMap())
                } else if (packet.containerId == openContainerId && openContainerId > 0) {
                    openContainerStateId = packet.stateId
                    openContainerSlots.clear()
                    val playerInvBase = openContainerSlotCount
                    var invUpdated = false
                    items.forEachIndexed { idx, stack ->
                        if (idx < playerInvBase) {
                            if (stack != null && stack.amount > 0) {
                                openContainerSlots[idx] = extractInventorySlot(idx, stack)
                            }
                        } else {
                            val playerIdx = 9 + (idx - playerInvBase)
                            if (playerIdx in 9..44) {
                                invUpdated = true
                                if (stack == null || stack.amount <= 0) {
                                    inventory.remove(playerIdx)
                                } else {
                                    inventory[playerIdx] = extractInventorySlot(playerIdx, stack)
                                }
                            }
                        }
                    }
                    emitOpenContainer()
                    if (invUpdated) callbacks.onInventory(inventory.toMap())
                }
            }

            is ClientboundContainerSetSlotPacket -> {
                val stack = packet.item
                if (packet.containerId == 0) {
                    inventoryStateId = packet.stateId
                    if (stack == null || stack.amount <= 0) {
                        inventory.remove(packet.slot)
                    } else {
                        inventory[packet.slot] = extractInventorySlot(packet.slot, stack)
                    }
                    callbacks.onInventory(inventory.toMap())
                } else if (packet.containerId == openContainerId && openContainerId > 0) {
                    openContainerStateId = packet.stateId
                    if (packet.slot in 0 until openContainerSlotCount) {
                        if (stack == null || stack.amount <= 0) {
                            openContainerSlots.remove(packet.slot)
                        } else {
                            openContainerSlots[packet.slot] = extractInventorySlot(packet.slot, stack)
                        }
                        emitOpenContainer()
                    } else {
                        val playerIdx = 9 + (packet.slot - openContainerSlotCount)
                        if (playerIdx in 9..44) {
                            if (stack == null || stack.amount <= 0) {
                                inventory.remove(playerIdx)
                            } else {
                                inventory[playerIdx] = extractInventorySlot(playerIdx, stack)
                            }
                            callbacks.onInventory(inventory.toMap())
                        }
                    }
                }
            }
        }
    }

    private fun emitPlayers() {
        val list = tabPlayers.values
            .filter { it.listed }
            .sortedBy { (it.displayName ?: it.name).lowercase() }
        callbacks.onPlayers(list)
    }

    private fun emitIncomingChat(plain: String, spans: List<ChatSpan> = emptyList()) {
        val hit = if (afkSettings.keywordAlert) {
            val lower = plain.lowercase()
            afkSettings.keywords.firstOrNull { kw ->
                kw.isNotBlank() && lower.contains(kw.trim().lowercase())
            }
        } else null

        callbacks.onChat(ChatLine(plain = plain, spans = spans, keywordHit = hit))
        if (hit != null) {
            callbacks.onAlert("Keyword Alert: $hit", plain.take(120))
        }

        val lowerAll = plain.lowercase()
        if (lowerAll.contains("whispers") || lowerAll.contains("whisper to you") || lowerAll.contains("-> you]")) {
            log("INTERACT", "Whisper: ${plain.take(120)}")
        }
        TPA_REQUEST_REGEX.find(plain)?.let { m ->
            val requester = m.groupValues[1].trim()
            if (requester.isNotEmpty()) {
                log("INTERACT", "TPA request from $requester")
                callbacks.onPendingTpa(PendingTpaPrompt(requester = requester, rawText = plain.take(140)))
            }
        }

        if (BuildConfig.OWNER_EDITION && afkSettings.autoWelcome) {
            val lower = plain.lowercase()
            val mentionsSelf = currentUsername.isNotBlank() && plain.contains(currentUsername, ignoreCase = true)
            if (!lower.contains("/welcome") && !mentionsSelf && AUTO_WELCOME_REGEX.containsMatchIn(plain)) {
                val now = System.currentTimeMillis()
                if (now - lastAutoWelcomeMs >= 6_000L) {
                    lastAutoWelcomeMs = now
                    scope.launch {
                        delay(550L)
                        if (session?.isConnected == true) {
                            sendChat("/welcome")
                            log("AUTO", "Auto-Welcome triggered -> /welcome")
                        }
                    }
                }
            }
        }
    }

    fun requestTabComplete(input: String) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.requestTabComplete(input)
            return
        }
        val query = input
        val onlineNames = tabPlayers.values.map { it.name }.filter { it.isNotBlank() }.distinct()
        val nodes = commandNodes
        val localResult = if (query.startsWith("/")) {
            computeLocalCommandSuggestions(query, nodes, rootCommandIndex, onlineNames)
        } else {
            val lastSpace = query.lastIndexOf(' ')
            val start = lastSpace + 1
            val prefix = query.substring(start)
            val matches = onlineNames
                .filter { prefix.isEmpty() || it.startsWith(prefix, ignoreCase = true) }
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .take(24)
            Triple(start, prefix.length, matches)
        }

        lastTabQuery = query
        lastLocalTabMatches = localResult.third
        callbacks.onTabSuggestions(query, localResult.first, localResult.second, localResult.third)

        val sess = session
        if (query.startsWith("/") && sess?.isConnected == true) {
            val txId = tabTxCounter.getAndIncrement()
            lastTabTxId = txId
            scope.launch {
                try {
                    sess.send(ServerboundCommandSuggestionPacket(txId, query))
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun computeLocalCommandSuggestions(
        query: String,
        nodes: Array<CommandNode>,
        rootIdx: Int,
        onlineNames: List<String>
    ): Triple<Int, Int, List<String>> {
        val afterSlash = query.removePrefix("/")
        val parts = afterSlash.split(' ')
        val completedTokens = if (parts.size > 1) parts.dropLast(1) else emptyList()
        val prefix = parts.lastOrNull().orEmpty()
        val start = query.length - prefix.length
        val length = prefix.length

        if (nodes.isEmpty() || rootIdx !in nodes.indices) {
            val fallback = onlineNames
                .filter { completedTokens.isNotEmpty() && (prefix.isEmpty() || it.startsWith(prefix, ignoreCase = true)) }
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .take(24)
            return Triple(start, length, fallback)
        }

        var frontier = setOf(resolveNodeIndex(nodes, rootIdx))
        for (tok in completedTokens) {
            if (tok.isEmpty()) continue
            val next = mutableSetOf<Int>()
            for (idx in frontier) {
                val node = nodes.getOrNull(idx) ?: continue
                var matchedLiteral = false
                for (childIdx in node.childIndices ?: IntArray(0)) {
                    val child = nodes.getOrNull(childIdx) ?: continue
                    if (child.type == CommandType.LITERAL && tok.equals(child.name, ignoreCase = true)) {
                        next.add(resolveNodeIndex(nodes, childIdx))
                        matchedLiteral = true
                    }
                }
                if (!matchedLiteral) {
                    for (childIdx in node.childIndices ?: IntArray(0)) {
                        val child = nodes.getOrNull(childIdx) ?: continue
                        if (child.type == CommandType.ARGUMENT) {
                            next.add(resolveNodeIndex(nodes, childIdx))
                        }
                    }
                }
            }
            frontier = next
            if (frontier.isEmpty()) break
        }

        val literals = LinkedHashSet<String>()
        var wantsPlayers = false
        for (idx in frontier) {
            val node = nodes.getOrNull(idx) ?: continue
            for (childIdx in node.childIndices ?: IntArray(0)) {
                val child = nodes.getOrNull(childIdx) ?: continue
                when (child.type) {
                    CommandType.LITERAL -> {
                        val nm = child.name ?: continue
                        if (prefix.isEmpty() || nm.startsWith(prefix, ignoreCase = true)) {
                            literals.add(nm)
                        }
                    }
                    CommandType.ARGUMENT -> {
                        val parser = child.parser
                        if (parser == CommandParser.ENTITY || parser == CommandParser.GAME_PROFILE || parser == CommandParser.SCORE_HOLDER || parser == CommandParser.STRING) {
                            wantsPlayers = true
                        }
                    }
                    else -> {}
                }
            }
        }

        val combined = LinkedHashSet<String>()
        literals.sortedWith(String.CASE_INSENSITIVE_ORDER).forEach { combined.add(it) }
        if (completedTokens.isNotEmpty() && (wantsPlayers || literals.isEmpty())) {
            onlineNames
                .filter { prefix.isEmpty() || it.startsWith(prefix, ignoreCase = true) }
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .forEach { combined.add(it) }
        }
        return Triple(start, length, combined.take(24))
    }

    private fun resolveNodeIndex(nodes: Array<CommandNode>, idx: Int): Int {
        var cur = idx
        repeat(6) {
            val node = nodes.getOrNull(cur) ?: return cur
            val redir = node.redirectIndex
            if (redir != null && redir.isPresent && redir.asInt in nodes.indices) {
                cur = redir.asInt
            } else {
                return cur
            }
        }
        return cur
    }

    companion object {
        private val AUTO_WELCOME_REGEX = Regex("\\bwelcome\\b", RegexOption.IGNORE_CASE)
        private val TPA_REQUEST_REGEX = Regex(
            "([A-Za-z0-9_]{3,16})\\s+(?:has requested to teleport to you|wants to teleport to you|sent you a teleport request)",
            RegexOption.IGNORE_CASE
        )
    }

    private fun distSq(ax: Double, az: Double, bx: Double, bz: Double): Double {
        val dx = ax - bx
        val dz = az - bz
        return dx * dx + dz * dz
    }

    private fun logNearbyInteractions(entList: List<RadarEntity>) {
        val now = System.currentTimeMillis()
        for (ent in entList) {
            if (!ent.isPlayer) continue
            if (distSq(ent.x, ent.z, stats.x, stats.z) <= 36.0) {
                val last = nearbySeenPlayers[ent.id] ?: 0L
                if (now - last >= 60_000L) {
                    nearbySeenPlayers[ent.id] = now
                    val d = kotlin.math.sqrt(distSq(ent.x, ent.z, stats.x, stats.z))
                    log("INTERACT", "${ent.name} is nearby (${String.format("%.1f", d)}m)")
                }
            }
        }
        if (nearbySeenPlayers.size > 120) {
            nearbySeenPlayers.entries.removeIf { now - it.value > 180_000L }
        }
    }

    private fun maybeAutoEat() {
        if (!afkSettings.autoEat || stats.food > 14 || stats.health <= 0f) return
        val now = System.currentTimeMillis()
        if (now - lastAutoEatMs < 6_000L) return
        val foodSlot = (36..44).firstOrNull { slotIdx ->
            val item = inventory[slotIdx]
            item != null && MinecraftCatalog.isEdibleFood(item.name)
        } ?: return
        lastAutoEatMs = now
        val hotbarIdx = foodSlot - 36
        log("AUTO", "Auto-Eat: ${inventory[foodSlot]?.name} (food=${stats.food}/20)")
        selectHotbar(hotbarIdx)
        useItem()
    }

    private fun checkLowHp() {
        if (!afkSettings.lowHpDisconnect || lowHpTriggered) return
        if (stats.health > 0f && stats.health <= afkSettings.lowHpThreshold) {
            lowHpTriggered = true
            val hpStr = String.format("%.1f", stats.health)
            callbacks.onAlert(
                "Low-HP Auto-Disconnect",
                "Health dropped to $hpStr HP (limit ${afkSettings.lowHpThreshold}). Disconnected safely!"
            )
            disconnectInternal("Low HP safety disconnect", isManual = false)
            callbacks.onStateChanged(ConnectionState.DISCONNECTED, "Low-HP safety disconnect ($hpStr HP)")
        }
    }

    private fun commandHasSignedArgument(rawCmd: String): Boolean {
        val nodes = commandNodes
        if (nodes.isEmpty() || rootCommandIndex !in nodes.indices) return false
        val tokens = rawCmd.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        var frontier = setOf(resolveNodeIndex(nodes, rootCommandIndex))
        for (tok in tokens) {
            val next = mutableSetOf<Int>()
            for (idx in frontier) {
                val node = nodes.getOrNull(idx) ?: continue
                var matchedLiteral = false
                for (childIdx in node.childIndices ?: IntArray(0)) {
                    val child = nodes.getOrNull(childIdx) ?: continue
                    if (child.type == CommandType.LITERAL && tok.equals(child.name, ignoreCase = true)) {
                        next.add(resolveNodeIndex(nodes, childIdx))
                        matchedLiteral = true
                    }
                }
                if (!matchedLiteral) {
                    for (childIdx in node.childIndices ?: IntArray(0)) {
                        val child = nodes.getOrNull(childIdx) ?: continue
                        if (child.type == CommandType.ARGUMENT) {
                            if (child.parser == CommandParser.MESSAGE) return true
                            next.add(resolveNodeIndex(nodes, childIdx))
                        }
                    }
                }
            }
            frontier = next
            if (frontier.isEmpty()) break
        }
        return false
    }

    fun sendChat(message: String) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.sendChat(message)
            return
        }
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        val sess = session
        if (sess == null || !sess.isConnected) {
            callbacks.onChat(ChatLine(plain = "Not connected — message/command not sent.", isSystem = true, isError = true))
            return
        }
        scope.launch {
            try {
                if (trimmed.startsWith("/")) {
                    val rawCmd = trimmed.removePrefix("/").trim()
                    if (rawCmd.isEmpty()) return@launch
                    val useSigned = commandHasSignedArgument(rawCmd)
                    if (useSigned) {
                        sess.send(
                            ServerboundChatCommandSignedPacket(
                                rawCmd,
                                Instant.now().toEpochMilli(),
                                0L,
                                emptyList(),
                                0,
                                BitSet(),
                                0.toByte()
                            )
                        )
                    } else {
                        sess.send(ServerboundChatCommandPacket(rawCmd))
                    }
                    log("CMD", "Sent /$rawCmd" + if (useSigned) " (signed)" else "")
                    callbacks.onChat(ChatLine(plain = "> /$rawCmd", isSystem = true))
                } else {
                    sess.send(
                        ServerboundChatPacket(
                            trimmed,
                            Instant.now().toEpochMilli(),
                            0L,
                            null,
                            0,
                            BitSet(),
                            0
                        )
                    )
                }
            } catch (e: Exception) {
                callbacks.onChat(ChatLine(plain = "Send failed: ${e.message}", isSystem = true, isError = true))
            }
        }
    }

    fun moveStep(forward: Float, strafe: Float, jump: Boolean = false) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.moveStep(forward, strafe, jump)
            return
        }
        val sess = session ?: return
        if (!sess.isConnected || !sentPlayerLoaded) return
        synchronized(tickLock) {
            if (jump) {
                queuedWalkTicks = 0
                queuedJumpBaseY = stats.y
                queuedJumpVy = 0.42
                queuedJumpTicks = 10
                queuedInputForward = forward
                queuedInputStrafe = strafe
                inputActiveSent = false
            } else if (forward != 0f || strafe != 0f) {
                val step = if (sneaking) 0.065 else 0.215
                val rad = Math.toRadians(stats.yaw.toDouble())
                queuedWalkDx = (-sin(rad) * forward - cos(rad) * strafe) * step
                queuedWalkDz = (cos(rad) * forward - sin(rad) * strafe) * step
                queuedInputForward = forward
                queuedInputStrafe = strafe
                queuedWalkTicks = 5
                inputActiveSent = false
            }
        }
    }

    fun turn(deltaYaw: Float, deltaPitch: Float) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.turn(deltaYaw, deltaPitch)
            return
        }
        synchronized(tickLock) {
            val nextYaw = ((stats.yaw + deltaYaw + 180f) % 360f + 360f) % 360f - 180f
            val nextPitch = (stats.pitch + deltaPitch).coerceIn(-89f, 89f)
            stats = stats.copy(yaw = nextYaw, pitch = nextPitch)
        }
        callbacks.onStats(stats)
    }

    fun setSneaking(enabled: Boolean) {
        sneaking = enabled
        bedrockEngine.setSneaking(enabled)
        synchronized(tickLock) {
            pendingInputDirty = true
        }
    }

    fun swingArm() {
        if (bedrockEngine.isConnected) {
            bedrockEngine.swingArm()
            return
        }
        synchronized(tickLock) {
            pendingSwing = true
        }
    }

    fun selectHotbar(slot: Int) {
        val clamped = slot.coerceIn(0, 8)
        if (bedrockEngine.isConnected) {
            bedrockEngine.selectHotbar(clamped)
            return
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                sess.send(ServerboundSetCarriedItemPacket(clamped))
            } catch (_: Exception) {
            }
        }
    }

    fun clickContainerSlot(containerId: Int, slot: Int, rightClick: Boolean = false, shiftClick: Boolean = false) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.clickContainerSlot(containerId, slot, rightClick, shiftClick)
            return
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        val stateId = if (containerId == 0) inventoryStateId else openContainerStateId
        val actionType = if (shiftClick) ContainerActionType.SHIFT_CLICK_ITEM else ContainerActionType.CLICK_ITEM
        val param = when {
            shiftClick && rightClick -> ShiftClickItemAction.RIGHT_CLICK
            shiftClick -> ShiftClickItemAction.LEFT_CLICK
            rightClick -> ClickItemAction.RIGHT_CLICK
            else -> ClickItemAction.LEFT_CLICK
        }
        scope.launch {
            try {
                sess.send(
                    ServerboundContainerClickPacket(
                        containerId,
                        stateId,
                        slot,
                        actionType,
                        param,
                        null,
                        emptyMap()
                    )
                )
                log("INV", "Clicked slot $slot in container #$containerId (shift=$shiftClick, right=$rightClick)")
            } catch (e: Throwable) {
                log("WARN", "Container click failed: ${e.message}")
            }
        }
    }

    fun swapInventorySlots(slotA: Int, slotB: Int) {
        if (slotA == slotB) return
        if (bedrockEngine.isConnected) {
            bedrockEngine.swapInventorySlots(slotA, slotB)
            return
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                val sid = inventoryStateId
                sess.send(ServerboundContainerClickPacket(0, sid, slotA, ContainerActionType.CLICK_ITEM, ClickItemAction.LEFT_CLICK, null, emptyMap()))
                delay(70L)
                sess.send(ServerboundContainerClickPacket(0, inventoryStateId, slotB, ContainerActionType.CLICK_ITEM, ClickItemAction.LEFT_CLICK, null, emptyMap()))
                delay(70L)
                sess.send(ServerboundContainerClickPacket(0, inventoryStateId, slotA, ContainerActionType.CLICK_ITEM, ClickItemAction.LEFT_CLICK, null, emptyMap()))
                log("INV", "Swapped slots $slotA <-> $slotB")
            } catch (e: Throwable) {
                log("WARN", "Swap slots failed: ${e.message}")
            }
        }
    }

    fun dropContainerSlot(containerId: Int, slot: Int, fullStack: Boolean = false) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.dropContainerSlot(containerId, slot, fullStack)
            return
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        val stateId = if (containerId == 0) inventoryStateId else openContainerStateId
        val param = if (fullStack) DropItemAction.DROP_SELECTED_STACK else DropItemAction.DROP_FROM_SELECTED
        scope.launch {
            try {
                sess.send(
                    ServerboundContainerClickPacket(
                        containerId,
                        stateId,
                        slot,
                        ContainerActionType.DROP_ITEM,
                        param,
                        null,
                        emptyMap()
                    )
                )
                log("INV", "Dropped slot $slot in container #$containerId (stack=$fullStack)")
            } catch (e: Throwable) {
                log("WARN", "Container drop failed: ${e.message}")
            }
        }
    }

    fun closeContainer(containerId: Int) {
        if (openContainerId == containerId || containerId > 0) {
            openContainerId = -1
            openContainerSlots.clear()
            callbacks.onOpenContainer(null)
        }
        if (bedrockEngine.isConnected) {
            bedrockEngine.closeContainer(containerId)
            return
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                sess.send(ServerboundContainerClosePacket(containerId))
                log("INV", "Closed container #$containerId")
            } catch (_: Throwable) {
            }
        }
    }

    fun submitServerForm(formId: Int, responseJson: String?) {
        bedrockEngine.submitServerForm(formId, responseJson)
    }

    fun useItem() {
        if (bedrockEngine.isConnected) {
            bedrockEngine.useItem()
            return
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                sess.send(ServerboundUseItemPacket(Hand.MAIN_HAND, actionSeq++, stats.yaw, stats.pitch))
            } catch (_: Exception) {
            }
        }
    }

    fun dropItem(fullStack: Boolean = false) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.dropHeldItem(fullStack)
            return
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                val act = if (fullStack) PlayerAction.DROP_ITEM_STACK else PlayerAction.DROP_ITEM
                sess.send(ServerboundPlayerActionPacket(act, Vector3i.ZERO, Direction.DOWN, 0))
            } catch (_: Exception) {
            }
        }
    }

    fun swapHands() {
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                sess.send(ServerboundPlayerActionPacket(PlayerAction.SWAP_HANDS, Vector3i.ZERO, Direction.DOWN, 0))
            } catch (_: Exception) {
            }
        }
    }

    fun respawn() {
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                sess.send(ServerboundClientCommandPacket(ClientCommand.RESPAWN))
            } catch (_: Exception) {
            }
        }
    }

    private fun containerSlotCount(type: ContainerType?): Int = when (type) {
        ContainerType.GENERIC_9X1 -> 9
        ContainerType.GENERIC_9X2 -> 18
        ContainerType.GENERIC_9X3, ContainerType.SHULKER_BOX -> 27
        ContainerType.GENERIC_9X4 -> 36
        ContainerType.GENERIC_9X5 -> 45
        ContainerType.GENERIC_9X6 -> 54
        ContainerType.GENERIC_3X3, ContainerType.CRAFTER_3x3 -> 9
        ContainerType.HOPPER, ContainerType.BREWING_STAND -> 5
        ContainerType.CRAFTING -> 10
        ContainerType.FURNACE, ContainerType.BLAST_FURNACE, ContainerType.SMOKER,
        ContainerType.ANVIL, ContainerType.GRINDSTONE, ContainerType.LOOM,
        ContainerType.CARTOGRAPHY, ContainerType.SMITHING -> 3
        ContainerType.ENCHANTMENT, ContainerType.STONECUTTER -> 2
        ContainerType.BEACON -> 1
        else -> 27
    }

    private fun emitOpenContainer() {
        if (openContainerId <= 0) {
            callbacks.onOpenContainer(null)
            return
        }
        callbacks.onOpenContainer(
            OpenContainer(
                containerId = openContainerId,
                title = openContainerTitle,
                titleSpans = openContainerTitleSpans,
                slotCount = openContainerSlotCount,
                slots = openContainerSlots.toMap()
            )
        )
    }

    private fun extractInventorySlot(slotIdx: Int, stack: ItemStack): InventorySlot {
        var displayName: String? = null
        var displaySpans: List<ChatSpan> = emptyList()
        var lore: List<String> = emptyList()
        var enchanted = false
        var damage = 0
        var maxDamage = 0
        try {
            val comps = stack.dataComponentsPatch
            if (comps != null) {
                val nameComp = comps.get(DataComponentTypes.CUSTOM_NAME)
                    ?: comps.get(DataComponentTypes.ITEM_NAME)
                if (nameComp != null) {
                    val (plain, spans) = componentToRich(nameComp)
                    if (plain.isNotBlank()) {
                        displayName = plain.trim()
                        displaySpans = spans
                    }
                }
                val loreList = comps.get(DataComponentTypes.LORE)
                if (!loreList.isNullOrEmpty()) {
                    lore = loreList.mapNotNull { componentToPlain(it).trim().takeIf { l -> l.isNotEmpty() } }
                }
                val ench = comps.get(DataComponentTypes.ENCHANTMENTS)
                val stored = comps.get(DataComponentTypes.STORED_ENCHANTMENTS)
                val glint = comps.get(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE)
                enchanted = (ench?.enchantments?.isNotEmpty() == true) ||
                    (stored?.enchantments?.isNotEmpty() == true) ||
                    (glint == true)
                damage = comps.get(DataComponentTypes.DAMAGE) ?: 0
                maxDamage = comps.get(DataComponentTypes.MAX_DAMAGE) ?: 0
            }
        } catch (_: Throwable) {
        }
        val finalName = MinecraftCatalog.resolveItemName(stack.id, displayName)
        if (maxDamage <= 0 && damage > 0) {
            maxDamage = MinecraftCatalog.inferMaxDurability(finalName)
        }
        return InventorySlot(
            slot = slotIdx,
            itemId = stack.id,
            count = stack.amount,
            name = finalName,
            displaySpans = displaySpans,
            lore = lore,
            enchanted = enchanted,
            damage = damage,
            maxDamage = maxDamage
        )
    }

    private fun applySpawnDimension(spawnInfo: PlayerSpawnInfo?) {
        if (spawnInfo == null) return
        val spec = dimensionSpecs[spawnInfo.dimension]
        if (spec != null) {
            dimensionMinY = spec.first
            dimensionHeight = spec.second
            return
        }
        val worldName = spawnInfo.worldName?.value()?.lowercase().orEmpty()
        if (worldName.contains("nether") || worldName.contains("the_end")) {
            dimensionMinY = 0
            dimensionHeight = 256
        } else {
            dimensionMinY = -64
            dimensionHeight = 384
        }
    }

    private fun chunkKey(cx: Int, cz: Int): Long = (cx.toLong() shl 32) or (cz.toLong() and 0xFFFFFFFFL)

    private fun setBlockInColumns(wx: Int, wy: Int, wz: Int, stateId: Int) {
        val cx = wx shr 4
        val cz = wz shr 4
        val col = chunkColumns[chunkKey(cx, cz)] ?: return
        val secIdx = (wy shr 4) - col.minSectionY
        val section = col.sections.getOrNull(secIdx) ?: return
        try {
            section.setBlock(wx and 15, wy and 15, wz and 15, stateId)
        } catch (_: Throwable) {
        }
    }

    private fun decodeChunkColumn(chunkX: Int, chunkZ: Int, raw: ByteArray?) {
        if (raw == null || raw.isEmpty()) return
        val buf = Unpooled.wrappedBuffer(raw)
        try {
            val sectionCount = (dimensionHeight / 16).coerceIn(8, 32)
            val minSecY = dimensionMinY / 16
            val candidates = listOf(biomeBits, 6, 7, 5, 8).distinct()
            var decodedSections: Array<ChunkSection?>? = null

            for (candBits in candidates) {
                buf.markReaderIndex()
                val sections = arrayOfNulls<ChunkSection>(sectionCount)
                var okCount = 0
                var failed = false
                for (i in 0 until sectionCount) {
                    if (!buf.isReadable) break
                    val section = try {
                        MinecraftTypes.readChunkSection(buf, 15, candBits)
                    } catch (_: Throwable) {
                        failed = true
                        break
                    }
                    sections[i] = section
                    okCount++
                }
                if (!failed && okCount > 0) {
                    decodedSections = sections
                    if (candBits != biomeBits) {
                        biomeBits = candBits
                        log("MAP", "Calibrated Java biomeBits=$candBits from chunk ($chunkX, $chunkZ)")
                    }
                    break
                }
                buf.resetReaderIndex()
                if (okCount >= sectionCount / 2 && decodedSections == null) {
                    decodedSections = sections
                }
            }

            if (decodedSections == null) return
            if (chunkColumns.size > 49) {
                val pcx = floor(stats.x / 16.0).toInt()
                val pcz = floor(stats.z / 16.0).toInt()
                chunkColumns.keys.removeIf { k ->
                    val kx = (k shr 32).toInt()
                    val kz = k.toInt()
                    kotlin.math.abs(kx - pcx) > 4 || kotlin.math.abs(kz - pcz) > 4
                }
            }
            chunkColumns[chunkKey(chunkX, chunkZ)] = ChunkColumn(minSecY, decodedSections)
        } catch (_: Throwable) {
        } finally {
            buf.release()
        }
    }

    private fun sampleColumn(col: ChunkColumn, lx: Int, lz: Int, py: Int, slice: Boolean): Pair<Int, Int> {
        val secCount = col.sections.size
        val minY = col.minSectionY * 16
        val maxY = (col.minSectionY + secCount) * 16 - 1
        val startY = if (slice) (py + 4).coerceIn(minY, maxY) else maxY
        val stopPrimaryY = if (slice) (py - 18).coerceAtLeast(minY) else minY

        // Primary scan (nearby floor/room in SLICE mode, full sky-down in TOP mode)
        var secIdx = (startY shr 4) - col.minSectionY
        val minSecIdx = (stopPrimaryY shr 4) - col.minSectionY
        while (secIdx >= minSecIdx && secIdx >= 0) {
            val section = col.sections.getOrNull(secIdx)
            if (section != null && !section.isBlockCountEmpty) {
                val baseY = (col.minSectionY + secIdx) * 16
                val localTop = if (baseY + 15 > startY) startY - baseY else 15
                val localBot = if (baseY < stopPrimaryY) stopPrimaryY - baseY else 0
                for (ly in localTop downTo localBot) {
                    val stateId = section.getBlock(lx, ly, lz)
                    if (!MinecraftCatalog.isAirState(stateId)) {
                        return stateId to (baseY + ly)
                    }
                }
            }
            secIdx--
        }

        // In SLICE mode, fall back deeper below py-18 so skybridges/high towers still show terrain below
        if (slice && stopPrimaryY > minY) {
            var deepIdx = ((stopPrimaryY - 1) shr 4) - col.minSectionY
            while (deepIdx >= 0) {
                val section = col.sections.getOrNull(deepIdx)
                if (section != null && !section.isBlockCountEmpty) {
                    val baseY = (col.minSectionY + deepIdx) * 16
                    for (ly in 15 downTo 0) {
                        val stateId = section.getBlock(lx, ly, lz)
                        if (!MinecraftCatalog.isAirState(stateId)) {
                            return stateId to (baseY + ly)
                        }
                    }
                }
                deepIdx--
            }
        }
        return 0 to minY
    }

    private fun isPassableJava(stateId: Int): Boolean =
        MinecraftCatalog.isAirState(stateId) || stateId in javaAirStates

    private fun getJavaBlockAt(col: ChunkColumn, lx: Int, wy: Int, lz: Int): Int {
        val secIdx = (wy shr 4) - col.minSectionY
        val section = col.sections.getOrNull(secIdx) ?: return 0
        if (section.isBlockCountEmpty) return 0
        return try {
            section.getBlock(lx, wy and 15, lz)
        } catch (_: Throwable) {
            0
        }
    }

    private fun emitMinimap() {
        if (chunkColumns.isEmpty()) return
        val px = floor(stats.x).toInt()
        val py = floor(stats.y).toInt()
        val pz = floor(stats.z).toInt()

        // Auto-calibrate server's exact air/cave_air state IDs from player's own body & head position
        chunkColumns[chunkKey(px shr 4, pz shr 4)]?.let { selfCol ->
            val feetState = getJavaBlockAt(selfCol, px and 15, py, pz and 15)
            val headState = getJavaBlockAt(selfCol, px and 15, py + 1, pz and 15)
            if (feetState > 0) javaAirStates.add(feetState)
            if (headState > 0) javaAirStates.add(headState)
        }

        val radius = 18
        val size = radius * 2 + 1
        val slice = mapSliceMode
        val colors = IntArray(size * size)
        val heights = IntArray(size * size)
        val cellTypes = ByteArray(size * size)
        var hasAny = false

        for (dz in -radius..radius) {
            val wz = pz + dz
            val cz = wz shr 4
            val lz = wz and 15
            val rowOff = (dz + radius) * size
            for (dx in -radius..radius) {
                val wx = px + dx
                val cx = wx shr 4
                val lx = wx and 15
                val idx = rowOff + dx + radius
                val col = chunkColumns[chunkKey(cx, cz)]
                if (col == null) {
                    colors[idx] = 0xFF141619.toInt()
                    heights[idx] = py
                    cellTypes[idx] = MinecraftCatalog.CELL_VOID
                    continue
                }
                if (slice) {
                    val body = getJavaBlockAt(col, lx, py, lz)
                    val head = getJavaBlockAt(col, lx, py + 1, lz)
                    if (!isPassableJava(body) || !isPassableJava(head)) {
                        val wallSid = if (!isPassableJava(body)) body else head
                        colors[idx] = MinecraftCatalog.simplifiedJavaWallColor(wallSid)
                        heights[idx] = py + 1
                        cellTypes[idx] = MinecraftCatalog.CELL_WALL
                        hasAny = true
                    } else {
                        val floorSid = getJavaBlockAt(col, lx, py - 1, lz)
                        if (!isPassableJava(floorSid)) {
                            val (ct, color) = MinecraftCatalog.simplifiedJavaFloorColor(floorSid)
                            colors[idx] = color
                            heights[idx] = py - 1
                            cellTypes[idx] = ct
                            hasAny = true
                        } else {
                            var foundY: Int? = null
                            var foundSid = 0
                            for (wy in (py - 2) downTo (py - 8)) {
                                val s = getJavaBlockAt(col, lx, wy, lz)
                                if (!isPassableJava(s)) {
                                    foundY = wy
                                    foundSid = s
                                    break
                                }
                            }
                            if (foundY != null) {
                                val (ct, _) = MinecraftCatalog.simplifiedJavaFloorColor(foundSid)
                                colors[idx] = if (ct == MinecraftCatalog.CELL_WATER) 0xFF1D4E9E.toInt() else 0xFF333942.toInt()
                                heights[idx] = foundY
                                cellTypes[idx] = MinecraftCatalog.CELL_LOWER
                                hasAny = true
                            } else {
                                colors[idx] = 0xFF141619.toInt()
                                heights[idx] = py - 10
                                cellTypes[idx] = MinecraftCatalog.CELL_VOID
                            }
                        }
                    }
                } else {
                    val (sid, wy) = sampleColumn(col, lx, lz, py, false)
                    if (!isPassableJava(sid)) {
                        val (ct, baseCol) = MinecraftCatalog.simplifiedJavaFloorColor(sid)
                        colors[idx] = baseCol
                        heights[idx] = wy
                        cellTypes[idx] = ct
                        hasAny = true
                    } else {
                        colors[idx] = 0xFF141619.toInt()
                        heights[idx] = py
                        cellTypes[idx] = MinecraftCatalog.CELL_VOID
                    }
                }
            }
        }

        if (!hasAny) return
        callbacks.onMinimap(
            MinimapGrid(
                originX = px - radius,
                originZ = pz - radius,
                size = size,
                playerY = py,
                sliceMode = slice,
                colors = colors,
                heights = heights,
                cellTypes = cellTypes
            )
        )
    }

    private fun componentToRich(component: Component?): Pair<String, List<ChatSpan>> =
        MinecraftChatFormatter.fromAdventure(component)

    private fun componentToPlain(component: Component?): String =
        MinecraftChatFormatter.fromAdventure(component).first

    private fun isLikelyHostile(name: String): Boolean {
        val hostiles = listOf(
            "zombie", "skeleton", "creeper", "spider", "enderman", "witch",
            "slime", "phantom", "blaze", "ghast", "pillager", "vindicator",
            "ravager", "warden", "drowned", "husk", "stray", "piglin_brute",
            "hoglin", "magma_cube", "wither", "guardian", "shulker", "breeze"
        )
        return hostiles.any { name.contains(it) }
    }
}
