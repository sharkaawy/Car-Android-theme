package com.sharkaawy.carlauncher.phone

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.sharkaawy.carlauncher.shared.Protocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A Car Launcher unit seen on the network. */
data class FoundUnit(val serviceName: String, val host: String, val port: Int)

/**
 * Finds the unit on the local network by its announced service name (no address to type). Android resolves one service at a time,
 * so the found ones are queued. Runs only while the app is on screen.
 */
class Discovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val _found = MutableStateFlow<List<FoundUnit>>(emptyList())
    val found: StateFlow<List<FoundUnit>> = _found.asStateFlow()

    private var listener: NsdManager.DiscoveryListener? = null
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    @Synchronized
    fun start() {
        if (listener != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) { listener = null }
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
            override fun onServiceFound(i: NsdServiceInfo) { enqueue(i) }
            override fun onServiceLost(i: NsdServiceInfo) { _found.update { list -> list.filter { it.serviceName != i.serviceName } } }
        }
        listener = l
        runCatching { nsd.discoverServices(Protocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { listener = null }
    }

    @Synchronized
    fun stop() {
        val l = listener ?: return
        listener = null
        runCatching { nsd.stopServiceDiscovery(l) }
        queue.clear()
        resolving = false
    }

    @Synchronized
    private fun enqueue(i: NsdServiceInfo) {
        queue.addLast(i)
        next()
    }

    @Synchronized
    private fun next() {
        if (resolving) return
        val i = queue.removeFirstOrNull() ?: return
        resolving = true
        runCatching {
            @Suppress("DEPRECATION")
            nsd.resolveService(i, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) { done() }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress
                    if (host != null) _found.update { list -> list.filter { it.serviceName != info.serviceName } + FoundUnit(info.serviceName, host, info.port) }
                    done()
                }
            })
        }.onFailure { done() }
    }

    @Synchronized
    private fun done() { resolving = false; next() }
}
