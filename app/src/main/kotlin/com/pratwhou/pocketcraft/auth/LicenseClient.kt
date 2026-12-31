package com.pratwhou.pocketcraft.auth

import android.content.Context
import android.provider.Settings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class LicenseCheckResult(
    val valid: Boolean,
    val key: String = "",
    val lifetime: Boolean = false,
    val adFree: Boolean = true,
    val expiresAtMs: Long? = null,
    val durationLabel: String? = null,
    val reason: String? = null,
    val networkError: Boolean = false
)

class LicenseClient(private val context: Context) {

    companion object {
        const val DEFAULT_LICENSE_SERVER = "https://veltafk-license.onrender.com"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    fun getDeviceId(): String {
        return runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().ifBlank { "android-unknown" }
    }

    fun activate(
        serverUrl: String,
        key: String,
        appVersion: String,
        mcUsername: String?
    ): LicenseCheckResult {
        val base = serverUrl.trim().trimEnd('/').ifBlank { DEFAULT_LICENSE_SERVER }
        val payload = buildJsonObject {
            put("key", key.trim().uppercase())
            put("deviceId", getDeviceId())
            put("platform", "android")
            put("appVersion", appVersion)
            if (!mcUsername.isNullOrBlank()) put("mcUsername", mcUsername)
        }.toString()

        return postLicenseRequest("$base/api/activate", payload, key.trim().uppercase())
    }

    fun heartbeat(
        serverUrl: String,
        key: String,
        mcUsername: String?,
        serverHost: String?,
        connectionState: String
    ): LicenseCheckResult {
        val base = serverUrl.trim().trimEnd('/').ifBlank { DEFAULT_LICENSE_SERVER }
        val payload = buildJsonObject {
            put("key", key.trim().uppercase())
            put("deviceId", getDeviceId())
            if (!mcUsername.isNullOrBlank()) put("mcUsername", mcUsername)
            if (!serverHost.isNullOrBlank()) put("serverHost", serverHost)
            put("connectionState", connectionState)
        }.toString()

        return postLicenseRequest("$base/api/heartbeat", payload, key.trim().uppercase())
    }

    fun reportKickEvent(
        serverUrl: String,
        key: String,
        discordTarget: String,
        mcUsername: String?,
        serverHost: String,
        edition: String,
        reason: String,
        sessionDurationSec: Long,
        autoReconnect: Boolean
    ): Pair<Boolean, String> {
        val base = serverUrl.trim().trimEnd('/').ifBlank { DEFAULT_LICENSE_SERVER }
        val payload = buildJsonObject {
            put("key", key.trim().uppercase())
            put("deviceId", getDeviceId())
            if (discordTarget.isNotBlank()) put("discordTarget", discordTarget.trim())
            if (!mcUsername.isNullOrBlank()) put("mcUsername", mcUsername)
            put("serverHost", serverHost)
            put("edition", edition)
            put("reason", reason.take(600))
            put("sessionDurationSec", sessionDurationSec)
            put("autoReconnect", autoReconnect)
        }.toString()
        return runCatching {
            val req = Request.Builder()
                .url("$base/api/event/disconnect")
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                if (resp.isSuccessful && obj?.get("ok")?.jsonPrimitive?.booleanOrNull == true) {
                    val guild = obj["guildName"]?.jsonPrimitive?.content ?: "Discord"
                    true to "Verified! Test DM sent via $guild."
                } else {
                    val err = obj?.get("error")?.jsonPrimitive?.content ?: "HTTP ${resp.code}"
                    false to err
                }
            }
        }.getOrElse { e ->
            false to (e.message ?: "Network error")
        }
    }

    private fun postLicenseRequest(url: String, payload: String, key: String): LicenseCheckResult {
        return try {
            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                val valid = obj?.get("valid")?.jsonPrimitive?.booleanOrNull == true
                val reason = obj?.get("reason")?.jsonPrimitive?.content
                if (resp.isSuccessful && valid) {
                    LicenseCheckResult(
                        valid = true,
                        key = key,
                        lifetime = obj?.get("lifetime")?.jsonPrimitive?.booleanOrNull == true,
                        adFree = obj?.get("adFree")?.jsonPrimitive?.booleanOrNull ?: true,
                        expiresAtMs = obj?.get("expiresAt")?.jsonPrimitive?.longOrNull,
                        durationLabel = obj?.get("durationLabel")?.jsonPrimitive?.content
                    )
                } else {
                    LicenseCheckResult(
                        valid = false,
                        key = key,
                        reason = reason ?: "License rejected (HTTP ${resp.code})"
                    )
                }
            }
        } catch (e: IOException) {
            LicenseCheckResult(
                valid = false,
                key = key,
                reason = "Cannot reach license server (${e.message ?: e.javaClass.simpleName})",
                networkError = true
            )
        } catch (e: Throwable) {
            LicenseCheckResult(
                valid = false,
                key = key,
                reason = e.message ?: e.javaClass.simpleName,
                networkError = true
            )
        }
    }
}
