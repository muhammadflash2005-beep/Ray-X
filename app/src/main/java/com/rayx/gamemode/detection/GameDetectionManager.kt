package com.rayx.gamemode.detection

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Usage-access based foreground game observer. The user must explicitly enable
 * Usage Access in Android Settings. Polling is intentionally conservative.
 */
class GameDetectionManager(context: Context) {
    private val appContext = context.applicationContext
    private val usageStats = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    fun hasUsageAccess(): Boolean {
        val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appContext.packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appContext.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun installedGames(): List<ApplicationInfo> {
        val pm = appContext.packageManager
        @Suppress("DEPRECATION")
        val applications = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledApplications(android.content.pm.PackageManager.ApplicationInfoFlags.of(0))
        } else {
            pm.getInstalledApplications(0)
        }
        return applications.filter { it.category == ApplicationInfo.CATEGORY_GAME }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
    }

    /** Emits only selected game packages that become foreground, with a 2s debounce. */
    fun observeForegroundGames(selectedPackages: Set<String>, pollIntervalMs: Long = 1_000L): Flow<GameDetectionEvent> = flow {
        var lastPackage: String? = null
        var candidatePackage: String? = null
        var candidateSince = 0L
        while (true) {
            val now = System.currentTimeMillis()
            val foreground = if (hasUsageAccess()) queryForegroundPackage(now)?.takeIf { it in selectedPackages } else null
            if (foreground != candidatePackage) {
                candidatePackage = foreground
                candidateSince = now
            }
            if (candidatePackage != lastPackage && now - candidateSince >= 2_000L) {
                val previous = lastPackage
                if (previous != null) emit(GameDetectionEvent.ForegroundGameStopped(previous, now))
                if (candidatePackage != null) emit(GameDetectionEvent.ForegroundGameStarted(candidatePackage!!, now))
                lastPackage = candidatePackage
            }
            delay(pollIntervalMs.coerceAtLeast(500L))
        }
    }.distinctUntilChanged()

    @Suppress("DEPRECATION")
    private fun queryForegroundPackage(now: Long): String? {
        val events = usageStats.queryEvents(now - 15_000L, now)
        val event = UsageEvents.Event()
        var foreground: String? = null
        var latestTime = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val resumed = if (Build.VERSION.SDK_INT >= 29) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            if (resumed && event.timeStamp >= latestTime) {
                latestTime = event.timeStamp
                foreground = event.packageName
            }
        }
        return foreground
    }
}
