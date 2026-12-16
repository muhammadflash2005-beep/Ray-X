package com.rayx.gamemode.monitor

/** Nullable values mean the platform or current permission set cannot provide a measurement. */
data class SessionMetrics(
    val capturedAtMillis: Long,
    val estimatedFrameRate: Double? = null,
    val averageFrameTimeMs: Double? = null,
    val p95FrameTimeMs: Double? = null,
    val p99FrameTimeMs: Double? = null,
    val jankyFramePercent: Double? = null,
    val batteryPercent: Int? = null,
    val batteryTemperatureCelsius: Double? = null,
    val thermalStatus: Int? = null,
    val processMemoryBytes: Long? = null,
    val networkRxBytesPerSecond: Long? = null,
    val networkTxBytesPerSecond: Long? = null
) {
    val frameRateIsEstimated: Boolean get() = estimatedFrameRate != null
}
