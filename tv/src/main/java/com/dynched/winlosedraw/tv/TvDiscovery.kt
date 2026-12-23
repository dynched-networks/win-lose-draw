package com.dynched.winlosedraw.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log

/**
 * Finds drawing phones on the local network with mDNS (network service
 * discovery). Uses the deprecated resolveService() call, which still works
 * on current Android TV and Google TV versions.
 */
@Suppress("DEPRECATION")
class TvDiscovery(
    context: Context,
    private val onFound: (host: String, port: Int) -> Unit
) {

    companion object {
        private const val TAG = "TvDiscovery"
    }

    private val nsdManager = context.applicationContext
        .getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var listener: NsdManager.DiscoveryListener? = null
    private val pendingResolves = HashSet<String>()

    @Volatile
    private var running = false

    fun start() {
        val manager = nsdManager ?: return
        if (running) return
        running = true

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.i(TAG, "Discovery started")
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                val type = service.serviceType?.trimEnd('.') ?: return
                if (type != MirrorClient.SERVICE_TYPE.trimEnd('.')) return
                val name = service.serviceName ?: return
                synchronized(pendingResolves) {
                    if (!pendingResolves.add(name)) return
                }
                try {
                    manager.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            Log.w(TAG, "Resolve failed for ${serviceInfo.serviceName}: $errorCode")
                            synchronized(pendingResolves) { pendingResolves.remove(serviceInfo.serviceName) }
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            synchronized(pendingResolves) { pendingResolves.remove(serviceInfo.serviceName) }
                            val resolvedType = serviceInfo.serviceType?.trimEnd('.')
                            if (resolvedType != null &&
                                resolvedType != MirrorClient.SERVICE_TYPE.trimEnd('.')
                            ) {
                                return
                            }
                            val host = serviceInfo.host?.hostAddress
                            if (!host.isNullOrEmpty() && serviceInfo.port > 0) {
                                Log.i(TAG, "Found phone at $host:${serviceInfo.port}")
                                onFound(host, serviceInfo.port)
                            }
                        }
                    })
                } catch (e: Exception) {
                    Log.w(TAG, "Resolve error", e)
                    synchronized(pendingResolves) { pendingResolves.remove(name) }
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                Log.i(TAG, "Service lost: ${service.serviceName}")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                Log.i(TAG, "Discovery stopped")
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Start discovery failed: $errorCode")
                running = false
                try {
                    manager.stopServiceDiscovery(this)
                } catch (_: Exception) {
                }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Stop discovery failed: $errorCode")
            }
        }

        listener = discoveryListener
        try {
            manager.discoverServices(
                MirrorClient.SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                discoveryListener
            )
        } catch (e: Exception) {
            Log.w(TAG, "Discovery error", e)
            running = false
            listener = null
        }
    }

    fun stop() {
        val manager = nsdManager ?: return
        val current = listener ?: return
        running = false
        listener = null
        synchronized(pendingResolves) { pendingResolves.clear() }
        try {
            manager.stopServiceDiscovery(current)
        } catch (_: Exception) {
        }
    }
}
