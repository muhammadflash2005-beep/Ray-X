package com.rayx.gamemode.focus

import android.content.Context

/** User-invoked focus controls. Does not alter media, alarm, or ringtone volume. */
class FocusController(context: Context) {
    private val guard = RestoreGuard(context)

    fun canControlDoNotDisturb(): Boolean = guard.hasNotificationPolicyAccess()
    fun enableDoNotDisturbForSession(): Boolean = guard.beginDndSession()
    fun restoreSessionSettings(): Boolean = guard.restoreDndIfUnchanged()
    fun hasPendingRestore(): Boolean = guard.hasPendingRestore()
}
