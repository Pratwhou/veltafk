package com.pratwhou.pocketcraft.auth

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.pratwhou.pocketcraft.model.RemoteAppConfig
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object RemoteConfigClient {

    fun fetch(serverUrl: String = LicenseClient.DEFAULT_LICENSE_SERVER): RemoteAppConfig? {
        val base = serverUrl.trim().trimEnd('/').ifBlank { LicenseClient.DEFAULT_LICENSE_SERVER }
        return runCatching {
            val conn = (URL("$base/app-config").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            RemoteAppConfig(
                latestVersionCode = json.optInt("latestVersionCode", 0),
                latestVersionName = json.optString("latestVersionName", ""),
                apkDownloadUrl = json.optString("apkDownloadUrl", ""),
                bannerText = json.optString("bannerText", ""),
                bannerUrl = json.optString("bannerUrl", ""),
                changelog = json.optString("changelog", ""),
                forceUpdate = json.optBoolean("forceUpdate", false),
                maintenanceMessage = json.optString("maintenanceMessage", "")
            )
        }.getOrNull()
    }

    fun downloadAndInstallApk(
        context: Context,
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): Result<Unit> = runCatching {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(updatesDir, "veltlauncher-update.apk")
        if (outFile.exists()) outFile.delete()

        val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            throw IllegalStateException("Download failed (HTTP $code)")
        }
        val totalBytes = conn.contentLengthLong
        var downloaded = 0L
        var lastPct = -1

        conn.inputStream.use { input ->
            FileOutputStream(outFile).use { output ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    downloaded += read
                    if (totalBytes > 0L) {
                        val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
        }
        onProgress(100)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }
}
