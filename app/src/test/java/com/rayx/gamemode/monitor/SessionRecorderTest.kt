package com.rayx.gamemode.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionRecorderTest {
    @Test
    fun startingAnotherSessionClosesPreviousActiveSession() {
        val first = SessionRecorder.GameSession(
            id = "first",
            packageName = "game.one",
            profileId = "performance",
            startedAtMillis = 1_000L,
            endedAtMillis = null,
            peakBatteryTemperatureCelsius = 38.0,
            highestThermalStatus = 2
        )
        val second = SessionRecorder.GameSession(
            id = "second",
            packageName = "game.two",
            profileId = "balanced",
            startedAtMillis = 2_000L,
            endedAtMillis = null,
            peakBatteryTemperatureCelsius = null,
            highestThermalStatus = null
        )

        val closed = SessionRecorder.closeOpenSessions(listOf(first, second), 3_000L)

        assertEquals(3_000L, closed[0].endedAtMillis)
        assertEquals(3_000L, closed[1].endedAtMillis)
        assertEquals(1_000L, closed[1].durationMillis)
    }

    @Test
    fun closingSessionBeforeItsStartNeverCreatesNegativeDuration() {
        val session = SessionRecorder.GameSession(
            id = "first",
            packageName = "game.one",
            profileId = "performance",
            startedAtMillis = 5_000L,
            endedAtMillis = null,
            peakBatteryTemperatureCelsius = null,
            highestThermalStatus = null
        )

        val closed = SessionRecorder.closeOpenSessions(listOf(session), 1_000L).single()

        assertEquals(5_000L, closed.endedAtMillis)
        assertEquals(0L, closed.durationMillis)
    }

    @Test
    fun alreadyFinishedSessionsRemainUnchanged() {
        val session = SessionRecorder.GameSession(
            id = "finished",
            packageName = "game.one",
            profileId = "balanced",
            startedAtMillis = 1_000L,
            endedAtMillis = 2_000L,
            peakBatteryTemperatureCelsius = null,
            highestThermalStatus = null
        )

        val result = SessionRecorder.closeOpenSessions(listOf(session), 9_000L).single()

        assertEquals(2_000L, result.endedAtMillis)
    }
}


class ThermalGovernorTest {
    @Test
    fun escalationIsImmediateAndRecommendsSaverAtHot() {
        val governor = ThermalGovernor()
        val warm = governor.update(android.os.PowerManager.THERMAL_STATUS_MODERATE)
        assertEquals(ThermalGovernor.Level.WARM, warm.level)
        assertEquals(false, warm.recommendBatterySaver)

        val hot = governor.update(android.os.PowerManager.THERMAL_STATUS_SEVERE)
        assertEquals(ThermalGovernor.Level.HOT, hot.level)
        assertEquals(true, hot.recommendBatterySaver)
        assertEquals(false, hot.recommendPauseHeavyMonitoring)
    }

    @Test
    fun criticalStateRecommendsPausingHeavyMonitoring() {
        val decision = ThermalGovernor().update(android.os.PowerManager.THERMAL_STATUS_CRITICAL)
        assertEquals(ThermalGovernor.Level.CRITICAL, decision.level)
        assertEquals(true, decision.recommendBatterySaver)
        assertEquals(true, decision.recommendPauseHeavyMonitoring)
    }

    @Test
    fun recoveryRequiresTwoConsecutiveCoolSamples() {
        val governor = ThermalGovernor(recoverySamplesRequired = 2)
        governor.update(android.os.PowerManager.THERMAL_STATUS_SEVERE)

        val firstCoolSample = governor.update(android.os.PowerManager.THERMAL_STATUS_NORMAL)
        assertEquals(ThermalGovernor.Level.HOT, firstCoolSample.level)
        assertEquals(false, firstCoolSample.changed)

        val secondCoolSample = governor.update(android.os.PowerManager.THERMAL_STATUS_NORMAL)
        assertEquals(ThermalGovernor.Level.NORMAL, secondCoolSample.level)
        assertEquals(true, secondCoolSample.changed)
    }

    @Test
    fun resetReturnsGovernorToNormalImmediately() {
        val governor = ThermalGovernor()
        governor.update(android.os.PowerManager.THERMAL_STATUS_CRITICAL)

        val reset = governor.reset()

        assertEquals(ThermalGovernor.Level.NORMAL, reset.level)
        assertEquals(false, reset.recommendBatterySaver)
        assertEquals(false, reset.recommendPauseHeavyMonitoring)
        assertEquals(true, reset.changed)
    }
}
