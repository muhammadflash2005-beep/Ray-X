package com.rayx.gamemode.monitor

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock

/** Device/process observations only. Game FPS is deliberately not fabricated from system data. */
class PerformanceMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(ActivityManager::class.java)

    data class PerformanceReading(
        val capturedAtMillis: Long,
        val processMemoryBytes: Long?,
        val availableMemoryBytes: Long?,
        val lowMemory: Boolean
    )

    fun read(): PerformanceReading {
        val memoryInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memoryInfo)
        val processBytes = memoryInfo.totalPss.toLong() * 1024L
        val systemInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(systemInfo)
        return PerformanceReading(
            capturedAtMillis = SystemClock.elapsedRealtime(),
            processMemoryBytes = processBytes.takeIf { it > 0L },
            availableMemoryBytes = systemInfo.availMem.takeIf { it > 0L },
            lowMemory = systemInfo.lowMemory
        )
    }
}
