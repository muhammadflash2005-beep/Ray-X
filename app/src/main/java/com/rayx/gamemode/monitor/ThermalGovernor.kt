package com.rayx.gamemode.monitor

import android.os.PowerManager

/**
 * Converts Android thermal status into conservative UI/profile recommendations.
 * It does not change CPU/GPU clocks or claim OEM performance controls.
 */
class ThermalGovernor(private val recoverySamplesRequired: Int = 2) {
    enum class Level { NORMAL, WARM, HOT, CRITICAL }

    data class Decision(
        val level: Level,
        val recommendBatterySaver: Boolean,
        val recommendPauseHeavyMonitoring: Boolean,
        val changed: Boolean
    )

    private var current = Level.NORMAL
    private var recoverySamples = 0

    init {
        require(recoverySamplesRequired >= 1)
    }

    @Synchronized
    fun update(androidThermalStatus: Int?): Decision {
        val observed = mapStatus(androidThermalStatus)
        val previous = current
        when {
            observed.ordinal > current.ordinal -> {
                current = observed
                recoverySamples = 0
            }
            observed.ordinal < current.ordinal -> {
                recoverySamples += 1
                if (recoverySamples >= recoverySamplesRequired) {
                    current = observed
                    recoverySamples = 0
                }
            }
            else -> recoverySamples = 0
        }
        return Decision(
            level = current,
            recommendBatterySaver = current >= Level.HOT,
            recommendPauseHeavyMonitoring = current >= Level.CRITICAL,
            changed = previous != current
        )
    }

    @Synchronized
    fun reset(): Decision {
        val changed = current != Level.NORMAL
        current = Level.NORMAL
        recoverySamples = 0
        return Decision(Level.NORMAL, false, false, changed)
    }

    private fun mapStatus(status: Int?): Level = when {
        status == null -> Level.NORMAL
        status >= PowerManager.THERMAL_STATUS_CRITICAL -> Level.CRITICAL
        status >= PowerManager.THERMAL_STATUS_SEVERE -> Level.HOT
        status >= PowerManager.THERMAL_STATUS_MODERATE -> Level.WARM
        else -> Level.NORMAL
    }
}
