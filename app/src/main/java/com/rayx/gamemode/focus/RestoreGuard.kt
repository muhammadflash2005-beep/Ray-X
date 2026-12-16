package com.rayx.gamemode.focus

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import org.json.JSONObject

/**
 * Persists the pre-session DND filter before changing it. Restore is conditional:
 * if the user changes the filter while GameMode is active, we leave their choice alone.
 */
class RestoreGuard(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("nexora_game_restore_guard", Context.MODE_PRIVATE)
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun hasNotificationPolicyAccess(): Boolean =
        Build.VERSION.SDK_INT < 23 || notificationManager.isNotificationPolicyAccessGranted

    fun beginDndSession(): Boolean {
        if (Build.VERSION.SDK_INT < 23 || !hasNotificationPolicyAccess()) return false
        if (prefs.contains(KEY_SNAPSHOT)) return true
        val original = notificationManager.currentInterruptionFilter
        // Commit before applying any system change, so process death cannot lose the snapshot.
        val saved = prefs.edit().putInt(KEY_SNAPSHOT, original).putInt(KEY_APPLIED, NotificationManager.INTERRUPTION_FILTER_NONE).commit()
        if (!saved) return false
        return runCatching {
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
            true
        }.getOrElse {
            prefs.edit().remove(KEY_SNAPSHOT).remove(KEY_APPLIED).commit()
            false
        }
    }

    fun restoreDndIfUnchanged(): Boolean {
        if (Build.VERSION.SDK_INT < 23 || !prefs.contains(KEY_SNAPSHOT)) return false
        val original = prefs.getInt(KEY_SNAPSHOT, NotificationManager.INTERRUPTION_FILTER_ALL)
        val applied = prefs.getInt(KEY_APPLIED, NotificationManager.INTERRUPTION_FILTER_NONE)
        val restored = runCatching {
            if (hasNotificationPolicyAccess() && notificationManager.currentInterruptionFilter == applied) {
                notificationManager.setInterruptionFilter(original)
            }
            true
        }.getOrDefault(false)
        if (restored) prefs.edit().remove(KEY_SNAPSHOT).remove(KEY_APPLIED).commit()
        return restored
    }

    fun hasPendingRestore(): Boolean = prefs.contains(KEY_SNAPSHOT)

    companion object {
        private const val KEY_SNAPSHOT = "dnd_original_filter"
        private const val KEY_APPLIED = "dnd_applied_filter"
    }
}
