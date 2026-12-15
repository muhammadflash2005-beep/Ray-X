package com.rayx

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File

/**
 * Package changes are reflected by the app-library fingerprint during the next scan.
 * Older Ray-X versions kept a permanent duplicate APK for every installed package;
 * the new implementation reads the package manager's source APK directly.
 */
class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_REMOVED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        val packageName = intent.data?.schemeSpecificPart ?: return
        // Remove only this package's legacy Ray-X cache copy, never the installed app.
        File(File(context.filesDir, "app_apk_cache"), "$packageName.apk").delete()
    }
}

/** Kept as a compatibility helper; it now returns the installed APK without copying it. */
fun cacheBaseApk(context: Context, packageName: String): File? {
    return try {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        val sourceFile = info.sourceDir?.let(::File) ?: return null
        sourceFile.takeIf { it.isFile && it.canRead() }
    } catch (_: Exception) { null }
}
