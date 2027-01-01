package studio.veneruso.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper

/** Finds Google TVs over mDNS. All state is confined to the main thread. */
class Discovery(context: Context, private val onFound: (name: String, host: String) -> Unit) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val lock = context.getSystemService(WifiManager::class.java).createMulticastLock("vs-remote")
        .apply { setReferenceCounted(false) }
    private val main = Handler(Looper.getMainLooper())
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: NsdManager.DiscoveryListener? = null

    fun start() {
        stop()
        val current = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    if (listener === this) { pending.addLast(info); resolveNext() }
                }
            }
        }
        listener = current
        lock.acquire()
        nsd.discoverServices("_androidtvremote2._tcp.", NsdManager.PROTOCOL_DNS_SD, current)
    }

    fun stop() {
        listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        listener = null
        pending.clear()
        if (lock.isHeld) lock.release()
    }

    // Older Android versions allow only one resolve at a time.
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving) return
        val next = pending.removeFirstOrNull() ?: return
        resolving = true
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done(null)
            override fun onServiceResolved(info: NsdServiceInfo) = done(info)
            private fun done(info: NsdServiceInfo?) {
                main.post {
                    resolving = false
                    val host = info?.host?.hostAddress
                    if (listener != null && info != null && host != null) onFound(info.serviceName, host)
                    resolveNext()
                }
            }
        })
    }
}
