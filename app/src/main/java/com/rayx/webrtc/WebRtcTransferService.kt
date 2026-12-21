package com.rayx.webrtc

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import android.content.Context
import org.webrtc.PeerConnection

/**
 * Owns an active WebRTC session outside the Compose screen lifetime.
 * A foreground data-sync notification and partial wake lock keep transfers
 * alive while the screen is off or the user visits another NEXORA page.
 */
class WebRtcTransferService : Service() {
    data class IncomingFileInfo(val name: String, val size: Long, val mimeType: String)
    inner class LocalBinder : Binder() {
        fun getService(): WebRtcTransferService = this@WebRtcTransferService
    }

    private val binder = LocalBinder()
    private var client: WebRtcTransferClient? = null
    @Volatile private var listener: WebRtcTransferClient.Callbacks? = null
    @Volatile private var sessionActive = false
    @Volatile private var connectionEstablished = false
    @Volatile private var lastStatus = "Transfer service ready."
    @Volatile private var pendingIncoming: IncomingFileInfo? = null
    @Volatile private var lastSavedUri: Uri? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val queueLock = Any()
    private val queuedUris = java.util.ArrayDeque<Uri>()
    @Volatile private var queuedFileCount = 0
    private val mainHandler by lazy { android.os.Handler(mainLooper) }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSession()
            return START_NOT_STICKY
        }
        startForegroundCompat(notification("Preparing peer-to-peer connection"))
        acquireWakeLock()
        return START_NOT_STICKY
    }

    fun setListener(callbacks: WebRtcTransferClient.Callbacks?) {
        listener = callbacks
    }

    fun hasActiveSession(): Boolean = sessionActive
    fun isConnected(): Boolean = connectionEstablished
    fun currentStatus(): String = lastStatus
    fun pendingIncomingFile(): IncomingFileInfo? = pendingIncoming
    fun lastSavedFileUri(): Uri? = lastSavedUri
    fun queuedOutgoingCount(): Int = queuedFileCount

    fun startSender(code: String, turnServers: List<PeerConnectionManager.IceServerConfig>, onRoomReady: () -> Unit) {
        sessionActive = true
        connectionEstablished = false
        try {
            ensureClient().connectAsSender(code, turnServers, onRoomReady)
            updateNotification("Waiting for receiving phone")
        } catch (error: Exception) {
            reportFailure(error.message ?: "Could not start the WebRTC sender.")
        }
    }

    fun startReceiver(code: String, turnServers: List<PeerConnectionManager.IceServerConfig>) {
        sessionActive = true
        connectionEstablished = false
        try {
            ensureClient().connectAsReceiver(code, turnServers)
            updateNotification("Connecting to sender")
        } catch (error: Exception) {
            reportFailure(error.message ?: "Could not start the WebRTC receiver.")
        }
    }

    private fun reportFailure(message: String) {
        sessionActive = false
        connectionEstablished = false
        clearOutgoingQueue()
        runCatching { client?.close() }
        client = null
        updateNotification("Connection failed")
        mainHandler.post { listener?.onFailure(message) }
    }

    fun offerFile(uri: Uri) = offerFiles(listOf(uri))

    fun offerFiles(uris: List<Uri>) {
        require(uris.isNotEmpty()) { "Choose at least one file." }
        synchronized(queueLock) {
            check(queuedFileCount == 0) { "A file queue is already active." }
            queuedUris.clear()
            queuedUris.addAll(uris.drop(1))
            queuedFileCount = uris.size
        }
        try {
            ensureClient().offerFile(uris.first())
            updateNotification("Offering file 1 of " + uris.size)
        } catch (error: Exception) {
            clearOutgoingQueue()
            throw error
        }
    }

    private fun offerNextQueuedFile() {
        val next = synchronized(queueLock) {
            if (queuedUris.isEmpty()) null else queuedUris.removeFirst()
        } ?: return
        try {
            ensureClient().offerFile(next)
            updateNotification("Sending next queued file")
        } catch (error: Exception) {
            clearOutgoingQueue()
            mainHandler.post { listener?.onError(error.message ?: "Could not send the next queued file.") }
        }
    }

    private fun clearOutgoingQueue() {
        synchronized(queueLock) {
            queuedUris.clear()
            queuedFileCount = 0
        }
    }

    fun acceptIncoming(destination: Uri) {
        ensureClient().acceptIncoming(destination)
        pendingIncoming = null
        updateNotification("Receiving file")
    }

    fun rejectIncoming() {
        client?.rejectIncoming()
        pendingIncoming = null
        updateNotification("Incoming file rejected")
    }

    fun cancelTransfer() {
        clearOutgoingQueue()
        client?.cancelTransfer()
        updateNotification("Transfer cancelled")
    }

    fun stopSession() {
        runCatching { client?.close() }
        client = null
        sessionActive = false
        connectionEstablished = false
        lastStatus = "Connection closed."
        pendingIncoming = null
        clearOutgoingQueue()
        listener?.onCancelled()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureClient(): WebRtcTransferClient {
        client?.let { return it }
        return WebRtcTransferClient(applicationContext, object : WebRtcTransferClient.Callbacks {
            override fun onConnected() {
                connectionEstablished = true
                updateNotification("Peer-to-peer connection ready")
                mainHandler.post { listener?.onConnected() }
            }
            override fun onConnectionState(state: PeerConnection.IceConnectionState) {
                if (state == PeerConnection.IceConnectionState.FAILED || state == PeerConnection.IceConnectionState.CLOSED) {
                    connectionEstablished = false
                    sessionActive = false
                    clearOutgoingQueue()
                    client?.close()
                    client = null
                }
                updateNotification("Connection: " + state.name.lowercase())
                mainHandler.post { listener?.onConnectionState(state) }
            }
            override fun onFailure(message: String) {
                sessionActive = false
                connectionEstablished = false
                clearOutgoingQueue()
                client?.close()
                client = null
                updateNotification("Connection failed")
                mainHandler.post { listener?.onFailure(message) }
            }
            override fun onIncomingFile(name: String, size: Long, mimeType: String) {
                pendingIncoming = IncomingFileInfo(name, size, mimeType)
                updateNotification("Incoming file: " + name.take(60))
                mainHandler.post { listener?.onIncomingFile(name, size, mimeType) }
            }
            override fun onProgress(sent: Long, total: Long, receiving: Boolean) {
                val percent = if (total > 0L) ((sent * 100L) / total).toInt().coerceIn(0, 100) else 0
                updateNotification((if (receiving) "Receiving " else "Sending ") + percent + "%", percent)
                mainHandler.post { listener?.onProgress(sent, total, receiving) }
            }
            override fun onSaved(uri: Uri) {
                lastSavedUri = uri
                mainHandler.post { listener?.onSaved(uri) }
            }
            override fun onComplete(name: String, size: Long, sha256: String) {
                pendingIncoming = null
                val hasQueuedFiles = synchronized(queueLock) {
                    if (queuedFileCount > 0) queuedFileCount -= 1
                    queuedFileCount > 0
                }
                updateNotification(if (hasQueuedFiles) "Sending next queued file" else "Transfer verified")
                mainHandler.post { listener?.onComplete(name, size, sha256) }
                if (hasQueuedFiles) offerNextQueuedFile()
            }
            override fun onError(message: String) {
                pendingIncoming = null
                clearOutgoingQueue()
                updateNotification("Transfer error")
                mainHandler.post { listener?.onError(message) }
            }
            override fun onCancelled() {
                pendingIncoming = null
                clearOutgoingQueue()
                updateNotification("Transfer cancelled")
                mainHandler.post { listener?.onCancelled() }
            }
        }).also { client = it }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NEXORA:WebRtcTransfer").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "NEXORA Internet transfers", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String, progress: Int? = null): Notification {
        val stopIntent = Intent(this, WebRtcTransferService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this, 71, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("NEXORA Internet transfer")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", stopPendingIntent)
        if (progress != null) builder.setProgress(100, progress, false)
        return builder.build()
    }

    private fun updateNotification(message: String, progress: Int? = null) {
        lastStatus = message
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification(message, progress))
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        runCatching { client?.close() }
        client = null
        listener = null
        sessionActive = false
        connectionEstablished = false
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.rayx.webrtc.START"
        const val ACTION_STOP = "com.rayx.webrtc.STOP"
        private const val CHANNEL_ID = "nexora_webrtc_transfer"
        private const val NOTIFICATION_ID = 8416
    }
}
