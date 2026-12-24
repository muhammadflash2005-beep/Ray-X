package com.rayx

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class OutgoingTransferService : Service() {
    private val cancelled = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    @Volatile private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> { paused.set(true); updateNotification("Transfer paused"); publish("Transfer paused"); return START_STICKY }
            ACTION_RESUME -> { paused.set(false); updateNotification("Resuming transfer"); publish("Resuming transfer"); return START_STICKY }
            ACTION_CANCEL -> { cancelled.set(true); paused.set(false); updateNotification("Cancelling transfer"); return START_STICKY }
            ACTION_START -> {
                if (worker?.isAlive == true) return START_STICKY
                cancelled.set(false)
                paused.set(false)
                val host = intent.getStringExtra(EXTRA_HOST).orEmpty()
                val mode = if (intent.getStringExtra(EXTRA_MODE) == "zerotier") ConnectionMode.ZEROTIER else ConnectionMode.LOCAL
                val uris = intent.getStringArrayListExtra(EXTRA_URIS).orEmpty().map { Uri.parse(it) }
                val names = intent.getStringArrayListExtra(EXTRA_NAMES).orEmpty()
                startForeground(NOTIFICATION_ID, notification("Preparing transfer"))
                worker = Thread { runQueue(host, mode, uris, names) }.apply { name = "RayX-OutgoingTransfer"; start() }
                return START_NOT_STICKY
            }
            else -> { stopSelf(startId); return START_NOT_STICKY }
        }
    }

    private fun runQueue(host: String, mode: ConnectionMode, uris: List<Uri>, names: List<String>) {
        var completed = 0
        var failure: String? = null
        try {
            if (uris.isEmpty() || uris.size != names.size) throw IllegalArgumentException("Invalid transfer queue.")
            for (index in uris.indices) {
                if (cancelled.get()) break
                while (paused.get() && !cancelled.get()) Thread.sleep(250)
                if (cancelled.get()) break
                val uri = uris[index]
                val name = names[index]
                var result: String
                do {
                    result = sendFile(this, host, uri, mode, shouldStop = {
                        when {
                            cancelled.get() -> "cancel"
                            paused.get() -> "pause"
                            else -> null
                        }
                    }) { sent, total ->
                        val fraction = if (total > 0L) sent.toFloat() / total.toFloat() else 0f
                        val overall = (index.toFloat() + fraction) / uris.size.toFloat()
                        publish("Sending " + (index + 1) + "/" + uris.size + ": " + name + " • " + sizeText(sent) + " / " + sizeText(total), overall)
                        updateNotification("Sending " + name, (fraction * 100).toInt())
                    }
                    if (result == "Transfer paused.") {
                        publish("Paused: " + name, index.toFloat() / uris.size.toFloat())
                        updateNotification("Paused: " + name)
                        while (paused.get() && !cancelled.get()) Thread.sleep(250)
                    }
                } while (result == "Transfer paused." && !cancelled.get())
                if (cancelled.get() || result == "Transfer cancelled.") break
                if (!result.startsWith("Sent ")) { failure = name + ": " + result; break }
                RayXTransferHistory.record(this, "sent", "Sent: " + name + " • " + result, fileName = name, uri = uri.toString())
                completed++
            }
            val finalMessage = when {
                cancelled.get() -> "Transfer cancelled. " + completed + " of " + uris.size + " files completed."
                failure != null -> "Transfer stopped: " + failure
                completed == uris.size -> "Transfer complete. Sent " + completed + " file(s)."
                else -> "Transfer stopped. Sent " + completed + " of " + uris.size + " file(s)."
            }
            publish(finalMessage, if (uris.isEmpty()) 0f else completed.toFloat() / uris.size.toFloat(), false)
            updateNotification(finalMessage)
        } catch (e: Exception) {
            val message = "Transfer failed: " + (e.message ?: "unknown error")
            publish(message, 0f, false)
            updateNotification(message)
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun publish(message: String, progress: Float = 0f, active: Boolean = true) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", active)
            .putFloat("progress", progress.coerceIn(0f, 1f)).putString("message", message).apply()
    }

    private fun sizeText(bytes: Long): String {
        if (bytes < 1024L) return bytes.toString() + " B"
        if (bytes < 1024L * 1024L) return "%.1f KB".format(bytes / 1024.0)
        if (bytes < 1024L * 1024L * 1024L) return "%.1f MB".format(bytes / (1024.0 * 1024.0))
        return "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }

    private fun notification(message: String, progress: Int? = null): Notification {
        val channel = "rayx_outgoing"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, "Outgoing transfers", NotificationManager.IMPORTANCE_LOW))
        val pauseAction = if (paused.get()) ACTION_RESUME else ACTION_PAUSE
        val pauseLabel = if (paused.get()) "Resume" else "Pause"
        val pauseIntent = PendingIntent.getService(this, 9101, Intent(this, OutgoingTransferService::class.java).setAction(pauseAction), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cancelIntent = PendingIntent.getService(this, 9102, Intent(this, OutgoingTransferService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, channel).setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Ray-X transfer").setContentText(message).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, pauseLabel, pauseIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
        if (progress != null) builder.setProgress(100, progress.coerceIn(0, 100), false)
        return builder.build()
    }

    private fun updateNotification(message: String, progress: Int? = null) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message, progress))
    }

    override fun onDestroy() { cancelled.set(true); paused.set(false); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val PREFS = "rayx_outgoing_transfer"
        const val ACTION_START = "com.rayx.outgoing.START"
        const val ACTION_PAUSE = "com.rayx.outgoing.PAUSE"
        const val ACTION_RESUME = "com.rayx.outgoing.RESUME"
        const val ACTION_CANCEL = "com.rayx.outgoing.CANCEL"
        const val EXTRA_HOST = "host"
        const val EXTRA_MODE = "mode"
        const val EXTRA_URIS = "uris"
        const val EXTRA_NAMES = "names"
        const val NOTIFICATION_ID = 42
    }
}
