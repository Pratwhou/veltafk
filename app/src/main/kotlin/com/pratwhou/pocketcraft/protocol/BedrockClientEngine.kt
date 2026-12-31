package com.pratwhou.pocketcraft.protocol

import android.content.Context
import android.util.Base64
import com.google.gson.JsonParser
import com.pratwhou.pocketcraft.BuildConfig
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
import io.netty.bootstrap.Bootstrap
import io.netty.buffer.ByteBuf
import io.netty.channel.ChannelDuplexHandler
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelPromise
import io.netty.channel.nio.NioEventLoopGroup
import io.netty.channel.socket.nio.NioDatagramChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.raphimc.minecraftauth.MinecraftAuth
import net.raphimc.minecraftauth.bedrock.BedrockAuthManager
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService
import net.raphimc.minecraftauth.msa.service.util.ParamMsaAuthServiceSupplier
import org.cloudburstmc.math.vector.Vector2f
import org.cloudburstmc.math.vector.Vector3f
import org.cloudburstmc.math.vector.Vector3i
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.cloudburstmc.netty.channel.raknet.RakChannelFactory
import org.cloudburstmc.netty.channel.raknet.config.RakChannelOption
import org.cloudburstmc.protocol.bedrock.BedrockClientSession
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodecHelper
import org.cloudburstmc.protocol.bedrock.codec.BedrockPacketSerializer
import org.cloudburstmc.protocol.bedrock.codec.v1001.Bedrock_v1001
import org.cloudburstmc.protocol.bedrock.codec.v2168.Bedrock_v2168_hotfix4
import org.cloudburstmc.protocol.bedrock.codec.v2169.Bedrock_v2169
import org.cloudburstmc.protocol.bedrock.codec.v2193.Bedrock_v2193
import org.cloudburstmc.protocol.bedrock.codec.v2225.Bedrock_v2225
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259
import org.cloudburstmc.protocol.bedrock.codec.v2272.Bedrock_v2272
import org.cloudburstmc.protocol.bedrock.data.ClientPlayMode
import org.cloudburstmc.protocol.bedrock.data.EncodingSettings
import org.cloudburstmc.protocol.bedrock.data.InputInteractionModel
import org.cloudburstmc.protocol.bedrock.data.InputMode
import org.cloudburstmc.protocol.bedrock.data.ModalFormCancelReason
import org.cloudburstmc.protocol.bedrock.data.PlayerAuthInputData
import org.cloudburstmc.protocol.bedrock.data.SubChunkRequestResult
import org.cloudburstmc.protocol.bedrock.data.auth.AuthPayload
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload
import org.cloudburstmc.protocol.bedrock.data.command.CommandOriginData
import org.cloudburstmc.protocol.bedrock.data.command.CommandOriginType
import org.cloudburstmc.protocol.bedrock.data.definitions.BlockDefinition
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition
import org.cloudburstmc.protocol.bedrock.data.definitions.SimpleBlockDefinition
import org.cloudburstmc.protocol.bedrock.data.definitions.SimpleItemDefinition
import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerSlotType
import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerType as BedrockContainerType
import org.cloudburstmc.protocol.bedrock.data.inventory.FullContainerName
import org.cloudburstmc.protocol.bedrock.data.inventory.HandSlot
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequest
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequestSlotData
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.action.DropAction
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.action.SwapAction
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.action.TakeAction
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.InventoryTransactionType
import org.cloudburstmc.protocol.bedrock.netty.codec.encryption.BedrockEncryptionDecoder
import org.cloudburstmc.protocol.bedrock.netty.codec.encryption.BedrockEncryptionEncoder
import org.cloudburstmc.protocol.bedrock.netty.initializer.BedrockClientInitializer
import org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket
import org.cloudburstmc.protocol.bedrock.packet.AddPlayerPacket
import org.cloudburstmc.protocol.bedrock.packet.AnimatePacket
import org.cloudburstmc.protocol.bedrock.packet.AvailableCommandsPacket
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacketHandler
import org.cloudburstmc.protocol.bedrock.packet.BiomeDefinitionListPacket
import org.cloudburstmc.protocol.bedrock.packet.BlockEntityDataPacket
import org.cloudburstmc.protocol.bedrock.packet.CameraInstructionPacket
import org.cloudburstmc.protocol.bedrock.packet.ClientCacheStatusPacket
import org.cloudburstmc.protocol.bedrock.packet.ClientToServerHandshakePacket
import org.cloudburstmc.protocol.bedrock.packet.CommandOutputPacket
import org.cloudburstmc.protocol.bedrock.packet.CommandRequestPacket
import org.cloudburstmc.protocol.bedrock.packet.ContainerClosePacket
import org.cloudburstmc.protocol.bedrock.packet.ContainerOpenPacket
import org.cloudburstmc.protocol.bedrock.packet.CorrectPlayerMovePredictionPacket
import org.cloudburstmc.protocol.bedrock.packet.DebugDrawerPacket
import org.cloudburstmc.protocol.bedrock.packet.DisconnectPacket
import org.cloudburstmc.protocol.bedrock.packet.InventoryContentPacket
import org.cloudburstmc.protocol.bedrock.packet.InventorySlotPacket
import org.cloudburstmc.protocol.bedrock.packet.InventoryTransactionPacket
import org.cloudburstmc.protocol.bedrock.packet.ItemComponentPacket
import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket
import org.cloudburstmc.protocol.bedrock.packet.LevelChunkPacket
import org.cloudburstmc.protocol.bedrock.packet.LocatorBarPacket
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket
import org.cloudburstmc.protocol.bedrock.packet.MobEquipmentPacket
import org.cloudburstmc.protocol.bedrock.packet.ModalFormRequestPacket
import org.cloudburstmc.protocol.bedrock.packet.ModalFormResponsePacket
import org.cloudburstmc.protocol.bedrock.packet.MoveEntityAbsolutePacket
import org.cloudburstmc.protocol.bedrock.packet.MoveEntityDeltaPacket
import org.cloudburstmc.protocol.bedrock.packet.MovePlayerPacket
import org.cloudburstmc.protocol.bedrock.packet.NetworkSettingsPacket
import org.cloudburstmc.protocol.bedrock.packet.NetworkStackLatencyPacket
import org.cloudburstmc.protocol.bedrock.packet.PacketViolationWarningPacket
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket
import org.cloudburstmc.protocol.bedrock.packet.PlayerAuthInputPacket
import org.cloudburstmc.protocol.bedrock.packet.PlayerListPacket
import org.cloudburstmc.protocol.bedrock.packet.PlayerSkinPacket
import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket
import org.cloudburstmc.protocol.bedrock.packet.RequestChunkRadiusPacket
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket
import org.cloudburstmc.protocol.bedrock.packet.ServerToClientHandshakePacket
import org.cloudburstmc.protocol.bedrock.packet.SetEntityMotionPacket
import org.cloudburstmc.protocol.bedrock.packet.SetLocalPlayerAsInitializedPacket
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket
import org.cloudburstmc.protocol.bedrock.packet.SubChunkPacket
import org.cloudburstmc.protocol.bedrock.packet.SubChunkRequestPacket
import org.cloudburstmc.protocol.bedrock.packet.TextPacket
import org.cloudburstmc.protocol.bedrock.packet.TransferPacket
import org.cloudburstmc.protocol.bedrock.packet.UpdateAttributesPacket
import org.cloudburstmc.protocol.bedrock.packet.UpdateBlockPacket
import org.cloudburstmc.protocol.common.DefinitionRegistry
import org.cloudburstmc.protocol.common.NamedDefinition
import org.cloudburstmc.protocol.common.PacketSignal
import org.cloudburstmc.protocol.common.util.VarInts
import org.jose4j.jws.JsonWebSignature
import org.jose4j.jwx.HeaderParameterNames
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Native Android Minecraft Bedrock Edition engine (RakNet UDP + Xbox Live MSA Auth).
 * Supports Bedrock 26.30 through 26.71 via CloudburstMC multi-version codecs (matching Geyser)
 * with automatic version negotiation and stale auth cache recovery.
 */
class BedrockClientEngine(
    private val context: Context,
    private val callbacks: EngineCallbacks
) {
    private val supportedCodecs: List<BedrockCodec> = listOf(
        Bedrock_v2259.CODEC,          // 0: 1.26.70/26.71 (proto 2259) — matches play.oreo.gg
        Bedrock_v2193.CODEC,          // 1: 1.26.50 (proto 2193)
        Bedrock_v2225.CODEC,          // 2: 1.26.60 (proto 2225)
        Bedrock_v2272.CODEC,          // 3: 1.27.0.22 (proto 2272)
        Bedrock_v2169.CODEC,          // 4: 1.26.45 (proto 2169)
        Bedrock_v2168_hotfix4.CODEC,  // 5: 1.26.40–26.44 (proto 2168)
        Bedrock_v1001.CODEC           // 6: 1.26.30 (proto 1001)
    ).map { makeAndroidSafeCodec(it) }

    @Volatile private var activeCodecIndex: Int = 0
    private val triedCodecIndices = mutableSetOf<Int>()
    private val triedAuthModesByCodec = mutableMapOf<Int, MutableSet<Boolean>>()
    @Volatile private var useLegacyChainAuth: Boolean = false
    @Volatile private var sentLoginPacket: Boolean = false
    @Volatile private var receivedLoginResponse: Boolean = false
    @Volatile private var switchedCodecForRetry: Boolean = false
    private val sessionGeneration = AtomicInteger(0)

    private val codec: BedrockCodec
        get() = supportedCodecs[activeCodecIndex.coerceIn(0, supportedCodecs.lastIndex)]
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        val msg = throwable.message ?: throwable.javaClass.simpleName
        callbacks.onMsaCode(null)
        callbacks.onChat(ChatLine(plain = "Bedrock Error: $msg", isSystem = true, isError = true))
        callbacks.onStateChanged(ConnectionState.DISCONNECTED, msg)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    @Volatile private var session: BedrockClientSession? = null
    @Volatile private var eventLoopGroup: NioEventLoopGroup? = null
    @Volatile private var currentServer: ServerEntry? = null
    @Volatile private var afkSettings: AfkSettings = AfkSettings()
    @Volatile private var commandLoops: List<CommandLoop> = emptyList()
    @Volatile private var manualDisconnect = false
    @Volatile private var lowHpTriggered = false
    @Volatile private var lastTipText = ""
    @Volatile private var runtimeEntityId: Long = 0L
    @Volatile private var playerXuid: String = ""
    @Volatile private var playerName: String = ""
    @Volatile private var playerUuid: UUID = UUID.randomUUID()

    private var stats = PlayerStats()
    private val tabPlayers = ConcurrentHashMap<UUID, OnlinePlayer>()
    private class MutableTrackedEntity(
        val id: Int,
        val name: String,
        val isPlayer: Boolean,
        val hostile: Boolean,
        @Volatile var x: Double,
        @Volatile var y: Double,
        @Volatile var z: Double
    ) {
        fun toRadarEntity(): RadarEntity = RadarEntity(id, name, isPlayer, hostile, x, y, z)
    }

    private val entities = ConcurrentHashMap<Long, MutableTrackedEntity>()
    private var consecutiveReconnectFailures = 0
    private val maxTrackedMobs = 48
    private val uniqueToRuntimeId = ConcurrentHashMap<Long, Long>()
    private val nearbySeenPlayers = ConcurrentHashMap<Long, Long>()
    private val nearbyInRange = ConcurrentHashMap.newKeySet<Long>()
    private val inventory = ConcurrentHashMap<Int, InventorySlot>()
    private val hotbarRawItems = ConcurrentHashMap<Int, ItemData>()
    private val bagRawItems = ConcurrentHashMap<Int, ItemData>()
    private val openContainerSlots = ConcurrentHashMap<Int, InventorySlot>()
    private val openContainerRawItems = ConcurrentHashMap<Int, ItemData>()
    private val blockEntityNames = ConcurrentHashMap<Vector3i, String>()
    private val subChunks = ConcurrentHashMap<Long, IntArray>()
    private val requestedSubChunks = ConcurrentHashMap.newKeySet<Long>()
    private val airRuntimeIds = ConcurrentHashMap.newKeySet<Int>().apply { add(0) }
    private val blockNames = ConcurrentHashMap<Int, String>()
    private val stackRequestCounter = AtomicInteger(1)
    @Volatile private var currentDimension: Int = 0
    @Volatile private var radarPaused: Boolean = false
    @Volatile private var mapSliceMode: Boolean = true
    @Volatile private var playerTick: Long = 0L
    @Volatile private var sneaking: Boolean = false
    @Volatile private var pendingTeleportAck: Boolean = false
    @Volatile private var currentHotbarSlot: Int = 0
    @Volatile private var activeForward: Float = 0f
    @Volatile private var activeStrafe: Float = 0f
    @Volatile private var heldForward: Float = 0f
    @Volatile private var heldStrafe: Float = 0f
    @Volatile private var activeJumping: Boolean = false
    @Volatile private var jumpStartPending: Boolean = false
    @Volatile private var jumpReleasePending: Boolean = false
    @Volatile private var activeMoveLogged: Boolean = false
    @Volatile private var lastUnloadedMoveWarnMs: Long = 0L
    @Volatile private var activeDeltaX: Float = 0f
    @Volatile private var activeDeltaY: Float = 0f
    @Volatile private var activeDeltaZ: Float = 0f
    private val authTickLock = Any()
    @Volatile private var queuedWalkTicks: Int = 0
    @Volatile private var queuedWalkDx: Double = 0.0
    @Volatile private var queuedWalkDz: Double = 0.0
    @Volatile private var queuedJumpTicks: Int = 0
    @Volatile private var queuedJumpBaseY: Double = 0.0
    @Volatile private var queuedJumpVy: Double = 0.0
    @Volatile private var velX: Double = 0.0
    @Volatile private var velY: Double = 0.0
    @Volatile private var velZ: Double = 0.0
    @Volatile private var attrMoveSpeed: Double = 0.1
    @Volatile private var activeHorizCollision: Boolean = false
    @Volatile private var lastSneakSent: Boolean = false
    @Volatile private var onGroundState: Boolean = true
    @Volatile private var jumpGroundY: Double = 0.0
    @Volatile private var jumpRequested: Boolean = false
    @Volatile private var openContainerId: Int = -1
    @Volatile private var openContainerTitle: String = ""
    @Volatile private var openContainerType: BedrockContainerType = BedrockContainerType.CONTAINER
    @Volatile private var lastAutoEatMs: Long = 0L
    private var connectJob: Job? = null
    private var moveJob: Job? = null
    private var authInputJob: Job? = null
    private var antiAfkJob: Job? = null
    private var radarJob: Job? = null
    private var reconnectJob: Job? = null
    private val loopJobs = mutableListOf<Job>()
    private var antiAfkSign = 1f
    @Volatile private var availableCommands: List<String> = emptyList()
    @Volatile private var lastAutoWelcomeMs: Long = 0L

    val isConnected: Boolean
        get() = session?.isConnected == true

    fun setRadarPaused(paused: Boolean) {
        radarPaused = paused
        if (!paused && isConnected) {
            callbacks.onEntities(entities.values.map { it.toRadarEntity() })
            emitMinimap()
        }
    }

    fun setMapSliceMode(slice: Boolean) {
        mapSliceMode = slice
        if (isConnected) {
            emitMinimap()
        }
    }

    private fun log(level: String, msg: String) {
        callbacks.onLog(LogEntry(level = level, message = "[Bedrock] $msg"))
    }

    fun updateAfkSettings(settings: AfkSettings) {
        afkSettings = settings
    }

    fun updateCommandLoops(loops: List<CommandLoop>) {
        commandLoops = loops
        if (isConnected) restartCommandLoopJobs()
    }

    private fun pickInitialCodecIndex(requestedVersion: String): Int {
        val v = requestedVersion.trim().lowercase()
        if (v.isBlank()) return 0 // Default: 1.26.70/26.71 (proto 2259)
        return when {
            v.contains("27.0") || v.contains("2272") -> 3
            v.contains("26.70") || v.contains("26.71") || v.contains("2259") -> 0
            v.contains("26.60") || v.contains("2225") -> 2
            v.contains("26.50") || v.contains("2193") -> 1
            v.contains("26.45") || v.contains("2169") -> 4
            v.contains("26.40") || v.contains("26.41") || v.contains("26.42") || v.contains("26.43") || v.contains("26.44") || v.contains("2168") -> 5
            v.contains("26.30") || v.contains("1001") -> 6
            else -> 0
        }
    }

    private fun probeBedrockServerProtocol(host: String, port: Int): Triple<Int, String, String>? {
        val magic = byteArrayOf(
            0x00, 0xff.toByte(), 0xff.toByte(), 0x00,
            0xfe.toByte(), 0xfe.toByte(), 0xfe.toByte(), 0xfe.toByte(),
            0xfd.toByte(), 0xfd.toByte(), 0xfd.toByte(), 0xfd.toByte(),
            0x12, 0x34, 0x56, 0x78
        )
        val req = ByteBuffer.allocate(33).apply {
            put(0x01.toByte())
            putLong(System.currentTimeMillis())
            put(magic)
            putLong(ThreadLocalRandom.current().nextLong())
        }.array()
        return runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 2000
                val addr = InetSocketAddress(host, port)
                socket.send(DatagramPacket(req, req.size, addr))
                val respBuf = ByteArray(1500)
                val respPkt = DatagramPacket(respBuf, respBuf.size)
                socket.receive(respPkt)
                if (respPkt.length <= 35 || respBuf[0] != 0x1c.toByte()) return@use null
                val motdLen = ((respBuf[33].toInt() and 0xFF) shl 8) or (respBuf[34].toInt() and 0xFF)
                if (35 + motdLen > respPkt.length) return@use null
                val motd = String(respBuf, 35, motdLen, Charsets.UTF_8)
                val parts = motd.split(';')
                if (parts.size < 4) return@use null
                val proto = parts[2].toIntOrNull() ?: return@use null
                Triple(proto, parts[3], parts[1])
            }
        }.getOrNull()
    }

    private fun markTried(codecIdx: Int, legacyChain: Boolean) {
        triedCodecIndices.add(codecIdx)
        triedAuthModesByCodec.getOrPut(codecIdx) { mutableSetOf() }.add(legacyChain)
    }

    private fun tryNextCodecOnMismatch(reasonText: String): Boolean {
        val lower = reasonText.lowercase()
        val isClientOld = lower.contains("outdated client") || lower.contains("outdated bedrock client") || lower.contains("login_failed_client_old")
        val isServerOld = lower.contains("outdated server") || lower.contains("login_failed_server_old")
        val isVersionHint = lower.contains("supports the following bedrock version") || lower.contains("unsupported protocol")
        if (!isClientOld && !isServerOld && !isVersionHint) return false

        val preferredOrder = when {
            isClientOld -> listOf(3, 0, 2, 1, 4, 5, 6)
            isServerOld -> listOf(2, 1, 4, 5, 6, 0, 3)
            else -> listOf(0, 1, 2, 3, 4, 5, 6)
        }
        val nextIdx = preferredOrder.firstOrNull { it !in triedCodecIndices && it != activeCodecIndex } ?: return false
        activeCodecIndex = nextIdx
        useLegacyChainAuth = false
        markTried(nextIdx, useLegacyChainAuth)
        switchedCodecForRetry = true
        val nextCodec = supportedCodecs[nextIdx]
        log("NET", "Version mismatch ($reasonText) — auto-switching to Bedrock ${nextCodec.minecraftVersion} (proto ${nextCodec.protocolVersion})")
        callbacks.onChat(
            ChatLine(
                plain = "Auto-switching Bedrock protocol to ${nextCodec.minecraftVersion} (proto ${nextCodec.protocolVersion})...",
                isSystem = true
            )
        )
        val srv = currentServer ?: return false
        scope.launch {
            delay(600L)
            if (!manualDisconnect) {
                connectInternal(srv, afkSettings, forceFreshAuth = false, resetCodecSearch = false)
            }
        }
        return true
    }

    private fun tryAlternateAuthOrCodecOnTimeout(reasonText: String, hasChainFallback: Boolean): Boolean {
        if (!sentLoginPacket || receivedLoginResponse) return false
        val lower = reasonText.lowercase()
        if (!lower.contains("timeout") && !lower.contains("closed")) return false

        val triedModes = triedAuthModesByCodec.getOrPut(activeCodecIndex) { mutableSetOf() }
        if (!useLegacyChainAuth && hasChainFallback && true !in triedModes) {
            useLegacyChainAuth = true
            markTried(activeCodecIndex, true)
            switchedCodecForRetry = true
            log("NET", "Login timed out with TokenPayload on ${codec.minecraftVersion} (proto ${codec.protocolVersion}) — retrying with CertificateChainPayload")
            callbacks.onChat(
                ChatLine(
                    plain = "Bedrock login timed out — retrying with legacy certificate chain...",
                    isSystem = true
                )
            )
            val srv = currentServer ?: return false
            scope.launch {
                delay(2500L)
                if (!manualDisconnect) {
                    connectInternal(srv, afkSettings, forceFreshAuth = false, resetCodecSearch = false)
                }
            }
            return true
        }

        val fallbackOrder = listOf(0, 1, 2, 3, 4, 5, 6)
        val nextIdx = fallbackOrder.firstOrNull { it !in triedCodecIndices && it != activeCodecIndex } ?: return false
        activeCodecIndex = nextIdx
        useLegacyChainAuth = false
        markTried(nextIdx, false)
        switchedCodecForRetry = true
        val nextCodec = supportedCodecs[nextIdx]
        log("NET", "Login timed out ($reasonText) — trying Bedrock ${nextCodec.minecraftVersion} (proto ${nextCodec.protocolVersion}) with TokenPayload")
        callbacks.onChat(
            ChatLine(
                plain = "Bedrock login timed out — trying protocol ${nextCodec.minecraftVersion}...",
                isSystem = true
            )
        )
        val srv = currentServer ?: return false
        scope.launch {
            delay(2500L)
            if (!manualDisconnect) {
                connectInternal(srv, afkSettings, forceFreshAuth = false, resetCodecSearch = false)
            }
        }
        return true
    }

    fun connect(server: ServerEntry, settings: AfkSettings, forceFreshAuth: Boolean = false) {
        connectInternal(server, settings, forceFreshAuth = forceFreshAuth, resetCodecSearch = true)
    }

    private fun connectInternal(
        server: ServerEntry,
        settings: AfkSettings,
        forceFreshAuth: Boolean,
        resetCodecSearch: Boolean
    ) {
        disconnectInternal("Switching servers...", isManual = false)
        val gen = sessionGeneration.incrementAndGet()
        manualDisconnect = false
        lowHpTriggered = false
        lastTipText = ""
        switchedCodecForRetry = false
        sentLoginPacket = false
        receivedLoginResponse = false
        currentServer = server
        afkSettings = settings
        if (resetCodecSearch) {
            triedCodecIndices.clear()
            triedAuthModesByCodec.clear()
            activeCodecIndex = 0 // Default: 1.26.70/26.71 (proto 2259) — auto-probed via RakNet MOTD
            useLegacyChainAuth = false
            markTried(activeCodecIndex, useLegacyChainAuth)
        }
        tabPlayers.clear()
        entities.clear()
        uniqueToRuntimeId.clear()
        nearbySeenPlayers.clear()
        nearbyInRange.clear()
        inventory.clear()
        hotbarRawItems.clear()
        bagRawItems.clear()
        openContainerId = -1
        openContainerSlots.clear()
        openContainerRawItems.clear()
        blockEntityNames.clear()
        subChunks.clear()
        requestedSubChunks.clear()
        airRuntimeIds.clear()
        airRuntimeIds.add(0)
        blockNames.clear()
        currentDimension = 0
        playerTick = 0L
        pendingTeleportAck = false
        activeForward = 0f
        activeStrafe = 0f
        heldForward = 0f
        heldStrafe = 0f
        activeJumping = false
        jumpStartPending = false
        jumpReleasePending = false
        activeMoveLogged = false
        activeDeltaX = 0f
        activeDeltaY = 0f
        activeDeltaZ = 0f
        synchronized(authTickLock) {
            queuedWalkTicks = 0
            queuedJumpTicks = 0
            velX = 0.0
            velY = 0.0
            velZ = 0.0
            attrMoveSpeed = 0.1
            activeHorizCollision = false
            lastSneakSent = false
            onGroundState = true
            jumpGroundY = 0.0
            jumpRequested = false
        }
        callbacks.onPlayers(emptyList())
        callbacks.onEntities(emptyList())
        callbacks.onMinimap(MinimapGrid())
        callbacks.onInventory(emptyMap())
        callbacks.onOpenContainer(null)
        callbacks.onServerForm(null)
        callbacks.onPendingTpa(null)
        stats = PlayerStats()

        connectJob = scope.launch {
            try {
                if (resetCodecSearch) {
                    probeBedrockServerProtocol(server.host, server.port)?.let { (proto, verStr, motdName) ->
                        val matchedIdx = supportedCodecs.indexOfFirst { it.protocolVersion == proto }
                        if (matchedIdx >= 0) {
                            activeCodecIndex = matchedIdx
                            triedCodecIndices.clear()
                            triedAuthModesByCodec.clear()
                            useLegacyChainAuth = false
                            markTried(matchedIdx, false)
                            log("NET", "RakNet MOTD '$motdName' advertises Bedrock $verStr (proto $proto) -> selected ${codec.minecraftVersion} (proto ${codec.protocolVersion})")
                        } else {
                            log("NET", "RakNet MOTD '$motdName' advertises Bedrock $verStr (proto $proto) — no exact codec, using ${codec.minecraftVersion} (proto ${codec.protocolVersion})")
                        }
                    }
                }
                callbacks.onStateChanged(ConnectionState.AUTHENTICATING, "Signing into Xbox Live (Bedrock)...")
                val authFile = bedrockAuthFile(context, server.accountLabel)
                val httpClient = MinecraftAuth.createHttpClient()

                var authManager: BedrockAuthManager = if (!forceFreshAuth && authFile.exists()) {
                    try {
                        val jsonObj = JsonParser.parseString(authFile.readText()).asJsonObject
                        BedrockAuthManager.fromJson(httpClient, codec.minecraftVersion, jsonObj)
                    } catch (_: Throwable) {
                        runCatching { authFile.delete() }
                        loginFreshBedrock(httpClient)
                    }
                } else {
                    loginFreshBedrock(httpClient)
                }

                // Prefer modern OpenID/PlayFab multiplayer token (Bedrock 1.21.90+ / 1.26.x).
                val tokenResult = runCatching { authManager.minecraftMultiplayerToken.upToDate }
                var multiplayerToken = tokenResult.getOrNull()
                if (multiplayerToken == null && !forceFreshAuth) {
                    val tokenErr = tokenResult.exceptionOrNull()
                    val m = tokenErr?.message.orEmpty()
                    if (m.contains("401") || m.contains("UNAUTHORIZED", ignoreCase = true) || m.contains("invalid_grant", ignoreCase = true)) {
                        log("AUTH", "Stale Bedrock token ($m) — clearing cache & starting fresh Xbox Live sign-in")
                        runCatching { authFile.delete() }
                        authManager = loginFreshBedrock(httpClient)
                        multiplayerToken = runCatching { authManager.minecraftMultiplayerToken.upToDate }.getOrNull()
                    } else if (tokenErr != null) {
                        log("AUTH", "Multiplayer token unavailable (${tokenErr.message}); will try certificate chain fallback")
                    }
                }

                val chain = runCatching { authManager.minecraftCertificateChain.upToDate }.getOrElse { authErr ->
                    if (multiplayerToken != null) {
                        log("AUTH", "Legacy certificate chain unavailable (${authErr.message}); using modern multiplayer token")
                        null
                    } else {
                        val m = authErr.message.orEmpty()
                        if (!forceFreshAuth && (m.contains("401") || m.contains("UNAUTHORIZED", ignoreCase = true) || m.contains("invalid_grant", ignoreCase = true))) {
                            log("AUTH", "Stale Bedrock token ($m) — clearing cache & starting fresh Xbox Live sign-in")
                            runCatching { authFile.delete() }
                            authManager = loginFreshBedrock(httpClient)
                            multiplayerToken = runCatching { authManager.minecraftMultiplayerToken.upToDate }.getOrNull()
                            runCatching { authManager.minecraftCertificateChain.upToDate }.getOrNull()
                        } else {
                            throw authErr
                        }
                    }
                }

                if (multiplayerToken == null && chain == null) {
                    throw IllegalStateException("Failed to obtain Bedrock authentication token or certificate chain.")
                }

                runCatching { authFile.writeText(BedrockAuthManager.toJson(authManager).toString()) }

                callbacks.onMsaCode(null)
                playerName = multiplayerToken?.displayName ?: chain?.identityDisplayName ?: "BedrockUser"
                playerXuid = multiplayerToken?.xuid ?: chain?.identityXuid ?: ""
                playerUuid = multiplayerToken?.uuid ?: chain?.identityUuid ?: UUID.randomUUID()
                val sessionKeyPair = authManager.sessionKeyPair
                val deviceIdNoDashes = authManager.deviceId.toString().replace("-", "")
                val playFabId = runCatching { authManager.playFabToken.upToDate.playFabId?.lowercase() }.getOrNull().orEmpty()

                log("AUTH", "Bedrock Xbox Live signed in as $playerName (XUID $playerXuid, token=${multiplayerToken != null}, chain=${chain != null}, playFab=${playFabId.isNotEmpty()})")
                callbacks.onStateChanged(
                    ConnectionState.CONNECTING,
                    "Connecting via RakNet to ${server.host}:${server.port}...",
                    playerName
                )

                val group = NioEventLoopGroup(1)
                eventLoopGroup = group
                val remoteAddr = InetSocketAddress(server.host, server.port)

                Bootstrap()
                    .group(group)
                    .channelFactory(RakChannelFactory.client(NioDatagramChannel::class.java))
                    .option(RakChannelOption.RAK_PROTOCOL_VERSION, 11)
                    .option(RakChannelOption.RAK_CONNECT_TIMEOUT, 15_000L)
                    .option(RakChannelOption.RAK_GUID, ThreadLocalRandom.current().nextLong())
                    .handler(object : BedrockClientInitializer() {
                        override fun initSession(sess: BedrockClientSession) {
                            session = sess
                            sess.codec = codec
                            val itemDefs = ConcurrentHashMap<Int, ItemDefinition>()
                            val helper = sess.peer.codecHelper
                            helper.encodingSettings = EncodingSettings.UNLIMITED
                            helper.itemDefinitions = object : DefinitionRegistry<ItemDefinition> {
                                override fun getDefinition(runtimeId: Int): ItemDefinition =
                                    itemDefs[runtimeId] ?: SimpleItemDefinition("minecraft:item_$runtimeId", runtimeId, false)

                                override fun isRegistered(definition: ItemDefinition): Boolean = true
                            }
                            helper.blockDefinitions = object : DefinitionRegistry<BlockDefinition> {
                                override fun getDefinition(runtimeId: Int): BlockDefinition =
                                    SimpleBlockDefinition("minecraft:block_$runtimeId", runtimeId, NbtMap.EMPTY)

                                override fun isRegistered(definition: BlockDefinition): Boolean = true
                            }
                            helper.cameraPresetDefinitions = object : DefinitionRegistry<NamedDefinition> {
                                override fun getDefinition(runtimeId: Int): NamedDefinition = object : NamedDefinition {
                                    override fun getIdentifier(): String = "minecraft:preset_$runtimeId"
                                    override fun getRuntimeId(): Int = runtimeId
                                }

                                override fun isRegistered(definition: NamedDefinition): Boolean = true
                            }
                            sess.peer.channel.pipeline().addLast("velt_err_logger", object : ChannelDuplexHandler() {
                                override fun exceptionCaught(ctx: ChannelHandlerContext, cause: Throwable) {
                                    log("ERR", "Netty pipeline error: ${cause.javaClass.simpleName}: ${cause.message}")
                                    super.exceptionCaught(ctx, cause)
                                }

                                override fun write(ctx: ChannelHandlerContext, msg: Any, promise: ChannelPromise) {
                                    promise.addListener { future ->
                                        if (!future.isSuccess && gen == sessionGeneration.get()) {
                                            val err = future.cause()
                                            log("ERR", "Outbound packet write failed: ${err?.javaClass?.simpleName}: ${err?.message}")
                                        }
                                    }
                                    super.write(ctx, msg, promise)
                                }
                            })
                            sess.packetHandler = createPacketHandler(
                                gen = gen,
                                sess = sess,
                                server = server,
                                itemDefs = itemDefs,
                                multiplayerTokenJwt = multiplayerToken?.token,
                                mojangJwt = chain?.mojangJwt,
                                identityJwt = chain?.identityJwt,
                                sessionKeyPair = sessionKeyPair,
                                deviceIdNoDashes = deviceIdNoDashes,
                                playFabId = playFabId
                            )
                            log("NET", "RakNet connected — requesting network settings (${codec.minecraftVersion}, proto ${codec.protocolVersion})")
                            val req = RequestNetworkSettingsPacket()
                            req.protocolVersion = codec.protocolVersion
                            sess.sendPacketImmediately(req)
                        }
                    })
                    .connect(remoteAddr)
                    .syncUninterruptibly()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                callbacks.onMsaCode(null)
                val msg = e.message ?: e.javaClass.simpleName
                log("ERR", "Bedrock connect failed: $msg")
                callbacks.onChat(ChatLine(plain = "Bedrock Error: $msg", isSystem = true, isError = true))
                cleanupNetty()
                if (!manualDisconnect && !lowHpTriggered && afkSettings.autoReconnect && currentServer != null) {
                    val baseDelay = afkSettings.reconnectDelaySec.coerceIn(3, 120)
                    val backoffMult = (1 shl consecutiveReconnectFailures.coerceAtMost(3))
                    val delaySec = (baseDelay * backoffMult).coerceAtMost(60)
                    consecutiveReconnectFailures++
                    callbacks.onStateChanged(ConnectionState.RECONNECTING, "Retrying in ${delaySec}s ($msg)")
                    reconnectJob?.cancel()
                    reconnectJob = scope.launch {
                        delay(delaySec * 1000L)
                        val srv = currentServer
                        if (!manualDisconnect && !lowHpTriggered && srv != null) {
                            connect(srv, afkSettings, forceFreshAuth = false)
                        }
                    }
                } else {
                    callbacks.onStateChanged(ConnectionState.DISCONNECTED, msg)
                }
            }
        }
    }

    private fun loginFreshBedrock(httpClient: net.lenni0451.commons.httpclient.HttpClient): BedrockAuthManager {
        val supplier = ParamMsaAuthServiceSupplier<java.util.function.Consumer<MsaDeviceCode>> { client, cfg, cb ->
            DeviceCodeMsaAuthService(client, cfg, cb)
        }
        val consumer = java.util.function.Consumer<MsaDeviceCode> { code ->
            callbacks.onMsaCode(
                MsaCodePrompt(
                    userCode = code.userCode,
                    verificationUri = code.directVerificationUri ?: code.verificationUri,
                    expiresInSec = 900,
                    edition = ServerEdition.BEDROCK
                )
            )
            callbacks.onStateChanged(
                ConnectionState.AUTHENTICATING,
                "Approve Bedrock Microsoft code ${code.userCode}"
            )
        }
        return BedrockAuthManager.create(httpClient, codec.minecraftVersion).login(supplier, consumer)
    }

    private fun createPacketHandler(
        gen: Int,
        sess: BedrockClientSession,
        server: ServerEntry,
        itemDefs: ConcurrentHashMap<Int, ItemDefinition>,
        multiplayerTokenJwt: String?,
        mojangJwt: String?,
        identityJwt: String?,
        sessionKeyPair: KeyPair,
        deviceIdNoDashes: String,
        playFabId: String
    ): BedrockPacketHandler {
        val hasChainFallback = !mojangJwt.isNullOrBlank() && !identityJwt.isNullOrBlank()
        return object : BedrockPacketHandler {
            override fun handle(packet: NetworkSettingsPacket): PacketSignal {
                try {
                    sess.setCompression(packet.compressionAlgorithm)

                    val authPayload: AuthPayload
                    val authMode: String
                    if (!useLegacyChainAuth && !multiplayerTokenJwt.isNullOrBlank()) {
                        authPayload = TokenPayload(multiplayerTokenJwt, AuthType.FULL)
                        authMode = "TokenPayload"
                    } else if (hasChainFallback) {
                        authPayload = CertificateChainPayload(listOf(mojangJwt!!, identityJwt!!), AuthType.FULL)
                        authMode = "CertificateChainPayload"
                    } else {
                        throw IllegalStateException("No valid Bedrock auth payload available")
                    }

                    val login = LoginPacket()
                    login.protocolVersion = codec.protocolVersion
                    login.authPayload = authPayload
                    login.clientJwt = createClientDataJwt(sessionKeyPair, server, deviceIdNoDashes, playFabId)
                    sentLoginPacket = true
                    log(
                        "PKT",
                        "NetworkSettings compression=${packet.compressionAlgorithm} threshold=${packet.compressionThreshold} " +
                            "-> sending LoginPacket (${codec.minecraftVersion}/proto ${codec.protocolVersion}, auth=$authMode, clientJwt=${login.clientJwt.length}B)"
                    )
                    sess.sendPacketImmediately(login)
                } catch (e: Throwable) {
                    val msg = "LoginPacket failed (${e.javaClass.simpleName}): ${e.message}"
                    log("ERR", msg)
                    handleDisconnected(gen, msg, hasChainFallback)
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ServerToClientHandshakePacket): PacketSignal {
                receivedLoginResponse = true
                try {
                    val parts = packet.jwt.split(".")
                    val headerJson = JSONObject(String(Base64.decode(parts[0], Base64.URL_SAFE or Base64.NO_WRAP)))
                    val payloadJson = JSONObject(String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP)))
                    val serverPubKey = parseEcPublicKey(headerJson.getString("x5u"))
                    val salt = Base64.decode(payloadJson.getString("salt"), Base64.DEFAULT)
                    val secretKey = deriveBedrockSecretKey(sessionKeyPair.private, serverPubKey, salt)
                    enableBedrockEncryption(sess, secretKey)
                    sess.sendPacketImmediately(ClientToServerHandshakePacket())
                    log("PKT", "ServerToClientHandshake received -> AES/CTR encryption enabled, sending ClientToServerHandshake")
                } catch (e: Throwable) {
                    val msg = "Encryption handshake failed (${e.javaClass.simpleName}): ${e.message}"
                    log("ERR", msg)
                    handleDisconnected(gen, msg, hasChainFallback)
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ResourcePacksInfoPacket): PacketSignal {
                receivedLoginResponse = true
                log("PKT", "ResourcePacksInfo (packs=${packet.resourcePackInfos.size}, forced=${packet.isForcedToAccept}) -> ClientCacheStatus(false) + HAVE_ALL_PACKS")
                sess.sendPacketImmediately(ClientCacheStatusPacket().apply { isSupported = false })
                val resp = ResourcePackClientResponsePacket()
                resp.status = ResourcePackClientResponsePacket.Status.HAVE_ALL_PACKS
                sess.sendPacketImmediately(resp)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ResourcePackStackPacket): PacketSignal {
                receivedLoginResponse = true
                log("PKT", "ResourcePackStack -> sending COMPLETED")
                val resp = ResourcePackClientResponsePacket()
                resp.status = ResourcePackClientResponsePacket.Status.COMPLETED
                sess.sendPacketImmediately(resp)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: StartGamePacket): PacketSignal {
                receivedLoginResponse = true
                val eid = packet.runtimeEntityId
                runtimeEntityId = eid
                currentDimension = packet.dimensionId
                playerTick = packet.currentTick.coerceAtLeast(1L)
                // Populate real Bedrock item names immediately so inventory stops showing Item #ID
                packet.itemDefinitions?.forEach { def ->
                    itemDefs[def.runtimeId] = def
                }
                if (!packet.isBlockNetworkIdsHashed) {
                    val palette = packet.blockPalette
                    if (palette != null && palette.isNotEmpty()) {
                        palette.forEachIndexed { idx, map ->
                            val nm = map.getString("name").orEmpty()
                            if (nm.isNotBlank()) {
                                blockNames[idx] = nm
                                if (nm.endsWith(":air") || nm.endsWith(":cave_air") || nm.endsWith(":void_air")) {
                                    airRuntimeIds.add(idx)
                                }
                            }
                        }
                    }
                }
                val pos = packet.playerPosition
                val rot = packet.rotation
                val initStats: PlayerStats
                synchronized(authTickLock) {
                    stats = stats.copy(
                        x = pos.x.toDouble(),
                        y = pos.y.toDouble(),
                        z = pos.z.toDouble(),
                        yaw = rot.y,
                        pitch = rot.x
                    )
                    jumpGroundY = pos.y.toDouble()
                    onGroundState = true
                    velX = 0.0
                    velY = 0.0
                    velZ = 0.0
                    activeHorizCollision = false
                    initStats = stats
                }
                callbacks.onStats(initStats)

                sess.sendPacketImmediately(RequestChunkRadiusPacket().apply {
                    radius = 4
                    maxRadius = 4
                })
                val initPkt = SetLocalPlayerAsInitializedPacket()
                initPkt.runtimeEntityId = eid
                sess.sendPacketImmediately(initPkt)

                log("PKT", "Bedrock StartGame (eid=$eid, dim=$currentDimension, items=${itemDefs.size}, authMove=${packet.authoritativeMovementMode}) -> ONLINE")
                callbacks.onStateChanged(ConnectionState.ONLINE, "Connected (Bedrock) as $playerName", playerName)
                callbacks.onChat(ChatLine(plain = "Joined Bedrock server as $playerName", isSystem = true))
                startLoops()
                return PacketSignal.HANDLED
            }

            override fun handle(packet: PlayStatusPacket): PacketSignal {
                log("PKT", "PlayStatus: ${packet.status}")
                when (packet.status) {
                    PlayStatusPacket.Status.LOGIN_SUCCESS -> {
                        receivedLoginResponse = true
                    }
                    PlayStatusPacket.Status.PLAYER_SPAWN -> {
                        receivedLoginResponse = true
                        if (runtimeEntityId != 0L) {
                            val initPkt = SetLocalPlayerAsInitializedPacket()
                            initPkt.runtimeEntityId = runtimeEntityId
                            sess.sendPacketImmediately(initPkt)
                        }
                    }
                    PlayStatusPacket.Status.LOGIN_FAILED_CLIENT_OLD -> {
                        if (tryNextCodecOnMismatch("LOGIN_FAILED_CLIENT_OLD")) return PacketSignal.HANDLED
                    }
                    PlayStatusPacket.Status.LOGIN_FAILED_SERVER_OLD -> {
                        if (tryNextCodecOnMismatch("LOGIN_FAILED_SERVER_OLD")) return PacketSignal.HANDLED
                    }
                    else -> {}
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: PacketViolationWarningPacket): PacketSignal {
                log("ERR", "PacketViolationWarning type=${packet.type} severity=${packet.severity} causeId=${packet.packetCauseId} context=${packet.context}")
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ModalFormRequestPacket): PacketSignal {
                val formRaw = packet.formData.orEmpty()
                log("PKT", "ModalFormRequest id=${packet.formId}: ${formRaw.take(200)}")
                val parsed = runCatching {
                    val obj = JSONObject(formRaw)
                    val type = obj.optString("type").lowercase()
                    val title = stripMinecraftCodes(obj.optString("title")).trim().ifBlank { "Server Form" }
                    val content = stripMinecraftCodes(obj.optString("content")).trim()
                    when (type) {
                        "modal" -> ServerFormPrompt(
                            formId = packet.formId,
                            title = title,
                            content = content,
                            buttons = listOf(
                                stripMinecraftCodes(obj.optString("button1", "Confirm")).trim().ifBlank { "Confirm" },
                                stripMinecraftCodes(obj.optString("button2", "Cancel")).trim().ifBlank { "Cancel" }
                            ),
                            isModal = true
                        )
                        "form" -> {
                            val btnArr = obj.optJSONArray("buttons")
                            val btns = mutableListOf<String>()
                            if (btnArr != null) {
                                for (i in 0 until btnArr.length()) {
                                    val b = btnArr.optJSONObject(i)
                                    val txt = stripMinecraftCodes(b?.optString("text").orEmpty()).trim()
                                    btns.add(txt.ifBlank { "Option ${i + 1}" })
                                }
                            }
                            ServerFormPrompt(
                                formId = packet.formId,
                                title = title,
                                content = content,
                                buttons = btns,
                                isModal = false
                            )
                        }
                        else -> null
                    }
                }.getOrNull()

                if (parsed != null) {
                    callbacks.onServerForm(parsed)
                    callbacks.onChat(ChatLine(plain = "[Server Form #${packet.formId}] ${parsed.title}", isSystem = true))
                } else {
                    val title = runCatching {
                        stripMinecraftCodes(JSONObject(formRaw).optString("title")).trim()
                    }.getOrNull().orEmpty()
                    val label = if (title.isNotEmpty()) "[Server Form #${packet.formId}] $title" else "[Server Form #${packet.formId}] Received server prompt"
                    callbacks.onChat(ChatLine(plain = label, isSystem = true))
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ItemComponentPacket): PacketSignal {
                for (def in packet.items) {
                    itemDefs[def.runtimeId] = def
                }
                log("PKT", "Registered ${packet.items.size} Bedrock item definitions")
                return PacketSignal.HANDLED
            }

            override fun handle(packet: UpdateAttributesPacket): PacketSignal {
                if (packet.runtimeEntityId == runtimeEntityId) {
                    val prevHp = stats.health
                    var nextStats = stats
                    for (attr in packet.attributes) {
                        when (attr.name) {
                            "minecraft:health" -> {
                                nextStats = nextStats.copy(
                                    health = attr.value.coerceAtLeast(0f),
                                    maxHealth = attr.maximum.coerceAtLeast(1f)
                                )
                            }
                            "minecraft:player.hunger" -> {
                                nextStats = nextStats.copy(food = attr.value.toInt().coerceIn(0, 20))
                            }
                            "minecraft:player.saturation" -> {
                                nextStats = nextStats.copy(saturation = attr.value.coerceAtLeast(0f))
                            }
                            "minecraft:movement" -> {
                                synchronized(authTickLock) {
                                    attrMoveSpeed = attr.value.toDouble().coerceIn(0.02, 0.5)
                                }
                            }
                        }
                    }
                    if (nextStats != stats) {
                        stats = nextStats
                        callbacks.onStats(stats)
                        if (nextStats.health < prevHp - 0.1f && afkSettings.logInteractions) {
                            val dmg = prevHp - nextStats.health
                            val attacker = entities.values
                                .filter { distSq(it.x, it.z, stats.x, stats.z) <= 36.0 }
                                .minByOrNull { distSq(it.x, it.z, stats.x, stats.z) }
                            val by = attacker?.let { " (nearest: ${it.name})" } ?: ""
                            log("INTERACT", "Took ${String.format("%.1f", dmg)} HP damage -> ${String.format("%.1f", nextStats.health)} HP$by")
                        }
                        checkLowHp()
                        maybeAutoEat()
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: CommandOutputPacket): PacketSignal {
                for (msg in packet.messages) {
                    val raw = msg.rawMessage?.ifBlank { null } ?: msg.messageId.orEmpty()
                    val text = stripMinecraftCodes(raw).trim()
                    if (text.isNotEmpty()) {
                        val spans = MinecraftChatFormatter.parseLegacy(raw, bedrockPalette = true)
                        emitIncomingChat(text, spans)
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: NetworkStackLatencyPacket): PacketSignal {
                if (packet.isFromServer) {
                    sess.sendPacketImmediately(NetworkStackLatencyPacket().apply {
                        timestamp = packet.timestamp
                        isFromServer = false
                    })
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: TransferPacket): PacketSignal {
                val targetHost = packet.address
                if (!targetHost.isNullOrBlank()) {
                    val targetPort = if (packet.port in 1..65535) packet.port else server.port
                    log("NET", "Transfer -> $targetHost:$targetPort")
                    switchedCodecForRetry = true
                    stopLoops()
                    cleanupNetty("Transferring")
                    val transferredServer = server.copy(host = targetHost, port = targetPort)
                    scope.launch {
                        delay(1500L)
                        if (gen == sessionGeneration.get() && !manualDisconnect) {
                            connectInternal(transferredServer, afkSettings, forceFreshAuth = false, resetCodecSearch = false)
                        }
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: AvailableCommandsPacket): PacketSignal {
                availableCommands = packet.commands
                    ?.mapNotNull { it.name?.trim()?.takeIf { n -> n.isNotBlank() } }
                    ?.distinct()
                    ?.sorted()
                    .orEmpty()
                log("PKT", "Loaded ${availableCommands.size} Bedrock commands for TAB autocomplete")
                return PacketSignal.HANDLED
            }

            override fun handle(packet: TextPacket): PacketSignal {
                val formatted = formatBedrockText(packet)
                if (formatted != null) emitIncomingChat(formatted.first, formatted.second)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: AddPlayerPacket): PacketSignal {
                val rid = packet.runtimeEntityId
                if (rid != runtimeEntityId) {
                    uniqueToRuntimeId[packet.uniqueEntityId] = rid
                    val pos = packet.position
                    val name = stripMinecraftCodes(packet.username.orEmpty()).trim().ifBlank { "Player" }
                    entities[rid] = MutableTrackedEntity(
                        id = rid.toInt(),
                        name = name,
                        isPlayer = true,
                        hostile = false,
                        x = pos.x.toDouble(),
                        y = pos.y.toDouble(),
                        z = pos.z.toDouble()
                    )
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: AddEntityPacket): PacketSignal {
                val ident = packet.identifier.orEmpty().lowercase()
                if (ident == "minecraft:item" ||
                    ident == "minecraft:xp_orb" ||
                    ident == "minecraft:arrow" ||
                    ident == "minecraft:falling_block" ||
                    ident == "minecraft:area_effect_cloud" ||
                    ident == "minecraft:xp_bottle" ||
                    ident == "minecraft:snowball" ||
                    ident == "minecraft:egg" ||
                    ident == "minecraft:fireworks_rocket"
                ) {
                    return PacketSignal.HANDLED
                }
                if (entities.size >= maxTrackedMobs) return PacketSignal.HANDLED
                val pos = packet.position
                val dx = pos.x.toDouble() - stats.x
                val dz = pos.z.toDouble() - stats.z
                if (dx * dx + dz * dz > 40.0 * 40.0) return PacketSignal.HANDLED
                val rid = packet.runtimeEntityId
                uniqueToRuntimeId[packet.uniqueEntityId] = rid
                val cleanName = ident.removePrefix("minecraft:").replace('_', ' ').ifBlank { "entity" }
                entities[rid] = MutableTrackedEntity(
                    id = rid.toInt(),
                    name = cleanName,
                    isPlayer = false,
                    hostile = isLikelyHostile(cleanName),
                    x = pos.x.toDouble(),
                    y = pos.y.toDouble(),
                    z = pos.z.toDouble()
                )
                return PacketSignal.HANDLED
            }

            override fun handle(packet: MoveEntityAbsolutePacket): PacketSignal {
                val cur = entities[packet.runtimeEntityId]
                if (cur != null) {
                    val p = packet.position
                    cur.x = p.x.toDouble()
                    cur.y = p.y.toDouble()
                    cur.z = p.z.toDouble()
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: MoveEntityDeltaPacket): PacketSignal {
                val cur = entities[packet.runtimeEntityId]
                if (cur != null) {
                    val flags = packet.flags
                    if (flags.contains(MoveEntityDeltaPacket.Flag.HAS_X)) cur.x = packet.x.toDouble()
                    if (flags.contains(MoveEntityDeltaPacket.Flag.HAS_Y)) cur.y = packet.y.toDouble()
                    if (flags.contains(MoveEntityDeltaPacket.Flag.HAS_Z)) cur.z = packet.z.toDouble()
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: RemoveEntityPacket): PacketSignal {
                val rid = uniqueToRuntimeId.remove(packet.uniqueEntityId)
                if (rid != null) entities.remove(rid)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: LevelChunkPacket): PacketSignal {
                val pcx = floor(stats.x / 16.0).toInt()
                val pcz = floor(stats.z / 16.0).toInt()
                val psy = floor(stats.y / 16.0).toInt()
                if (packet.isRequestSubChunks) {
                    if (abs(packet.chunkX - pcx) <= 2 && abs(packet.chunkZ - pcz) <= 2) {
                        val offsets = (-1..1).mapNotNull { dy ->
                            val sy = psy + dy
                            val k = subChunkKey(packet.chunkX, sy, packet.chunkZ)
                            if (requestedSubChunks.add(k)) Vector3i.from(0, dy, 0) else null
                        }
                        if (offsets.isNotEmpty()) {
                            runCatching {
                                sess.sendPacket(
                                    SubChunkRequestPacket().apply {
                                        dimension = currentDimension
                                        subChunkPosition = Vector3i.from(packet.chunkX, psy, packet.chunkZ)
                                        positionOffsets = offsets
                                    }
                                )
                            }
                        }
                    }
                } else if (!packet.isCachingEnabled && packet.subChunksLength > 0 && packet.data != null) {
                    val dup = packet.data.duplicate()
                    val minSecY = if (currentDimension == 0) -4 else 0
                    for (i in 0 until minOf(packet.subChunksLength, 24)) {
                        if (!dup.isReadable) break
                        if (!decodeBedrockSubChunkFromReader(packet.chunkX, minSecY + i, packet.chunkZ, dup)) break
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: SubChunkPacket): PacketSignal {
                val center = packet.centerPosition ?: Vector3i.ZERO
                for (sc in packet.subChunks) {
                    val pos = sc.position ?: continue
                    val cx = center.x + pos.x
                    val sy = center.y + pos.y
                    val cz = center.z + pos.z
                    when (sc.result) {
                        SubChunkRequestResult.SUCCESS_ALL_AIR -> {
                            subChunks.remove(subChunkKey(cx, sy, cz))
                        }
                        SubChunkRequestResult.SUCCESS -> {
                            val data = sc.data ?: continue
                            decodeBedrockSubChunkFromReader(cx, sy, cz, data.duplicate())
                        }
                        else -> {}
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: UpdateBlockPacket): PacketSignal {
                if (packet.dataLayer != 0) return PacketSignal.HANDLED
                val def = packet.definition ?: return PacketSignal.HANDLED
                val rid = def.runtimeId
                val simpleIdent = (def as? SimpleBlockDefinition)?.identifier
                if (!simpleIdent.isNullOrBlank() && !simpleIdent.startsWith("minecraft:block_")) {
                    blockNames[rid] = simpleIdent
                    if (simpleIdent.endsWith(":air") || simpleIdent.endsWith(":cave_air") || simpleIdent.endsWith(":void_air")) {
                        airRuntimeIds.add(rid)
                    }
                }
                val bp = packet.blockPosition ?: return PacketSignal.HANDLED
                val key = subChunkKey(bp.x shr 4, bp.y shr 4, bp.z shr 4)
                val arr = subChunks[key]
                if (arr != null) {
                    val idx = ((bp.x and 15) shl 8) or ((bp.z and 15) shl 4) or (bp.y and 15)
                    arr[idx] = rid
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: BlockEntityDataPacket): PacketSignal {
                val bp = packet.blockPosition ?: return PacketSignal.HANDLED
                val customName = runCatching {
                    packet.data?.getString("CustomName")?.takeIf { it.isNotBlank() }
                }.getOrNull()
                if (customName != null) {
                    blockEntityNames[bp] = customName
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ContainerOpenPacket): PacketSignal {
                val cid = packet.id.toInt() and 0xFF
                if (cid > 0) {
                    openContainerId = cid
                    openContainerType = packet.type ?: BedrockContainerType.CONTAINER
                    val named = packet.blockPosition?.let { blockEntityNames[it] }
                    val rawTitle = named ?: openContainerType.name.lowercase().replace('_', ' ')
                        .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                    openContainerTitle = MinecraftCatalog.sanitizeUiText(stripMinecraftCodes(rawTitle)).ifBlank { "Server Menu" }
                    openContainerSlots.clear()
                    openContainerRawItems.clear()
                    val titleSpans = MinecraftChatFormatter.parseLegacy(rawTitle, bedrockPalette = true).mapNotNull { sp ->
                        val ct = MinecraftCatalog.sanitizeUiText(sp.text)
                        if (ct.isEmpty()) null else sp.copy(text = ct)
                    }
                    callbacks.onOpenContainer(
                        OpenContainer(
                            containerId = openContainerId,
                            title = openContainerTitle,
                            titleSpans = titleSpans,
                            slotCount = 27,
                            slots = emptyMap()
                        )
                    )
                    log("PKT", "Opened Bedrock container #$cid ($openContainerTitle)")
                    callbacks.onChat(ChatLine(plain = "[Menu] $openContainerTitle", isSystem = true))
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ContainerClosePacket): PacketSignal {
                val cid = packet.id.toInt() and 0xFF
                if (cid == openContainerId || openContainerId > 0) {
                    openContainerId = -1
                    openContainerSlots.clear()
                    openContainerRawItems.clear()
                    callbacks.onOpenContainer(null)
                    if (packet.isServerInitiated) {
                        runCatching {
                            sess.sendPacketImmediately(
                                ContainerClosePacket().apply {
                                    id = packet.id
                                    isServerInitiated = false
                                    type = packet.type
                                }
                            )
                        }
                    }
                    log("PKT", "Closed Bedrock container #$cid")
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: SetEntityMotionPacket): PacketSignal {
                if (packet.runtimeEntityId == runtimeEntityId) {
                    val m = packet.motion ?: return PacketSignal.HANDLED
                    synchronized(authTickLock) {
                        velX = m.x.toDouble()
                        velY = m.y.toDouble()
                        velZ = m.z.toDouble()
                        if (m.y > 0.05f) {
                            onGroundState = false
                        }
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: CorrectPlayerMovePredictionPacket): PacketSignal {
                val p = packet.position ?: return PacketSignal.HANDLED
                val updatedStats: PlayerStats
                val dist: Double
                val shouldLog: Boolean
                synchronized(authTickLock) {
                    val dx = p.x.toDouble() - stats.x
                    val dy = p.y.toDouble() - stats.y
                    val dz = p.z.toDouble() - stats.z
                    dist = sqrt(dx * dx + dy * dy + dz * dz)
                    shouldLog = dist > 0.5 && (heldForward != 0f || heldStrafe != 0f || queuedWalkTicks > 0 || !onGroundState)
                    stats = stats.copy(x = p.x.toDouble(), y = p.y.toDouble(), z = p.z.toDouble())
                    updatedStats = stats
                    val d = packet.delta
                    velX = d?.x?.toDouble() ?: 0.0
                    velY = d?.y?.toDouble() ?: 0.0
                    velZ = d?.z?.toDouble() ?: 0.0
                    onGroundState = packet.isOnGround
                    jumpGroundY = p.y.toDouble()
                    jumpRequested = false
                    playerTick = maxOf(playerTick, packet.tick)
                }
                if (shouldLog) {
                    log("MOVE", "Bedrock corrected position by ${String.format("%.2f", dist)}m (g=${packet.isOnGround}) -> (${p.x.toInt()}, ${p.y.toInt()}, ${p.z.toInt()})")
                }
                callbacks.onStats(updatedStats)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: InventoryContentPacket): PacketSignal {
                val contents = packet.contents ?: return PacketSignal.HANDLED
                when (packet.containerId) {
                    0 -> {
                        (9..44).forEach { inventory.remove(it) }
                        contents.forEachIndexed { idx, item ->
                            if (idx in 0..35) bagRawItems[idx] = item
                            if (idx in 0..8) {
                                hotbarRawItems[idx] = item
                                val uiSlot = 36 + idx
                                convertBedrockItem(uiSlot, item)?.let { inventory[uiSlot] = it }
                            } else if (idx in 9..35) {
                                convertBedrockItem(idx, item)?.let { inventory[idx] = it }
                            }
                        }
                        callbacks.onInventory(inventory.toMap())
                    }
                    120 -> {
                        for (idx in 0..3) {
                            val uiSlot = 5 + idx
                            val converted = convertBedrockItem(uiSlot, contents.getOrNull(idx))
                            if (converted != null) inventory[uiSlot] = converted else inventory.remove(uiSlot)
                        }
                        callbacks.onInventory(inventory.toMap())
                    }
                    119 -> {
                        val converted = convertBedrockItem(45, contents.getOrNull(0))
                        if (converted != null) inventory[45] = converted else inventory.remove(45)
                        callbacks.onInventory(inventory.toMap())
                    }
                    else -> {
                        if (packet.containerId == openContainerId && openContainerId > 0) {
                            openContainerSlots.clear()
                            openContainerRawItems.clear()
                            contents.forEachIndexed { idx, item ->
                                openContainerRawItems[idx] = item
                                convertBedrockItem(idx, item)?.let { openContainerSlots[idx] = it }
                            }
                            callbacks.onOpenContainer(
                                OpenContainer(
                                    containerId = openContainerId,
                                    title = openContainerTitle,
                                    slotCount = maxOf(27, contents.size),
                                    slots = openContainerSlots.toMap()
                                )
                            )
                        }
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: InventorySlotPacket): PacketSignal {
                if (packet.containerId == openContainerId && openContainerId > 0) {
                    openContainerRawItems[packet.slot] = packet.item
                    val converted = convertBedrockItem(packet.slot, packet.item)
                    if (converted != null) openContainerSlots[packet.slot] = converted else openContainerSlots.remove(packet.slot)
                    callbacks.onOpenContainer(
                        OpenContainer(
                            containerId = openContainerId,
                            title = openContainerTitle,
                            slotCount = maxOf(27, (openContainerSlots.keys.maxOrNull() ?: 0) + 1),
                            slots = openContainerSlots.toMap()
                        )
                    )
                    return PacketSignal.HANDLED
                }
                val uiSlot = when (packet.containerId) {
                    0 -> when (packet.slot) {
                        in 0..8 -> {
                            bagRawItems[packet.slot] = packet.item
                            hotbarRawItems[packet.slot] = packet.item
                            36 + packet.slot
                        }
                        in 9..35 -> {
                            bagRawItems[packet.slot] = packet.item
                            packet.slot
                        }
                        else -> return PacketSignal.HANDLED
                    }
                    120 -> if (packet.slot in 0..3) 5 + packet.slot else return PacketSignal.HANDLED
                    119 -> if (packet.slot == 0) 45 else return PacketSignal.HANDLED
                    else -> return PacketSignal.HANDLED
                }
                val converted = convertBedrockItem(uiSlot, packet.item)
                if (converted != null) inventory[uiSlot] = converted else inventory.remove(uiSlot)
                callbacks.onInventory(inventory.toMap())
                return PacketSignal.HANDLED
            }

            override fun handle(packet: PlayerListPacket): PacketSignal {
                for (entry in packet.entries) {
                    val id = entry.uuid ?: continue
                    val action = entry.action ?: packet.action ?: continue
                    if (action == PlayerListPacket.Action.ADD) {
                        val name = stripMinecraftCodes(entry.name?.toString().orEmpty()).trim()
                            .ifBlank { id.toString().take(8) }
                        tabPlayers[id] = OnlinePlayer(uuid = id.toString(), name = name, displayName = null, pingMs = 0, listed = true)
                    } else if (action == PlayerListPacket.Action.REMOVE) {
                        tabPlayers.remove(id)
                    }
                }
                val sorted = tabPlayers.values.sortedBy { it.name.lowercase() }
                callbacks.onPlayers(sorted)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: MovePlayerPacket): PacketSignal {
                val pos = packet.position
                val rot = packet.rotation
                if (packet.runtimeEntityId == runtimeEntityId) {
                    val isTpOrRespawn = packet.mode == MovePlayerPacket.Mode.TELEPORT || packet.mode == MovePlayerPacket.Mode.RESPAWN
                    val updatedStats: PlayerStats
                    synchronized(authTickLock) {
                        val dx = pos.x.toDouble() - stats.x
                        val dy = pos.y.toDouble() - stats.y
                        val dz = pos.z.toDouble() - stats.z
                        val dist = sqrt(dx * dx + dy * dy + dz * dz)
                        if (isTpOrRespawn) {
                            pendingTeleportAck = true
                        }
                        if (isTpOrRespawn || dist > 0.25) {
                            velX = 0.0
                            velY = 0.0
                            velZ = 0.0
                            onGroundState = true
                            jumpGroundY = pos.y.toDouble()
                            jumpRequested = false
                        }
                        stats = stats.copy(
                            x = pos.x.toDouble(),
                            y = pos.y.toDouble(),
                            z = pos.z.toDouble(),
                            yaw = rot.y,
                            pitch = rot.x
                        )
                        updatedStats = stats
                    }
                    callbacks.onStats(updatedStats)
                } else {
                    val cur = entities[packet.runtimeEntityId]
                    if (cur != null) {
                        cur.x = pos.x.toDouble()
                        cur.y = pos.y.toDouble()
                        cur.z = pos.z.toDouble()
                    }
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: DisconnectPacket): PacketSignal {
                val reason = stripMinecraftCodes(packet.kickMessage?.toString().orEmpty()).ifBlank { null }
                    ?: packet.reason?.name ?: "Disconnected"
                handleDisconnected(gen, reason, hasChainFallback)
                return PacketSignal.HANDLED
            }

            override fun onDisconnect(reason: CharSequence) {
                handleDisconnected(gen, reason.toString().ifBlank { "Connection closed" }, hasChainFallback)
            }
        }
    }

    private fun handleDisconnected(gen: Int, reasonText: String, hasChainFallback: Boolean) {
        if (gen != sessionGeneration.get()) return
        stopLoops()
        cleanupNetty()
        if (switchedCodecForRetry) return
        val lower = reasonText.lowercase()
        val isDuplicateLogin = lower.contains("already logged in") ||
            lower.contains("already connected") ||
            lower.contains("logged in from another") ||
            lower.contains("loggedinotherlocation") ||
            lower.contains("duplicate_login")
        if (!manualDisconnect && tryNextCodecOnMismatch(reasonText)) {
            return
        }
        if (!manualDisconnect && !isDuplicateLogin && tryAlternateAuthOrCodecOnTimeout(reasonText, hasChainFallback)) {
            return
        }
        log("DISC", "Bedrock disconnected: $reasonText")
        callbacks.onChat(ChatLine(plain = "Disconnected: $reasonText", isSystem = true, isError = !manualDisconnect))
        if (manualDisconnect || lowHpTriggered) {
            val status = if (lowHpTriggered) "Low-HP safety disconnect" else "Disconnected"
            callbacks.onStateChanged(ConnectionState.DISCONNECTED, status)
            return
        }
        if (afkSettings.autoReconnect) {
            val baseDelay = afkSettings.reconnectDelaySec.coerceIn(3, 120)
            val backoffMult = (1 shl consecutiveReconnectFailures.coerceAtMost(3))
            val delaySec = if (isDuplicateLogin) maxOf(baseDelay, 35) else (baseDelay * backoffMult).coerceAtMost(60)
            consecutiveReconnectFailures++
            val statusMsg = if (isDuplicateLogin) {
                "Server reports account already logged in (waiting ${delaySec}s for ghost session to clear)..."
            } else {
                "Reconnecting in ${delaySec}s ($reasonText)"
            }
            if (isDuplicateLogin) log("NET", statusMsg)
            callbacks.onStateChanged(ConnectionState.RECONNECTING, statusMsg)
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

    private fun emitIncomingChat(plain: String, spans: List<ChatSpan> = emptyList()) {
        val hit = if (afkSettings.keywordAlert) {
            val lower = plain.lowercase()
            afkSettings.keywords.firstOrNull { kw -> kw.isNotBlank() && lower.contains(kw.trim().lowercase()) }
        } else null
        callbacks.onChat(ChatLine(plain = plain, spans = spans, keywordHit = hit))
        if (hit != null) callbacks.onAlert("Keyword Alert: $hit", plain.take(120))

        val lowerAll = plain.lowercase()
        if (afkSettings.logInteractions && (lowerAll.contains("whispers") || lowerAll.contains("whisper to you") || lowerAll.contains("-> you]"))) {
            log("INTERACT", "Whisper: ${plain.take(120)}")
        }
        TPA_REQUEST_REGEX.find(plain)?.let { m ->
            val requester = m.groupValues[1].trim()
            if (requester.isNotEmpty()) {
                if (afkSettings.logInteractions) {
                    log("INTERACT", "TPA request from $requester")
                }
                callbacks.onPendingTpa(PendingTpaPrompt(requester = requester, rawText = plain.take(140)))
            }
        }

        if (BuildConfig.OWNER_EDITION && afkSettings.autoWelcome) {
            val lower = plain.lowercase()
            val mentionsSelf = playerName.isNotBlank() && plain.contains(playerName, ignoreCase = true)
            if (!lower.contains("/welcome") && !mentionsSelf && AUTO_WELCOME_REGEX.containsMatchIn(plain)) {
                val now = System.currentTimeMillis()
                if (now - lastAutoWelcomeMs >= 6_000L) {
                    lastAutoWelcomeMs = now
                    scope.launch {
                        delay(550L)
                        if (isConnected) {
                            sendChat("/welcome")
                            log("AUTO", "Auto-Welcome triggered -> /welcome")
                        }
                    }
                }
            }
        }
    }

    fun requestTabComplete(input: String) {
        val matches: List<String>
        val start: Int
        val length: Int
        if (input.startsWith("/") && !input.contains(' ')) {
            val prefix = input.removePrefix("/")
            start = 1
            length = prefix.length
            matches = availableCommands
                .filter { prefix.isEmpty() || it.startsWith(prefix, ignoreCase = true) }
                .take(24)
        } else {
            val lastSpace = input.lastIndexOf(' ')
            start = lastSpace + 1
            val prefix = input.substring(start)
            length = prefix.length
            matches = tabPlayers.values.map { it.name }
                .filter { it.isNotBlank() && (prefix.isEmpty() || it.startsWith(prefix, ignoreCase = true)) }
                .distinct()
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .take(24)
        }
        callbacks.onTabSuggestions(input, start, length, matches)
    }

    companion object {
        private val AUTO_WELCOME_REGEX = Regex("\\bwelcome\\b", RegexOption.IGNORE_CASE)
        private val TPA_REQUEST_REGEX = Regex(
            "([A-Za-z0-9_]{3,16})\\s+(?:has requested to teleport to you|wants to teleport to you|sent you a teleport request)",
            RegexOption.IGNORE_CASE
        )

        internal fun stripMinecraftCodes(text: String): String =
            MinecraftChatFormatter.stripCodes(text)

        fun bedrockAuthFile(context: Context, accountLabel: String): File {
            val safe = accountLabel.trim().ifBlank { "main-account" }.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            return File(context.filesDir, "bedrock_auth_${safe}.json")
        }

        fun clearBedrockAuthToken(context: Context, accountLabel: String) {
            runCatching { bedrockAuthFile(context, accountLabel).delete() }
        }

        /**
         * Standalone Xbox Live / Bedrock MSA device-code sign-in used by the dedicated Bedrock Login page.
         * Saves directly to bedrock_auth_<tag>.json — completely isolated from Java auth-cache/<tag>.json
         * so the same Microsoft email works cleanly for both editions.
         */
        fun authenticateStandalone(
            context: Context,
            accountLabel: String,
            forceFresh: Boolean = false,
            onDeviceCode: (MsaCodePrompt) -> Unit
        ): String {
            val authFile = bedrockAuthFile(context, accountLabel)
            val httpClient = MinecraftAuth.createHttpClient()
            val mcVer = Bedrock_v2259.CODEC.minecraftVersion

            fun loginFresh(): BedrockAuthManager {
                val supplier = ParamMsaAuthServiceSupplier<java.util.function.Consumer<MsaDeviceCode>> { client, cfg, cb ->
                    DeviceCodeMsaAuthService(client, cfg, cb)
                }
                val consumer = java.util.function.Consumer<MsaDeviceCode> { code ->
                    onDeviceCode(
                        MsaCodePrompt(
                            userCode = code.userCode,
                            verificationUri = code.directVerificationUri ?: code.verificationUri,
                            expiresInSec = 900,
                            edition = ServerEdition.BEDROCK
                        )
                    )
                }
                return BedrockAuthManager.create(httpClient, mcVer).login(supplier, consumer)
            }

            var authManager: BedrockAuthManager = if (!forceFresh && authFile.exists()) {
                try {
                    val jsonObj = JsonParser.parseString(authFile.readText()).asJsonObject
                    BedrockAuthManager.fromJson(httpClient, mcVer, jsonObj)
                } catch (_: Throwable) {
                    runCatching { authFile.delete() }
                    loginFresh()
                }
            } else {
                if (forceFresh) runCatching { authFile.delete() }
                loginFresh()
            }

            var multiplayerToken = runCatching { authManager.minecraftMultiplayerToken.upToDate }.getOrNull()
            var chain = runCatching { authManager.minecraftCertificateChain.upToDate }.getOrNull()
            if (multiplayerToken == null && chain == null && !forceFresh) {
                runCatching { authFile.delete() }
                authManager = loginFresh()
                multiplayerToken = runCatching { authManager.minecraftMultiplayerToken.upToDate }.getOrNull()
                chain = runCatching { authManager.minecraftCertificateChain.upToDate }.getOrNull()
            }
            if (multiplayerToken == null && chain == null) {
                throw IllegalStateException("Xbox Live sign-in did not return a Bedrock token. Make sure this Microsoft account has an Xbox profile.")
            }
            runCatching { authFile.writeText(BedrockAuthManager.toJson(authManager).toString()) }
            return multiplayerToken?.displayName ?: chain?.identityDisplayName ?: accountLabel
        }
    }

    private fun distSq(ax: Double, az: Double, bx: Double, bz: Double): Double {
        val dx = ax - bx
        val dz = az - bz
        return dx * dx + dz * dz
    }

    private fun logNearbyInteractions(entList: List<RadarEntity>) {
        if (!afkSettings.logNearbyPlayers) {
            nearbyInRange.clear()
            return
        }
        val radius = afkSettings.nearbyLogRadius.coerceIn(4, 48).toDouble()
        val radiusSq = radius * radius
        val now = System.currentTimeMillis()
        val currentlyClose = HashSet<Long>()
        for (ent in entList) {
            if (!ent.isPlayer) continue
            val dSq = distSq(ent.x, ent.z, stats.x, stats.z)
            if (dSq <= radiusSq) {
                val key = ent.id.toLong()
                currentlyClose.add(key)
                val d = kotlin.math.sqrt(dSq)
                val entered = nearbyInRange.add(key)
                val last = nearbySeenPlayers[key] ?: 0L
                if (entered) {
                    nearbySeenPlayers[key] = now
                    log("INTERACT", "${ent.name} entered nearby (${String.format("%.1f", d)}m)")
                } else if (now - last >= 60_000L) {
                    nearbySeenPlayers[key] = now
                    log("INTERACT", "${ent.name} still nearby (${String.format("%.1f", d)}m)")
                }
            }
        }
        val iter = nearbyInRange.iterator()
        while (iter.hasNext()) {
            val id = iter.next()
            if (id !in currentlyClose) {
                iter.remove()
                val leftName = entList.firstOrNull { it.id.toLong() == id }?.name ?: entities[id]?.name
                if (!leftName.isNullOrBlank()) {
                    log("INTERACT", "$leftName left nearby range")
                }
            }
        }
        if (nearbySeenPlayers.size > 120) {
            nearbySeenPlayers.entries.removeIf { now - it.value > 180_000L }
        }
    }

    private fun maybeAutoEat() {
        if (!BuildConfig.OWNER_EDITION || !afkSettings.autoEat || stats.food > 14 || stats.health <= 0f) return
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

    private fun formatBedrockText(packet: TextPacket): Pair<String, List<ChatSpan>>? {
        val type = packet.type ?: TextPacket.Type.RAW
        if (type == TextPacket.Type.POPUP || type == TextPacket.Type.JUKEBOX_POPUP) {
            return null
        }

        val raw = packet.message?.toString().orEmpty()
        val params = packet.parameters?.map { it.orEmpty() }.orEmpty()
        val isJsonType = type == TextPacket.Type.JSON ||
            type == TextPacket.Type.WHISPER_JSON ||
            type == TextPacket.Type.ANNOUNCEMENT_JSON

        var styled = if (isJsonType || raw.trimStart().startsWith("{")) {
            parseBedrockRawText(raw)
        } else {
            raw
        }

        if (type == TextPacket.Type.TRANSLATION || packet.isNeedsTranslation || params.isNotEmpty()) {
            styled = resolveBedrockTranslation(styled, params)
        }

        val clean = stripMinecraftCodes(styled).trim()
        if (clean.isEmpty()) return null

        if (type == TextPacket.Type.TIP) {
            if (clean == lastTipText) return null
            lastTipText = clean
            val spans = MinecraftChatFormatter.mergeSpans(
                listOf(ChatSpan("[Action] ", colorRgb = 0xEB5B34, bold = true)) +
                    MinecraftChatFormatter.parseLegacy(styled, bedrockPalette = true)
            )
            return "[Action] $clean" to spans
        }

        val sourceRaw = packet.sourceName.orEmpty().trim()
        val sourceClean = stripMinecraftCodes(sourceRaw).trim()
        if (sourceClean.isNotEmpty()) {
            if (type == TextPacket.Type.CHAT && !clean.startsWith("<$sourceClean>") && !clean.startsWith("$sourceClean:")) {
                val combined = "<$sourceRaw§r> $styled"
                return "<$sourceClean> $clean" to MinecraftChatFormatter.parseLegacy(combined, bedrockPalette = true)
            }
            if (type == TextPacket.Type.WHISPER && !clean.startsWith("$sourceClean whispers:") && !clean.startsWith("<$sourceClean>")) {
                val combined = "$sourceRaw§r whispers: $styled"
                return "$sourceClean whispers: $clean" to MinecraftChatFormatter.parseLegacy(combined, bedrockPalette = true)
            }
        }
        return clean to MinecraftChatFormatter.parseLegacy(styled, bedrockPalette = true)
    }

    private fun parseBedrockRawText(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return raw
        return runCatching {
            val sb = StringBuilder()
            fun extractElement(elem: Any?) {
                when (elem) {
                    is String -> sb.append(elem)
                    is JSONArray -> {
                        for (i in 0 until elem.length()) {
                            extractElement(elem.opt(i))
                        }
                    }
                    is JSONObject -> {
                        when {
                            elem.has("rawtext") && !elem.isNull("rawtext") -> {
                                extractElement(elem.opt("rawtext"))
                            }
                            elem.has("text") && !elem.isNull("text") -> {
                                sb.append(elem.optString("text"))
                            }
                            elem.has("translate") && !elem.isNull("translate") -> {
                                val key = elem.optString("translate")
                                val args = mutableListOf<String>()
                                val withVal = elem.opt("with")
                                when (withVal) {
                                    is JSONArray -> {
                                        for (i in 0 until withVal.length()) {
                                            val item = withVal.opt(i)
                                            args.add(if (item is String) item else parseBedrockRawText(item.toString()))
                                        }
                                    }
                                    is JSONObject -> {
                                        val rawArr = withVal.optJSONArray("rawtext")
                                        if (rawArr != null) {
                                            for (i in 0 until rawArr.length()) {
                                                val item = rawArr.opt(i)
                                                args.add(if (item is String) item else parseBedrockRawText(item.toString()))
                                            }
                                        } else {
                                            args.add(parseBedrockRawText(withVal.toString()))
                                        }
                                    }
                                    is String -> args.add(withVal)
                                }
                                sb.append(resolveBedrockTranslation(key, args))
                            }
                        }
                        if (elem.has("extra") && !elem.isNull("extra")) {
                            extractElement(elem.opt("extra"))
                        }
                    }
                }
            }
            if (trimmed.startsWith("[")) extractElement(JSONArray(trimmed))
            else extractElement(JSONObject(trimmed))
            sb.toString().ifBlank { raw }
        }.getOrDefault(raw)
    }

    private fun resolveBedrockTranslation(key: String, params: List<String>): String {
        val cleanedKey = key.removePrefix("%")
        val template = when (cleanedKey) {
            "chat.type.text" -> "<%1\$s> %2\$s"
            "chat.type.announcement" -> "[%1\$s] %2\$s"
            "chat.type.emote" -> "* %1\$s %2\$s"
            "chat.type.admin" -> "[%1\$s: %2\$s]"
            "multiplayer.player.joined" -> "%1\$s joined the game"
            "multiplayer.player.left" -> "%1\$s left the game"
            "commands.message.display.incoming" -> "%1\$s whispers to you: %2\$s"
            "commands.message.display.outgoing" -> "You whisper to %1\$s: %2\$s"
            else -> key
        }
        val cleanParams = params.map { p ->
            if (p.trimStart().startsWith("{")) parseBedrockRawText(p) else p
        }
        var out = template
        for ((idx, arg) in cleanParams.withIndex()) {
            out = out.replace("%${idx + 1}\$s", arg)
        }
        var seqIdx = 0
        out = out.replace(Regex("%s")) {
            val replacement = cleanParams.getOrNull(seqIdx) ?: ""
            seqIdx++
            replacement
        }
        if (out == key && cleanParams.isNotEmpty() && key.contains('.') && !key.contains(' ')) {
            return cleanParams.joinToString(" ").trim()
        }
        return out
    }

    private fun <T : BedrockPacket> updateSerializerIfPresent(
        base: BedrockCodec,
        builder: BedrockCodec.Builder,
        packetClass: Class<T>,
        serializer: BedrockPacketSerializer<T>
    ) {
        if (base.getPacketDefinition(packetClass) != null) {
            builder.updateSerializer(packetClass, serializer)
        }
    }

    private fun makeAndroidSafeCodec(base: BedrockCodec): BedrockCodec {
        val builder = base.toBuilder()
        updateSerializerIfPresent(base, builder, PlayerListPacket::class.java, AndroidSafePlayerListSerializer(base.protocolVersion))
        updateSerializerIfPresent(base, builder, PlayerSkinPacket::class.java, SkipBedrockPacketSerializer())
        updateSerializerIfPresent(base, builder, BiomeDefinitionListPacket::class.java, SkipBedrockPacketSerializer())
        updateSerializerIfPresent(base, builder, CameraInstructionPacket::class.java, SkipBedrockPacketSerializer())
        updateSerializerIfPresent(base, builder, DebugDrawerPacket::class.java, SkipBedrockPacketSerializer())
        updateSerializerIfPresent(base, builder, LocatorBarPacket::class.java, SkipBedrockPacketSerializer())
        return builder.build()
    }

    private class SkipBedrockPacketSerializer<T : BedrockPacket> : BedrockPacketSerializer<T> {
        override fun serialize(buffer: ByteBuf, helper: BedrockCodecHelper, packet: T) {}
        override fun deserialize(buffer: ByteBuf, helper: BedrockCodecHelper, packet: T) {
            if (buffer.isReadable) buffer.skipBytes(buffer.readableBytes())
        }
    }

    private class AndroidSafePlayerListSerializer(
        private val protocolVersion: Int
    ) : BedrockPacketSerializer<PlayerListPacket> {
        override fun serialize(buffer: ByteBuf, helper: BedrockCodecHelper, packet: PlayerListPacket) {}

        override fun deserialize(buffer: ByteBuf, helper: BedrockCodecHelper, packet: PlayerListPacket) {
            try {
                if (protocolVersion >= 2168) {
                    val count = VarInts.readUnsignedInt(buffer)
                    val isV2225Plus = protocolVersion >= 2225
                    for (i in 0 until count) {
                        if (!buffer.isReadable) break
                        val action = if (VarInts.readUnsignedInt(buffer) == 1) {
                            PlayerListPacket.Action.ADD
                        } else {
                            PlayerListPacket.Action.REMOVE
                        }
                        buffer.readUnsignedByte() // legacy discarded action byte
                        if (action == PlayerListPacket.Action.ADD) {
                            val uuid = helper.readUuid(buffer)
                            val entry = PlayerListPacket.Entry(uuid)
                            entry.action = action
                            entry.entityId = VarInts.readLong(buffer)
                            entry.setName(helper.readString(buffer))
                            entry.xuid = helper.readString(buffer)
                            if (isV2225Plus) helper.readString(buffer) // top-level playFabId
                            entry.platformChatId = helper.readString(buffer)
                            buffer.readIntLE() // buildPlatform
                            skipSkinV2168Plus(buffer, helper, hasPlayFabInsideSkin = !isV2225Plus)
                            entry.isTeacher = buffer.readBoolean()
                            entry.isHost = buffer.readBoolean()
                            entry.isSubClient = buffer.readBoolean()
                            buffer.readIntLE() // ARGB color (skipped to avoid java.awt.Color on Android)
                            packet.entries.add(entry)
                        } else {
                            val entry = PlayerListPacket.Entry(helper.readUuid(buffer))
                            entry.action = action
                            packet.entries.add(entry)
                        }
                    }
                } else {
                    val ord = buffer.readUnsignedByte().toInt()
                    val action = PlayerListPacket.Action.values().getOrElse(ord) { PlayerListPacket.Action.ADD }
                    packet.action = action
                    val count = VarInts.readUnsignedInt(buffer)
                    for (i in 0 until count) {
                        if (!buffer.isReadable) break
                        if (action == PlayerListPacket.Action.ADD) {
                            val entry = PlayerListPacket.Entry(helper.readUuid(buffer))
                            entry.action = action
                            entry.entityId = VarInts.readLong(buffer)
                            entry.setName(helper.readString(buffer))
                            entry.xuid = helper.readString(buffer)
                            entry.platformChatId = helper.readString(buffer)
                            buffer.readIntLE() // buildPlatform
                            helper.readSkin(buffer)
                            entry.isTeacher = buffer.readBoolean()
                            entry.isHost = buffer.readBoolean()
                            entry.isSubClient = buffer.readBoolean()
                            buffer.readIntLE() // ARGB color (skipped to avoid java.awt.Color on Android)
                            packet.entries.add(entry)
                        } else {
                            val entry = PlayerListPacket.Entry(helper.readUuid(buffer))
                            entry.action = action
                            packet.entries.add(entry)
                        }
                    }
                }
            } catch (_: Throwable) {
                // Keep all player entries already parsed; discard trailing bytes safely.
            } finally {
                if (buffer.isReadable) buffer.skipBytes(buffer.readableBytes())
            }
        }

        private fun skipImage(buffer: ByteBuf) {
            buffer.readIntLE() // width
            buffer.readIntLE() // height
            val len = VarInts.readUnsignedInt(buffer)
            if (len > 0) buffer.skipBytes(len)
        }

        private fun skipSkinV2168Plus(
            buffer: ByteBuf,
            helper: BedrockCodecHelper,
            hasPlayFabInsideSkin: Boolean
        ) {
            helper.readString(buffer) // skinId
            if (hasPlayFabInsideSkin) helper.readString(buffer) // playFabId
            helper.readString(buffer) // skinResourcePatch
            skipImage(buffer) // skinData
            val animCount = VarInts.readUnsignedInt(buffer)
            repeat(animCount) {
                skipImage(buffer)
                VarInts.readUnsignedInt(buffer) // textureType
                buffer.readFloatLE() // frames
                VarInts.readUnsignedInt(buffer) // expressionType
            }
            skipImage(buffer) // capeData
            helper.readString(buffer) // geometryData
            repeat(4) { helper.readString(buffer) } // geometryDataEngineVersion, animationData, capeId, fullSkinId
            buffer.readUnsignedByte() // armSize
            buffer.readIntLE() // skinColor (skipped to avoid java.awt.Color)
            val personaCount = VarInts.readUnsignedInt(buffer)
            repeat(personaCount) {
                helper.readString(buffer) // id
                buffer.readIntLE() // pieceType
                helper.readUuid(buffer) // packUuid
                buffer.readBoolean() // isDefault
                helper.readString(buffer) // productId
            }
            val tintCount = VarInts.readUnsignedInt(buffer)
            repeat(tintCount) {
                helper.readString(buffer) // type
                repeat(4) { buffer.readIntLE() } // 4 fixed ARGB colors
            }
            repeat(5) { buffer.readBoolean() } // isPremium, isPersona, isCapeOnClassic, isPrimaryUser, isOverridingPlayerAppearance
            repeat(2) { helper.readString(buffer) } // isTrusted, trailing string
        }
    }

    fun sendChat(message: String) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        val sess = session
        if (sess == null || !sess.isConnected) {
            callbacks.onChat(ChatLine(plain = "Not connected (Bedrock) — command not sent.", isSystem = true, isError = true))
            return
        }
        scope.launch {
            try {
                if (trimmed.startsWith("/")) {
                    val cmd = CommandRequestPacket()
                    cmd.command = trimmed
                    cmd.commandOriginData = CommandOriginData(CommandOriginType.PLAYER, UUID.randomUUID(), "", 0L)
                    cmd.isInternal = false
                    cmd.version = 52
                    sess.sendPacketImmediately(cmd)
                    log("CMD", "Sent $trimmed")
                    callbacks.onChat(ChatLine(plain = "> $trimmed", isSystem = true))
                } else {
                    val txt = TextPacket()
                    txt.type = TextPacket.Type.CHAT
                    txt.isNeedsTranslation = false
                    txt.sourceName = playerName
                    txt.xuid = playerXuid
                    txt.platformChatId = ""
                    txt.setMessage(trimmed)
                    txt.setFilteredMessage("")
                    sess.sendPacketImmediately(txt)
                    log("CHAT", "Sent: $trimmed")
                }
            } catch (e: Throwable) {
                callbacks.onChat(ChatLine(plain = "Send failed: ${e.message}", isSystem = true, isError = true))
            }
        }
    }

    fun setSneaking(enabled: Boolean) {
        sneaking = enabled
    }

    fun setMovementInput(forward: Float, strafe: Float) {
        val sess = session ?: return
        if (!sess.isConnected) return
        if (runtimeEntityId == 0L && (forward != 0f || strafe != 0f)) {
            val now = System.currentTimeMillis()
            if (now - lastUnloadedMoveWarnMs > 2_000L) {
                lastUnloadedMoveWarnMs = now
                log("MOVE", "Waiting for Bedrock spawn before walking...")
            }
            return
        }
        synchronized(authTickLock) {
            heldForward = forward
            heldStrafe = strafe
            if (forward != 0f || strafe != 0f) {
                activeForward = forward
                activeStrafe = strafe
            } else if (queuedWalkTicks <= 0 && queuedJumpTicks <= 0) {
                activeForward = 0f
                activeStrafe = 0f
                activeMoveLogged = false
            }
        }
    }

    fun moveStep(forward: Float, strafe: Float, jump: Boolean = false) {
        val sess = session ?: return
        if (!sess.isConnected) return
        if (runtimeEntityId == 0L) {
            val now = System.currentTimeMillis()
            if (now - lastUnloadedMoveWarnMs > 2_000L) {
                lastUnloadedMoveWarnMs = now
                log("MOVE", "Waiting for Bedrock spawn before moving...")
            }
            return
        }
        synchronized(authTickLock) {
            if (jump) {
                jumpRequested = true
                jumpGroundY = stats.y
                if (forward != 0f || strafe != 0f) {
                    activeForward = forward
                    activeStrafe = strafe
                }
                log("MOVE", "Jump (Bedrock)")
            } else if (forward != 0f || strafe != 0f) {
                activeForward = forward
                activeStrafe = strafe
                queuedWalkTicks = 5
            }
        }
    }

    fun turn(deltaYaw: Float, deltaPitch: Float) {
        val sess = session ?: return
        if (!sess.isConnected || runtimeEntityId == 0L) return
        synchronized(authTickLock) {
            val nextYaw = ((stats.yaw + deltaYaw + 180f) % 360f + 360f) % 360f - 180f
            val nextPitch = (stats.pitch + deltaPitch).coerceIn(-89f, 89f)
            stats = stats.copy(yaw = nextYaw, pitch = nextPitch)
        }
        callbacks.onStats(stats)
    }

    private fun sendAuthInputTick(sess: BedrockClientSession) {
        val yawRad = Math.toRadians(stats.yaw.toDouble())
        val pitchRad = Math.toRadians(stats.pitch.toDouble())
        val camX = (-sin(yawRad) * cos(pitchRad)).toFloat()
        val camY = (-sin(pitchRad)).toFloat()
        val camZ = (cos(yawRad) * cos(pitchRad)).toFloat()
        // GeyserMC InputCache: analogMoveVector.x > 0 is LEFT, < 0 is RIGHT (opposite of UI activeStrafe)
        val bedrockStrafe = -activeStrafe
        val moveVec = Vector2f.from(bedrockStrafe, activeForward)
        val deltaYOut = if (onGroundState) -0.0784000015258789f else activeDeltaY

        val pkt = PlayerAuthInputPacket().apply {
            rotation = Vector3f.from(stats.pitch, stats.yaw, stats.yaw)
            position = Vector3f.from(stats.x.toFloat(), stats.y.toFloat(), stats.z.toFloat())
            motion = moveVec
            inputMode = InputMode.TOUCH
            playMode = ClientPlayMode.SCREEN
            inputInteractionModel = InputInteractionModel.TOUCH
            interactRotation = Vector2f.from(stats.pitch, stats.yaw)
            tick = ++playerTick
            delta = Vector3f.from(activeDeltaX, deltaYOut, activeDeltaZ)
            analogMoveVector = moveVec
            cameraOrientation = Vector3f.from(camX, camY, camZ)
            rawMoveVector = moveVec
            if (activeForward > 0f) inputData.add(PlayerAuthInputData.UP)
            if (activeForward < 0f) inputData.add(PlayerAuthInputData.DOWN)
            if (activeStrafe < 0f) inputData.add(PlayerAuthInputData.LEFT)
            if (activeStrafe > 0f) inputData.add(PlayerAuthInputData.RIGHT)
            if (onGroundState) {
                inputData.add(PlayerAuthInputData.VERTICAL_COLLISION)
            }
            if (activeHorizCollision) {
                inputData.add(PlayerAuthInputData.HORIZONTAL_COLLISION)
            }
            if (activeJumping) {
                inputData.add(PlayerAuthInputData.JUMPING)
                inputData.add(PlayerAuthInputData.JUMP_DOWN)
                inputData.add(PlayerAuthInputData.JUMP_CURRENT_RAW)
                if (jumpStartPending) {
                    jumpStartPending = false
                    inputData.add(PlayerAuthInputData.START_JUMPING)
                    inputData.add(PlayerAuthInputData.JUMP_PRESSED_RAW)
                }
            } else if (jumpReleasePending) {
                jumpReleasePending = false
                inputData.add(PlayerAuthInputData.JUMP_RELEASED_RAW)
            }
            if (sneaking != lastSneakSent) {
                if (sneaking) {
                    inputData.add(PlayerAuthInputData.START_SNEAKING)
                    inputData.add(PlayerAuthInputData.SNEAK_PRESSED_RAW)
                } else {
                    inputData.add(PlayerAuthInputData.STOP_SNEAKING)
                    inputData.add(PlayerAuthInputData.SNEAK_RELEASED_RAW)
                }
                lastSneakSent = sneaking
            }
            if (sneaking) {
                inputData.add(PlayerAuthInputData.SNEAKING)
                inputData.add(PlayerAuthInputData.SNEAK_DOWN)
                inputData.add(PlayerAuthInputData.SNEAK_CURRENT_RAW)
            }
            if (pendingTeleportAck) {
                pendingTeleportAck = false
                inputData.add(PlayerAuthInputData.HANDLE_TELEPORT)
            }
        }
        sess.sendPacketImmediately(pkt)
    }

    fun submitServerForm(formId: Int, responseJson: String?) {
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            try {
                val pkt = ModalFormResponsePacket().apply {
                    this.formId = formId
                    if (responseJson == null) {
                        this.formData = null
                        this.cancelReason = Optional.of(ModalFormCancelReason.USER_CLOSED)
                    } else {
                        this.formData = responseJson
                        this.cancelReason = Optional.empty()
                    }
                }
                sess.sendPacketImmediately(pkt)
                log("FORM", "Responded to form #$formId (${responseJson ?: "cancelled"})")
            } catch (e: Throwable) {
                log("WARN", "Form response failed: ${e.message}")
            }
        }
    }

    fun selectHotbar(slot: Int) {
        val sess = session ?: return
        if (!sess.isConnected || runtimeEntityId == 0L) return
        val clamped = slot.coerceIn(0, 8)
        currentHotbarSlot = clamped
        scope.launch {
            try {
                val pkt = MobEquipmentPacket().apply {
                    this.runtimeEntityId = this@BedrockClientEngine.runtimeEntityId
                    this.item = hotbarRawItems[clamped] ?: ItemData.AIR
                    this.inventorySlot = clamped
                    this.hotbarSlot = clamped
                    this.containerId = 0
                }
                sess.sendPacket(pkt)
            } catch (_: Throwable) {
            }
        }
    }

    fun useItem() {
        val sess = session ?: return
        if (!sess.isConnected || runtimeEntityId == 0L) return
        scope.launch {
            try {
                val pkt = InventoryTransactionPacket().apply {
                    legacyRequestId = 0
                    transactionType = InventoryTransactionType.ITEM_USE
                    actionType = 1 // click air / use item
                    this.runtimeEntityId = this@BedrockClientEngine.runtimeEntityId
                    blockPosition = Vector3i.ZERO
                    blockFace = 255
                    hotbarSlot = currentHotbarSlot
                    itemInHand = hotbarRawItems[currentHotbarSlot] ?: ItemData.AIR
                    playerPosition = Vector3f.from(stats.x.toFloat(), stats.y.toFloat(), stats.z.toFloat())
                    headPosition = Vector3f.from(stats.x.toFloat(), (stats.y + 1.62).toFloat(), stats.z.toFloat())
                    clickPosition = Vector3f.ZERO
                }
                sess.sendPacketImmediately(pkt)
                log("INV", "Bedrock UseItem (slot $currentHotbarSlot)")
            } catch (e: Throwable) {
                log("WARN", "Bedrock UseItem failed: ${e.message}")
            }
        }
    }

    fun dropHeldItem(fullStack: Boolean = false) {
        dropContainerSlot(0, 36 + currentHotbarSlot, fullStack)
    }

    private fun uiSlotToBedrockInvSlot(uiSlot: Int): Int? = when (uiSlot) {
        in 36..44 -> uiSlot - 36
        in 9..35 -> uiSlot
        else -> null
    }

    fun clickContainerSlot(containerId: Int, slot: Int, rightClick: Boolean = false, shiftClick: Boolean = false) {
        val sess = session ?: return
        if (!sess.isConnected) return
        if (containerId == openContainerId && openContainerId > 0) {
            val raw = openContainerRawItems[slot] ?: return
            scope.launch {
                try {
                    val req = ItemStackRequest(
                        stackRequestCounter.addAndGet(2),
                        arrayOf(
                            TakeAction(
                                raw.count.coerceAtLeast(1),
                                ItemStackRequestSlotData(
                                    ContainerSlotType.LEVEL_ENTITY,
                                    slot,
                                    raw.netId,
                                    FullContainerName(ContainerSlotType.LEVEL_ENTITY, null)
                                ),
                                ItemStackRequestSlotData(
                                    ContainerSlotType.CURSOR,
                                    0,
                                    0,
                                    FullContainerName(ContainerSlotType.CURSOR, null)
                                )
                            )
                        ),
                        emptyArray()
                    )
                    sess.sendPacketImmediately(ItemStackRequestPacket().apply { requests.add(req) })
                    log("INV", "Clicked Bedrock chest slot $slot in #$containerId")
                } catch (e: Throwable) {
                    log("WARN", "Bedrock chest click failed: ${e.message}")
                }
            }
        }
    }

    fun swapInventorySlots(slotA: Int, slotB: Int) {
        val sess = session ?: return
        if (!sess.isConnected) return
        val bedA = uiSlotToBedrockInvSlot(slotA) ?: return
        val bedB = uiSlotToBedrockInvSlot(slotB) ?: return
        val rawA = bagRawItems[bedA]
        val rawB = bagRawItems[bedB]
        scope.launch {
            try {
                val req = ItemStackRequest(
                    stackRequestCounter.addAndGet(2),
                    arrayOf(
                        SwapAction(
                            ItemStackRequestSlotData(
                                ContainerSlotType.HOTBAR_AND_INVENTORY,
                                bedA,
                                rawA?.netId ?: 0,
                                FullContainerName(ContainerSlotType.HOTBAR_AND_INVENTORY, null)
                            ),
                            ItemStackRequestSlotData(
                                ContainerSlotType.HOTBAR_AND_INVENTORY,
                                bedB,
                                rawB?.netId ?: 0,
                                FullContainerName(ContainerSlotType.HOTBAR_AND_INVENTORY, null)
                            )
                        )
                    ),
                    emptyArray()
                )
                sess.sendPacketImmediately(ItemStackRequestPacket().apply { requests.add(req) })
                log("INV", "Bedrock swapped bag slots $bedA <-> $bedB")
            } catch (e: Throwable) {
                log("WARN", "Bedrock swap failed: ${e.message}")
            }
        }
    }

    fun dropContainerSlot(containerId: Int, slot: Int, fullStack: Boolean = false) {
        val sess = session ?: return
        if (!sess.isConnected) return
        val bedSlot = uiSlotToBedrockInvSlot(slot) ?: return
        val raw = bagRawItems[bedSlot] ?: return
        if (raw.isNull || raw.count <= 0) return
        scope.launch {
            try {
                val count = if (fullStack) raw.count else 1
                val req = ItemStackRequest(
                    stackRequestCounter.addAndGet(2),
                    arrayOf(
                        DropAction(
                            count,
                            ItemStackRequestSlotData(
                                ContainerSlotType.HOTBAR_AND_INVENTORY,
                                bedSlot,
                                raw.netId,
                                FullContainerName(ContainerSlotType.HOTBAR_AND_INVENTORY, null)
                            ),
                            false
                        )
                    ),
                    emptyArray()
                )
                sess.sendPacketImmediately(ItemStackRequestPacket().apply { requests.add(req) })
                log("INV", "Bedrock dropped $count from slot $bedSlot")
            } catch (e: Throwable) {
                log("WARN", "Bedrock drop failed: ${e.message}")
            }
        }
    }

    fun closeContainer(containerId: Int) {
        val oldType = openContainerType
        if (openContainerId == containerId || containerId > 0) {
            openContainerId = -1
            openContainerSlots.clear()
            openContainerRawItems.clear()
            callbacks.onOpenContainer(null)
        }
        val sess = session ?: return
        if (!sess.isConnected) return
        scope.launch {
            runCatching {
                sess.sendPacketImmediately(
                    ContainerClosePacket().apply {
                        id = containerId.toByte()
                        isServerInitiated = false
                        type = oldType
                    }
                )
            }
        }
    }

    fun swingArm() {
        val sess = session ?: return
        if (!sess.isConnected || runtimeEntityId == 0L) return
        scope.launch {
            try {
                val pkt = AnimatePacket().apply {
                    this.action = AnimatePacket.Action.SWING_ARM
                    this.runtimeEntityId = this@BedrockClientEngine.runtimeEntityId
                    this.hand = HandSlot.MAINHAND
                }
                sess.sendPacket(pkt)
            } catch (_: Throwable) {
            }
        }
    }

    private fun subChunkKey(cx: Int, sy: Int, cz: Int): Long =
        ((cx.toLong() and 0x1FFFFFL) shl 42) or (((sy + 64).toLong() and 0x3FFL) shl 21) or (cz.toLong() and 0x1FFFFFL)

    private fun decodeBedrockSubChunkFromReader(cx: Int, defaultSy: Int, cz: Int, buf: ByteBuf): Boolean {
        return try {
            if (!buf.isReadable) return false
            val version = buf.readUnsignedByte().toInt()
            if (version != 8 && version != 9) return false
            val storageCount = buf.readUnsignedByte().toInt()
            if (storageCount <= 0 || storageCount > 8) return false
            val sy = if (version == 9) buf.readByte().toInt() else defaultSy
            var layer0Blocks: IntArray? = null
            var layer0SingleId: Int? = null
            for (layer in 0 until storageCount) {
                if (!buf.isReadable) return false
                val header = buf.readUnsignedByte().toInt()
                val isRuntime = (header and 1) != 0
                val bitsPerBlock = header ushr 1
                if (!isRuntime) return false
                if (bitsPerBlock == 0) {
                    val singleId = VarInts.readInt(buf)
                    if (layer == 0) layer0SingleId = singleId
                } else if (bitsPerBlock in 1..16) {
                    val blocksPerWord = 32 / bitsPerBlock
                    val wordCount = (4096 + blocksPerWord - 1) / blocksPerWord
                    if (buf.readableBytes() < wordCount * 4) return false
                    val words = IntArray(wordCount) { buf.readIntLE() }
                    val paletteSize = VarInts.readInt(buf)
                    if (paletteSize <= 0 || paletteSize > 4096) return false
                    val palette = IntArray(paletteSize) { VarInts.readInt(buf) }
                    if (layer == 0) {
                        val mask = (1 shl bitsPerBlock) - 1
                        val blocks = IntArray(4096)
                        for (i in 0 until 4096) {
                            val wordIdx = i / blocksPerWord
                            val bitOff = (i % blocksPerWord) * bitsPerBlock
                            val palIdx = (words[wordIdx] ushr bitOff) and mask
                            blocks[i] = if (palIdx in palette.indices) palette[palIdx] else 0
                        }
                        layer0Blocks = blocks
                    }
                } else {
                    return false
                }
            }
            val key = subChunkKey(cx, sy, cz)
            if (layer0SingleId != null) {
                val playerSy = floor(stats.y).toInt() shr 4
                if (sy > playerSy + 1) {
                    airRuntimeIds.add(layer0SingleId)
                }
                if (layer0SingleId in airRuntimeIds) {
                    subChunks.remove(key)
                } else {
                    subChunks[key] = IntArray(4096) { layer0SingleId }
                }
            } else if (layer0Blocks != null) {
                subChunks[key] = layer0Blocks
            }
            if (subChunks.size > 96) {
                val pcx = floor(stats.x / 16.0).toInt()
                val pcz = floor(stats.z / 16.0).toInt()
                subChunks.keys.removeIf { k ->
                    val rawCx = ((k ushr 42) and 0x1FFFFFL).toInt()
                    val kcx = if ((rawCx and 0x100000) != 0) rawCx or -0x200000 else rawCx
                    val rawCz = (k and 0x1FFFFFL).toInt()
                    val kcz = if ((rawCz and 0x100000) != 0) rawCz or -0x200000 else rawCz
                    abs(kcx - pcx) > 3 || abs(kcz - pcz) > 3
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun getBlockAt(wx: Int, wy: Int, wz: Int): Int? {
        val arr = subChunks[subChunkKey(wx shr 4, wy shr 4, wz shr 4)] ?: return null
        return arr[((wx and 15) shl 8) or ((wz and 15) shl 4) or (wy and 15)]
    }

    private fun isBodyBlockedBedrock(targetX: Double, feetY: Int, targetZ: Double, curX: Double, curZ: Double): Boolean {
        val curMinBx = floor(curX - 0.299).toInt()
        val curMaxBx = floor(curX + 0.299).toInt()
        val curMinBz = floor(curZ - 0.299).toInt()
        val curMaxBz = floor(curZ + 0.299).toInt()
        val offsets = arrayOf(-0.299 to -0.299, -0.299 to 0.299, 0.299 to -0.299, 0.299 to 0.299)
        for (by in feetY..(feetY + 1)) {
            for ((ox, oz) in offsets) {
                val bx = floor(targetX + ox).toInt()
                val bz = floor(targetZ + oz).toInt()
                if (bx in curMinBx..curMaxBx && bz in curMinBz..curMaxBz) continue
                val bid = getBlockAt(bx, by, bz) ?: continue
                if (bid in airRuntimeIds) continue
                val nm = blockNames[bid]?.lowercase().orEmpty()
                if (nm.contains("water") || nm.contains("grass") || nm.contains("flower") || nm.contains("torch") || nm.contains("air")) continue
                return true
            }
        }
        return false
    }

    private fun emitMinimap() {
        if (subChunks.isEmpty()) return
        val px = floor(stats.x).toInt()
        // Bedrock reports eye-level Y (feet + 1.62) in StartGame / MovePlayerPacket
        val feetY = floor(stats.y - 1.62).toInt()
        val pz = floor(stats.z).toInt()

        // Auto-calibrate air ID strictly from feet & head space (never ceiling!)
        getBlockAt(px, feetY, pz)?.let { if (it !in airRuntimeIds) airRuntimeIds.add(it) }
        getBlockAt(px, feetY + 1, pz)?.let { if (it !in airRuntimeIds) airRuntimeIds.add(it) }

        val radius = 18
        val size = radius * 2 + 1
        val slice = mapSliceMode
        val colors = IntArray(size * size)
        val heights = IntArray(size * size)
        val cellTypes = ByteArray(size * size)
        var hasAny = false

        for (dz in -radius..radius) {
            val wz = pz + dz
            val rowOff = (dz + radius) * size
            for (dx in -radius..radius) {
                val wx = px + dx
                val idx = rowOff + dx + radius
                if (slice) {
                    val body = getBlockAt(wx, feetY, wz)
                    val head = getBlockAt(wx, feetY + 1, wz)
                    val bodySolid = body != null && body !in airRuntimeIds
                    val headSolid = head != null && head !in airRuntimeIds
                    if (bodySolid || headSolid) {
                        val wallId = if (bodySolid) body!! else head!!
                        colors[idx] = MinecraftCatalog.simplifiedBedrockWallColor(blockNames[wallId])
                        heights[idx] = feetY + 1
                        cellTypes[idx] = MinecraftCatalog.CELL_WALL
                        hasAny = true
                    } else {
                        val floorId = getBlockAt(wx, feetY - 1, wz)
                        if (floorId != null && floorId !in airRuntimeIds) {
                            val (ct, color) = MinecraftCatalog.simplifiedBedrockFloorColor(blockNames[floorId])
                            colors[idx] = color
                            heights[idx] = feetY - 1
                            cellTypes[idx] = ct
                            hasAny = true
                        } else {
                            var foundY: Int? = null
                            var foundId: Int? = null
                            for (wy in (feetY - 2) downTo (feetY - 8)) {
                                val b = getBlockAt(wx, wy, wz) ?: continue
                                if (b !in airRuntimeIds) {
                                    foundY = wy
                                    foundId = b
                                    break
                                }
                            }
                            if (foundY != null && foundId != null) {
                                val (ct, _) = MinecraftCatalog.simplifiedBedrockFloorColor(blockNames[foundId])
                                colors[idx] = if (ct == MinecraftCatalog.CELL_WATER) 0xFF1D4E9E.toInt() else 0xFF333942.toInt()
                                heights[idx] = foundY
                                cellTypes[idx] = MinecraftCatalog.CELL_LOWER
                                hasAny = true
                            } else {
                                colors[idx] = 0xFF141619.toInt()
                                heights[idx] = feetY - 10
                                cellTypes[idx] = MinecraftCatalog.CELL_VOID
                            }
                        }
                    }
                } else {
                    var found = false
                    for (wy in (feetY + 24) downTo (feetY - 24)) {
                        val bid = getBlockAt(wx, wy, wz) ?: continue
                        if (bid !in airRuntimeIds) {
                            val (ct, color) = MinecraftCatalog.simplifiedBedrockFloorColor(blockNames[bid])
                            colors[idx] = color
                            heights[idx] = wy
                            cellTypes[idx] = ct
                            hasAny = true
                            found = true
                            break
                        }
                    }
                    if (!found) {
                        colors[idx] = 0xFF141619.toInt()
                        heights[idx] = feetY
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
                playerY = feetY,
                sliceMode = slice,
                colors = colors,
                heights = heights,
                cellTypes = cellTypes
            )
        )
    }

    private fun convertBedrockItem(uiSlot: Int, item: ItemData?): InventorySlot? {
        if (item == null || item.isNull || !item.isValid || item.count <= 0) return null
        val ident = item.definition?.identifier.orEmpty()
        if (ident == "minecraft:air") return null
        val display = runCatching { item.tag?.getCompound("display") }.getOrNull()
        val customNameRaw = runCatching { display?.getString("Name")?.takeIf { it.isNotBlank() } }.getOrNull()
        val rawLoreList = runCatching {
            display?.getList("Lore", NbtType.STRING).orEmpty()
        }.getOrDefault(emptyList())
        val lore = mutableListOf<String>()
        val loreSpans = mutableListOf<List<ChatSpan>>()
        for (rawLine in rawLoreList) {
            val cleanLine = MinecraftCatalog.sanitizeUiText(stripMinecraftCodes(rawLine))
            if (cleanLine.isNotEmpty()) {
                lore.add(cleanLine)
                loreSpans.add(
                    MinecraftChatFormatter.parseLegacy(rawLine, bedrockPalette = true).mapNotNull { sp ->
                        val ct = MinecraftCatalog.sanitizeUiText(sp.text)
                        if (ct.isEmpty()) null else sp.copy(text = ct)
                    }
                )
            }
        }
        val enchanted = runCatching {
            item.tag?.containsKey("ench", NbtType.LIST) == true
        }.getOrDefault(false)
        val displaySpans = if (!customNameRaw.isNullOrBlank()) {
            MinecraftChatFormatter.parseLegacy(customNameRaw, bedrockPalette = true).mapNotNull { sp ->
                val ct = MinecraftCatalog.sanitizeUiText(sp.text)
                if (ct.isEmpty()) null else sp.copy(text = ct)
            }
        } else emptyList()
        val prettyName = when {
            !customNameRaw.isNullOrBlank() -> MinecraftCatalog.sanitizeUiText(stripMinecraftCodes(customNameRaw)).ifBlank { "Item" }
            ident.isNotBlank() && !ident.startsWith("minecraft:item_") -> {
                ident.removePrefix("minecraft:").split('_').joinToString(" ") { w ->
                    w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                }
            }
            else -> "Item #${item.definition?.runtimeId ?: 0}"
        }
        val dmg = runCatching { item.damage.coerceAtLeast(item.tag?.getInt("Damage", 0) ?: 0) }.getOrDefault(0)
        val maxDmg = if (dmg > 0) MinecraftCatalog.inferMaxDurability(prettyName) else 0
        return InventorySlot(
            slot = uiSlot,
            itemId = item.definition?.runtimeId ?: 0,
            count = item.count,
            name = prettyName,
            material = ident.removePrefix("minecraft:"),
            displaySpans = displaySpans,
            lore = lore,
            loreSpans = loreSpans,
            enchanted = enchanted,
            damage = dmg,
            maxDamage = maxDmg
        )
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

    private fun startLoops() {
        stopLoops()
        consecutiveReconnectFailures = 0
        radarJob = scope.launch {
            while (isActive) {
                delay(1000L)
                if (!radarPaused && isConnected) {
                    val entList = entities.values.map { it.toRadarEntity() }
                    callbacks.onEntities(entList)
                    logNearbyInteractions(entList)
                    emitMinimap()
                }
            }
        }
        authInputJob = scope.launch {
            val tickNs = 50_000_000L
            var nextTickNs = System.nanoTime() + tickNs
            while (isActive) {
                val nowNs = System.nanoTime()
                val sleepMs = (nextTickNs - nowNs) / 1_000_000L
                if (sleepMs > 0L) {
                    delay(sleepMs)
                }
                val afterNs = System.nanoTime()
                nextTickNs = if (afterNs - nextTickNs > 100_000_000L) afterNs + tickNs else nextTickNs + tickNs
                val s = session
                if (s?.isConnected == true && runtimeEntityId != 0L) {
                    var updatedStats: PlayerStats? = null
                    runCatching {
                        synchronized(authTickLock) {
                            if (abs(velX) < 0.003) velX = 0.0
                            if (abs(velY) < 0.003) velY = 0.0
                            if (abs(velZ) < 0.003) velZ = 0.0

                            val holdingMove = heldForward != 0f || heldStrafe != 0f
                            val f = if (holdingMove) heldForward else if (queuedWalkTicks > 0) activeForward else 0f
                            val st = if (holdingMove) heldStrafe else if (queuedWalkTicks > 0) activeStrafe else 0f
                            val wasOnGround = onGroundState

                            val jumpNow = jumpRequested && onGroundState
                            if (jumpNow) {
                                velY = 0.42
                                jumpGroundY = stats.y
                                onGroundState = false
                                jumpRequested = false
                                activeJumping = true
                                jumpStartPending = true
                            } else if (jumpRequested && !onGroundState) {
                                jumpRequested = false
                            }

                            // Exact ModernInputTransformer math for GeyserMC/Java parity
                            val rawFwd = (if (f > 0f) 1f else 0f) - (if (f < 0f) 1f else 0f)
                            val rawLeft = (if (st < 0f) 1f else 0f) - (if (st > 0f) 1f else 0f)
                            var fwdImp = 0.0
                            var leftImp = 0.0
                            if (rawFwd != 0f || rawLeft != 0f) {
                                val rawLen = hypot(rawLeft, rawFwd)
                                var ix = (rawLeft / rawLen) * 0.98f
                                var iz = (rawFwd / rawLen) * 0.98f
                                if (sneaking) {
                                    ix *= 0.3f
                                    iz *= 0.3f
                                }
                                val sqLen = hypot(ix, iz)
                                if (sqLen > 0f) {
                                    val mx = ix / sqLen
                                    val mz = iz / sqLen
                                    val ax = abs(mx)
                                    val az = abs(mz)
                                    val add = if (az > ax) ax / az else az / ax
                                    val clamped = minOf(sqLen * sqrt(1f + add * add), 1f)
                                    leftImp = (mx * clamped).toDouble()
                                    fwdImp = (mz * clamped).toDouble()
                                }
                            }

                            val moveSpeed = if (wasOnGround) attrMoveSpeed * (0.21600002f / (0.6f * 0.6f * 0.6f)).toDouble() else 0.02
                            val rad = Math.toRadians(stats.yaw.toDouble()).toFloat()
                            val sinY = sin(rad).toDouble()
                            val cosY = cos(rad).toDouble()
                            velX += (leftImp * cosY - fwdImp * sinY) * moveSpeed
                            velZ += (fwdImp * cosY + leftImp * sinY) * moveSpeed

                            val prevX = stats.x
                            val prevY = stats.y
                            val prevZ = stats.z
                            val feetY = floor(prevY - 1.62).toInt()
                            var hColl = false
                            val targetX = prevX + velX
                            val nextX = if (velX != 0.0 && isBodyBlockedBedrock(targetX, feetY, prevZ, prevX, prevZ)) {
                                velX = 0.0
                                hColl = true
                                prevX
                            } else targetX

                            val targetZ = prevZ + velZ
                            val nextZ = if (velZ != 0.0 && isBodyBlockedBedrock(nextX, feetY, targetZ, nextX, prevZ)) {
                                velZ = 0.0
                                hColl = true
                                prevZ
                            } else targetZ
                            activeHorizCollision = hColl

                            var nextY = prevY
                            if (!onGroundState) {
                                val candY = prevY + velY
                                if (velY < 0.0 && candY <= jumpGroundY) {
                                    nextY = jumpGroundY
                                    velY = 0.0
                                    onGroundState = true
                                    activeJumping = false
                                    jumpReleasePending = true
                                } else {
                                    nextY = candY
                                    velY = (velY - 0.08) * 0.98
                                }
                            }

                            activeForward = f
                            activeStrafe = st
                            activeDeltaX = (nextX - prevX).toFloat()
                            activeDeltaY = if (onGroundState) -0.0784000015258789f else (nextY - prevY).toFloat()
                            activeDeltaZ = (nextZ - prevZ).toFloat()

                            if ((f != 0f || st != 0f) && !activeMoveLogged) {
                                activeMoveLogged = true
                                log("MOVE", "Walking Bedrock (fwd=$f, strafe=$st) from (${prevX.toInt()}, ${prevY.toInt()}, ${prevZ.toInt()})")
                            }

                            if (nextX != prevX || nextY != prevY || nextZ != prevZ) {
                                stats = stats.copy(x = nextX, y = nextY, z = nextZ)
                                updatedStats = stats
                            }
                            sendAuthInputTick(s)

                            val drag = if (wasOnGround) 0.546 else 0.91
                            velX *= drag
                            velZ *= drag
                            if (abs(velX) < 0.003) velX = 0.0
                            if (abs(velZ) < 0.003) velZ = 0.0

                            if (!holdingMove && queuedWalkTicks > 0) {
                                queuedWalkTicks--
                            }
                            if (f == 0f && st == 0f && velX == 0.0 && velZ == 0.0) {
                                activeMoveLogged = false
                            }
                        }
                    }
                    updatedStats?.let { callbacks.onStats(it) }
                }
            }
        }
        antiAfkJob = scope.launch {
            while (isActive) {
                delay(45_000L)
                if (afkSettings.antiAfk && isConnected && runtimeEntityId != 0L) {
                    antiAfkSign = -antiAfkSign
                    turn(antiAfkSign * 8f, 0f)
                    swingArm()
                    log("AFK", "Anti-AFK nudge sent")
                }
            }
        }
        restartCommandLoopJobs()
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
                    while (isActive && isConnected) {
                        sendChat(loop.command)
                        log("LOOP", "Ran '${loop.command}' (every ${loop.intervalSec}s)")
                        delay(delayMs)
                    }
                }
                loopJobs.add(job)
            }
        }
    }

    private fun stopLoops() {
        moveJob?.cancel()
        authInputJob?.cancel()
        antiAfkJob?.cancel()
        radarJob?.cancel()
        moveJob = null
        authInputJob = null
        antiAfkJob = null
        radarJob = null
        synchronized(loopJobs) {
            loopJobs.forEach { it.cancel() }
            loopJobs.clear()
        }
    }

    fun disconnect(reason: String = "Disconnected by user") {
        manualDisconnect = true
        disconnectInternal(reason, isManual = true)
    }

    private fun disconnectInternal(reason: String, isManual: Boolean) {
        if (isManual) manualDisconnect = true
        connectJob?.cancel()
        reconnectJob?.cancel()
        stopLoops()
        cleanupNetty(reason)
    }

    private fun cleanupNetty(reason: String = "Closed") {
        val old = session
        session = null
        val group = eventLoopGroup
        eventLoopGroup = null
        val channel = runCatching { old?.peer?.channel }.getOrNull()
        // Send RakNet DISCONNECTION_NOTIFICATION so the server removes the player immediately,
        // then wait for the channel to fully close BEFORE killing the event loop (otherwise the
        // notification never flushes and the player lingers on the server until timeout).
        runCatching { old?.disconnect(reason) }
        Thread {
            runCatching { channel?.closeFuture()?.await(2_500L) }
            runCatching { Thread.sleep(200L) }
            runCatching { group?.shutdownGracefully(500L, 3_000L, TimeUnit.MILLISECONDS) }
        }.apply { isDaemon = true; name = "bedrock-disconnect" }.start()
    }

    private fun parseEcPublicKey(b64: String): PublicKey {
        val decoded = Base64.decode(b64, Base64.DEFAULT)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decoded))
    }

    private fun deriveBedrockSecretKey(priv: PrivateKey, pub: PublicKey, salt: ByteArray): SecretKey {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(priv)
        ka.doPhase(pub, true)
        val sharedSecret = ka.generateSecret()
        val digest = MessageDigest.getInstance("SHA-256").run {
            update(salt)
            update(sharedSecret)
            digest()
        }
        return SecretKeySpec(digest, "AES")
    }

    private fun createBedrockAesCtrCipher(encrypt: Boolean, secretKey: SecretKey): Cipher {
        val iv = ByteArray(16)
        System.arraycopy(secretKey.encoded, 0, iv, 0, 12)
        iv[15] = 2
        return Cipher.getInstance("AES/CTR/NoPadding").apply {
            init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, secretKey, IvParameterSpec(iv))
        }
    }

    private fun enableBedrockEncryption(sess: BedrockClientSession, secretKey: SecretKey) {
        val pipeline = sess.peer.channel.pipeline()
        if (pipeline.get(BedrockEncryptionEncoder::class.java) != null ||
            pipeline.get(BedrockEncryptionDecoder::class.java) != null
        ) {
            return
        }
        pipeline.addAfter(
            "frame-id-codec",
            BedrockEncryptionEncoder.NAME,
            BedrockEncryptionEncoder(secretKey, createBedrockAesCtrCipher(true, secretKey))
        )
        pipeline.addAfter(
            "frame-id-codec",
            BedrockEncryptionDecoder.NAME,
            BedrockEncryptionDecoder(secretKey, createBedrockAesCtrCipher(false, secretKey))
        )
    }

    private fun createClientDataJwt(
        keyPair: KeyPair,
        server: ServerEntry,
        deviceIdNoDashes: String,
        playFabId: String
    ): String {
        val pubB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        val blankSkin = Base64.encodeToString(ByteArray(64 * 64 * 4) { 0xFF.toByte() }, Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("AnimatedImageData", JSONArray())
            put("ArmSize", "wide")
            put("CapeData", "")
            put("CapeId", "")
            put("CapeImageHeight", 0)
            put("CapeImageWidth", 0)
            put("CapeOnClassicSkin", false)
            put("ClientRandomId", ThreadLocalRandom.current().nextLong())
            put("CompatibleWithClientSideChunkGen", false)
            put("CurrentInputMode", 2)
            put("DefaultInputMode", 2)
            put("DeviceId", deviceIdNoDashes)
            put("DeviceModel", "Android")
            put("DeviceOS", 1)
            put("GameVersion", codec.minecraftVersion)
            put("GuiScale", 0)
            put("LanguageCode", "en_US")
            put("OverrideSkin", false)
            put("PersonaPieces", JSONArray())
            put("PersonaSkin", false)
            put("PieceTintColors", JSONArray())
            put("PlatformOfflineId", "")
            put("PlatformOnlineId", "")
            put("PlayFabId", playFabId)
            put("PremiumSkin", false)
            put("SelfSignedId", playerUuid.toString())
            put("ServerAddress", "${server.host}:${server.port}")
            put("SkinAnimationData", "")
            put("SkinColor", "#0")
            put("SkinData", blankSkin)
            put("SkinGeometryData", Base64.encodeToString("{}".toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            put("SkinGeometryDataEngineVersion", Base64.encodeToString("0.0.0".toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            put("SkinId", "${playerUuid}_Custom")
            put("SkinImageHeight", 64)
            put("SkinImageWidth", 64)
            put("SkinResourcePatch", Base64.encodeToString("{\"geometry\":{\"default\":\"geometry.humanoid.custom\"}}".toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            put("ThirdPartyName", playerName)
            put("ThirdPartyNameOnly", false)
            put("TrustedSkin", false)
            put("UIProfile", 1)
        }
        val jws = JsonWebSignature().apply {
            algorithmHeaderValue = "ES384"
            setHeader(HeaderParameterNames.X509_URL, pubB64)
            setPayload(payload.toString())
            key = keyPair.private
        }
        return jws.compactSerialization
    }
}
