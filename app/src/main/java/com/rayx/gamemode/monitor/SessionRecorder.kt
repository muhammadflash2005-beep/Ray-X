package com.rayx.gamemode.monitor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Bounded, on-device session history. No identifiers or metrics are uploaded. */
class SessionRecorder(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nexora_game_sessions", Context.MODE_PRIVATE)

    data class GameSession(
        val id: String,
        val packageName: String,
        val profileId: String,
        val startedAtMillis: Long,
        val endedAtMillis: Long?,
        val peakBatteryTemperatureCelsius: Double?,
        val highestThermalStatus: Int?
    ) {
        val durationMillis: Long?
            get() = endedAtMillis?.let { (it - startedAtMillis).coerceAtLeast(0L) }
    }

    @Synchronized
    fun start(packageName: String, profileId: String, nowMillis: Long = System.currentTimeMillis()): GameSession {
        require(packageName.isNotBlank()) { "A game package is required." }
        require(profileId.isNotBlank()) { "A profile is required." }
        val session = GameSession(UUID.randomUUID().toString(), packageName, profileId, nowMillis, null, null, null)
        val records = closeOpenSessions(readAll(), nowMillis).toMutableList()
        records.add(session)
        persist(records)
        return session
    }

    @Synchronized
    fun finish(id: String, nowMillis: Long = System.currentTimeMillis()): GameSession? {
        val records = readAll().toMutableList()
        val index = records.indexOfFirst { it.id == id }
        if (index < 0) return null
        val old = records[index]
        if (old.endedAtMillis != null) return old
        val finished = old.copy(endedAtMillis = nowMillis.coerceAtLeast(old.startedAtMillis))
        records[index] = finished
        persist(records)
        return finished
    }

    @Synchronized
    fun updateThermal(id: String, batteryTemperatureCelsius: Double?, thermalStatus: Int?) {
        val records = readAll().toMutableList()
        val index = records.indexOfFirst { it.id == id && it.endedAtMillis == null }
        if (index < 0) return
        val old = records[index]
        records[index] = old.copy(
            peakBatteryTemperatureCelsius = listOfNotNull(old.peakBatteryTemperatureCelsius, batteryTemperatureCelsius)
                .maxOrNull(),
            highestThermalStatus = listOfNotNull(old.highestThermalStatus, thermalStatus).maxOrNull()
        )
        persist(records)
    }

    @Synchronized
    fun history(): List<GameSession> = readAll().sortedByDescending { it.startedAtMillis }

    @Synchronized
    fun activeSession(): GameSession? = readAll().firstOrNull { it.endedAtMillis == null }

    private fun readAll(): List<GameSession> {
        val array = runCatching { JSONArray(prefs.getString(KEY_HISTORY, "[]")) }.getOrNull() ?: JSONArray()
        return (0 until array.length()).mapNotNull { index ->
            runCatching {
                val item = array.getJSONObject(index)
                GameSession(
                    id = item.getString("id"),
                    packageName = item.getString("package"),
                    profileId = item.getString("profile"),
                    startedAtMillis = item.getLong("started"),
                    endedAtMillis = if (item.isNull("ended")) null else item.getLong("ended"),
                    peakBatteryTemperatureCelsius = if (item.isNull("peakBatteryTemp")) null else item.getDouble("peakBatteryTemp"),
                    highestThermalStatus = if (item.isNull("highestThermalStatus")) null else item.getInt("highestThermalStatus")
                )
            }.getOrNull()
        }
    }

    private fun persist(records: List<GameSession>) {
        val array = JSONArray()
        records.takeLast(MAX_HISTORY).forEach { session ->
            array.put(JSONObject().apply {
                put("id", session.id)
                put("package", session.packageName)
                put("profile", session.profileId)
                put("started", session.startedAtMillis)
                put("ended", session.endedAtMillis ?: JSONObject.NULL)
                put("peakBatteryTemp", session.peakBatteryTemperatureCelsius ?: JSONObject.NULL)
                put("highestThermalStatus", session.highestThermalStatus ?: JSONObject.NULL)
            })
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    companion object {
        private const val KEY_HISTORY = "history"
        private const val MAX_HISTORY = 100

        /** Close stale active records instead of silently dropping them on a new start. */
        internal fun closeOpenSessions(records: List<GameSession>, nowMillis: Long): List<GameSession> =
            records.map { session ->
                if (session.endedAtMillis == null) {
                    session.copy(endedAtMillis = nowMillis.coerceAtLeast(session.startedAtMillis))
                } else session
            }
    }
}
