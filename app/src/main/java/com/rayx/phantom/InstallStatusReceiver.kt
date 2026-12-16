package com.rayx.phantom

import android.content.pm.PackageInstaller
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class InstallStatusReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val userAction = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)

        val text = when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                userAction?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (userAction != null) context.startActivity(userAction)
                "Approve the Android installation prompt to finish updating."
            }
            PackageInstaller.STATUS_SUCCESS -> "NEXORA updated successfully."
            else -> "Installation failed: " + (message ?: "unknown error")
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}
