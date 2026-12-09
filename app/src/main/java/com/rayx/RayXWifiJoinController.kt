package com.rayx

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import java.util.concurrent.atomic.AtomicBoolean

/** Requests Android's system-approved connection to a Ray-X receiver hotspot. */
class RayXWifiJoinController(context: Context) {
    private val connectivity = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    @Volatile private var callback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var activeNetwork: Network? = null
    private val released = AtomicBoolean(true)

    fun join(info: RayXHotspotInfo, onConnecting: () -> Unit, onConnected: () -> Unit, onError: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) {
            onError("Automatic Wi-Fi joining requires Android 10 or later. Open Wi-Fi settings and join the network manually.")
            return
        }
        release()
        try {
            val specifier = WifiNetworkSpecifier.Builder()
                .setSsid(info.ssid)
                .setWpa2Passphrase(info.password)
                .build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .setNetworkSpecifier(specifier)
                .build()
            val networkCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    activeNetwork = network
                    connectivity.bindProcessToNetwork(network)
                    onConnected()
                }
                override fun onUnavailable() {
                    onError("Android could not join the receiver hotspot. Check the password and approve the Wi-Fi prompt.")
                    release()
                }
                override fun onLost(network: Network) {
                    if (activeNetwork == network) {
                        connectivity.bindProcessToNetwork(null)
                        activeNetwork = null
                        onError("The receiver Wi-Fi connection was lost.")
                    }
                }
            }
            callback = networkCallback
            released.set(false)
            onConnecting()
            connectivity.requestNetwork(request, networkCallback)
        } catch (e: SecurityException) {
            release()
            onError("Allow Nearby Wi-Fi permission, then scan the hotspot QR again.")
        } catch (e: Exception) {
            release()
            onError(e.message ?: "Could not request the receiver Wi-Fi network.")
        }
    }

    @Synchronized fun release() {
        if (released.getAndSet(true)) return
        try { connectivity.bindProcessToNetwork(null) } catch (_: Exception) { }
        try { callback?.let { connectivity.unregisterNetworkCallback(it) } } catch (_: Exception) { }
        callback = null
        activeNetwork = null
    }
}
