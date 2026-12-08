package com.rayx

import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class DiscoveredDevice(val name: String, val ip: String, val version: String)

object DeviceDiscovery {
    fun connect(host: String): Pair<Boolean, String> {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, ReceiveService.PORT), 2500)
                socket.soTimeout = 2500
                java.io.DataOutputStream(socket.getOutputStream()).apply {
                    writeUTF("RAYX_CONNECT_V1"); flush()
                }
                val reply = java.io.DataInputStream(socket.getInputStream()).readUTF()
                when {
                    reply.startsWith("RAYX_CONNECTED|") -> true to reply.substringAfter("|")
                    reply.startsWith("Unsupported transfer version") -> true to "Legacy Ray-X (RAYX2)"
                    else -> false to "Connection was not confirmed."
                }
            }
        } catch (e: Exception) { false to (e.message ?: "Connection failed.") }
    }

    fun scan(): List<DiscoveredDevice> {
        val targets = linkedSetOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback || network.isVirtual) continue
                val addresses = network.interfaceAddresses
                for (entry in addresses) {
                    val address = entry.address
                    if (address !is Inet4Address || address.isLoopbackAddress || address.isLinkLocalAddress) continue
                    val bytes = address.address
                    val first = bytes[0].toInt() and 255
                    val second = bytes[1].toInt() and 255
                    val isPrivate = first == 10 || (first == 172 && second in 16..31) ||
                        (first == 192 && second == 168)
                    if (!isPrivate) continue
                    val prefix = entry.networkPrefixLength.toInt()
                    if (prefix !in 16..30) continue
                    val own = ((bytes[0].toInt() and 255) shl 24) or
                        ((bytes[1].toInt() and 255) shl 16) or
                        ((bytes[2].toInt() and 255) shl 8) or (bytes[3].toInt() and 255)
                    // Scan only the local /24 containing this interface address, even when
                    // the assigned ZeroTier subnet is larger, to keep discovery bounded.
                    val scanPrefix = maxOf(prefix, 24)
                    val mask = -1 shl (32 - scanPrefix)
                    val networkAddress = own and mask
                    val broadcast = networkAddress or mask.inv()
                    val count = 1 shl (32 - scanPrefix)
                    for (offset in 1 until count - 1) {
                        val candidate = networkAddress + offset
                        if (candidate == own || candidate == broadcast) continue
                        targets.add(listOf(
                            (candidate ushr 24) and 255,
                            (candidate ushr 16) and 255,
                            (candidate ushr 8) and 255,
                            candidate and 255
                        ).joinToString("."))
                    }
                }
            }
        } catch (_: Exception) { return emptyList() }

        if (targets.isEmpty()) return emptyList()
        val pool = Executors.newFixedThreadPool(32)
        return try {
            val tasks = targets.map { host ->
                Callable {
                    try {
                        Socket().use { socket ->
                            socket.connect(InetSocketAddress(host, ReceiveService.PORT), 350)
                            socket.soTimeout = 700
                            val output = java.io.DataOutputStream(socket.getOutputStream())
                            output.writeUTF("RAYX_DISCOVER_V1")
                            output.flush()
                            val reply = java.io.DataInputStream(socket.getInputStream()).readUTF()
                            val parts = reply.split("|")
                            if (parts.size >= 3 && parts[0] == "RAYX_HERE") {
                                DiscoveredDevice(parts[1].take(40), host, parts[2])
                            } else if (reply.startsWith("Unsupported transfer version")) {
                                DiscoveredDevice("Older Ray-X device", host, "Legacy")
                            } else null
                        }
                    } catch (_: Exception) { null }
                }
            }
            tasks.map { task -> pool.submit(task) }.mapNotNull { future ->
                try { future.get(1200, TimeUnit.MILLISECONDS) } catch (_: Exception) { null }
            }.distinctBy { it.ip }.sortedBy { it.name }
        } finally {
            pool.shutdownNow()
        }
    }
}
