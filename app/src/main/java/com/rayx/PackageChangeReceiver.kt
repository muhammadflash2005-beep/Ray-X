package com.rayx

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File

class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.data?.schemeSpecificPart ?: return
        val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        if (intent.action == Intent.ACTION_PACKAGE_REMOVED) {
            if (!replacing) File(File(context.filesDir, "app_apk_cache"), "$packageName.apk").delete()
            return
        }
        if (intent.action != Intent.ACTION_PACKAGE_ADDED && intent.action != Intent.ACTION_PACKAGE_REPLACED) return
        val pending = goAsync()
        Thread {
            try { cacheBaseApk(context, packageName) } catch (_: Exception) { }
            finally { pending.finish() }
        }.start()
    }
}

fun cacheBaseApk(context: Context, packageName: String): File? {
    return try {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        val source = info.sourceDir ?: return null
        val dir = File(context.filesDir, "app_apk_cache")
        if (!dir.exists() && !dir.mkdirs()) return null
        val output = File(dir, "$packageName.apk")
        val sourceFile = File(source)
        if (!output.exists() || output.length() != sourceFile.length() || output.lastModified() < sourceFile.lastModified()) {
            sourceFile.inputStream().use { input -> output.outputStream().use { out -> input.copyTo(out) } }
        }
        output
    } catch (_: Exception) { null }
}
