package com.rayx.gamemode.profile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Small on-device store for profile assignments; no profile data leaves the device. */
class GameProfileRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nexora_game_profiles", Context.MODE_PRIVATE)

    fun builtInProfiles(): List<GameProfile> = listOf(
        GameProfile("performance", "Performance", GameProfileMode.PERFORMANCE, keepScreenOn = true),
        GameProfile("balanced", "Balanced", GameProfileMode.BALANCED, keepScreenOn = true),
        GameProfile("battery", "Battery Saver", GameProfileMode.BATTERY_SAVER, keepScreenOn = false)
    )

    fun allProfiles(): List<GameProfile> {
        val custom = runCatching { JSONArray(prefs.getString("custom_profiles", "[]")) }.getOrNull() ?: JSONArray()
        val parsed = (0 until custom.length()).mapNotNull { index ->
            runCatching {
                val item = custom.getJSONObject(index)
                GameProfile(
                    id = item.getString("id"),
                    displayName = item.getString("name"),
                    mode = GameProfileMode.valueOf(item.getString("mode")),
                    keepScreenOn = item.optBoolean("keepScreenOn", true),
                    suppressNotifications = item.optBoolean("suppressNotifications", false),
                    preferredRefreshRateHz = if (item.has("refreshRate")) item.optInt("refreshRate").takeIf { it > 0 } else null
                )
            }.getOrNull()
        }
        return builtInProfiles() + parsed
    }

    fun saveCustomProfile(profile: GameProfile) {
        require(profile.mode == GameProfileMode.CUSTOM) { "Only custom profiles can be saved here." }
        val custom = runCatching { JSONArray(prefs.getString("custom_profiles", "[]")) }.getOrNull() ?: JSONArray()
        val kept = JSONArray()
        for (index in 0 until custom.length()) {
            val item = custom.optJSONObject(index) ?: continue
            if (item.optString("id") != profile.id) kept.put(item)
        }
        kept.put(JSONObject().apply {
            put("id", profile.id)
            put("name", profile.displayName)
            put("mode", profile.mode.name)
            put("keepScreenOn", profile.keepScreenOn)
            put("suppressNotifications", profile.suppressNotifications)
            profile.preferredRefreshRateHz?.let { put("refreshRate", it) }
        })
        prefs.edit().putString("custom_profiles", kept.toString()).apply()
    }

    fun assignGame(packageName: String, profileId: String) {
        require(packageName.isNotBlank() && allProfiles().any { it.id == profileId })
        prefs.edit().putString("assignment:$packageName", profileId).apply()
    }

    fun profileForGame(packageName: String): GameProfile =
        allProfiles().firstOrNull { it.id == prefs.getString("assignment:$packageName", "balanced") }
            ?: builtInProfiles().first { it.id == "balanced" }

    fun assignedGames(): Map<String, String> = prefs.all
        .filterKeys { it.startsWith("assignment:") }
        .mapKeys { it.key.removePrefix("assignment:") }
        .mapValues { it.value as? String ?: "balanced" }
}
