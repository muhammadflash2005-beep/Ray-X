package com.rayx.gamemode.profile

import android.content.Context
import com.rayx.gamemode.focus.FocusController
import com.rayx.gamemode.monitor.BatteryMonitor
import com.rayx.gamemode.monitor.SessionRecorder
import com.rayx.gamemode.monitor.ThermalGovernor
import com.rayx.gamemode.monitor.ThermalMonitor

/**
 * Coordinates the reversible parts of a GameMode session.
 *
 * The caller owns foreground-game detection and Activity window flags. DND is
 * enabled only when the assigned profile explicitly requests notification
 * suppression and Android policy access is already granted.
 */
class GameSessionController(context: Context) {
    private val appContext = context.applicationContext
    private val profiles = GameProfileRepository(appContext)
    private val profileEngine = ProfileEngine(profiles)
    private val recorder = SessionRecorder(appContext)
    private val focus = FocusController(appContext)
    private val battery = BatteryMonitor(appContext)
    private val thermal = ThermalMonitor(appContext)
    private val governor = ThermalGovernor()

    data class SessionStartResult(
        val session: SessionRecorder.GameSession,
        val profile: GameProfile,
        val dndApplied: Boolean,
        val dndPermissionRequired: Boolean
    )

    data class SessionStopResult(
        val session: SessionRecorder.GameSession?,
        val dndRestored: Boolean
    )

    @Synchronized
    fun start(packageName: String): SessionStartResult {
        require(packageName.isNotBlank()) { "Select a game before starting GameMode." }
        val existing = recorder.activeSession()
        if (existing != null) {
            if (existing.packageName == packageName) {
                val existingProfile = profileEngine.profileFor(packageName)
                return SessionStartResult(existing, existingProfile, false, false)
            }
            stop(existing.id)
        }

        val batteryReading = battery.read()
        val assigned = profileEngine.profileFor(packageName)
        val selected = if (batteryReading.percent != null && batteryReading.percent <= 20 &&
            assigned.mode == GameProfileMode.BALANCED) {
            profileEngine.recommendedProfileForBattery(batteryReading.percent)
        } else assigned

        val session = recorder.start(packageName, selected.id)
        val dndApplied = selected.suppressNotifications && focus.enableDoNotDisturbForSession()
        val thermalReading = thermal.read()
        recorder.updateThermal(session.id, batteryReading.temperatureCelsius, thermalReading.status)
        governor.update(thermalReading.status)

        return SessionStartResult(
            session = session,
            profile = selected,
            dndApplied = dndApplied,
            dndPermissionRequired = selected.suppressNotifications && !dndApplied && !focus.canControlDoNotDisturb()
        )
    }

    @Synchronized
    fun stop(sessionId: String? = null): SessionStopResult {
        val active = recorder.activeSession()
        if (active == null) {
            // A stale snapshot may remain after process death even when no
            // active session record exists, so attempt safe recovery here.
            return SessionStopResult(null, focus.restoreSessionSettings())
        }
        if (sessionId != null && active.id != sessionId) {
            // Ignore delayed stop events for an older game. They must never
            // restore Focus/DND while a newer session is still running.
            return SessionStopResult(null, false)
        }
        val finished = recorder.finish(active.id)
        val restored = focus.restoreSessionSettings()
        governor.reset()
        return SessionStopResult(finished, restored)
    }

    @Synchronized
    fun refreshThermalState(): ThermalGovernor.Decision {
        val active = recorder.activeSession()
        val batteryReading = battery.read()
        val thermalReading = thermal.read()
        if (active != null) {
            recorder.updateThermal(active.id, batteryReading.temperatureCelsius, thermalReading.status)
        }
        return governor.update(thermalReading.status)
    }

    fun activeSession(): SessionRecorder.GameSession? = recorder.activeSession()
    fun history(): List<SessionRecorder.GameSession> = recorder.history()
    fun profileFor(packageName: String): GameProfile = profileEngine.profileFor(packageName)
    fun assignProfile(packageName: String, profileId: String) = profiles.assignGame(packageName, profileId)
    fun availableProfiles(): List<GameProfile> = profiles.allProfiles()
    fun hasUsageAccess(): Boolean = com.rayx.gamemode.detection.GameDetectionManager(appContext).hasUsageAccess()
}
