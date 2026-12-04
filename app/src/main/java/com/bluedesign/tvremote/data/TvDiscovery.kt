package com.bluedesign.tvremote.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Finds Google TV / Android TV devices on the Wi-Fi through mDNS.
 * They announce the remote service as "_androidtvremote2._tcp".
 */
class TvDiscovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val _devices = MutableStateFlow<List<TvDevice>>(emptyList())
    val devices: StateFlow<List<TvDevice>> = _devices

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching

    private var listener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    // Older Android versions resolve one service at a time.
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private val lock = Any()

    fun start() {
        synchronized(lock) {
            if (listener != null) return
            multicastLock = wifi.createMulticastLock("tv-discovery").apply {
                setReferenceCounted(false)
                runCatching { acquire() }
            }
            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {
                    _searching.value = true
                }

                override fun onServiceFound(info: NsdServiceInfo) = enqueue(info)

                override fun onServiceLost(info: NsdServiceInfo) {
                    _devices.value = _devices.value.filterNot { it.name == info.serviceName }
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    _searching.value = false
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    synchronized(lock) { listener = null }
                    _searching.value = false
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    _searching.value = false
                }
            }
            listener = l
            runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
                .onFailure { listener = null }
        }
    }

    fun stop() {
        synchronized(lock) {
            listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
            listener = null
            queue.clear()
            resolving = false
            runCatching { multicastLock?.release() }
            multicastLock = null
        }
        _searching.value = false
    }

    private fun enqueue(info: NsdServiceInfo) {
        synchronized(lock) {
            queue.addLast(info)
            if (!resolving) resolveNext()
        }
    }

    /** Must be called while holding [lock]. */
    private fun resolveNext() {
        val next = queue.removeFirstOrNull()
        if (next == null) {
            resolving = false
            return
        }
        resolving = true
        @Suppress("DEPRECATION")
        runCatching {
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress
                    if (host != null) {
                        val device = TvDevice(name = info.serviceName, host = host)
                        _devices.value = (_devices.value.filterNot { it.host == host || it.name == device.name } + device)
                            .sortedBy { it.name.lowercase() }
                    }
                    synchronized(lock) { resolveNext() }
                }

                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    synchronized(lock) { resolveNext() }
                }
            })
        }.onFailure { resolveNext() }
    }

    private companion object {
        const val SERVICE_TYPE = "_androidtvremote2._tcp"
    }
}
