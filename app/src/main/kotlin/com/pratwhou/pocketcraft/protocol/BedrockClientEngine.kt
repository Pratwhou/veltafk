package com.pratwhou.pocketcraft.protocol

import android.content.Context
import android.util.Base64
import com.google.gson.JsonParser
import com.pratwhou.pocketcraft.BuildConfig
import com.pratwhou.pocketcraft.model.AfkSettings
import com.pratwhou.pocketcraft.model.ChatLine
import com.pratwhou.pocketcraft.model.CommandLoop
import com.pratwhou.pocketcraft.model.ConnectionState
import com.pratwhou.pocketcraft.model.LogEntry
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import com.pratwhou.pocketcraft.model.OnlinePlayer
import com.pratwhou.pocketcraft.model.PlayerStats
import com.pratwhou.pocketcraft.model.ServerEntry
import io.netty.bootstrap.Bootstrap
import io.netty.channel.nio.NioEventLoopGroup
import io.netty.channel.socket.nio.NioDatagramChannel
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
import org.cloudburstmc.math.vector.Vector3f
import org.cloudburstmc.netty.channel.raknet.RakChannelFactory
import org.cloudburstmc.netty.channel.raknet.config.RakChannelOption
import org.cloudburstmc.protocol.bedrock.BedrockClientSession
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec
import org.cloudburstmc.protocol.bedrock.codec.v1001.Bedrock_v1001
import org.cloudburstmc.protocol.bedrock.codec.v2168.Bedrock_v2168_hotfix4
import org.cloudburstmc.protocol.bedrock.codec.v2169.Bedrock_v2169
import org.cloudburstmc.protocol.bedrock.codec.v2193.Bedrock_v2193
import org.cloudburstmc.protocol.bedrock.codec.v2225.Bedrock_v2225
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload
import org.cloudburstmc.protocol.bedrock.data.command.CommandOriginData
import org.cloudburstmc.protocol.bedrock.data.command.CommandOriginType
import org.cloudburstmc.protocol.bedrock.netty.initializer.BedrockClientInitializer
import org.cloudburstmc.protocol.bedrock.packet.AvailableCommandsPacket
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacketHandler
import org.cloudburstmc.protocol.bedrock.packet.ClientToServerHandshakePacket
import org.cloudburstmc.protocol.bedrock.packet.CommandRequestPacket
import org.cloudburstmc.protocol.bedrock.packet.DisconnectPacket
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket
import org.cloudburstmc.protocol.bedrock.packet.MovePlayerPacket
import org.cloudburstmc.protocol.bedrock.packet.NetworkSettingsPacket
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket
import org.cloudburstmc.protocol.bedrock.packet.PlayerListPacket
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket
import org.cloudburstmc.protocol.bedrock.packet.ServerToClientHandshakePacket
import org.cloudburstmc.protocol.bedrock.packet.SetLocalPlayerAsInitializedPacket
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket
import org.cloudburstmc.protocol.bedrock.packet.TextPacket
import org.cloudburstmc.protocol.bedrock.util.EncryptionUtils
import org.cloudburstmc.protocol.common.PacketSignal
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.security.KeyPair
import java.security.Signature
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.cos
import kotlin.math.sin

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
        Bedrock_v2193.CODEC,          // 1.26.50 (proto 2193) — native RakNet, squarely inside 26.40–26.71
        Bedrock_v2259.CODEC,          // 1.26.70/26.71 (proto 2259) — latest Geyser codec
        Bedrock_v2225.CODEC,          // 1.26.60 (proto 2225)
        Bedrock_v2169.CODEC,          // 1.26.45 (proto 2169)
        Bedrock_v2168_hotfix4.CODEC,  // 1.26.40–26.44 (proto 2168)
        Bedrock_v1001.CODEC           // 1.26.30 (proto 1001)
    )

    @Volatile private var activeCodecIndex: Int = 0
    private val triedCodecIndices = mutableSetOf<Int>()
    @Volatile private var switchedCodecForRetry: Boolean = false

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
    @Volatile private var runtimeEntityId: Long = 0L
    @Volatile private var playerXuid: String = ""
    @Volatile private var playerName: String = ""
    @Volatile private var playerUuid: UUID = UUID.randomUUID()

    private var stats = PlayerStats()
    private val tabPlayers = ConcurrentHashMap<UUID, OnlinePlayer>()
    private var connectJob: Job? = null
    private var antiAfkJob: Job? = null
    private var reconnectJob: Job? = null
    private val loopJobs = mutableListOf<Job>()
    private var antiAfkSign = 1f
    @Volatile private var availableCommands: List<String> = emptyList()
    @Volatile private var lastAutoWelcomeMs: Long = 0L

    val isConnected: Boolean
        get() = session?.isConnected == true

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
        if (v.isBlank()) return 0 // Default: 1.26.50 (proto 2193)
        return when {
            v.contains("26.60") || v.contains("2225") -> 1
            v.contains("26.50") || v.contains("2193") -> 0
            v.contains("26.45") || v.contains("2169") -> 2
            v.contains("26.40") || v.contains("26.41") || v.contains("26.42") || v.contains("26.43") || v.contains("26.44") || v.contains("2168") -> 3
            v.contains("26.30") || v.contains("1001") -> 4
            else -> 0
        }
    }

    private fun tryNextCodecOnMismatch(reasonText: String): Boolean {
        val lower = reasonText.lowercase()
        val isClientOld = lower.contains("outdated client") || lower.contains("outdated bedrock client") || lower.contains("login_failed_client_old")
        val isServerOld = lower.contains("outdated server") || lower.contains("login_failed_server_old")
        val isVersionHint = lower.contains("supports the following bedrock version") || lower.contains("unsupported protocol")
        if (!isClientOld && !isServerOld && !isVersionHint) return false

        val preferredOrder = when {
            isClientOld -> listOf(1, 2, 0, 3, 4) // Bump up to 26.71 (v2259), then 26.60
            isServerOld -> listOf(3, 4, 5, 0, 2) // Step down toward 26.45/26.40/26.30
            else -> listOf(1, 2, 0, 3, 4, 5)
        }
        val nextIdx = preferredOrder.firstOrNull { it !in triedCodecIndices && it != activeCodecIndex } ?: return false
        activeCodecIndex = nextIdx
        triedCodecIndices.add(nextIdx)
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
        manualDisconnect = false
        switchedCodecForRetry = false
        currentServer = server
        afkSettings = settings
        if (resetCodecSearch) {
            triedCodecIndices.clear()
            activeCodecIndex = 0 // Default: 1.26.50 (proto 2193) — auto-switches on mismatch
            triedCodecIndices.add(activeCodecIndex)
        }
        tabPlayers.clear()
        callbacks.onPlayers(emptyList())
        stats = PlayerStats()

        connectJob = scope.launch {
            try {
                callbacks.onStateChanged(ConnectionState.AUTHENTICATING, "Signing into Xbox Live (Bedrock)...")
                val authFile = File(context.filesDir, "bedrock_auth_${server.accountLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.json")
                val httpClient = MinecraftAuth.createHttpClient()

                val authManager: BedrockAuthManager = if (!forceFreshAuth && authFile.exists()) {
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

                val chain = try {
                    authManager.minecraftCertificateChain.upToDate
                } catch (authErr: Throwable) {
                    val m = authErr.message.orEmpty()
                    if (!forceFreshAuth && (m.contains("401") || m.contains("UNAUTHORIZED", ignoreCase = true) || m.contains("invalid_grant", ignoreCase = true))) {
                        log("AUTH", "Stale Bedrock token ($m) — clearing cache & starting fresh Xbox Live sign-in")
                        runCatching { authFile.delete() }
                        val freshMgr = loginFreshBedrock(httpClient)
                        val freshChain = freshMgr.minecraftCertificateChain.upToDate
                        runCatching { authFile.writeText(BedrockAuthManager.toJson(freshMgr).toString()) }
                        freshChain
                    } else {
                        throw authErr
                    }
                }
                runCatching { authFile.writeText(BedrockAuthManager.toJson(authManager).toString()) }

                callbacks.onMsaCode(null)
                playerName = chain.identityDisplayName ?: "BedrockUser"
                playerXuid = chain.identityXuid ?: ""
                playerUuid = chain.identityUuid ?: UUID.randomUUID()
                val sessionKeyPair = authManager.sessionKeyPair

                log("AUTH", "Bedrock Xbox Live signed in as $playerName (XUID $playerXuid)")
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
                            sess.packetHandler = createPacketHandler(
                                sess = sess,
                                server = server,
                                mojangJwt = chain.mojangJwt,
                                identityJwt = chain.identityJwt,
                                sessionKeyPair = sessionKeyPair
                            )
                            log("NET", "RakNet connected — requesting network settings (proto ${codec.protocolVersion})")
                            val req = RequestNetworkSettingsPacket()
                            req.protocolVersion = codec.protocolVersion
                            sess.sendPacketImmediately(req)
                        }
                    })
                    .connect(remoteAddr)
                    .syncUninterruptibly()
            } catch (e: Throwable) {
                callbacks.onMsaCode(null)
                val msg = e.message ?: e.javaClass.simpleName
                log("ERR", "Bedrock connect failed: $msg")
                callbacks.onChat(ChatLine(plain = "Bedrock Error: $msg", isSystem = true, isError = true))
                callbacks.onStateChanged(ConnectionState.DISCONNECTED, msg)
                cleanupNetty()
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
                    expiresInSec = 900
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
        sess: BedrockClientSession,
        server: ServerEntry,
        mojangJwt: String,
        identityJwt: String,
        sessionKeyPair: KeyPair
    ): BedrockPacketHandler {
        return object : BedrockPacketHandler {
            override fun handle(packet: NetworkSettingsPacket): PacketSignal {
                log("PKT", "NetworkSettings compression=${packet.compressionAlgorithm} -> sending LoginPacket")
                sess.setCompression(packet.compressionAlgorithm)

                val login = LoginPacket()
                login.protocolVersion = codec.protocolVersion
                login.authPayload = CertificateChainPayload(listOf(mojangJwt, identityJwt), AuthType.FULL)
                login.clientJwt = createClientDataJwt(sessionKeyPair, server)
                sess.sendPacketImmediately(login)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ServerToClientHandshakePacket): PacketSignal {
                try {
                    val parts = packet.jwt.split(".")
                    val headerJson = JSONObject(String(Base64.decode(parts[0], Base64.URL_SAFE or Base64.NO_WRAP)))
                    val payloadJson = JSONObject(String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP)))
                    val serverPubKey = EncryptionUtils.parseKey(headerJson.getString("x5u"))
                    val salt = Base64.decode(payloadJson.getString("salt"), Base64.DEFAULT)
                    val secretKey = EncryptionUtils.getSecretKey(sessionKeyPair.private, serverPubKey, salt)
                    sess.enableEncryption(secretKey)
                    sess.sendPacketImmediately(ClientToServerHandshakePacket())
                    log("PKT", "Bedrock encryption enabled")
                } catch (e: Throwable) {
                    log("ERR", "Encryption handshake failed: ${e.message}")
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ResourcePacksInfoPacket): PacketSignal {
                val resp = ResourcePackClientResponsePacket()
                resp.status = ResourcePackClientResponsePacket.Status.HAVE_ALL_PACKS
                sess.sendPacket(resp)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: ResourcePackStackPacket): PacketSignal {
                val resp = ResourcePackClientResponsePacket()
                resp.status = ResourcePackClientResponsePacket.Status.COMPLETED
                sess.sendPacket(resp)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: StartGamePacket): PacketSignal {
                runtimeEntityId = packet.runtimeEntityId
                val pos = packet.playerPosition
                val rot = packet.rotation
                stats = stats.copy(
                    x = pos.x.toDouble(),
                    y = pos.y.toDouble(),
                    z = pos.z.toDouble(),
                    yaw = rot.y,
                    pitch = rot.x
                )
                callbacks.onStats(stats)

                val initPkt = SetLocalPlayerAsInitializedPacket()
                initPkt.runtimeEntityId = runtimeEntityId
                sess.sendPacket(initPkt)

                log("PKT", "Bedrock StartGame received (eid=$runtimeEntityId) -> ONLINE")
                callbacks.onStateChanged(ConnectionState.ONLINE, "Connected (Bedrock) as $playerName", playerName)
                callbacks.onChat(ChatLine(plain = "Joined Bedrock server as $playerName", isSystem = true))
                startLoops()
                return PacketSignal.HANDLED
            }

            override fun handle(packet: PlayStatusPacket): PacketSignal {
                when (packet.status) {
                    PlayStatusPacket.Status.PLAYER_SPAWN -> {
                        if (runtimeEntityId != 0L) {
                            val initPkt = SetLocalPlayerAsInitializedPacket()
                            initPkt.runtimeEntityId = runtimeEntityId
                            sess.sendPacket(initPkt)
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
                val raw = packet.message?.toString().orEmpty()
                val formatted = if (!packet.sourceName.isNullOrBlank() && packet.type == TextPacket.Type.CHAT) {
                    "<${packet.sourceName}> $raw"
                } else {
                    raw
                }
                val clean = formatted.replace(Regex("§[0-9a-fk-or]", RegexOption.IGNORE_CASE), "").trim()
                if (clean.isNotEmpty()) emitIncomingChat(clean)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: PlayerListPacket): PacketSignal {
                if (packet.action == PlayerListPacket.Action.ADD) {
                    for (entry in packet.entries) {
                        val id = entry.uuid ?: continue
                        val name = entry.name?.toString()?.replace(Regex("§[0-9a-fk-or]", RegexOption.IGNORE_CASE), "")?.trim()
                            ?.ifBlank { null } ?: id.toString().take(8)
                        tabPlayers[id] = OnlinePlayer(uuid = id.toString(), name = name, displayName = null, pingMs = 0, listed = true)
                    }
                } else if (packet.action == PlayerListPacket.Action.REMOVE) {
                    for (entry in packet.entries) {
                        entry.uuid?.let { tabPlayers.remove(it) }
                    }
                }
                val sorted = tabPlayers.values.sortedBy { it.name.lowercase() }
                callbacks.onPlayers(sorted)
                return PacketSignal.HANDLED
            }

            override fun handle(packet: MovePlayerPacket): PacketSignal {
                if (packet.runtimeEntityId == runtimeEntityId) {
                    val pos = packet.position
                    val rot = packet.rotation
                    stats = stats.copy(
                        x = pos.x.toDouble(),
                        y = pos.y.toDouble(),
                        z = pos.z.toDouble(),
                        yaw = rot.y,
                        pitch = rot.x
                    )
                    callbacks.onStats(stats)
                }
                return PacketSignal.HANDLED
            }

            override fun handle(packet: DisconnectPacket): PacketSignal {
                val reason = packet.kickMessage?.toString()?.replace(Regex("§[0-9a-fk-or]", RegexOption.IGNORE_CASE), "")?.ifBlank { null }
                    ?: packet.reason?.name ?: "Disconnected"
                handleDisconnected(reason)
                return PacketSignal.HANDLED
            }

            override fun onDisconnect(reason: CharSequence) {
                handleDisconnected(reason.toString().ifBlank { "Connection closed" })
            }
        }
    }

    private fun handleDisconnected(reasonText: String) {
        stopLoops()
        cleanupNetty()
        if (switchedCodecForRetry) return
        if (!manualDisconnect && tryNextCodecOnMismatch(reasonText)) {
            return
        }
        log("DISC", "Bedrock disconnected: $reasonText")
        callbacks.onChat(ChatLine(plain = "Disconnected: $reasonText", isSystem = true, isError = !manualDisconnect))
        if (manualDisconnect) {
            callbacks.onStateChanged(ConnectionState.DISCONNECTED, "Disconnected")
            return
        }
        if (afkSettings.autoReconnect) {
            val delaySec = afkSettings.reconnectDelaySec.coerceIn(3, 120)
            callbacks.onStateChanged(ConnectionState.RECONNECTING, "Reconnecting in ${delaySec}s ($reasonText)")
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(delaySec * 1000L)
                val srv = currentServer
                if (!manualDisconnect && srv != null) {
                    connect(srv, afkSettings, forceFreshAuth = false)
                }
            }
        } else {
            callbacks.onStateChanged(ConnectionState.DISCONNECTED, reasonText)
        }
    }

    private fun emitIncomingChat(plain: String) {
        val hit = if (afkSettings.keywordAlert) {
            val lower = plain.lowercase()
            afkSettings.keywords.firstOrNull { kw -> kw.isNotBlank() && lower.contains(kw.trim().lowercase()) }
        } else null
        callbacks.onChat(ChatLine(plain = plain, keywordHit = hit))
        if (hit != null) callbacks.onAlert("Keyword Alert: $hit", plain.take(120))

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
    }

    fun sendChat(message: String) {
        val sess = session ?: return
        val trimmed = message.trim()
        if (trimmed.isEmpty() || !sess.isConnected) return
        scope.launch {
            try {
                if (trimmed.startsWith("/")) {
                    val cmd = CommandRequestPacket()
                    cmd.command = trimmed
                    cmd.commandOriginData = CommandOriginData(CommandOriginType.PLAYER, playerUuid, "", 0L)
                    cmd.isInternal = false
                    cmd.version = 52
                    sess.sendPacket(cmd)
                } else {
                    val txt = TextPacket()
                    txt.type = TextPacket.Type.CHAT
                    txt.isNeedsTranslation = false
                    txt.sourceName = playerName
                    txt.xuid = playerXuid
                    txt.platformChatId = ""
                    txt.setMessage(trimmed)
                    sess.sendPacket(txt)
                }
            } catch (e: Throwable) {
                callbacks.onChat(ChatLine(plain = "Send failed: ${e.message}", isSystem = true, isError = true))
            }
        }
    }

    fun moveStep(forward: Float, strafe: Float, jump: Boolean = false) {
        val sess = session ?: return
        if (!sess.isConnected || runtimeEntityId == 0L) return
        val speed = 0.35
        val rad = Math.toRadians(stats.yaw.toDouble())
        val dx = (-sin(rad) * forward - cos(rad) * strafe) * speed
        val dz = (cos(rad) * forward - sin(rad) * strafe) * speed
        val dy = if (jump) 0.42 else 0.0
        stats = stats.copy(x = stats.x + dx, y = stats.y + dy, z = stats.z + dz)
        callbacks.onStats(stats)
        sendMovePacket(sess)
    }

    fun turn(deltaYaw: Float, deltaPitch: Float) {
        val sess = session ?: return
        if (!sess.isConnected || runtimeEntityId == 0L) return
        val nextYaw = ((stats.yaw + deltaYaw + 180f) % 360f + 360f) % 360f - 180f
        val nextPitch = (stats.pitch + deltaPitch).coerceIn(-89f, 89f)
        stats = stats.copy(yaw = nextYaw, pitch = nextPitch)
        callbacks.onStats(stats)
        sendMovePacket(sess)
    }

    private fun sendMovePacket(sess: BedrockClientSession) {
        scope.launch {
            try {
                val pkt = MovePlayerPacket()
                pkt.runtimeEntityId = runtimeEntityId
                pkt.position = Vector3f.from(stats.x.toFloat(), stats.y.toFloat(), stats.z.toFloat())
                pkt.rotation = Vector3f.from(stats.pitch, stats.yaw, stats.yaw)
                pkt.mode = MovePlayerPacket.Mode.NORMAL
                pkt.isOnGround = true
                sess.sendPacket(pkt)
            } catch (_: Throwable) {
            }
        }
    }

    private fun startLoops() {
        stopLoops()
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
        antiAfkJob?.cancel()
        antiAfkJob = null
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
        runCatching { old?.disconnect(reason) }
        val group = eventLoopGroup
        eventLoopGroup = null
        runCatching { group?.shutdownGracefully() }
    }

    private fun createClientDataJwt(keyPair: KeyPair, server: ServerEntry): String {
        val pubB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        val header = JSONObject().apply {
            put("alg", "ES384")
            put("x5u", pubB64)
        }
        val blankSkin = Base64.encodeToString(ByteArray(64 * 64 * 4) { 0xFF.toByte() }, Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("ClientRandomId", ThreadLocalRandom.current().nextLong())
            put("CurrentInputMode", 2)
            put("DefaultInputMode", 2)
            put("DeviceId", UUID.randomUUID().toString())
            put("DeviceModel", "Android")
            put("DeviceOS", 1)
            put("GameVersion", codec.minecraftVersion)
            put("GuiScale", 0)
            put("LanguageCode", "en_US")
            put("PlatformOfflineId", "")
            put("PlatformOnlineId", "")
            put("SelfSignedId", playerUuid.toString())
            put("ServerAddress", "${server.host}:${server.port}")
            put("SkinData", blankSkin)
            put("SkinId", "${playerUuid}_Custom")
            put("SkinImageHeight", 64)
            put("SkinImageWidth", 64)
            put("SkinGeometryData", Base64.encodeToString("{}".toByteArray(), Base64.NO_WRAP))
            put("SkinResourcePatch", Base64.encodeToString("{\"geometry\":{\"default\":\"geometry.humanoid.custom\"}}".toByteArray(), Base64.NO_WRAP))
            put("ThirdPartyName", playerName)
            put("ThirdPartyNameOnly", false)
            put("UIProfile", 1)
        }
        val b64Header = Base64.encodeToString(header.toString().toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val b64Payload = Base64.encodeToString(payload.toString().toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val signingInput = "$b64Header.$b64Payload"
        val sig = Signature.getInstance("SHA384withECDSA")
        sig.initSign(keyPair.private)
        sig.update(signingInput.toByteArray(Charsets.UTF_8))
        val rawSig = derToConcat(sig.sign(), 48)
        val b64Sig = Base64.encodeToString(rawSig, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        return "$signingInput.$b64Sig"
    }

    /** Converts ASN.1 DER ECDSA signature into raw R||S format required by JWS ES384. */
    private fun derToConcat(der: ByteArray, keySize: Int): ByteArray {
        val out = ByteArray(keySize * 2)
        if (der.size < 8 || der[0].toInt() != 0x30) return out
        var offset = 2
        if (der[1].toInt() and 0x80 != 0) offset += (der[1].toInt() and 0x7F)
        if (der[offset].toInt() != 0x02) return out
        val rLen = der[offset + 1].toInt() and 0xFF
        val rStart = offset + 2
        val sHeader = rStart + rLen
        val sLen = der[sHeader + 1].toInt() and 0xFF
        val sStart = sHeader + 2

        val rCopy = minOf(rLen, keySize)
        System.arraycopy(der, rStart + rLen - rCopy, out, keySize - rCopy, rCopy)
        val sCopy = minOf(sLen, keySize)
        System.arraycopy(der, sStart + sLen - sCopy, out, keySize * 2 - sCopy, sCopy)
        return out
    }
}
