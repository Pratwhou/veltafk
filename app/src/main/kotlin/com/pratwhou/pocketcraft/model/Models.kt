package com.pratwhou.pocketcraft.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ServerEdition {
    JAVA,
    BEDROCK
}

@Serializable
data class ServerEntry(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val host: String,
    val port: Int = 25565,
    val edition: ServerEdition = ServerEdition.JAVA,
    val accountLabel: String = "main-account"
)

@Serializable
data class AfkSettings(
    val autoReconnect: Boolean = true,
    val reconnectDelaySec: Int = 10,
    val antiAfk: Boolean = false,
    val autoEat: Boolean = true,
    val autoWelcome: Boolean = true,
    val lowHpDisconnect: Boolean = false,
    val lowHpThreshold: Int = 6,
    val keywordAlert: Boolean = false,
    val keywords: List<String> = listOf("admin", "mod", "whisper"),
    val logNearbyPlayers: Boolean = true,
    val nearbyLogRadius: Int = 12,
    val logInteractions: Boolean = true,
    val discordKickDm: Boolean = false,
    val discordNotifyTarget: String = "",
    val discordVerified: Boolean = false,
    val discordVerifiedTarget: String = "",
    val autoJoinEnabled: Boolean = false,
    val autoJoinCommand: String = "",
    val autoJoinDelaySec: Int = 3,
    val afkTimerMinutes: Int = 0,
    val chatTimestamps: Boolean = false,
    val autoReplyEnabled: Boolean = false,
    val autoReplyTrigger: String = "",
    val autoReplyResponse: String = ""
)

@Serializable
data class SavedAccount(
    val label: String,
    val edition: ServerEdition = ServerEdition.JAVA,
    val username: String? = null
)

@Serializable
data class CommandLoop(
    val id: String = UUID.randomUUID().toString(),
    val command: String,
    val intervalSec: Int = 60,
    val enabled: Boolean = true
)

@Serializable
data class AppConfig(
    val accounts: List<SavedAccount> = emptyList(),
    val servers: List<ServerEntry> = listOf(
        ServerEntry(
            id = "sample-smp",
            name = "Survival SMP (Java)",
            host = "play.example.net",
            port = 25565,
            accountLabel = "main-account"
        )
    ),
    val macros: List<String> = listOf("/home", "/spawn", "/bal", "/tpa", "/warp"),
    val commandLoops: List<CommandLoop> = emptyList(),
    val afk: AfkSettings = AfkSettings(),
    val darkMode: Boolean = true,
    val themeId: String = "stealth"
)

@Serializable
data class CachedAuthToken(
    val refreshToken: String,
    val mcAccessToken: String,
    val mcExpiresAtMs: Long,
    val username: String,
    val uuid: String
)

enum class ConnectionState {
    DISCONNECTED,
    AUTHENTICATING,
    CONNECTING,
    ONLINE,
    RECONNECTING
}

data class MsaCodePrompt(
    val userCode: String,
    val verificationUri: String,
    val expiresInSec: Int = 900,
    val edition: ServerEdition = ServerEdition.JAVA
)

data class ChatSpan(
    val text: String,
    val colorRgb: Int? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underlined: Boolean = false,
    val strikethrough: Boolean = false
)

data class ChatLine(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val plain: String,
    val spans: List<ChatSpan> = emptyList(),
    val isSystem: Boolean = false,
    val isError: Boolean = false,
    val keywordHit: String? = null
)

data class PlayerStats(
    val health: Float = 20f,
    val maxHealth: Float = 20f,
    val food: Int = 20,
    val saturation: Float = 5f,
    val x: Double = 0.0,
    val y: Double = 64.0,
    val z: Double = 0.0,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val pingMs: Int? = null
)

data class RadarEntity(
    val id: Int,
    val name: String,
    val isPlayer: Boolean,
    val hostile: Boolean,
    val x: Double,
    val y: Double,
    val z: Double
)

data class InventorySlot(
    val slot: Int,
    val itemId: Int,
    val count: Int,
    val name: String = "",
    val material: String = "",
    val headTextureUrl: String = "",
    val tintRgb: Int? = null,
    val displaySpans: List<ChatSpan> = emptyList(),
    val lore: List<String> = emptyList(),
    val loreSpans: List<List<ChatSpan>> = emptyList(),
    val enchanted: Boolean = false,
    val damage: Int = 0,
    val maxDamage: Int = 0
)

data class PendingTpaPrompt(
    val requester: String,
    val rawText: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class OpenContainer(
    val containerId: Int,
    val title: String,
    val titleSpans: List<ChatSpan> = emptyList(),
    val slotCount: Int,
    val slots: Map<Int, InventorySlot> = emptyMap(),
    val isReadOnly: Boolean = false
)

data class ServerFormPrompt(
    val formId: Int,
    val title: String,
    val content: String = "",
    val buttons: List<String> = emptyList(),
    val isModal: Boolean = false
)

data class MinimapGrid(
    val originX: Int = 0,
    val originZ: Int = 0,
    val size: Int = 0,
    val playerY: Int = 64,
    val sliceMode: Boolean = true,
    val colors: IntArray = IntArray(0),
    val heights: IntArray = IntArray(0),
    val cellTypes: ByteArray = ByteArray(0)
)

data class LogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val level: String = "INFO",
    val message: String
)

data class OnlinePlayer(
    val uuid: String,
    val name: String,
    val displayName: String? = null,
    val pingMs: Int = 0,
    val listed: Boolean = true
)

@Serializable
data class SavedLicense(
    val key: String = "",
    val serverUrl: String = "https://veltafk-license.onrender.com",
    val lifetime: Boolean = false,
    val adFree: Boolean = true,
    val expiresAtMs: Long? = null,
    val durationLabel: String? = null
)

data class LicenseUiState(
    val licensed: Boolean = false,
    val key: String = "",
    val serverUrl: String = "https://veltafk-license.onrender.com",
    val lifetime: Boolean = false,
    val adFree: Boolean = true,
    val expiresAtMs: Long? = null,
    val durationLabel: String? = null,
    val checking: Boolean = false,
    val error: String? = null
)

data class SessionSummary(
    val id: String,
    val server: ServerEntry,
    val connectionState: ConnectionState,
    val statusMessage: String,
    val username: String?,
    val health: Float = 20f,
    val food: Int = 20,
    val pingMs: Int? = null,
    val connectedAtMs: Long? = null,
    val selected: Boolean = false
)

data class RemoteAppConfig(
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "",
    val apkDownloadUrl: String = "",
    val bannerText: String = "",
    val bannerUrl: String = "",
    val changelog: String = "",
    val forceUpdate: Boolean = false,
    val maintenanceMessage: String = ""
)

data class PocketCraftUiState(
    val license: LicenseUiState = LicenseUiState(),
    val freeMode: Boolean = false,
    val config: AppConfig = AppConfig(),
    val remoteConfig: RemoteAppConfig? = null,
    val remoteBannerDismissed: Boolean = false,
    val otaUpdateDismissed: Boolean = false,
    val otaDownloadProgress: Int? = null,
    val otaError: String? = null,
    val activeSessionId: String? = null,
    val sessions: List<SessionSummary> = emptyList(),
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val connectedAtMs: Long? = null,
    val statusMessage: String = "Idle — pick a server to connect",
    val lastError: String? = null,
    val activeServer: ServerEntry? = null,
    val username: String? = null,
    val msaPrompt: MsaCodePrompt? = null,
    val stats: PlayerStats = PlayerStats(),
    val chat: List<ChatLine> = emptyList(),
    val tabSuggestions: List<String> = emptyList(),
    val tabStart: Int = 0,
    val tabLength: Int = 0,
    val tabQuery: String = "",
    val logs: List<LogEntry> = emptyList(),
    val players: List<OnlinePlayer> = emptyList(),
    val entities: List<RadarEntity> = emptyList(),
    val minimap: MinimapGrid = MinimapGrid(),
    val mapSliceMode: Boolean = true,
    val inventory: Map<Int, InventorySlot> = emptyMap(),
    val openContainer: OpenContainer? = null,
    val serverForm: ServerFormPrompt? = null,
    val pendingTpa: PendingTpaPrompt? = null,
    val selectedHotbar: Int = 0,
    val radarPaused: Boolean = false,
    val sneaking: Boolean = false
)
