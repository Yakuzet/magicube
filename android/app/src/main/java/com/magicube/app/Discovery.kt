package com.magicube.app

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper

/** Ağdaki küpleri mDNS/NSD ile bulur (_magicube._tcp). */
class Discovery(context: Context, private val onFound: (name: String, host: String) -> Unit) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val main = Handler(Looper.getMainLooper())
    private var lock: WifiManager.MulticastLock? = null
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var running = false

    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            main.post { queue.addLast(serviceInfo); next() }
        }
    }

    @Suppress("DEPRECATION")
    private fun next() {
        if (resolving || !running) return
        val s = queue.removeFirstOrNull() ?: return
        resolving = true
        nsd.resolveService(s, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                main.post { resolving = false; next() }
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                val host = info.host?.hostAddress
                main.post {
                    resolving = false
                    if (host != null && running) onFound(info.serviceName, host)
                    next()
                }
            }
        })
    }

    fun start() {
        if (running) return
        running = true
        lock = wifi.createMulticastLock("magicube").apply { setReferenceCounted(false); acquire() }
        runCatching { nsd.discoverServices("_magicube._tcp.", NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { nsd.stopServiceDiscovery(listener) }
        lock?.release()
        lock = null
        queue.clear()
    }
}
