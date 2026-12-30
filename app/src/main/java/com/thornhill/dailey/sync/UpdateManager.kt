package com.thornhill.dailey.sync

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.thornhill.dailey.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

data class UpdateCheckResult(
    val update: UpdateInfo? = null,
    val upToDate: Boolean = false,
    val error: String? = null
)

data class UpdateDownloadResult(
    val file: File? = null,
    val error: String? = null
)

object UpdateManager {

    private fun openWithRedirects(startUrl: String, accept: String): HttpURLConnection {
        var current = startUrl
        repeat(8) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 30000
                useCaches = false
                setRequestProperty("User-Agent", "Dailey-Android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", accept)
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Empty redirect location")
                current = URL(URL(current), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    fun checkForUpdate(): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return runCatching {
            conn = openWithRedirects(BuildConfig.UPDATE_URL, "application/json")
            val code = conn!!.responseCode
            if (code == 404) {
                return UpdateCheckResult(error = "No release found (ensure repo is Public)")
            }
            if (code !in 200..299) {
                return UpdateCheckResult(error = "Update check failed ($code)")
            }
            val body = conn!!.inputStream.bufferedReader().use { it.readText() }
            val j = JSONObject(body)
            val remoteCode = j.getInt("versionCode")
            val remoteName = j.optString("versionName", remoteCode.toString())
            val apkUrl = j.getString("apkUrl")
            val notes = j.optString("notes", "")
            if (remoteCode > BuildConfig.VERSION_CODE) {
                UpdateCheckResult(update = UpdateInfo(remoteCode, remoteName, apkUrl, notes))
            } else {
                UpdateCheckResult(upToDate = true)
            }
        }.getOrElse {
            UpdateCheckResult(error = it.message ?: "Network error")
        }.also {
            conn?.disconnect()
        }
    }

    fun downloadApk(
        context: Context,
        info: UpdateInfo,
        onProgress: (Long, Long) -> Unit
    ): UpdateDownloadResult {
        var conn: HttpURLConnection? = null
        return runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val part = File(dir, "dailey-update.apk.part")
            val target = File(dir, "dailey-update.apk")

            conn = openWithRedirects(info.apkUrl, "application/vnd.android.package-archive")
            val code = conn!!.responseCode
            if (code !in 200..299) {
                return UpdateDownloadResult(error = "Download failed (HTTP $code)")
            }
            val total = conn!!.contentLengthLong
            var readTotal = 0L
            var lastEmit = 0L
            val buf = ByteArray(8192)

            conn!!.inputStream.use { input ->
                FileOutputStream(part).use { out ->
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        out.write(buf, 0, n)
                        readTotal += n
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L) {
                            lastEmit = now
                            onProgress(readTotal, total)
                        }
                    }
                    out.flush()
                }
            }
            onProgress(readTotal, total)

            if (part.length() < 100_000L) {
                part.delete()
                return UpdateDownloadResult(error = "Downloaded file is incomplete")
            }

            val header = ByteArray(2)
            FileInputStream(part).use { it.read(header) }
            if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) {
                part.delete()
                return UpdateDownloadResult(error = "Downloaded file is not a valid APK")
            }

            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageArchiveInfo(part.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(part.absolutePath, 0)
            }
            if (pkgInfo != null && pkgInfo.packageName != context.packageName) {
                part.delete()
                return UpdateDownloadResult(error = "Package mismatch in downloaded APK")
            }

            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            UpdateDownloadResult(file = target)
        }.getOrElse {
            UpdateDownloadResult(error = it.message ?: "Download failed")
        }.also {
            conn?.disconnect()
        }
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openUnknownSourcesSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists() || !canInstall(context)) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}
