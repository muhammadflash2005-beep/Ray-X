package com.rayx

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class ReceiveService : Service() {
    private var server: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private data class PendingApproval(val latch: CountDownLatch = CountDownLatch(1), @Volatile var allowed: Boolean? = null)
    private val pendingApprovals = ConcurrentHashMap<String, PendingApproval>()
    private val nsdAdvertiser by lazy { RayXNsdAdvertiser(this) }

    override fun onCreate() {
        super.onCreate()
        startForeground(41, notification("Listening for Ray-X connections and transfers"))
        publishState(0f, "Waiting for incoming files")
        nsdAdvertiser.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ALLOW -> { answerRequest(intent.getStringExtra(EXTRA_REQUEST_ID), true); return START_NOT_STICKY }
            ACTION_DECLINE -> { answerRequest(intent.getStringExtra(EXTRA_REQUEST_ID), false); return START_NOT_STICKY }
        }
        if (running.compareAndSet(false, true)) Thread { listen() }.start()
        return START_STICKY
    }

    private fun listen() {
        try {
            server = ServerSocket(PORT)
            while (running.get()) {
                val socket = server?.accept() ?: break
                Thread { receive(socket) }.start()
            }
        } catch (_: Exception) {
            if (running.get()) publishState(0f, "Receiver stopped. Reopen Ray-X to restart.")
        }
    }

    private fun receive(socket: Socket) {
        socket.use { s ->
            val response = DataOutputStream(s.getOutputStream())
            try {
                s.soTimeout = 70_000
                s.receiveBufferSize = 1024 * 1024
                val input = DataInputStream(BufferedInputStream(s.getInputStream(), 256 * 1024))
                val token = input.readUTF()
                if (token == "RAYX_DISCOVER_V1") {
                    val deviceName = (Build.MODEL ?: "Android device").replace("|", " ").take(40)
                    response.writeUTF("RAYX_HERE|" + deviceName + "|" + BuildConfig.VERSION_NAME)
                    response.flush(); return
                }
                if (token == "RAYX_REQUEST_V2" || token == "RAYX_REQUEST_LOCAL_V1" || token == "RAYX_REQUEST_ZT_V1" || token == "RAYX_PAIR_QR_V1") {
                    val senderName = input.readUTF().replace("|", " ").take(40).ifBlank { "Ray-X device" }
                    val qrPairing = token == "RAYX_PAIR_QR_V1"
                    val qrPrefs = getSharedPreferences("rayx_qr_pairing", MODE_PRIVATE)
                    val connectionMode = if (qrPairing) {
                        val suppliedToken = input.readUTF()
                        val suppliedMode = input.readUTF()
                        val valid = suppliedToken.isNotBlank() &&
                            suppliedToken == qrPrefs.getString("token", null) &&
                            System.currentTimeMillis() < qrPrefs.getLong("expires_at", 0L) &&
                            !qrPrefs.getBoolean("used", false)
                        if (!valid) {
                            response.writeUTF("RAYX_QR_INVALID")
                            response.flush()
                            return
                        }
                        if (suppliedMode == "zerotier") ConnectionMode.ZEROTIER else ConnectionMode.LOCAL
                    } else if (token == "RAYX_REQUEST_ZT_V1") ConnectionMode.ZEROTIER else ConnectionMode.LOCAL
                    val senderIp = s.inetAddress.hostAddress ?: "Unknown"
                    val requestId = java.util.UUID.randomUUID().toString()
                    val pending = PendingApproval()
                    pendingApprovals[requestId] = pending
                    showConnectionRequest(requestId, senderName, senderIp)
                    val decided = pending.latch.await(60, TimeUnit.SECONDS)
                    pendingApprovals.remove(requestId)
                    cancelRequestNotification(requestId)
                    if (!decided || pending.allowed != true) {
                        response.writeUTF(if (decided) "RAYX_DECLINED" else "RAYX_TIMEOUT")
                        response.flush(); return
                    }
                    if (qrPairing) qrPrefs.edit().putBoolean("used", true).remove("token").apply()
                    val receiverIp = s.localAddress.hostAddress ?: ""
                    val receiverName = (Build.MODEL ?: "Android device").replace("|", " ").take(40)
                    getSharedPreferences(peerPrefsName(connectionMode), MODE_PRIVATE).edit().putString("ip", senderIp).putString("name", senderName).putBoolean("session_active", true).apply()
                    response.writeUTF("RAYX_ACCEPT|" + receiverName + "|" + receiverIp + "|" + BuildConfig.VERSION_NAME)
                    response.flush(); return
                }
                if (token == "RAYX_CONNECT_V1") {
                    response.writeUTF("Unsupported transfer version. Reconnect using the latest Ray-X.")
                    response.flush(); return
                }
                val transferMode = when (token) {
                    "RAYX2", "RAYX2_LOCAL", "RAYX3", "RAYX4" -> ConnectionMode.LOCAL
                    "RAYX2_ZT", "RAYX3_ZT", "RAYX4_ZT" -> ConnectionMode.ZEROTIER
                    else -> {
                        response.writeUTF("Unsupported transfer version. Update both Ray-X apps.")
                        response.flush(); return
                    }
                }
                val approvedPeerIp = getSharedPreferences(peerPrefsName(transferMode), MODE_PRIVATE).getString("ip", null)?.substringBefore("%")
                val actualSenderIp = s.inetAddress.hostAddress?.substringBefore("%")
                if (approvedPeerIp.isNullOrBlank() || actualSenderIp != approvedPeerIp) {
                    response.writeUTF("Connection not approved. Ask this device to connect and approve first.")
                    response.flush(); return
                }
                val name = input.readUTF().replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "received_file" }
                val size = input.readLong()
                val resumable = token == "RAYX4" || token == "RAYX4_ZT"
                val expectedSha256 = if (token == "RAYX3" || token == "RAYX3_ZT" || resumable) input.readUTF().lowercase() else null
                if (expectedSha256 != null && !expectedSha256.matches(Regex("[0-9a-f]{64}"))) {
                    response.writeUTF("ERROR: Invalid SHA-256 checksum header."); response.flush(); return
                }
                if (size < 0 || size > MAX_FILE_BYTES) { response.writeUTF("File size is invalid or exceeds the 10 GB limit."); response.flush(); return }
                val dir = getExternalFilesDir("Received") ?: File(filesDir, "Received")
                if (!dir.exists() && !dir.mkdirs()) throw java.io.IOException("Cannot create Received folder")
                var outputFile = uniqueFile(dir, name)
                val tempFile = File(dir, outputFile.name + ".part")
                if (!resumable && tempFile.exists()) tempFile.delete()
                val resumeOffset = if (resumable && tempFile.isFile && tempFile.length() <= size) tempFile.length() else {
                    if (tempFile.exists()) tempFile.delete()
                    0L
                }
                if (resumable) { response.writeLong(resumeOffset); response.flush() }
                val resumePercent = if (size > 0L) ((resumeOffset * 100L) / size).toInt() else 0
                publishState(if (size > 0L) resumeOffset.toFloat() / size.toFloat() else 0f, "Receiving $name • $resumePercent%")
                updateNotification("Receiving " + name, resumeOffset, size)
                FileOutputStream(tempFile, resumable && resumeOffset > 0L).use { fileOut ->
                    BufferedOutputStream(fileOut, 256 * 1024).use { out ->
                        val buffer = ByteArray(256 * 1024)
                        var remaining = size - resumeOffset
                        var received = resumeOffset
                        var lastUiBytes = resumeOffset
                        var lastNotificationBytes = 0L
                        var lastUiNanos = System.nanoTime()
                        var lastNotificationNanos = lastUiNanos
                        while (remaining > 0) {
                            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            if (count < 0) throw java.io.EOFException("Sender disconnected before completion")
                            out.write(buffer, 0, count)
                            remaining -= count
                            received += count
                            val now = System.nanoTime()
                            if (received - lastUiBytes >= 512L * 1024L || now - lastUiNanos >= 250_000_000L || remaining == 0L) {
                                val progress = if (size == 0L) 1f else received.toFloat() / size.toFloat()
                                val percent = (progress * 100).toInt()
                                publishState(progress, "Receiving " + name + " • " + percent + "%")
                                lastUiBytes = received
                                lastUiNanos = now
                            }
                            if (received - lastNotificationBytes >= 1024L * 1024L || now - lastNotificationNanos >= 500_000_000L || remaining == 0L) {
                                val percent = if (size > 0L) ((received * 100L) / size).toInt() else 100
                                updateNotification("Receiving " + name + " • " + percent + "%", received, size)
                                lastNotificationBytes = received
                                lastNotificationNanos = now
                            }
                        }
                        out.flush()
                        fileOut.fd.sync()
                    }
                }
                if (expectedSha256 != null) {
                    val verifier = MessageDigest.getInstance("SHA-256")
                    tempFile.inputStream().buffered(256 * 1024).use { verifyInput ->
                        val verifyBuffer = ByteArray(256 * 1024)
                        while (true) {
                            val count = verifyInput.read(verifyBuffer)
                            if (count < 0) break
                            verifier.update(verifyBuffer, 0, count)
                        }
                    }
                    val actual = verifier.digest().joinToString("") { "%02x".format(it) }
                    if (actual != expectedSha256) {
                        tempFile.delete()
                        throw java.io.IOException("SHA-256 verification failed. The received file was discarded.")
                    }
                }
                if (!tempFile.renameTo(outputFile)) { outputFile = uniqueFile(dir, name); if (!tempFile.renameTo(outputFile)) throw java.io.IOException("Could not finalize received file") }
                val publicUri = ReceivedStorage.publish(this, outputFile)
                response.writeUTF("OK"); response.flush()
                val publicFolder = when {
                    outputFile.extension.lowercase() in listOf("jpg", "jpeg", "png", "gif", "webp") -> "Pictures"
                    outputFile.extension.lowercase() in listOf("mp4", "mkv", "webm", "mov", "3gp") -> "Movies"
                    outputFile.extension.lowercase() in listOf("mp3", "m4a", "aac", "ogg", "wav", "flac") -> "Music"
                    else -> "Downloads"
                }
                val savedMessage = "Received and saved: " + outputFile.name +
                    if (publicUri != null) " • available in " + publicFolder + "/Ray-X" else " • stored in Ray-X app storage"
                publishState(1f, savedMessage)
                val receivedMime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(outputFile.extension.lowercase())
                val peerName = getSharedPreferences(peerPrefsName(transferMode), MODE_PRIVATE).getString("name", null)
                RayXTransferHistory.record(this, "received", savedMessage, fileName = outputFile.name,
                    uri = publicUri?.toString(), mimeType = receivedMime, size = size, peerName = peerName)
                updateNotification("Received: " + outputFile.name, size, size)
            } catch (e: Exception) {
                try { response.writeUTF("ERROR: " + (e.message ?: "file could not be saved")); response.flush() } catch (_: Exception) {}
                publishState(0f, "Receive failed: " + (e.message ?: "unknown error")); updateNotification("A transfer failed")
            }
        }
    }

    private fun showConnectionRequest(id: String, sender: String, senderIp: String) {
        val channel = "rayx_connection_requests"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "Connection requests", NotificationManager.IMPORTANCE_HIGH).apply { description = "Approve or decline incoming Ray-X device connections" }
        )
        val allowIntent = Intent(this, ReceiveService::class.java).setAction(ACTION_ALLOW).putExtra(EXTRA_REQUEST_ID, id)
        val declineIntent = Intent(this, ReceiveService::class.java).setAction(ACTION_DECLINE).putExtra(EXTRA_REQUEST_ID, id)
        val allow = PendingIntent.getService(this, id.hashCode(), allowIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val decline = PendingIntent.getService(this, id.hashCode() xor 0x55AA, declineIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(this, channel).setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Ray-X connection request").setContentText(sender + " (" + senderIp + ") wants to connect")
            .setStyle(NotificationCompat.BigTextStyle().bigText(sender + " at " + senderIp + " wants a two-way Ray-X connection. Allow?"))
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL).setAutoCancel(true)
            .addAction(android.R.drawable.checkbox_on_background, "Allow", allow)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", decline).build()
        getSystemService(NotificationManager::class.java).notify(requestNotificationId(id), note)
    }

    private fun answerRequest(id: String?, allowed: Boolean) {
        if (id == null) return
        pendingApprovals[id]?.let { it.allowed = allowed; it.latch.countDown() }
        cancelRequestNotification(id)
    }
    private fun requestNotificationId(id: String) = id.hashCode()
    private fun cancelRequestNotification(id: String) { getSystemService(NotificationManager::class.java).cancel(requestNotificationId(id)) }

    private fun uniqueFile(dir: File, originalName: String): File {
        var candidate = File(dir, originalName); var suffix = 1
        while (candidate.exists() || File(dir, candidate.name + ".part").exists()) {
            val dot = originalName.lastIndexOf("."); val base = if (dot > 0) originalName.substring(0, dot) else originalName
            val ext = if (dot > 0) originalName.substring(dot) else ""
            candidate = File(dir, base + " (" + suffix + ")" + ext); suffix++
        }
        return candidate
    }
    private fun publishState(progress: Float, message: String) { getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat("progress", progress).putString("message", message).apply() }
    private fun notification(message: String, progress: Int = 0, total: Long = 0): Notification {
        val channel = "rayx_transfer"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(channel, "Ray-X transfers", NotificationManager.IMPORTANCE_LOW))
        val builder = NotificationCompat.Builder(this, channel).setSmallIcon(android.R.drawable.stat_sys_upload_done).setContentTitle("Ray-X").setContentText(message).setOngoing(true)
        if (total > 0) builder.setProgress(100, progress, false)
        return builder.build()
    }
    private fun updateNotification(message: String, current: Long = 0, total: Long = 0) {
        val percent = if (total > 0) ((current * 100) / total).toInt() else 0
        getSystemService(NotificationManager::class.java).notify(41, notification(message, percent, total))
    }
    override fun onDestroy() { running.set(false); try { server?.close() } catch (_: Exception) {}; nsdAdvertiser.stop(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        const val PORT = 47821
        const val MAX_FILE_BYTES = 10L * 1024 * 1024 * 1024
        const val PREFS = "rayx_receive_state"
        const val PEER_PREFS = "rayx_peer"
        fun peerPrefsName(mode: ConnectionMode) =
            if (mode == ConnectionMode.LOCAL) "rayx_local_peer" else "rayx_zerotier_peer"
        const val ACTION_ALLOW = "com.rayx.action.ALLOW_CONNECTION"
        const val ACTION_DECLINE = "com.rayx.action.DECLINE_CONNECTION"
        const val EXTRA_REQUEST_ID = "request_id"
    }
}