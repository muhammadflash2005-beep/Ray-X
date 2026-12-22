package com.rayx.phantom

import org.junit.Assert.assertTrue
import org.junit.Test

class PhantomIconCatalogTest {
    @Test
    fun everyPrimaryPhantomActionHasARealDrawable() {
        val actions = listOf(
            "Allow SIM detection", "Choose contact", "Set", "Check", "Cancel",
            "Get / reset password", "Check all restrictions", "Turn DND on",
            "Turn DND off", "Allow Android DND control",
            "Turn call-screening access on", "Turn call-screening access off",
            "Incoming", "Outgoing", "International", "Roaming",
            "Refresh network information"
        )
        actions.forEach { assertTrue("$it must map to a drawable", PhantomIconCatalog.action(it) != 0) }
    }

    @Test
    fun everyPhantomNavigationDestinationHasARealDrawable() {
        listOf("Home", "Management", "DND", "Network", "Settings").forEach {
            assertTrue("$it must map to a drawable", PhantomIconCatalog.navigation(it) != 0)
        }
    }

    @Test
    fun bothSimSlotsUseTheSameIcon() {
        assertTrue(PhantomIconCatalog.sim(1) != 0)
        assertTrue(PhantomIconCatalog.sim(1) == PhantomIconCatalog.sim(2))
    }
}
