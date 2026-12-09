package com.rayx

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean

data class RayXHotspotInfo(val ssid: String, val password: String, val ip: String, val port: Int = ReceiveService.PORT) {
    fun qrPayload(deviceName: String): String = org.json.JSONObject().apply {
        put("type", "rayx-hotspot")
        put("v", 1)
        put("ssid", ssid)
        put("password", password)
        put("ip", ip)
        put("port", port)
        put("deviceName", deviceName)
        put("appVersion", BuildConfig.VERSION_NAME)
    }.toString()
}

/**
 * Owns an Android LocalOnlyHotspot reservation. The reservation must remain open
 * while the receiver is advertising the network.
 */
class RayXHotspotController(context: Context) {
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    @Volatile private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private val starting = AtomicBoolean(false)
    val isActive: Boolean get() = reservation != null
    val isStarting: Boolean get() = starting.get()

    fun start(onReady: (RayXHotspotInfo) -> Unit, onStopped: () -> Unit, onError: (String) -> Unit) {
        if (reservation != null || !starting.compareAndSet(false, true)) return
        try {
            wifi.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(value: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = value
                    starting.set(false)
                    val config = value.wifiConfiguration
                    val ssid = config?.SSID?.trim('"').orEmpty()
                    val password = config?.preSharedKey?.trim('"').orEmpty()
                    val ip = findHotspotAddress()
                    if (ssid.isBlank() || password.isBlank() || ip.isBlank()) {
                        stop()
                        onError("Android started the hotspot, but Ray-X could not read its Wi-Fi details. Try again or use your existing Wi-Fi.")
                    } else onReady(RayXHotspotInfo(ssid, password, ip))
                }

                override fun onStopped() {
                    reservation = null
                    starting.set(false)
                    onStopped()
                }

                override fun onFailed(reason: Int) {
                    reservation = null
                    starting.set(false)
                    val message = when (reason) {
                        ERROR_NO_CHANNEL -> "No Wi-Fi channel is available. Turn Wi-Fi on and try again."
                        ERROR_GENERIC -> "Android could not create the hotspot. Check system Wi-Fi settings."
                        ERROR_INCOMPATIBLE_MODE -> "This device cannot create a local-only hotspot in its current Wi-Fi mode."
                        ERROR_TETHERING_DISALLOWED -> "The device policy does not allow hotspot creation."
                        else -> "Hotspot creation failed (Android error $reason)."
                    }
                    onError(message)
                }
            }, null)
        } catch (e: SecurityException) {
            starting.set(false)
            onError("Ray-X needs Nearby Wi-Fi permission to create a hotspot.")
        } catch (e: Exception) {
            starting.set(false)
            onError(e.message ?: "Could not start the hotspot.")
        }
    }

    @Synchronized fun stop() {
        try { reservation?.close() } catch (_: Exception) { }
        reservation = null
        starting.set(false)
    }

    private fun findHotspotAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
            val candidates = mutableListOf<Pair<Int, String>>()
            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback) continue
                val label = (network.name + " " + network.displayName).lowercase()
                for (entry in network.interfaceAddresses) {
                    val address = entry.address
                    if (address !is Inet4Address || address.isLoopbackAddress || address.isLinkLocalAddress) continue
                    val octets = address.address.map { it.toInt() and 255 }
                    val private = octets[0] == 10 || (octets[0] == 172 && octets[1] in 16..31) || (octets[0] == 192 && octets[1] == 168)
                    if (private) candidates.add((if (label.contains("wlan") || label.contains("ap")) 0 else 1) to address.hostAddress.orEmpty())
                }
            }
            candidates.minByOrNull { it.first }?.second.orEmpty()
        } catch (_: Exception) { "" }
    }
}

fun parseRayXHotspotPayload(raw: String): RayXHotspotInfo? = try {
    val json = org.json.JSONObject(raw)
    val ssid = json.getString("ssid")
    val password = json.getString("password")
    val ip = json.getString("ip")
    val port = json.getInt("port")
    if (json.optString("type") != "rayx-hotspot" || json.optInt("v") != 1 ||
        ssid.isBlank() || password.isBlank() || ip.isBlank() || port != ReceiveService.PORT) null
    else RayXHotspotInfo(ssid, password, ip, port)
} catch (_: Exception) { null }
