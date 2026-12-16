package com.rayx.gamemode.focus

/**
 * Persist this snapshot before applying any reversible system setting.
 * Each nullable field is captured only when its corresponding capability is available.
 */
data class RestoreSnapshot(
    val createdAtMillis: Long,
    val notificationInterruptionFilter: Int? = null,
    val keepScreenOnWasEnabled: Boolean? = null,
    val wifiLockWasHeld: Boolean? = null
)
