package com.tknirmal.landeck.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/** A LanDeck agent heard on the network. */
data class Found(
    val id: String,
    val name: String,
    val host: String,
    val ip: String,
    val port: Int,
    val version: String,
    val fp: String,
    val seenAt: Long = System.currentTimeMillis(),
)

/**
 * Finds PCs two ways at once: a UDP broadcast probe the agent answers (works on nearly every
 * router) and mDNS through Android's NSD (the polite way, but often filtered). It also keeps an
 * ear open for the "I'm back" shout an agent sends when it starts, so a PC that just rebooted is
 * picked up within a second instead of at the next retry.
 */
class Discovery(private val context: Context) {
    private val _found = MutableStateFlow<Map<String, Found>>(emptyMap())
    val found: StateFlow<Map<String, Found>> = _found.asStateFlow()

    private val _announces = MutableSharedFlow<Found>(extraBufferCapacity = 16)
    val announces: SharedFlow<Found> = _announces.asSharedFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    @Volatile private var socket: DatagramSocket? = null
    private var listenJob: Job? = null
    private var users = 0
    private var lock: WifiManager.MulticastLock? = null
    private var nsd: NsdManager? = null
    private var nsdListener: NsdManager.DiscoveryListener? = null

    fun recent(id: String, maxAgeMs: Long = 90_000): Found? =
        _found.value[id]?.takeIf { System.currentTimeMillis() - it.seenAt < maxAgeMs }

    /** Reference-counted: the UI and the background bridge can both want the ear open. */
    @Synchronized
    fun acquire(scope: CoroutineScope) {
        users++
        if (listenJob?.isActive == true) return
        lock = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
            ?.createMulticastLock("landeck-discovery")?.apply { setReferenceCounted(false); runCatching { acquire() } }
        listenJob = scope.launch(Dispatchers.IO) { listen() }
        startNsd()
    }

    @Synchronized
    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        listenJob?.cancel(); listenJob = null
        socket?.close(); socket = null
        stopNsd()
        runCatching { lock?.release() }
        lock = null
    }

    private suspend fun listen() {
        val s = try {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1000
                bind(InetSocketAddress(PORT))
            }
        } catch (e: Exception) {
            // someone else holds the port: we can still send probes and hear the replies
            DatagramSocket().apply { broadcast = true; soTimeout = 1000 }
        }
        socket = s
        val buf = ByteArray(2048)
        try {
            while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                val p = DatagramPacket(buf, buf.size)
                try { s.receive(p) } catch (_: SocketTimeoutException) { continue } catch (_: Exception) { break }
                val text = String(p.data, p.offset, p.length, Charsets.UTF_8)
                if (!text.startsWith(REPLY)) continue
                val found = parse(text.removePrefix(REPLY), p.address.hostAddress ?: continue) ?: continue
                remember(found)
                _announces.tryEmit(found)
            }
        } finally {
            runCatching { s.close() }
            if (socket === s) socket = null
        }
    }

    private fun parse(body: String, from: String): Found? = runCatching {
        val o = JSONObject(body)
        if (o.optString("app") != "landeck") return null
        Found(
            id = o.getString("id"), name = o.optString("name"), host = o.optString("host"),
            ip = from, port = o.optInt("port", PORT), version = o.optString("version"), fp = o.optString("fp"),
        )
    }.getOrNull()

    private fun remember(f: Found) {
        _found.value = (_found.value + (f.id to f)).filterValues { System.currentTimeMillis() - it.seenAt < 120_000 }
    }

    /** Shout "where are you?" a few times. Answers arrive through the listening socket. */
    suspend fun probe(rounds: Int = 3, gapMs: Long = 700) = withContext(Dispatchers.IO) {
        _scanning.value = true
        try {
            repeat(rounds) {
                val s = socket ?: DatagramSocket().apply { broadcast = true }
                val ownSocket = s !== socket
                val data = "${PROBE}2".toByteArray()
                for (target in broadcastTargets()) {
                    runCatching { s.send(DatagramPacket(data, data.size, target, PORT)) }
                }
                if (ownSocket) {
                    // not listening (shouldn't happen in practice): read replies here for a moment
                    s.soTimeout = gapMs.toInt()
                    val buf = ByteArray(2048)
                    runCatching {
                        while (true) {
                            val p = DatagramPacket(buf, buf.size); s.receive(p)
                            val t = String(p.data, p.offset, p.length, Charsets.UTF_8)
                            if (t.startsWith(REPLY)) parse(t.removePrefix(REPLY), p.address.hostAddress ?: "")?.let(::remember)
                        }
                    }
                    s.close()
                } else delay(gapMs)
            }
        } finally {
            _scanning.value = false
        }
    }

    private fun broadcastTargets(): List<InetAddress> {
        val out = linkedSetOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val lp = cm.getLinkProperties(cm.activeNetwork)
            lp?.linkAddresses?.forEach { la ->
                val a = la.address
                if (a is Inet4Address && la.prefixLength in 8..30) {
                    val ip = a.address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }
                    val mask = -1 shl (32 - la.prefixLength)
                    val bc = ip or mask.inv()
                    out += InetAddress.getByAddress(byteArrayOf((bc ushr 24).toByte(), (bc ushr 16).toByte(), (bc ushr 8).toByte(), bc.toByte()))
                }
            }
        }
        return out.toList()
    }

    // --- mDNS through NSD ----------------------------------------------------------------------

    private fun startNsd() {
        if (nsdListener != null) return
        val mgr = context.getSystemService(NsdManager::class.java) ?: return
        nsd = mgr
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { nsdListener = null }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onServiceFound(info: NsdServiceInfo) { resolve(mgr, info) }
        }
        nsdListener = l
        runCatching { mgr.discoverServices("_landeck._tcp", NsdManager.PROTOCOL_DNS_SD, l) }
            .onFailure { nsdListener = null }
    }

    @Suppress("DEPRECATION")
    private fun resolve(mgr: NsdManager, info: NsdServiceInfo) {
        val cb = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceResolved(s: NsdServiceInfo) {
                val attrs = s.attributes.mapValues { (_, v) -> v?.toString(Charsets.UTF_8).orEmpty() }
                val id = attrs["id"].orEmpty()
                val host = if (Build.VERSION.SDK_INT >= 34) s.hostAddresses.firstOrNull { it is Inet4Address } else s.host
                val ip = host?.hostAddress ?: return
                if (id.isEmpty()) return
                val name = s.serviceName.removePrefix("LanDeck on ")
                val f = Found(id, name, name, ip, s.port, attrs["version"].orEmpty(), attrs["fp"].orEmpty())
                remember(f)
                _announces.tryEmit(f)
            }
        }
        runCatching { mgr.resolveService(info, cb) }
    }

    private fun stopNsd() {
        val l = nsdListener ?: return
        nsdListener = null
        runCatching { nsd?.stopServiceDiscovery(l) }
    }

    companion object {
        const val PORT = 8765
        const val PROBE = "LANDECK?"
        const val REPLY = "LANDECK!"
        private const val TAG = "LanDeck"
        fun log(msg: String) = Log.d(TAG, msg)
    }
}
