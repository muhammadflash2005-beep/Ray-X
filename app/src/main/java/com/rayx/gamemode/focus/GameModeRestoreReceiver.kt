package com.rayx.gamemode.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restores a pending GameMode DND snapshot after reboot or app replacement. */
class GameModeRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> FocusController(context).restoreSessionSettings()
        }
    }
}
