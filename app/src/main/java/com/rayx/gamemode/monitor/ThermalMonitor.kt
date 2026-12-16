package com.rayx.gamemode.monitor

import android.content.Context
import android.os.Build
import android.os.PowerManager

/** Reads Android's thermal state when supported. It does not claim to measure CPU/GPU temperature. */
class ThermalMonitor(context: Context) {
    private val powerManager = context.applicationContext.getSystemService(PowerManager::class.java)

    data class ThermalReading(
        val status: Int?,
        val statusLabel: String,
        val shouldReduceWorkload: Boolean
    )

    fun read(): ThermalReading {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return ThermalReading(null, "Unavailable on this Android version", false)
        }
        val status = powerManager?.currentThermalStatus
        val label = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Unknown"
        }
        return ThermalReading(
            status = status,
            statusLabel = label,
            shouldReduceWorkload = status != null && status >= PowerManager.THERMAL_STATUS_SEVERE
        )
    }
}
