package com.rayx.gamemode.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.SystemClock

/** Reports device-wide byte-rate deltas; per-game traffic and ping are not inferred. */
class NetworkMonitor(context: Context) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private var previousAt = 0L
    private var previousRx = TrafficStats.getTotalRxBytes()
    private var previousTx = TrafficStats.getTotalTxBytes()

    @Synchronized
    fun read(): NetworkSnapshot {
        val now = SystemClock.elapsedRealtime()
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val elapsed = now - previousAt
        val rxRate = if (previousAt > 0L && elapsed > 0L && rx >= previousRx) ((rx - previousRx) * 1000L / elapsed) else null
        val txRate = if (previousAt > 0L && elapsed > 0L && tx >= previousTx) ((tx - previousTx) * 1000L / elapsed) else null
        previousAt = now
        previousRx = rx
        previousTx = tx

        val network = connectivity?.activeNetwork
        val caps = if (network != null) connectivity?.getNetworkCapabilities(network) else null
        val type = when {
            caps == null -> null
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
            else -> "Other"
        }
        return NetworkSnapshot(
            capturedAtMillis = now,
            networkType = type,
            isMetered = connectivity?.isActiveNetworkMetered,
            rxBytesPerSecond = rxRate,
            txBytesPerSecond = txRate
        )
    }
}
