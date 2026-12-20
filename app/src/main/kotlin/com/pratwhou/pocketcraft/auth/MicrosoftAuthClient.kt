package com.pratwhou.pocketcraft.auth

import com.pratwhou.pocketcraft.data.ConfigStore
import com.pratwhou.pocketcraft.model.CachedAuthToken
import com.pratwhou.pocketcraft.model.MsaCodePrompt
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit

data class MinecraftSessionAuth(
    val username: String,
    val uuid: UUID,
    val accessToken: String
)

/**
 * Pure Android-native OkHttp3 Microsoft OAuth2 Device-Code -> XBL -> XSTS -> Minecraft Java auth.
 * Strictly legitimate Microsoft accounts only (zero offline/cracked mode).
 */
class MicrosoftAuthClient(private val store: ConfigStore) {

    companion object {
        // Official Minecraft / Xbox Live public client ID for device-code auth
        private const val MSA_CLIENT_ID = "00000000402b5328"
        private const val MSA_SCOPE = "service::user.auth.xboxlive.com::MBI_SSL"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val dohHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val fallbackDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (sysErr: UnknownHostException) {
                resolveViaDoh(hostname) ?: throw sysErr
            }
        }
    }

    private val http = OkHttpClient.Builder()
        .dns(fallbackDns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private fun resolveViaDoh(hostname: String): List<InetAddress>? {
        val urls = listOf(
            "https://1.1.1.1/dns-query?name=$hostname&type=A",
            "https://8.8.8.8/resolve?name=$hostname&type=A"
        )
        for (url in urls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-json")
                    .get()
                    .build()
                dohHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) continue
                    val body = resp.body?.string().orEmpty()
                    val answers = json.parseToJsonElement(body).jsonObject["Answer"]?.jsonArray ?: continue
                    val addrs = answers.mapNotNull { elem ->
                        val obj = elem.jsonObject
                        val type = obj["type"]?.jsonPrimitive?.intOrNull
                        val data = obj["data"]?.jsonPrimitive?.content
                        if (type == 1 && !data.isNullOrBlank()) {
                            runCatching { InetAddress.getByName(data) }.getOrNull()
                        } else null
                    }
                    if (addrs.isNotEmpty()) return addrs
                }
            } catch (_: Throwable) {
                // Try next DoH resolver
            }
        }
        return null
    }

    suspend fun authenticate(
        accountLabel: String,
        forceRefresh: Boolean = false,
        onDeviceCode: (MsaCodePrompt) -> Unit
    ): MinecraftSessionAuth {
        val cached = if (!forceRefresh) store.loadAuthToken(accountLabel) else null

        // 1. Reuse still-valid Minecraft token (5-minute buffer)
        if (cached != null && cached.mcExpiresAtMs > System.currentTimeMillis() + 300_000L) {
            return MinecraftSessionAuth(
                username = cached.username,
                uuid = parseUuid(cached.uuid),
                accessToken = cached.mcAccessToken
            )
        }

        // 2. Try silent MSA refresh token if cached
        if (cached != null && cached.refreshToken.isNotBlank()) {
            try {
                val refreshed = refreshMsaToken(cached.refreshToken)
                return exchangeForMinecraft(accountLabel, refreshed.first, refreshed.second)
            } catch (_: Exception) {
                // Fall through to fresh device code flow
            }
        }

        // 3. Fresh Microsoft OAuth2 Device Code flow
        val deviceBody = FormBody.Builder()
            .add("client_id", MSA_CLIENT_ID)
            .add("scope", MSA_SCOPE)
            .add("response_type", "device_code")
            .build()

        val deviceReq = Request.Builder()
            .url("https://login.live.com/oauth20_connect.srf")
            .post(deviceBody)
            .build()

        val deviceJson = executeJson(deviceReq)
        val userCode = deviceJson["user_code"]?.jsonPrimitive?.content
            ?: throw IOException("Microsoft did not return a device code.")
        val deviceCode = deviceJson["device_code"]?.jsonPrimitive?.content
            ?: throw IOException("Microsoft did not return a polling token.")
        val verificationUri = deviceJson["verification_uri"]?.jsonPrimitive?.content
            ?: "https://www.microsoft.com/link"
        val intervalSec = (deviceJson["interval"]?.jsonPrimitive?.intOrNull ?: 5).coerceAtLeast(3)
        val expiresInSec = deviceJson["expires_in"]?.jsonPrimitive?.intOrNull ?: 900

        onDeviceCode(
            MsaCodePrompt(
                userCode = userCode,
                verificationUri = verificationUri,
                expiresInSec = expiresInSec
            )
        )

        val deadlineMs = System.currentTimeMillis() + expiresInSec * 1000L
        while (System.currentTimeMillis() < deadlineMs) {
            delay(intervalSec * 1000L)

            val pollBody = FormBody.Builder()
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .add("client_id", MSA_CLIENT_ID)
                .add("device_code", deviceCode)
                .build()

            val pollReq = Request.Builder()
                .url("https://login.live.com/oauth20_token.srf")
                .post(pollBody)
                .build()

            // Android often pauses background sockets while Chrome is open for sign-in.
            // Treat transient IO/DNS errors during polling as retryable so returning to the app completes login cleanly.
            val pollJson = try {
                executeJson(pollReq, allowHttpError = true)
            } catch (_: IOException) {
                continue
            }
            val err = pollJson["error"]?.jsonPrimitive?.content
            when (err) {
                null -> {
                    val msaAccess = pollJson["access_token"]?.jsonPrimitive?.content
                        ?: throw IOException("Missing Microsoft access token.")
                    val msaRefresh = pollJson["refresh_token"]?.jsonPrimitive?.content ?: ""
                    return exchangeForMinecraft(accountLabel, msaAccess, msaRefresh)
                }
                "authorization_pending", "slow_down" -> continue
                "expired_token" -> throw IOException("Microsoft sign-in code expired. Tap Get New Code.")
                "authorization_declined" -> throw IOException("Microsoft sign-in was cancelled.")
                else -> throw IOException("Microsoft auth error: $err")
            }
        }
        throw IOException("Microsoft sign-in timed out. Tap Get New Code.")
    }

    private fun refreshMsaToken(refreshToken: String): Pair<String, String> {
        val body = FormBody.Builder()
            .add("client_id", MSA_CLIENT_ID)
            .add("refresh_token", refreshToken)
            .add("grant_type", "refresh_token")
            .add("scope", MSA_SCOPE)
            .build()
        val req = Request.Builder()
            .url("https://login.live.com/oauth20_token.srf")
            .post(body)
            .build()
        val res = executeJson(req)
        val access = res["access_token"]?.jsonPrimitive?.content
            ?: throw IOException("Refresh token failed.")
        val nextRefresh = res["refresh_token"]?.jsonPrimitive?.content ?: refreshToken
        return access to nextRefresh
    }

    private fun exchangeForMinecraft(
        accountLabel: String,
        msaAccessToken: String,
        msaRefreshToken: String
    ): MinecraftSessionAuth {
        // Step A: Xbox Live User Token
        val xblPayload = buildJsonObject {
            put("Properties", buildJsonObject {
                put("AuthMethod", "RPS")
                put("SiteName", "user.auth.xboxlive.com")
                put("RpsTicket", msaAccessToken)
            })
            put("RelyingParty", "http://auth.xboxlive.com")
            put("TokenType", "JWT")
        }.toString()

        val xblJson = executeJson(
            Request.Builder()
                .url("https://user.auth.xboxlive.com/user/authenticate")
                .header("Accept", "application/json")
                .post(xblPayload.toRequestBody(JSON_MEDIA))
                .build()
        )
        val xblToken = xblJson["Token"]?.jsonPrimitive?.content
            ?: throw IOException("Xbox Live authentication failed.")
        val uhs = xblJson["DisplayClaims"]?.jsonObject?.get("xui")?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("uhs")?.jsonPrimitive?.content
            ?: throw IOException("Missing Xbox user hash (uhs).")

        // Step B: XSTS Token for Minecraft Services
        val xstsPayload = buildJsonObject {
            put("Properties", buildJsonObject {
                put("SandboxId", "RETAIL")
                put("UserTokens", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(xblToken)) })
            })
            put("RelyingParty", "rp://api.minecraftservices.com/")
            put("TokenType", "JWT")
        }.toString()

        val xstsJson = executeJson(
            Request.Builder()
                .url("https://xsts.auth.xboxlive.com/xsts/authorize")
                .header("Accept", "application/json")
                .post(xstsPayload.toRequestBody(JSON_MEDIA))
                .build()
        )
        val xstsToken = xstsJson["Token"]?.jsonPrimitive?.content
            ?: throw IOException("XSTS authorization failed (check Xbox account age/profile settings).")

        // Step C: Minecraft Java Access Token
        val mcPayload = buildJsonObject {
            put("identityToken", "XBL3.0 x=$uhs;$xstsToken")
        }.toString()

        val mcJson = executeJson(
            Request.Builder()
                .url("https://api.minecraftservices.com/authentication/login_with_xbox")
                .header("Accept", "application/json")
                .post(mcPayload.toRequestBody(JSON_MEDIA))
                .build()
        )
        val mcAccessToken = mcJson["access_token"]?.jsonPrimitive?.content
            ?: throw IOException("Minecraft login failed.")
        val mcExpiresSec = mcJson["expires_in"]?.jsonPrimitive?.intOrNull ?: 86400

        // Step D: Fetch Official Minecraft Profile (verifies account owns Minecraft Java)
        val profileJson = executeJson(
            Request.Builder()
                .url("https://api.minecraftservices.com/minecraft/profile")
                .header("Authorization", "Bearer $mcAccessToken")
                .get()
                .build()
        )
        val rawUuid = profileJson["id"]?.jsonPrimitive?.content
            ?: throw IOException("This Microsoft account does not own Minecraft: Java Edition.")
        val username = profileJson["name"]?.jsonPrimitive?.content
            ?: throw IOException("Could not read Minecraft username.")

        store.saveAuthToken(
            accountLabel,
            CachedAuthToken(
                refreshToken = msaRefreshToken,
                mcAccessToken = mcAccessToken,
                mcExpiresAtMs = System.currentTimeMillis() + mcExpiresSec * 1000L,
                username = username,
                uuid = rawUuid
            )
        )

        return MinecraftSessionAuth(
            username = username,
            uuid = parseUuid(rawUuid),
            accessToken = mcAccessToken
        )
    }

    private fun executeJson(request: Request, allowHttpError: Boolean = false): JsonObject {
        http.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful && !allowHttpError) {
                throw IOException("HTTP ${response.code}: ${bodyStr.take(180)}")
            }
            return json.parseToJsonElement(bodyStr.ifBlank { "{}" }).jsonObject
        }
    }

    private fun parseUuid(raw: String): UUID {
        val clean = raw.replace("-", "")
        return if (clean.length == 32) {
            UUID.fromString(
                "${clean.substring(0, 8)}-${clean.substring(8, 12)}-${clean.substring(12, 16)}-${clean.substring(16, 20)}-${clean.substring(20)}"
            )
        } else {
            UUID.fromString(raw)
        }
    }
}
