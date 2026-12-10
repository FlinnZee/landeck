package com.tknirmal.landeck.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

sealed interface LinkState {
    data object Idle : LinkState
    /** Looking for the PC: trying its last addresses, then asking the network. */
    data class Searching(val attempt: Int) : LinkState
    data class Online(val ip: String, val since: Long) : LinkState
    /** Not found this round; retrying by itself (sooner if the network changes or the PC shouts). */
    data class Waiting(val retryAt: Long, val attempt: Int) : LinkState
    /** The PC no longer knows this phone. Pairing again is the only way back. */
    data object Revoked : LinkState
}

/** One message from the PC. [data] is a JSONObject, JSONArray, primitive or null. */
class Event(val type: String, val data: Any?) {
    fun obj(): JSONObject = data as? JSONObject ?: JSONObject()
    fun arr(): JSONArray = data as? JSONArray ?: JSONArray()
}

/**
 * The always-on connection to one paired PC.
 *
 * It never gives up: it races every address it knows, asks the network when they all fail,
 * backs off gently, and jumps straight back in when Wi-Fi changes or the PC announces itself
 * after a reboot. Screens just watch [state] and [events]; they never manage the socket.
 */
class PcLink(initial: Pc, private val graph: Graph) {
    @Volatile var pc: Pc = initial
        private set

    val http: OkHttpClient = Tls.client(Tls.pinned(initial.ca))
    private val wsClient = http.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(0, TimeUnit.SECONDS).build()

    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 128)
    val events: SharedFlow<Event> = _events.asSharedFlow()

    private val _frames = MutableSharedFlow<ByteArray>(extraBufferCapacity = 2, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val frames: SharedFlow<ByteArray> = _frames.asSharedFlow()

    private val _hello = MutableStateFlow<JSONObject?>(null)
    /** What the PC said when we connected: features, server info, this device. */
    val hello: StateFlow<JSONObject?> = _hello.asStateFlow()

    private val _rtt = MutableStateFlow<Int?>(null)
    val rtt: StateFlow<Int?> = _rtt.asStateFlow()

    val api = Api(this)

    @Volatile var address: String? = null
        private set

    private val topics = HashMap<String, Int>()
    private val kicks = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null
    @Volatile private var socket: Sock? = null
    @Volatile var beat: Int = 5
        private set

    val online: Boolean get() = _state.value is LinkState.Online

    fun features(): JSONObject = _hello.value?.optJSONObject("features") ?: JSONObject()
    fun feature(name: String): Boolean = features().optBoolean(name, true)

    fun updatePc(p: Pc) { pc = p }

    @Synchronized
    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) { kick(); return }
        if (_state.value == LinkState.Revoked) return
        job = scope.launch(Dispatchers.IO) { loop() }
    }

    @Synchronized
    fun stop() {
        job?.cancel(); job = null
        socket?.ws?.close(1000, "bye"); socket = null
        address = null
        if (_state.value != LinkState.Revoked) _state.value = LinkState.Idle
    }

    /** Try again right now (network changed, PC announced itself, a request failed). */
    fun kick() { kicks.trySend(Unit) }

    fun send(o: JSONObject): Boolean = socket?.ws?.send(o.toString()) ?: false

    /** Slow heartbeats in the background: fewer radio wake-ups, same liveness. */
    fun setBeat(seconds: Int) {
        beat = seconds
        send(json("type" to "beat", "s" to seconds))
    }

    fun subscribe(topic: String) {
        val first = synchronized(topics) {
            val n = (topics[topic] ?: 0) + 1
            topics[topic] = n
            n == 1
        }
        if (first) send(json("type" to "sub", "topics" to listOf(topic)))
    }

    fun unsubscribe(topic: String) {
        val last = synchronized(topics) {
            val n = (topics[topic] ?: 0) - 1
            if (n <= 0) { topics.remove(topic); true } else { topics[topic] = n; false }
        }
        if (last) send(json("type" to "unsub", "topics" to listOf(topic)))
    }

    internal fun onUnauthorized() {
        _state.value = LinkState.Revoked
        socket?.ws?.cancel()
    }

    fun resetRevoked() { if (_state.value == LinkState.Revoked) _state.value = LinkState.Idle }

    // --- the loop ------------------------------------------------------------------------------

    private suspend fun loop() {
        var attempt = 0
        while (coroutineContext.isActive) {
            _state.value = LinkState.Searching(attempt)
            var s = race(candidates())
            if (s == null) {
                // nobody home at the old addresses: ask the network, then try whatever answered
                graph.discovery.probe(rounds = 2, gapMs = 600)
                val fresh = graph.discovery.recent(pc.id, 10_000)
                if (fresh != null) s = race(listOf(fresh.ip to fresh.port))
            }
            if (s == null) {
                attempt++
                val wait = when {
                    attempt <= 2 -> 1_500L
                    attempt <= 5 -> 4_000L
                    attempt <= 10 -> 8_000L
                    else -> 15_000L
                }
                _state.value = LinkState.Waiting(System.currentTimeMillis() + wait, attempt)
                withTimeoutOrNull(wait) { kicks.receive() }
                continue
            }
            attempt = 0
            val code = serve(s)
            if (code == 4401 || _state.value == LinkState.Revoked) {
                _state.value = LinkState.Revoked
                return
            }
            delay(300)
        }
    }

    private fun candidates(): List<Pair<String, Int>> {
        val out = LinkedHashMap<String, Int>()
        graph.discovery.recent(pc.id)?.let { out[it.ip] = it.port }
        if (pc.lastIp.isNotBlank()) out.putIfAbsent(pc.lastIp, pc.port)
        pc.ips.forEach { out.putIfAbsent(it, pc.port) }
        return out.map { it.key to it.value }
    }

    /** Dial every candidate at once; the first that says hello wins, the rest are hung up. */
    private suspend fun race(cands: List<Pair<String, Int>>): Sock? {
        if (cands.isEmpty()) return null
        return coroutineScope {
            val tries = cands.map { (ip, port) -> async { open(ip, port) } }
            var winner: Sock? = null
            val pending = tries.toMutableList()
            while (pending.isNotEmpty() && winner == null) {
                val (done, res) = select { pending.forEach { d -> d.onAwait { d to it } } }
                pending.remove(done)
                winner = res
            }
            pending.forEach { it.cancel() }
            tries.forEach { t -> if (t.isCompleted && !t.isCancelled) t.getCompleted()?.takeIf { it !== winner }?.ws?.cancel() }
            winner
        }
    }

    private suspend fun open(ip: String, port: Int): Sock? {
        val sock = Sock(ip, port)
        val req = Request.Builder().url("https://${Api.hostOf(ip)}:$port/ws").build()
        sock.ws = wsClient.newWebSocket(req, sock)
        var ok = false
        try {
            ok = withTimeoutOrNull(4_500) { runCatching { sock.hello.await() }.getOrNull() } != null
        } finally {
            // lost the race, timed out or got cancelled: hang this one up so it never lingers
            if (!ok) sock.ws?.cancel()
        }
        return if (ok) sock else null
    }

    private suspend fun serve(s: Sock): Int = coroutineScope {
        socket = s
        address = s.ip
        _hello.value = s.helloData
        val now = System.currentTimeMillis()
        _state.value = LinkState.Online(s.ip, now)
        graph.prefs.update(pc.id) {
            val server = s.helloData?.optJSONObject("server")
            it.copy(
                lastIp = s.ip, port = s.port, lastSeen = now,
                name = server?.optString("name")?.ifBlank { null } ?: it.name,
                version = server?.optString("version") ?: it.version,
                ips = server?.optJSONArray("ips")?.strings() ?: it.ips,
            )
        }
        graph.prefs.pc(pc.id)?.let { pc = it }
        val wanted = synchronized(topics) { topics.keys.toList() }
        if (wanted.isNotEmpty()) send(json("type" to "sub", "topics" to wanted))
        if (beat != 5) send(json("type" to "beat", "s" to beat))
        _events.tryEmit(Event("link.online", null))

        // watchdog: the PC pings every `beat` seconds; silence for three beats means the path is dead
        val dog = launch {
            while (isActive) {
                delay(2_000)
                if (System.currentTimeMillis() - s.lastRx > beat * 3_000L + 4_000L) { s.ws?.cancel(); break }
            }
        }
        val code = s.closed.await()
        dog.cancel()
        if (socket === s) { socket = null; address = null }
        _rtt.value = null
        _events.tryEmit(Event("link.offline", code))
        code
    }

    // --- one websocket ---------------------------------------------------------------------------

    private inner class Sock(val ip: String, val port: Int) : WebSocketListener() {
        var ws: WebSocket? = null
        val hello = CompletableDeferred<JSONObject>()
        val closed = CompletableDeferred<Int>()
        var helloData: JSONObject? = null
        @Volatile var lastRx = System.currentTimeMillis()

        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(json("type" to "auth", "token" to pc.token, "beat" to beat, "client" to "android").toString())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            lastRx = System.currentTimeMillis()
            val o = runCatching { JSONObject(text) }.getOrNull() ?: return
            when (val type = o.optString("type")) {
                "hello" -> { helloData = o.optJSONObject("data"); hello.complete(helloData ?: JSONObject()) }
                "ping" -> webSocket.send("""{"type":"pong"}""")
                "revoked" -> onUnauthorized()
                else -> {
                    if (socket !== this) return
                    val raw = o.opt("data")
                    val data = if (raw is String && (raw.startsWith("{") || raw.startsWith("["))) runCatching { JSONTokener(raw).nextValue() }.getOrDefault(raw) else raw
                    if (type == "features") _hello.value = (_hello.value ?: JSONObject()).put("features", data)
                    _events.tryEmit(Event(type, if (data == JSONObject.NULL) null else data))
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            lastRx = System.currentTimeMillis()
            if (socket === this) _frames.tryEmit(bytes.toByteArray())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            if (code == 4401) onUnauthorized()
            finish(code)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish(code)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (response?.code == 401) onUnauthorized()
            finish(-1)
        }

        private fun finish(code: Int) {
            hello.completeExceptionally(IllegalStateException("closed $code"))
            closed.complete(code)
        }
    }
}
