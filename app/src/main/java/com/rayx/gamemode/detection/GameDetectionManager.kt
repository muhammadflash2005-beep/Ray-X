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
        // Some OEM launchers do not mark games with CATEGORY_GAME. Include launchable
        // apps as a manual fallback so users can still choose those games themselves.
        val gamePackages = applications.filter { it.category == ApplicationInfo.CATEGORY_GAME }
            .map { it.packageName }.toMutableSet()
        val launchable = pm.queryIntentActivities(
            android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER),
            0
        ).mapNotNull { it.activityInfo?.applicationInfo }
        gamePackages.addAll(launchable.map { it.packageName })
        return applications.filter { it.packageName in gamePackages }
            .distinctBy { it.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
    }

    /** Emits only selected game packages that become foreground, with a 2s debounce. */
    fun observeForegroundGames(selectedPackages: Set<String>, pollIntervalMs: Long = 1_000L): Flow<GameDetectionEvent> = flow {
        var lastPackage: String? = null
        var candidatePackage: String? = null
        var candidateSince = 0L
        var knownForeground: String? = null
        var lastQueryTime = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        while (true) {
            val now = System.currentTimeMillis()
            if (hasUsageAccess()) {
                val result = queryForegroundPackage(now, lastQueryTime, knownForeground)
                knownForeground = result.first
                // Keep a small overlap to avoid missing events at the polling boundary.
                lastQueryTime = (now - 2_000L).coerceAtLeast(lastQueryTime)
            } else {
                knownForeground = null
                lastQueryTime = now - 2_000L
            }
            val foreground = knownForeground?.takeIf { it in selectedPackages }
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
    private fun queryForegroundPackage(
        now: Long,
        fromTime: Long,
        currentForeground: String?
    ): Pair<String?, Long> {
        // Bootstrap from a day of history once, then process only the recent event
        // window. This keeps long-running games visible without rescanning a full day
        // every second.
        val events = usageStats.queryEvents(fromTime, now)
        val event = UsageEvents.Event()
        var foreground = currentForeground
        var latestTime = fromTime
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val isForeground = if (Build.VERSION.SDK_INT >= 29) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            val isBackground = if (Build.VERSION.SDK_INT >= 29) {
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                    event.eventType == UsageEvents.Event.ACTIVITY_STOPPED
            } else {
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
            }
            if ((isForeground || isBackground) && event.timeStamp >= latestTime) {
                latestTime = event.timeStamp
                if (isForeground) {
                    // A resume always establishes the current foreground package.
                    foreground = event.packageName
                } else if (event.packageName == foreground) {
                    // A pause/stop from an older app must not clear a newer
                    // foreground app, especially when OEM events share timestamps.
                    foreground = null
                }
            }
        }
        return foreground to now
    }
}
