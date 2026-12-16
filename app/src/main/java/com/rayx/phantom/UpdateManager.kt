package com.rayx.phantom

import com.rayx.BuildConfig

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object UpdateManager {
    private const val RELEASES_URL = "https://api.github.com/repos/muhammadflash2005-beep/NEXORA/releases/latest"

    data class Release(val version: String, val apkUrl: String, val notes: String)

    sealed class Result {
        data class Available(val release: Release) : Result()
        data object Current : Result()
        data class Failed(val reason: String) : Result()
    }

    fun check(context: Context, callback: (Result) -> Unit) {
        thread {
            val result = try {
                val connection = URL(RELEASES_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("User-Agent", "NEXORA-Android-Updater")
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()

                val json = JSONObject(body)
                val tag = json.optString("tag_name").removePrefix("v")
                val assets = json.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name") == "app-release.apk") {
                            apkUrl = asset.optString("browser_download_url")
                        }
                    }
                }

                when {
                    apkUrl.isNullOrBlank() -> Result.Failed("The latest release has no signed app-release.apk")
                    compareVersions(tag, BuildConfig.VERSION_NAME) > 0 ->
                        Result.Available(Release(tag, apkUrl!!, json.optString("body")))
                    else -> Result.Current
                }
            } catch (e: Exception) {
                Result.Failed(e.message ?: "Unable to contact GitHub")
            }
            callback(result)
        }
    }

    fun prompt(
        activity: Activity,
        release: Release,
        onDownloadStarted: () -> Unit,
        onProgress: (Long, Long) -> Unit,
        onDownloadComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        AlertDialog.Builder(activity)
            .setTitle("NEXORA update available")
            .setMessage("Version " + release.version + " is ready.\\n\\n" + release.notes.take(500) + "\\n\\nDownload and install?")
            .setNegativeButton("Later", null)
            .setPositiveButton("Update") { _, _ ->
                if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
                    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName))
                    activity.startActivity(intent)
                    AlertDialog.Builder(activity)
                        .setMessage("Allow NEXORA to install updates, then tap Check for Updates again.")
                        .setPositiveButton("OK", null)
                        .show()
                    return@setPositiveButton
                }
                onDownloadStarted()
                downloadAndInstall(activity, release, onProgress, onDownloadComplete, onError)
            }
            .show()
    }

    private fun downloadAndInstall(
        activity: Activity,
        release: Release,
        onProgress: (Long, Long) -> Unit,
        onDownloadComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        thread {
            try {
                val connection = URL(release.apkUrl).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.setRequestProperty("User-Agent", "NEXORA-Android-Updater")
                connection.connect()
                val totalBytes = connection.contentLengthLong
                val installer = activity.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(activity.packageName)
                val sessionId = installer.createSession(params)

                installer.openSession(sessionId).use { session ->
                    session.openWrite("base.apk", 0, totalBytes).use { output ->
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var downloaded = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                downloaded += count
                                activity.runOnUiThread { onProgress(downloaded, totalBytes) }
                            }
                        }
                        session.fsync(output)
                    }
                    activity.runOnUiThread { onDownloadComplete() }
                    val callbackIntent = Intent(activity, InstallStatusReceiver::class.java)
                    val pending = PendingIntent.getBroadcast(
                        activity,
                        sessionId,
                        callbackIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )
                    session.commit(pending.intentSender)
                }
                connection.disconnect()
            } catch (e: Exception) {
                activity.runOnUiThread {
                    onError(e.message ?: "Could not download or install the update.")
                    AlertDialog.Builder(activity)
                        .setTitle("Update failed")
                        .setMessage(e.message ?: "Could not download or install the update.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    private fun compareVersions(first: String, second: String): Int {
        val a = first.split(".").map { it.toIntOrNull() ?: 0 }
        val b = second.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
            if (difference != 0) return difference
        }
        return 0
    }
}
