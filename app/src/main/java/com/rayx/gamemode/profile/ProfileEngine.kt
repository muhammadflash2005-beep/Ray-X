package com.rayx.gamemode.profile

/** Resolves the selected per-game profile without claiming unsupported OEM tuning. */
class ProfileEngine(private val repository: GameProfileRepository) {
    fun profileFor(packageName: String): GameProfile = repository.profileForGame(packageName)

    fun recommendedProfileForBattery(percent: Int): GameProfile {
        val profiles = repository.builtInProfiles()
        return if (percent <= 20) profiles.first { it.id == "battery" }
        else profiles.first { it.id == "balanced" }
    }
}
