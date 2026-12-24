package com.rayx

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** LAN mDNS advertisement and bounded discovery for Ray-X receivers. */
class RayXNsdAdvertiser(context: Context) {
    private val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    @Volatile private var listener: NsdManager.RegistrationListener? = null

    @Synchronized fun start() {
        if (listener != null) return
        val info = NsdServiceInfo().apply {
            serviceName = "Ray-X-" + (Build.MODEL ?: "Android").replace(Regex("[^A-Za-z0-9-]"), "").take(24)
            serviceType = SERVICE_TYPE
            port = ReceiveService.PORT
            setAttribute("version", BuildConfig.VERSION_NAME)
        }
        val registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) { }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { listener = null }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) { }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { }
        }
        listener = registration
        try { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
        catch (_: Exception) { listener = null }
    }

    @Synchronized fun stop() {
        val current = listener ?: return
        listener = null
        try { manager.unregisterService(current) } catch (_: Exception) { }
    }

    companion object {
        const val SERVICE_TYPE = "_rayx._tcp."

        fun discover(context: Context, timeoutMs: Long = 2200L): List<DiscoveredDevice> {
            val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
            val found = Collections.synchronizedList(mutableListOf<DiscoveredDevice>())
            val done = CountDownLatch(1)
            val stopped = AtomicBoolean(false)
            val discovery = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) { }
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { done.countDown() }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) { done.countDown() }
                override fun onDiscoveryStopped(serviceType: String) { done.countDown() }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) { }
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (serviceInfo.serviceType.trimEnd('.') != SERVICE_TYPE.trimEnd('.')) return
                    try {
                        manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) { }
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress ?: return
                                val version = try { info.attributes["version"]?.toString(Charsets.UTF_8) ?: BuildConfig.VERSION_NAME } catch (_: Exception) { BuildConfig.VERSION_NAME }
                                found.add(DiscoveredDevice(info.serviceName.removePrefix("Ray-X-"), host, version, ConnectionMode.LOCAL))
                            }
                        })
                    } catch (_: Exception) { }
                }
            }
            try {
                manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery)
                done.await(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: Exception) { }
            if (stopped.compareAndSet(false, true)) try { manager.stopServiceDiscovery(discovery) } catch (_: Exception) { }
            return synchronized(found) { found.toList().distinctBy { it.ip } }
        }
    }
}
