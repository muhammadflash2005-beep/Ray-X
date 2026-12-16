package com.rayx.gamemode.profile

/**
 * A per-game configuration. Values are preferences, not promises that Android or
 * an OEM will expose every requested performance control.
 */
enum class GameProfileMode { PERFORMANCE, BALANCED, BATTERY_SAVER, CUSTOM }

data class GameProfile(
    val id: String,
    val displayName: String,
    val mode: GameProfileMode,
    val keepScreenOn: Boolean = true,
    val suppressNotifications: Boolean = false,
    val preferredRefreshRateHz: Int? = null
)

data class GameAssignment(
    val packageName: String,
    val profileId: String
)
