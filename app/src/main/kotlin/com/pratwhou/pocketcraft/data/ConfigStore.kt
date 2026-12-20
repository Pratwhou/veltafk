package com.pratwhou.pocketcraft.data

import android.content.Context
import com.pratwhou.pocketcraft.model.AppConfig
import com.pratwhou.pocketcraft.model.CachedAuthToken
import com.pratwhou.pocketcraft.model.SavedLicense
import kotlinx.serialization.json.Json
import java.io.File

class ConfigStore(context: Context) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val configFile = File(context.filesDir, "pocketcraft_config.json")
    private val licenseFile = File(context.filesDir, "veltafk_license.json")
    private val authCacheDir = File(context.filesDir, "auth-cache").apply { mkdirs() }

    fun loadLicense(): SavedLicense? {
        return try {
            if (!licenseFile.exists()) return null
            json.decodeFromString(SavedLicense.serializer(), licenseFile.readText())
        } catch (_: Exception) {
            null
        }
    }

    fun saveLicense(license: SavedLicense) {
        try {
            licenseFile.writeText(json.encodeToString(SavedLicense.serializer(), license))
        } catch (_: Exception) {
        }
    }

    fun clearLicense() {
        try {
            licenseFile.delete()
        } catch (_: Exception) {
        }
    }

    fun loadConfig(): AppConfig {
        return try {
            if (!configFile.exists()) {
                val defaults = AppConfig()
                saveConfig(defaults)
                defaults
            } else {
                json.decodeFromString(AppConfig.serializer(), configFile.readText())
            }
        } catch (_: Exception) {
            AppConfig()
        }
    }

    fun saveConfig(config: AppConfig) {
        try {
            configFile.writeText(json.encodeToString(AppConfig.serializer(), config))
        } catch (_: Exception) {
            // Ignore write errors
        }
    }

    private fun tokenFile(accountLabel: String): File {
        val safe = accountLabel.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "default" }
        return File(authCacheDir, "$safe.json")
    }

    fun loadAuthToken(accountLabel: String): CachedAuthToken? {
        return try {
            val file = tokenFile(accountLabel)
            if (!file.exists()) return null
            json.decodeFromString(CachedAuthToken.serializer(), file.readText())
        } catch (_: Exception) {
            null
        }
    }

    fun saveAuthToken(accountLabel: String, token: CachedAuthToken) {
        try {
            tokenFile(accountLabel).writeText(json.encodeToString(CachedAuthToken.serializer(), token))
        } catch (_: Exception) {
            // Ignore write errors
        }
    }

    fun clearAuthToken(accountLabel: String) {
        try {
            tokenFile(accountLabel).delete()
        } catch (_: Exception) {
            // Ignore
        }
    }
}
