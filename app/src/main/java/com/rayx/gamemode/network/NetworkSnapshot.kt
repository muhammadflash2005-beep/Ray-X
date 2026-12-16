package com.rayx.gamemode.network

data class NetworkSnapshot(
    val capturedAtMillis: Long,
    val networkType: String? = null,
    val isMetered: Boolean? = null,
    val downstreamKbps: Int? = null,
    val upstreamKbps: Int? = null,
    val rxBytesPerSecond: Long? = null,
    val txBytesPerSecond: Long? = null,
    val latencyMs: Long? = null
)
