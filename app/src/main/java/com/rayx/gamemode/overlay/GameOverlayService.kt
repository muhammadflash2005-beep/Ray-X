package com.rayx.gamemode.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.rayx.R
import com.rayx.gamemode.monitor.SessionRecorder
import com.rayx.gamemode.detection.GameDetectionService
import com.rayx.gamemode.monitor.BatteryMonitor
import com.rayx.gamemode.monitor.ThermalMonitor
import com.rayx.gamemode.monitor.PerformanceMonitor
import com.rayx.gamemode.network.NetworkMonitor
import com.rayx.gamemode.ui.GameModeActivity

/**
 * Minimal opt-in game overlay. It is started only after the user grants
 * Android's "Display over other apps" access from NEXORA settings.
 */
class GameOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlayView: android.view.View? = null
    private var detailsView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var recorder: SessionRecorder
    private lateinit var battery: BatteryMonitor
    private lateinit var thermal: ThermalMonitor
    private lateinit var performance: PerformanceMonitor
    private lateinit var network: NetworkMonitor

    private val refreshPanel = object : Runnable {
        override fun run() {
            detailsView?.text = buildStatusText()
            handler.postDelayed(this, 2_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        recorder = SessionRecorder(this)
        battery = BatteryMonitor(this)
        thermal = ThermalMonitor(this)
        performance = PerformanceMonitor(this)
        network = NetworkMonitor(this)
        startAsForeground()
        showOverlay()
        if (overlayView != null) handler.post(refreshPanel)
    }

    private fun buildStatusText(): String {
        val session = recorder.activeSession()
        val batteryReading = battery.read()
        val thermalReading = thermal.read()
        val memoryReading = performance.read()
        val networkReading = network.read()
        val batteryText = batteryReading.percent?.let { "$it%" } ?: "N/A"
        val tempText = batteryReading.temperatureCelsius?.let { String.format("%.1f°C", it) } ?: "N/A"
        val memoryText = memoryReading.processMemoryBytes?.let { "${it / (1024L * 1024L)} MB" } ?: "N/A"
        val networkText = networkReading.networkType ?: "Offline"
        val rxText = networkReading.rxBytesPerSecond?.let { "${it / 1024L} KB/s" } ?: "Sampling"
        val txText = networkReading.txBytesPerSecond?.let { "${it / 1024L} KB/s" } ?: "Sampling"
        return buildString {
            appendLine(session?.let { "Game: ${it.packageName}" } ?: "Waiting for selected game")
            appendLine("Battery: $batteryText  •  Temp: $tempText")
            appendLine("Thermal: ${thermalReading.statusLabel}  •  App RAM: $memoryText")
            appendLine("$networkText  •  ↓ $rxText  ↑ $txText")
            append("Game FPS: unavailable through standard Android APIs")
        }
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "GameMode overlay", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.rayx_icon)
            .setContentTitle("NEXORA GameMode")
            .setContentText("Game session tools are ready")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun showOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val themePrefs = getSharedPreferences("rayx_theme", MODE_PRIVATE)
        val panelBackground = themePrefs.getInt("background_rgb", 0xFF171717.toInt())
        val accentColor = themePrefs.getInt("accent_rgb", 0xFFB32635.toInt())
        val panel = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(16, 12, 16, 12)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor((panelBackground and 0x00FFFFFF) or 0xF0000000.toInt())
                cornerRadius = 28f
                setStroke(2, accentColor)
            }
        }
        var expanded = false
        val header = TextView(this).apply {
            text = "N  GAME ARENA   ▾"
            textSize = 13f
            setTextColor(accentColor)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(2, 2, 2, 4)
            contentDescription = "Expand or collapse NEXORA Game Arena controls"
        }
        val details = TextView(this).apply {
            text = buildStatusText()
            textSize = 11f
            setTextColor(0xFFCCCCCC.toInt())
            setPadding(0, 0, 0, 12)
        }
        detailsView = details
        details.visibility = android.view.View.GONE
        val openDashboard = android.widget.Button(this).apply {
            text = "OPEN GAMEMODE DASHBOARD"
            isAllCaps = false
            textSize = 11f
            setOnClickListener {
                startActivity(Intent(this@GameOverlayService, GameModeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val stop = android.widget.Button(this).apply {
            text = "STOP GAMEMODE"
            isAllCaps = false
            textSize = 12f
            setOnClickListener {
                stopService(Intent(this@GameOverlayService, GameDetectionService::class.java))
                stopSelf()
            }
        }
        openDashboard.visibility = android.view.View.GONE
        stop.visibility = android.view.View.GONE
        panel.addView(header)
        panel.addView(details)
        panel.addView(openDashboard)
        panel.addView(stop)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 20
            y = 180
        }
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (kotlin.math.abs(dx) > 8f || kotlin.math.abs(dy) > 8f) moved = true
                    params.x = startX - dx.toInt()
                    params.y = startY + dy.toInt()
                    val updated = runCatching {
                        windowManager?.updateViewLayout(panel, params)
                    }.isSuccess
                    if (!updated) stopSelf()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moved && event.action == MotionEvent.ACTION_UP) {
                        expanded = !expanded
                        details.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
                        openDashboard.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
                        stop.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
                        header.text = if (expanded) "N  GAME ARENA   ▴" else "N  GAME ARENA   ▾"
                        if (expanded) details.text = buildStatusText()
                    }
                    true
                }
                else -> false
            }
        }
        // Overlay permission can be revoked or OEM window managers can reject
        // the token between the permission check and addView. Fail closed rather
        // than crashing the foreground service.
        val added = runCatching {
            windowManager?.addView(panel, params)
            true
        }.getOrDefault(false)
        if (added) {
            overlayView = panel
        } else {
            detailsView = null
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshPanel)
        detailsView = null
        overlayView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        overlayView = null
        windowManager = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "gamemode_overlay"
        const val NOTIFICATION_ID = 812
    }
}
