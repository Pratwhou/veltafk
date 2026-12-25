package com.pratwhou.pocketcraft.protocol

import android.content.Context
import com.pratwhou.pocketcraft.BuildConfig
import com.pratwhou.pocketcraft.auth.MicrosoftAuthClient
import com.pratwhou.pocketcraft.model.AfkSettings
import com.pratwhou.pocketcraft.model.ChatLine
import com.pratwhou.pocketcraft.model.CommandLoop
import com.pratwhou.pocketcraft.model.ConnectionState
import com.pratwhou.pocketcraft.model.InventorySlot
import com.pratwhou.pocketcraft.model.LogEntry
import com.pratwhou.pocketcraft.model.MinimapGrid
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import com.pratwhou.pocketcraft.model.OnlinePlayer
import com.pratwhou.pocketcraft.model.PlayerStats
import com.pratwhou.pocketcraft.model.RadarEntity
import com.pratwhou.pocketcraft.model.ServerEdition
import com.pratwhou.pocketcraft.model.ServerEntry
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
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.TranslatableComponent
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
import org.geysermc.mcprotocollib.protocol.data.game.entity.`object`.Direction
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.HandPreference
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerAction
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType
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
import org.geysermc.mcprotocollib.protocol.packet.configuration.clientbound.ClientboundSelectKnownPacks
import org.geysermc.mcprotocollib.protocol.packet.configuration.serverbound.ServerboundSelectKnownPacks
import org.geysermc.mcprotocollib.protocol.packet.cookie.clientbound.ClientboundCookieRequestPacket
import org.geysermc.mcprotocollib.protocol.packet.cookie.serverbound.ServerboundCookieResponsePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundCommandSuggestionsPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundCommandsPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoRemovePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoUpdatePacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundSystemChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundAddEntityPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundMoveEntityPosPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundMoveEntityPosRotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundRemoveEntitiesPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundTeleportEntityPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundPlayerPositionPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundSetHealthPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetContentPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetSlotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundChunkBatchFinishedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelChunkWithLightPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatCommandPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundClientCommandPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundClientTickEndPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundCommandSuggestionPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundPlayerLoadedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundAcceptTeleportationPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundChunkBatchReceivedPacket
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

    private class ChunkSurface(val blocks: IntArray, val heights: IntArray)

    private var stats = PlayerStats()
    private val tabPlayers = ConcurrentHashMap<UUID, OnlinePlayer>()
    private val entities = ConcurrentHashMap<Int, RadarEntity>()
    private val chunkSurfaces = ConcurrentHashMap<Long, ChunkSurface>()
    private val inventory = ConcurrentHashMap<Int, InventorySlot>()

    private var connectJob: Job? = null
    private var antiAfkJob: Job? = null
    private var radarJob: Job? = null
    private var tickJob: Job? = null
    private var reconnectJob: Job? = null
    private val loopJobs = mutableListOf<Job>()
    private var antiAfkSign = 1f
    @Volatile private var sentPlayerLoaded = false
    @Volatile private var commandNodes: Array<CommandNode> = emptyArray()
    @Volatile private var rootCommandIndex: Int = 0
    private val tabTxCounter = AtomicInteger(1)
    @Volatile private var lastTabTxId: Int = 0
    @Volatile private var lastTabQuery: String = ""
    @Volatile private var lastLocalTabMatches: List<String> = emptyList()
    @Volatile private var currentUsername: String = ""
    @Volatile private var lastAutoWelcomeMs: Long = 0L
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
        if (!paused) {
            callbacks.onEntities(entities.values.toList())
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
        chunkSurfaces.clear()
        commandNodes = emptyArray()
        rootCommandIndex = 0
        lastLocalTabMatches = emptyList()
        callbacks.onPlayers(emptyList())
        callbacks.onMinimap(MinimapGrid())
        callbacks.onTabSuggestions("", 0, 0, emptyList())
        inventory.clear()
        stats = PlayerStats()

        if (server.edition == ServerEdition.BEDROCK) {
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
                    callbacks.onEntities(entities.values.toList())
                    emitMinimap()
                }
            }
        }
        restartCommandLoopJobs()
        tickJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val s = session
                if (s?.isConnected == true && sentPlayerLoaded) {
                    try {
                        s.send(ServerboundMovePlayerStatusOnlyPacket(true, false))
                        s.send(ServerboundClientTickEndPacket.INSTANCE)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    private fun stopLoops() {
        antiAfkJob?.cancel()
        radarJob?.cancel()
        tickJob?.cancel()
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

            is ClientboundFinishConfigurationPacket -> {
                log("PKT", "Config finished -> entering PLAY state")
            }

            is ClientboundLoginPacket -> {
                currentUsername = username
                log("PKT", "ClientboundLoginPacket received — sending client settings")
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
                decodeChunkSurface(packet.x, packet.z, packet.chunkData)
            }

            is ClientboundSetHealthPacket -> {
                stats = stats.copy(
                    health = packet.health.coerceAtLeast(0f),
                    food = packet.food.coerceIn(0, 20),
                    saturation = packet.saturation
                )
                callbacks.onStats(stats)
                checkLowHp()
            }

            is ClientboundPlayerPositionPacket -> {
                val pos = packet.position
                stats = stats.copy(
                    x = pos.x,
                    y = pos.y,
                    z = pos.z,
                    yaw = packet.yRot,
                    pitch = packet.xRot
                )
                callbacks.onStats(stats)
                try {
                    sess.send(ServerboundAcceptTeleportationPacket(packet.id))
                    // Vanilla Minecraft ALWAYS sends onGround=false on teleport confirmation (Grim/Paper anti-cheat checks this!)
                    sess.send(ServerboundMovePlayerPosRotPacket(false, false, pos.x, pos.y, pos.z, packet.yRot, packet.xRot))
                    if (!sentPlayerLoaded) {
                        sentPlayerLoaded = true
                        sess.send(ServerboundPlayerLoadedPacket.INSTANCE)
                        log("PKT", "Spawn confirmed at (${pos.x.toInt()}, ${pos.y.toInt()}, ${pos.z.toInt()}) — sent PlayerLoaded")
                    }
                } catch (e: Throwable) {
                    log("WARN", "Position ack failed: ${e.message}")
                }
            }

            is ClientboundSystemChatPacket -> {
                if (packet.isOverlay) return
                val text = componentToPlain(packet.content).trim()
                if (text.isNotEmpty()) emitIncomingChat(text)
            }

            is ClientboundPlayerChatPacket -> {
                val text = packet.unsignedContent?.let { componentToPlain(it) }?.ifBlank { null }
                    ?: packet.content
                val clean = text.trim()
                if (clean.isNotEmpty()) emitIncomingChat(clean)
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
                val name = type.name.lowercase().replace('_', ' ')
                entities[packet.entityId] = RadarEntity(
                    id = packet.entityId,
                    name = if (isPlayer) "Player" else name,
                    isPlayer = isPlayer,
                    hostile = !isPlayer && isLikelyHostile(name),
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
                if (packet.containerId == 0) {
                    inventory.clear()
                    packet.items.forEachIndexed { idx, stack ->
                        if (stack != null && stack.amount > 0) {
                            inventory[idx] = InventorySlot(idx, stack.id, stack.amount, extractItemName(stack))
                        }
                    }
                    callbacks.onInventory(inventory.toMap())
                }
            }

            is ClientboundContainerSetSlotPacket -> {
                if (packet.containerId == 0) {
                    val stack = packet.item
                    if (stack == null || stack.amount <= 0) {
                        inventory.remove(packet.slot)
                    } else {
                        inventory[packet.slot] = InventorySlot(packet.slot, stack.id, stack.amount, extractItemName(stack))
                    }
                    callbacks.onInventory(inventory.toMap())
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

    private fun emitIncomingChat(plain: String) {
        val hit = if (afkSettings.keywordAlert) {
            val lower = plain.lowercase()
            afkSettings.keywords.firstOrNull { kw ->
                kw.isNotBlank() && lower.contains(kw.trim().lowercase())
            }
        } else null

        callbacks.onChat(ChatLine(plain = plain, keywordHit = hit))
        if (hit != null) {
            callbacks.onAlert("Keyword Alert: $hit", plain.take(120))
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

    fun sendChat(message: String) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.sendChat(message)
            return
        }
        val trimmed = message.trim()
        val sess = session ?: return
        if (trimmed.isEmpty() || !sess.isConnected) return
        scope.launch {
            try {
                if (trimmed.startsWith("/")) {
                    sess.send(ServerboundChatCommandPacket(trimmed.removePrefix("/")))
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
        if (!sess.isConnected) return
        val speed = if (sneaking) 0.14 else 0.35
        val rad = Math.toRadians(stats.yaw.toDouble())
        val dx = (-sin(rad) * forward - cos(rad) * strafe) * speed
        val dz = (cos(rad) * forward - sin(rad) * strafe) * speed
        val dy = if (jump) 0.42 else 0.0
        stats = stats.copy(x = stats.x + dx, y = stats.y + dy, z = stats.z + dz)
        callbacks.onStats(stats)
        scope.launch {
            try {
                sess.send(
                    ServerboundMovePlayerPosRotPacket(
                        !jump,
                        false,
                        stats.x,
                        stats.y,
                        stats.z,
                        stats.yaw,
                        stats.pitch
                    )
                )
            } catch (_: Exception) {
            }
        }
    }

    fun turn(deltaYaw: Float, deltaPitch: Float) {
        if (bedrockEngine.isConnected) {
            bedrockEngine.turn(deltaYaw, deltaPitch)
            return
        }
        val nextYaw = ((stats.yaw + deltaYaw + 180f) % 360f + 360f) % 360f - 180f
        val nextPitch = (stats.pitch + deltaPitch).coerceIn(-89f, 89f)
        stats = stats.copy(yaw = nextYaw, pitch = nextPitch)
        callbacks.onStats(stats)
        sendRotation(nextYaw, nextPitch)
    }

    private fun sendRotation(yaw: Float, pitch: Float) {
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                sess.send(ServerboundMovePlayerRotPacket(true, false, yaw, pitch))
            } catch (_: Exception) {
            }
        }
    }

    fun setSneaking(enabled: Boolean) {
        sneaking = enabled
    }

    fun swingArm() {
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                sess.send(ServerboundSwingPacket(Hand.MAIN_HAND))
            } catch (_: Exception) {
            }
        }
    }

    fun selectHotbar(slot: Int) {
        val sess = session ?: return
        if (!sess.isConnected) return
        val clamped = slot.coerceIn(0, 8)
        scope.launch {
            try {
                sess.send(ServerboundSetCarriedItemPacket(clamped))
            } catch (_: Exception) {
            }
        }
    }

    fun useItem() {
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

    private fun extractItemName(stack: ItemStack): String {
        val custom = try {
            val comps = stack.dataComponentsPatch
            val comp = comps?.get(DataComponentTypes.CUSTOM_NAME)
                ?: comps?.get(DataComponentTypes.ITEM_NAME)
            comp?.let { componentToPlain(it).trim().ifBlank { null } }
        } catch (_: Throwable) {
            null
        }
        return MinecraftCatalog.resolveItemName(stack.id, custom)
    }

    private fun chunkKey(cx: Int, cz: Int): Long = (cx.toLong() shl 32) or (cz.toLong() and 0xFFFFFFFFL)

    private fun decodeChunkSurface(chunkX: Int, chunkZ: Int, raw: ByteArray?) {
        if (raw == null || raw.isEmpty()) return
        val buf = Unpooled.wrappedBuffer(raw)
        try {
            val blocks = IntArray(256)
            val heights = IntArray(256) { -64 }
            var sectionIndex = 0
            val minSectionY = -4 // Standard Overworld (-64..319)
            var decodedAny = false
            while (buf.isReadable && sectionIndex < 24) {
                val section = try {
                    // 15 = Minecraft 1.21 global block-state palette bits, 6 = global biome palette bits
                    MinecraftTypes.readChunkSection(buf, 15, 6)
                } catch (_: Throwable) {
                    break
                }
                decodedAny = true
                if (!section.isBlockCountEmpty) {
                    val baseY = (minSectionY + sectionIndex) * 16
                    for (lx in 0..15) {
                        for (lz in 0..15) {
                            for (ly in 15 downTo 0) {
                                val stateId = section.getBlock(lx, ly, lz)
                                if (!MinecraftCatalog.isAirState(stateId)) {
                                    val idx = (lz shl 4) or lx
                                    val wy = baseY + ly
                                    if (wy >= heights[idx]) {
                                        blocks[idx] = stateId
                                        heights[idx] = wy
                                    }
                                    break
                                }
                            }
                        }
                    }
                }
                sectionIndex++
            }
            if (!decodedAny) return
            if (chunkSurfaces.size > 64) {
                val pcx = floor(stats.x / 16.0).toInt()
                val pcz = floor(stats.z / 16.0).toInt()
                chunkSurfaces.keys.removeIf { k ->
                    val kx = (k shr 32).toInt()
                    val kz = k.toInt()
                    kotlin.math.abs(kx - pcx) > 5 || kotlin.math.abs(kz - pcz) > 5
                }
            }
            chunkSurfaces[chunkKey(chunkX, chunkZ)] = ChunkSurface(blocks, heights)
        } catch (_: Throwable) {
            // Skip malformed or custom-height dimension chunks cleanly without impacting AFK stability
        } finally {
            buf.release()
        }
    }

    private fun emitMinimap() {
        if (chunkSurfaces.isEmpty()) return
        val radius = 16
        val size = radius * 2 + 1
        val px = floor(stats.x).toInt()
        val py = floor(stats.y).toInt()
        val pz = floor(stats.z).toInt()
        val colors = IntArray(size * size)
        var hasAny = false
        for (dz in -radius..radius) {
            val wz = pz + dz
            val cz = wz shr 4
            val lz = wz and 15
            val northWz = wz - 1
            val northCz = northWz shr 4
            val northLz = northWz and 15
            val rowOff = (dz + radius) * size
            for (dx in -radius..radius) {
                val wx = px + dx
                val cx = wx shr 4
                val lx = wx and 15
                val surface = chunkSurfaces[chunkKey(cx, cz)]
                if (surface != null) {
                    val idx = (lz shl 4) or lx
                    val stateId = surface.blocks[idx]
                    val y = surface.heights[idx]
                    val northSurface = if (northCz == cz) surface else chunkSurfaces[chunkKey(cx, northCz)]
                    val northY = northSurface?.heights?.get((northLz shl 4) or lx) ?: y
                    colors[rowOff + dx + radius] = MinecraftCatalog.blockStateToMapColor(stateId, y, northY, py)
                    if (!MinecraftCatalog.isAirState(stateId)) hasAny = true
                } else {
                    colors[rowOff + dx + radius] = 0xFF12141A.toInt()
                }
            }
        }
        if (hasAny) {
            callbacks.onMinimap(MinimapGrid(originX = px - radius, originZ = pz - radius, size = size, colors = colors))
        }
    }

    private fun componentToPlain(component: Component?): String {
        if (component == null) return ""
        val sb = StringBuilder()
        fun walk(c: Component) {
            when (c) {
                is TextComponent -> sb.append(c.content())
                is TranslatableComponent -> {
                    val fb = c.fallback()
                    if (!fb.isNullOrEmpty()) sb.append(fb)
                    else {
                        val args = c.arguments()
                        if (args.isNotEmpty()) {
                            args.forEachIndexed { i, arg ->
                                if (i > 0) sb.append(' ')
                                walk(arg.asComponent())
                            }
                        } else {
                            sb.append(c.key())
                        }
                    }
                }
            }
            for (child in c.children()) walk(child)
        }
        return try {
            walk(component)
            sb.toString().replace(Regex("§[0-9a-fk-or]", RegexOption.IGNORE_CASE), "")
        } catch (_: Exception) {
            component.toString()
        }
    }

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
