package com.rayx.gamemode.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalGovernorTest {
    @Test
    fun severeThermalStateRecommendsBatterySaver() {
        val governor = ThermalGovernor()
        val decision = governor.update(3)
        assertEquals(ThermalGovernor.Level.HOT, decision.level)
        assertTrue(decision.recommendBatterySaver)
        assertFalse(decision.recommendPauseHeavyMonitoring)
    }

    @Test
    fun criticalThermalStateRecommendsPausingHeavyMonitoring() {
        val decision = ThermalGovernor().update(4)
        assertEquals(ThermalGovernor.Level.CRITICAL, decision.level)
        assertTrue(decision.recommendBatterySaver)
        assertTrue(decision.recommendPauseHeavyMonitoring)
    }

    @Test
    fun recoveryRequiresTwoCoolSamplesByDefault() {
        val governor = ThermalGovernor()
        governor.update(4)
        val firstCoolSample = governor.update(2)
        assertEquals(ThermalGovernor.Level.CRITICAL, firstCoolSample.level)
        assertFalse(firstCoolSample.changed)

        val secondCoolSample = governor.update(2)
        assertEquals(ThermalGovernor.Level.WARM, secondCoolSample.level)
        assertTrue(secondCoolSample.changed)
    }

    @Test
    fun resetReturnsGovernorToNormal() {
        val governor = ThermalGovernor()
        governor.update(4)
        val reset = governor.reset()
        assertEquals(ThermalGovernor.Level.NORMAL, reset.level)
        assertFalse(reset.recommendBatterySaver)
        assertFalse(reset.recommendPauseHeavyMonitoring)
        assertTrue(reset.changed)
    }
}
