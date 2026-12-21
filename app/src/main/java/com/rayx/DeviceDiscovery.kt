package com.rayx

import android.content.Context
import android.os.Build
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class ConnectionMode(val id: String, val title: String) {
    LOCAL("local", "Local connection")
}

data class DiscoveredDevice(val name: String, val ip: String, val version: String, val mode: ConnectionMode = ConnectionMode.LOCAL, val nickname: String = "", val avatarColor: Int = 0)
data class ConnectionResult(val accepted: Boolean, val name: String, val peerIp: String, val message: String)

object DeviceDiscovery {
    fun connect(host: String, mode: ConnectionMode = ConnectionMode.LOCAL, pairingToken: String? = null): ConnectionResult {
        val targetHost = host.trim().substringBefore('/').trim()
        if (targetHost.isBlank()) return ConnectionResult(false, "", "", "Enter a valid receiver IP address.")
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(targetHost, ReceiveService.PORT), 8000)
                socket.soTimeout = 65000
                val output = java.io.DataOutputStream(socket.getOutputStream())
                output.writeUTF(if (pairingToken.isNullOrBlank()) "RAYX_REQUEST_V2" else "RAYX_PAIR_QR_V1")
                output.writeUTF((Build.MODEL ?: "Android device").replace("|", " ").take(40))
                if (!pairingToken.isNullOrBlank()) {
                    output.writeUTF(pairingToken)
                    output.writeUTF(ConnectionMode.LOCAL.id)
                }
                output.flush()
                val reply = java.io.DataInputStream(socket.getInputStream()).readUTF()
                val parts = reply.split("|")
                when {
                    parts.size >= 4 && parts[0] == "RAYX_ACCEPT" -> ConnectionResult(true, parts[1], parts[2].ifBlank { targetHost }, "Connection approved")
                    reply == "RAYX_DECLINED" -> ConnectionResult(false, "", "", "The receiver declined your connection request.")
                    reply == "RAYX_TIMEOUT" -> ConnectionResult(false, "", "", "The request expired. The receiver did not respond.")
                    else -> ConnectionResult(false, "", "", "Connection was not approved: " + reply)
                }
            }
        } catch (e: Exception) { ConnectionResult(false, "", "", e.message ?: "Could not reach that NEXORA device.") }
    }

    fun scan(): List<DiscoveredDevice> = scanLocal(null)
    fun scanLocal(context: Context?): List<DiscoveredDevice> {
        val targets = linkedSetOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback || network.isVirtual) continue
                val label = (network.name + " " + network.displayName).lowercase()
                if (label.contains("zt") || label.contains("tun") || label.contains("vpn")) continue
                for (entry in network.interfaceAddresses) {
                    val address = entry.address
                    if (address !is Inet4Address || address.isLoopbackAddress || address.isLinkLocalAddress) continue
                    val bytes = address.address
                    val first = bytes[0].toInt() and 255
                    val second = bytes[1].toInt() and 255
                    val privateIp = first == 10 || (first == 172 && second in 16..31) || (first == 192 && second == 168)
                    if (!privateIp) continue
                    val prefix = entry.networkPrefixLength.toInt()
                    if (prefix !in 16..30) continue
                    val own = ((bytes[0].toInt() and 255) shl 24) or ((bytes[1].toInt() and 255) shl 16) or ((bytes[2].toInt() and 255) shl 8) or (bytes[3].toInt() and 255)
                    val scanPrefix = maxOf(prefix, 24)
                    val mask = -1 shl (32 - scanPrefix)
                    val networkAddress = own and mask
                    val broadcast = networkAddress or mask.inv()
                    val count = 1 shl (32 - scanPrefix)
                    for (offset in 1 until count - 1) {
                        val candidate = networkAddress + offset
                        if (candidate == own || candidate == broadcast) continue
                        targets.add(listOf((candidate ushr 24) and 255, (candidate ushr 16) and 255, (candidate ushr 8) and 255, candidate and 255).joinToString("."))
                    }
                }
            }
        } catch (_: Exception) { return emptyList() }
        val pool = Executors.newFixedThreadPool(32)
        val scanned = try {
            val tasks = targets.map { host ->
                Callable {
                    try {
                        Socket().use { socket ->
                            socket.connect(InetSocketAddress(host, ReceiveService.PORT), 350)
                            socket.soTimeout = 700
                            val output = java.io.DataOutputStream(socket.getOutputStream())
                            output.writeUTF("RAYX_DISCOVER_V1")
                            output.flush()
                            val parts = java.io.DataInputStream(socket.getInputStream()).readUTF().split("|")
                            if (parts.size >= 3 && parts[0] == "RAYX_HERE") DiscoveredDevice(parts[1].take(40), host, parts[2]) else null
                        }
                    } catch (_: Exception) { null }
                }
            }
            tasks.map { pool.submit(it) }.mapNotNull { try { it.get(1200, TimeUnit.MILLISECONDS) } catch (_: Exception) { null } }.distinctBy { it.ip }.sortedBy { it.name }
        } finally { pool.shutdownNow() }
        val mdns = if (context != null) RayXNsdAdvertiser.discover(context) else emptyList()
        return (mdns + scanned).distinctBy { it.ip }
    }
}
