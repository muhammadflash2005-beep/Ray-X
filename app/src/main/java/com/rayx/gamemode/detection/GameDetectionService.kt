package com.rayx.gamemode.detection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.rayx.R
import com.rayx.gamemode.profile.GameSessionController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** User-started foreground observer. It only monitors packages the user selected. */
class GameDetectionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var observerJob: Job? = null
    private var thermalJob: Job? = null
    private lateinit var controller: GameSessionController

    override fun onCreate() {
        super.onCreate()
        controller = GameSessionController(this)
        // Recover any session/DND snapshot left behind by a prior process death.
        controller.stop()
        createNotificationChannel()
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring()
            stopSelf()
            return START_NOT_STICKY
        }
        if (observerJob?.isActive == true) return START_STICKY
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val selected = prefs.getStringSet(KEY_SELECTED_GAMES, emptySet()).orEmpty().toSet()
        if (selected.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val detector = GameDetectionManager(this)
        if (!detector.hasUsageAccess()) {
            stopSelf()
            return START_NOT_STICKY
        }
        observerJob = serviceScope.launch {
            detector.observeForegroundGames(selected)
                .catch {
                    // Usage history/OEM service errors should end this monitoring
                    // session cleanly and trigger the normal DND restore path.
                    updateMonitoringNotification("Monitoring stopped — reopen GameMode")
                    stopSelf()
                }
                .collect { event ->
                    when (event) {
                        is GameDetectionEvent.ForegroundGameStarted -> {
                            controller.start(event.packageName)
                            updateMonitoringNotification("Active game: ${event.packageName}")
                        }
                        is GameDetectionEvent.ForegroundGameStopped -> {
                            val active = controller.activeSession()
                            if (active?.packageName == event.packageName) controller.stop(active.id)
                            updateMonitoringNotification("Watching your selected games")
                        }
                    }
                }
        }
        thermalJob = serviceScope.launch {
            while (true) {
                delay(15_000L)
                val decision = controller.refreshThermalState()
                val status = when (decision.level) {
                    com.rayx.gamemode.monitor.ThermalGovernor.Level.NORMAL -> "Thermal state: normal"
                    com.rayx.gamemode.monitor.ThermalGovernor.Level.WARM -> "Device is warming up"
                    com.rayx.gamemode.monitor.ThermalGovernor.Level.HOT -> "Device hot — consider Battery Saver"
                    com.rayx.gamemode.monitor.ThermalGovernor.Level.CRITICAL -> "Critical heat — heavy monitoring pause recommended"
                }
                updateMonitoringNotification(status)
            }
        }
        return START_STICKY
    }

    private fun stopMonitoring() {
        observerJob?.cancel()
        observerJob = null
        thermalJob?.cancel()
        thermalJob = null
        if (::controller.isInitialized) controller.stop()
    }

    private fun updateMonitoringNotification(message: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.rayx_icon)
            .setContentTitle("NEXORA GameMode")
            .setContentText(message)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "GameMode monitoring", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun startAsForeground() {
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.rayx_icon)
            .setContentTitle("NEXORA GameMode")
            .setContentText("Watching your selected games")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        stopMonitoring()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.rayx.gamemode.STOP_MONITORING"
        const val PREFS = "nexora_game_profiles"
        const val KEY_SELECTED_GAMES = "selected_games"
        const val CHANNEL_ID = "gamemode_monitoring"
        const val NOTIFICATION_ID = 813
    }
}
