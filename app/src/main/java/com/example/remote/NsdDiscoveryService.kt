package com.example.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

class NsdDiscoveryService(context: Context) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _discoveredTvs = MutableStateFlow<List<DiscoveredTvEndpoint>>(emptyList())
    val discoveredTvs: StateFlow<List<DiscoveredTvEndpoint>> = _discoveredTvs.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val isResolving = AtomicBoolean(false)

    @Volatile
    private var registeredServiceName: String? = null

    fun registerTvService(port: Int, tvId: String, tvName: String) {
        val manager = nsdManager ?: return
        if (port !in 1..65535) return
        unregisterTvService()

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "BeyondTV-${tvId.take(6)}"
            serviceType = SERVICE_TYPE
            this.port = port
            runCatching {
                setAttribute("tvId", tvId.take(32))
                setAttribute("tvName", tvName.take(40))
            }
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                registeredServiceName = info.serviceName
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                registeredServiceName = null
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {
                registeredServiceName = null
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun unregisterTvService() {
        val manager = nsdManager ?: return
        val listener = registrationListener ?: return
        registrationListener = null
        registeredServiceName = null
        runCatching { manager.unregisterService(listener) }
    }

    fun startDiscovery(excludeTvId: String? = null) {
        val manager = nsdManager ?: return
        if (discoveryListener != null) return

        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("BeyondNsdLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.acquire()
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isDiscovering.value = true
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("beyondremote", ignoreCase = true)) return
                if (serviceInfo.serviceName == registeredServiceName) return
                resolveQueue.offer(serviceInfo)
                drainResolveQueue(excludeTvId)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _discoveredTvs.value = _discoveredTvs.value.filterNot {
                    it.serviceName == serviceInfo.serviceName
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isDiscovering.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
                runCatching { manager.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            discoveryListener = null
            _isDiscovering.value = false
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        val listener = discoveryListener
        discoveryListener = null
        _isDiscovering.value = false
        resolveQueue.clear()
        isResolving.set(false)
        if (manager != null && listener != null) {
            runCatching { manager.stopServiceDiscovery(listener) }
        }
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    private fun drainResolveQueue(excludeTvId: String?) {
        val manager = nsdManager ?: return
        if (!isResolving.compareAndSet(false, true)) return
        val next = resolveQueue.poll()
        if (next == null) {
            isResolving.set(false)
            return
        }
        runCatching {
            @Suppress("DEPRECATION")
            manager.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        isResolving.set(false)
                        drainResolveQueue(excludeTvId)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val host = serviceInfo.host?.hostAddress
                        val port = serviceInfo.port
                        val attrTvId = runCatching {
                            serviceInfo.attributes["tvId"]?.toString(Charsets.UTF_8)
                        }.getOrNull() ?: serviceInfo.serviceName
                        val attrTvName = runCatching {
                            serviceInfo.attributes["tvName"]?.toString(Charsets.UTF_8)
                        }.getOrNull() ?: serviceInfo.serviceName

                        if (!host.isNullOrBlank() && port in 1..65535 && attrTvId != excludeTvId) {
                            val endpoint = DiscoveredTvEndpoint(
                                serviceName = serviceInfo.serviceName,
                                tvId = attrTvId,
                                tvName = attrTvName,
                                host = host,
                                port = port
                            )
                            val updated = _discoveredTvs.value
                                .filterNot { it.tvId == endpoint.tvId || it.serviceName == endpoint.serviceName } +
                                endpoint
                            _discoveredTvs.value = updated
                        }
                        isResolving.set(false)
                        drainResolveQueue(excludeTvId)
                    }
                }
            )
        }.onFailure {
            isResolving.set(false)
            drainResolveQueue(excludeTvId)
        }
    }

    companion object {
        const val SERVICE_TYPE = "_beyondremote._tcp."
    }
}
