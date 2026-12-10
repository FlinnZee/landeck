package com.tknirmal.landeck.core

import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.tknirmal.landeck.bridge.BridgeService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** The app's one object graph: storage, discovery and the live link to the chosen PC. */
class Graph(val app: Application) {
    val prefs = Prefs(app)
    val discovery = Discovery(app)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val links = HashMap<String, PcLink>()
    private val _link = MutableStateFlow<PcLink?>(null)
    /** The link to the PC currently on screen (null until a PC is paired). */
    val link: StateFlow<PcLink?> = _link.asStateFlow()

    private val _foreground = MutableStateFlow(false)
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    private var graceJob: Job? = null
    private var listening = false

    @Synchronized
    fun linkFor(pc: Pc): PcLink {
        val existing = links[pc.id]
        if (existing != null && existing.pc.token == pc.token && existing.pc.ca == pc.ca) {
            existing.updatePc(pc); return existing
        }
        existing?.stop()
        return PcLink(pc, this).also { links[pc.id] = it }
    }

    fun select(id: String?) {
        prefs.setCurrent(id)
    }

    init {
        // follow the chosen PC
        scope.launch {
            combine(prefs.current, prefs.pcs) { cur, pcs -> pcs.firstOrNull { it.id == cur } ?: pcs.firstOrNull() }
                .collect { pc ->
                    val next = pc?.let { linkFor(it) }
                    val prev = _link.value
                    if (prev != null && prev !== next) prev.stop()
                    _link.value = next
                    if (next != null && wantLive()) next.start(scope)
                    if (pc != null && prefs.current.value != pc.id) prefs.setCurrent(pc.id)
                }
        }
        // a PC that just came back shouts; reconnect at once instead of waiting out the backoff
        scope.launch {
            discovery.announces.collect { f ->
                val l = _link.value ?: return@collect
                if (f.id == l.pc.id && !l.online) l.kick()
            }
        }
        val cm = app.getSystemService(ConnectivityManager::class.java)
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { _link.value?.kick() }
                override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) { _link.value?.kick() }
            })
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = onForeground(true)
            override fun onStop(owner: LifecycleOwner) = onForeground(false)
        })
    }

    private fun wantLive() = _foreground.value || prefs.bridge

    private fun onForeground(fg: Boolean) {
        _foreground.value = fg
        graceJob?.cancel()
        if (fg) {
            listen(true)
            _link.value?.let { it.setBeat(5); it.start(scope) }
        } else {
            _link.value?.setBeat(if (prefs.bridge) 25 else 10)
            graceJob = scope.launch {
                // a short grace so flipping to another app and back doesn't drop the session
                delay(if (prefs.bridge) 1_000 else 45_000)
                if (!_foreground.value) {
                    if (!prefs.bridge) { _link.value?.stop(); listen(false) }
                    else ensureBridge()
                }
            }
        }
    }

    /** Keeps the ear open for PCs while the app is visible or the bridge needs it. */
    @Synchronized
    fun listen(on: Boolean) {
        if (on == listening) return
        listening = on
        if (on) discovery.acquire(scope) else discovery.release()
    }

    fun ensureBridge() {
        if (!prefs.bridge || prefs.pcs.value.isEmpty()) return
        runCatching { ContextCompat.startForegroundService(app, Intent(app, BridgeService::class.java)) }
    }

    fun stopBridge() {
        app.stopService(Intent(app, BridgeService::class.java))
    }

    /** Called after pairing: forget any stale link for this PC and connect fresh. */
    fun adopt(pc: Pc) {
        synchronized(this) { links.remove(pc.id)?.stop() }
        prefs.upsert(pc)
        prefs.setCurrent(pc.id)
        _link.value?.let { if (it.pc.id == pc.id) it.start(scope) }
    }

    fun forget(id: String) {
        synchronized(this) { links.remove(id)?.stop() }
        prefs.forget(id)
        if (prefs.pcs.value.isEmpty()) stopBridge()
    }
}
