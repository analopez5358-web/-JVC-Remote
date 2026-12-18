package com.jvcremote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.util.concurrent.ConcurrentHashMap

data class DiscoveredTv(val host: String, val serviceName: String, val serviceType: String)

class TvDiscovery(context: Context) {
    private val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val resolving = ConcurrentHashMap.newKeySet<String>()

    fun start(onFound: (DiscoveredTv) -> Unit, onError: (String) -> Unit = {}) {
        stop()
        listOf("_androidtvremote._tcp.", "_androidtvremote2._tcp.").forEach { type ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (!resolving.add(serviceInfo.serviceName + serviceInfo.serviceType)) return
                    manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                            resolving.remove(info.serviceName + info.serviceType)
                        }
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            resolving.remove(info.serviceName + info.serviceType)
                            val host = info.host?.hostAddress ?: return
                            onFound(DiscoveredTv(host, info.serviceName, info.serviceType))
                        }
                    })
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    onError("No se pudo buscar servicios $serviceType (código $errorCode).")
                    runCatching { manager.stopServiceDiscovery(this) }
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { manager.stopServiceDiscovery(this) }
                }
            }
            listeners += listener
            runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
                .onFailure { onError(it.message ?: "No se pudo iniciar la búsqueda de televisores.") }
        }
    }

    fun stop() {
        listeners.toList().forEach { listener ->
            runCatching { manager.stopServiceDiscovery(listener) }
        }
        listeners.clear()
        resolving.clear()
    }
}
