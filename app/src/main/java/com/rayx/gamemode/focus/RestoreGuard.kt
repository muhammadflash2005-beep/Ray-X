package com.rayx.gamemode.focus

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * Persists the pre-session DND filter and policy before changing either.
 * Focus mode suppresses notification interruptions while allowing alarms,
 * media and system sounds. Restore is conditional so user changes win.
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

        val originalFilter = notificationManager.currentInterruptionFilter
        val originalPolicy = notificationManager.notificationPolicy
        val appliedPolicy = NotificationManager.Policy(
            NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or
                NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA or
                NotificationManager.Policy.PRIORITY_CATEGORY_SYSTEM,
            NotificationManager.Policy.PRIORITY_SENDERS_ANY,
            NotificationManager.Policy.PRIORITY_SENDERS_ANY,
            NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
                NotificationManager.Policy.SUPPRESSED_EFFECT_STATUS_BAR or
                NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS or
                NotificationManager.Policy.SUPPRESSED_EFFECT_AMBIENT
        )

        // Commit the complete snapshot before applying any system change.
        val saved = prefs.edit()
            .putInt(KEY_SNAPSHOT, originalFilter)
            .putInt(KEY_ORIGINAL_CATEGORIES, originalPolicy.priorityCategories)
            .putInt(KEY_ORIGINAL_CALL_SENDERS, originalPolicy.priorityCallSenders)
            .putInt(KEY_ORIGINAL_MESSAGE_SENDERS, originalPolicy.priorityMessageSenders)
            .putInt(KEY_ORIGINAL_SUPPRESSED, originalPolicy.suppressedVisualEffects)
            .putInt(KEY_APPLIED_CATEGORIES, appliedPolicy.priorityCategories)
            .putInt(KEY_APPLIED_CALL_SENDERS, appliedPolicy.priorityCallSenders)
            .putInt(KEY_APPLIED_MESSAGE_SENDERS, appliedPolicy.priorityMessageSenders)
            .putInt(KEY_APPLIED_SUPPRESSED, appliedPolicy.suppressedVisualEffects)
            .putInt(KEY_APPLIED_FILTER, NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            .commit()
        if (!saved) return false

        return runCatching {
            notificationManager.setNotificationPolicy(appliedPolicy)
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            true
        }.getOrElse {
            // Best-effort rollback if Android rejects either operation.
            runCatching { notificationManager.setNotificationPolicy(originalPolicy) }
            runCatching { notificationManager.setInterruptionFilter(originalFilter) }
            clearSnapshot()
            false
        }
    }

    fun restoreDndIfUnchanged(): Boolean {
        if (Build.VERSION.SDK_INT < 23 || !prefs.contains(KEY_SNAPSHOT)) return false
        // Keep the snapshot if access was revoked; a later app start can retry
        // after the user grants Notification Policy Access again.
        if (!hasNotificationPolicyAccess()) return false

        val originalFilter = prefs.getInt(KEY_SNAPSHOT, NotificationManager.INTERRUPTION_FILTER_ALL)
        val appliedFilter = prefs.getInt(KEY_APPLIED_FILTER, NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        val currentFilter = notificationManager.currentInterruptionFilter
        val filterStillOurs = currentFilter == appliedFilter

        val currentPolicy = notificationManager.notificationPolicy
        val policyStillOurs =
            currentPolicy.priorityCategories == prefs.getInt(KEY_APPLIED_CATEGORIES, -1) &&
            currentPolicy.priorityCallSenders == prefs.getInt(KEY_APPLIED_CALL_SENDERS, -1) &&
            currentPolicy.priorityMessageSenders == prefs.getInt(KEY_APPLIED_MESSAGE_SENDERS, -1) &&
            currentPolicy.suppressedVisualEffects == prefs.getInt(KEY_APPLIED_SUPPRESSED, -1)

        // Restore each setting independently. If the user changed the DND
        // filter, leave that choice untouched; if the policy is still exactly
        // ours, roll it back so no GameMode policy is left behind.
        val restored = runCatching {
            if (policyStillOurs) {
                val originalPolicy = NotificationManager.Policy(
                    prefs.getInt(KEY_ORIGINAL_CATEGORIES, 0),
                    prefs.getInt(KEY_ORIGINAL_CALL_SENDERS, NotificationManager.Policy.PRIORITY_SENDERS_ANY),
                    prefs.getInt(KEY_ORIGINAL_MESSAGE_SENDERS, NotificationManager.Policy.PRIORITY_SENDERS_ANY),
                    prefs.getInt(KEY_ORIGINAL_SUPPRESSED, 0)
                )
                notificationManager.setNotificationPolicy(originalPolicy)
            }
            if (filterStillOurs) {
                notificationManager.setInterruptionFilter(originalFilter)
            }
            true
        }.getOrDefault(false)

        if (restored) clearSnapshot()
        return restored
    }

    fun hasPendingRestore(): Boolean = prefs.contains(KEY_SNAPSHOT)

    private fun clearSnapshot() {
        prefs.edit()
            .remove(KEY_SNAPSHOT)
            .remove(KEY_APPLIED_FILTER)
            .remove(KEY_ORIGINAL_CATEGORIES)
            .remove(KEY_ORIGINAL_CALL_SENDERS)
            .remove(KEY_ORIGINAL_MESSAGE_SENDERS)
            .remove(KEY_ORIGINAL_SUPPRESSED)
            .remove(KEY_APPLIED_CATEGORIES)
            .remove(KEY_APPLIED_CALL_SENDERS)
            .remove(KEY_APPLIED_MESSAGE_SENDERS)
            .remove(KEY_APPLIED_SUPPRESSED)
            .commit()
    }

    companion object {
        private const val KEY_SNAPSHOT = "dnd_original_filter"
        private const val KEY_APPLIED_FILTER = "dnd_applied_filter"
        private const val KEY_ORIGINAL_CATEGORIES = "dnd_original_categories"
        private const val KEY_ORIGINAL_CALL_SENDERS = "dnd_original_call_senders"
        private const val KEY_ORIGINAL_MESSAGE_SENDERS = "dnd_original_message_senders"
        private const val KEY_ORIGINAL_SUPPRESSED = "dnd_original_suppressed"
        private const val KEY_APPLIED_CATEGORIES = "dnd_applied_categories"
        private const val KEY_APPLIED_CALL_SENDERS = "dnd_applied_call_senders"
        private const val KEY_APPLIED_MESSAGE_SENDERS = "dnd_applied_message_senders"
        private const val KEY_APPLIED_SUPPRESSED = "dnd_applied_suppressed"
    }
}
