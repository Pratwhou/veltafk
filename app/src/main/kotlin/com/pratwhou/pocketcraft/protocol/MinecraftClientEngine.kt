package com.pratwhou.pocketcraft.protocol

import com.pratwhou.pocketcraft.auth.MicrosoftAuthClient
import com.pratwhou.pocketcraft.model.AfkSettings
import com.pratwhou.pocketcraft.model.ChatLine
import com.pratwhou.pocketcraft.model.ConnectionState
import com.pratwhou.pocketcraft.model.InventorySlot
import com.pratwhou.pocketcraft.model.LogEntry
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import com.pratwhou.pocketcraft.model.PlayerStats
import com.pratwhou.pocketcraft.model.RadarEntity
import com.pratwhou.pocketcraft.model.ServerEdition
import com.pratwhou.pocketcraft.model.ServerEntry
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
import org.geysermc.mcprotocollib.protocol.data.game.ResourcePackStatus
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.HandPreference
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType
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
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerChatPacket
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
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatCommandPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundClientTickEndPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundPlayerLoadedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundAcceptTeleportationPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundChunkBatchReceivedPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosRotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerRotPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerStatusOnlyPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSetCarriedItemPacket
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSwingPacket
import java.time.Instant
import java.util.BitSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin

interface EngineCallbacks {
    fun onStateChanged(state: ConnectionState, message: String, username: String? = null)
    fun onMsaCode(prompt: MsaCodePrompt?)
    fun onChat(line: ChatLine)
    fun onLog(entry: LogEntry)
    fun onStats(stats: PlayerStats)
    fun onEntities(entities: List<RadarEntity>)
    fun onInventory(slots: Map<Int, InventorySlot>)
    fun onAlert(title: String, message: String)
}

class MinecraftClientEngine(
    private val authClient: MicrosoftAuthClient,
    private val callbacks: EngineCallbacks
) {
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
    @Volatile private var manualDisconnect = false
    @Volatile private var lowHpTriggered = false
    @Volatile private var radarPaused = false
    @Volatile private var sneaking = false

    private var stats = PlayerStats()
    private val entities = ConcurrentHashMap<Int, RadarEntity>()
    private val inventory = ConcurrentHashMap<Int, InventorySlot>()

    private var connectJob: Job? = null
    private var antiAfkJob: Job? = null
    private var radarJob: Job? = null
    private var tickJob: Job? = null
    private var reconnectJob: Job? = null
    private var antiAfkSign = 1f
    @Volatile private var sentPlayerLoaded = false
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
    }

    fun setRadarPaused(paused: Boolean) {
        radarPaused = paused
        if (!paused) {
            callbacks.onEntities(entities.values.toList())
        }
    }

    fun connect(server: ServerEntry, settings: AfkSettings, forceFreshAuth: Boolean = false) {
        disconnectInternal("Switching servers...", isManual = false)
        manualDisconnect = false
        lowHpTriggered = false
        currentServer = server
        afkSettings = settings
        entities.clear()
        inventory.clear()
        stats = PlayerStats()

        connectJob = scope.launch {
            try {
                if (server.edition == ServerEdition.BEDROCK) {
                    val msg = "Native Bedrock (RakNet UDP) engine is coming in the next update. Switch this server to Java Edition (or use your server's Java port) to connect right now."
                    callbacks.onChat(ChatLine(plain = msg, isSystem = true, isError = true))
                    callbacks.onStateChanged(ConnectionState.DISCONNECTED, msg)
                    return@launch
                }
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
        antiAfkJob = scope.launch {
            while (isActive) {
                delay(45_000L)
                if (afkSettings.antiAfk && session?.isConnected == true) {
                    antiAfkSign = -antiAfkSign
                    val nudgedYaw = stats.yaw + antiAfkSign * 6f
                    stats = stats.copy(yaw = nudgedYaw)
                    sendRotation(nudgedYaw, stats.pitch)
                }
            }
        }
        radarJob = scope.launch {
            while (isActive) {
                delay(500L)
                if (!radarPaused && session?.isConnected == true) {
                    callbacks.onEntities(entities.values.toList())
                }
            }
        }
        tickJob = scope.launch {
            while (isActive) {
                delay(250L)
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

            is ClientboundChunkBatchFinishedPacket -> {
                try {
                    sess.send(ServerboundChunkBatchReceivedPacket(4.0f))
                } catch (_: Throwable) {
                }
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
                            inventory[idx] = InventorySlot(idx, stack.id, stack.amount)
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
                        inventory[packet.slot] = InventorySlot(packet.slot, stack.id, stack.amount)
                    }
                    callbacks.onInventory(inventory.toMap())
                }
            }
        }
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
