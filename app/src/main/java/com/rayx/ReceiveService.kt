package com.rayx

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class ReceiveService : Service() {
    private var server: ServerSocket? = null
    private val running = AtomicBoolean(false)
    override fun onCreate() { super.onCreate(); startForeground(41, notification("Listening for Ray-X transfers")) }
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
        } catch (_: Exception) { stopSelf() }
    }
    private fun receive(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = 30_000
                val input = DataInputStream(s.getInputStream())
                val token = input.readUTF()
                if (token != "RAYX1") return
                val name = input.readUTF().replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "received_file" }
                val size = input.readLong()
                if (size < 0 || size > MAX_FILE_BYTES) return
                val dir = getExternalFilesDir("Received") ?: filesDir
                var outputFile = File(dir, name)
                var suffix = 1
                while (outputFile.exists()) {
                    val dot = name.lastIndexOf('.')
                    val base = if (dot > 0) name.substring(0, dot) else name
                    val ext = if (dot > 0) name.substring(dot) else ""
                    outputFile = File(dir, "$base ($suffix)$ext"); suffix++
                }
                FileOutputStream(outputFile).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var remaining = size
                    while (remaining > 0) {
                        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (count < 0) throw java.io.EOFException("Transfer ended early")
                        out.write(buffer, 0, count); remaining -= count
                    }
                }
                updateNotification("Received: ${outputFile.name}")
            } catch (_: Exception) { updateNotification("A transfer failed") }
        }
    }
    private fun notification(message: String): android.app.Notification {
        val channel = "rayx_transfer"
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channel, "Ray-X transfers", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(this, channel).setSmallIcon(android.R.drawable.stat_sys_upload_done).setContentTitle("Ray-X").setContentText(message).setOngoing(true).build()
    }
    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(41, notification(message))
    }
    override fun onDestroy() { running.set(false); try { server?.close() } catch (_: Exception) {}; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object { const val PORT = 47821; const val MAX_FILE_BYTES = 10L * 1024 * 1024 * 1024 }
}
