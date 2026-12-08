package com.rayx

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class ReceiveService : Service() {
    private var server: ServerSocket? = null
    private val running = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        startForeground(41, notification("Listening for Ray-X transfers"))
        publishState(0f, "Waiting for incoming files")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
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
                s.soTimeout = 30_000
                val input = DataInputStream(s.getInputStream())
                val token = input.readUTF()
                if (token == "RAYX_DISCOVER_V1") {
                    val deviceName = (Build.MODEL ?: "Android device").replace("|", " ").take(40)
                    response.writeUTF("RAYX_HERE|$deviceName|${BuildConfig.VERSION_NAME}")
                    response.flush()
                    return
                }
                if (token == "RAYX_CONNECT_V1") {
                    response.writeUTF("RAYX_CONNECTED|" + BuildConfig.VERSION_NAME)
                    response.flush()
                    return
                }
                if (token != "RAYX2") {
                    response.writeUTF("Unsupported transfer version. Update both Ray-X apps.")
                    response.flush()
                    return
                }
                val name = input.readUTF().replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "received_file" }
                val size = input.readLong()
                if (size < 0 || size > MAX_FILE_BYTES) {
                    response.writeUTF("File size is invalid or exceeds the 10 GB limit.")
                    response.flush()
                    return
                }
                val dir = getExternalFilesDir("Received") ?: File(filesDir, "Received")
                if (!dir.exists() && !dir.mkdirs()) throw java.io.IOException("Cannot create Received folder")
                var outputFile = uniqueFile(dir, name)
                val tempFile = File(dir, outputFile.name + ".part")
                publishState(0f, "Receiving $name • 0%")
                updateNotification("Receiving $name", 0, size)
                FileOutputStream(tempFile).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var remaining = size
                    var received = 0L
                    while (remaining > 0) {
                        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (count < 0) throw java.io.EOFException("Sender disconnected before completion")
                        out.write(buffer, 0, count)
                        remaining -= count
                        received += count
                        val progress = if (size == 0L) 1f else received.toFloat() / size.toFloat()
                        val percent = (progress * 100).toInt()
                        publishState(progress, "Receiving $name • $percent%")
                        updateNotification("Receiving $name • $percent%", received, size)
                    }
                    out.fd.sync()
                }
                if (!tempFile.renameTo(outputFile)) {
                    outputFile = uniqueFile(dir, name)
                    if (!tempFile.renameTo(outputFile)) throw java.io.IOException("Could not finalize received file")
                }
                response.writeUTF("OK")
                response.flush()
                publishState(1f, "Received and saved: ${outputFile.name}")
                updateNotification("Received: ${outputFile.name}", size, size)
            } catch (e: Exception) {
                try { response.writeUTF("ERROR: ${e.message ?: "file could not be saved"}"); response.flush() } catch (_: Exception) {}
                publishState(0f, "Receive failed: ${e.message ?: "unknown error"}")
                updateNotification("A transfer failed")
            }
        }
    }

    private fun uniqueFile(dir: File, originalName: String): File {
        var candidate = File(dir, originalName)
        var suffix = 1
        while (candidate.exists() || File(dir, candidate.name + ".part").exists()) {
            val dot = originalName.lastIndexOf('.')
            val base = if (dot > 0) originalName.substring(0, dot) else originalName
            val ext = if (dot > 0) originalName.substring(dot) else ""
            candidate = File(dir, "$base ($suffix)$ext")
            suffix++
        }
        return candidate
    }

    private fun publishState(progress: Float, message: String) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putFloat("progress", progress)
            .putString("message", message)
            .apply()
    }

    private fun notification(message: String, progress: Int = 0, total: Long = 0): android.app.Notification {
        val channel = "rayx_transfer"
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channel, "Ray-X transfers", NotificationManager.IMPORTANCE_LOW))
        }
        val builder = NotificationCompat.Builder(this, channel)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Ray-X")
            .setContentText(message)
            .setOngoing(true)
        if (total > 0) builder.setProgress(100, progress, false)
        return builder.build()
    }

    private fun updateNotification(message: String, current: Long = 0, total: Long = 0) {
        val percent = if (total > 0) ((current * 100) / total).toInt() else 0
        getSystemService(NotificationManager::class.java).notify(41, notification(message, percent, total))
    }

    override fun onDestroy() {
        running.set(false)
        try { server?.close() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val PORT = 47821
        const val MAX_FILE_BYTES = 10L * 1024 * 1024 * 1024
        const val PREFS = "rayx_receive_state"
    }
}
