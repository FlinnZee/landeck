package com.tknirmal.landeck.core

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A PC this phone has paired with. Everything needed to find it again and trust it. */
data class Pc(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val token: String,
    val ca: String,          // base64 DER of the PC's own CA, pinned at pairing
    val fp: String,          // first 16 hex of the CA's SHA-256, matched against discovery replies
    val lastIp: String,
    val ips: List<String> = emptyList(),
    val deviceId: String = "",
    val version: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val lastSeen: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("host", host).put("port", port).put("token", token)
        .put("ca", ca).put("fp", fp).put("lastIp", lastIp).put("ips", JSONArray(ips))
        .put("deviceId", deviceId).put("version", version).put("addedAt", addedAt).put("lastSeen", lastSeen)

    companion object {
        fun from(o: JSONObject) = Pc(
            id = o.getString("id"), name = o.optString("name"), host = o.optString("host"),
            port = o.optInt("port", 8765), token = o.getString("token"), ca = o.getString("ca"),
            fp = o.optString("fp"), lastIp = o.optString("lastIp"),
            ips = o.optJSONArray("ips")?.strings().orEmpty(),
            deviceId = o.optString("deviceId"), version = o.optString("version"),
            addedAt = o.optLong("addedAt"), lastSeen = o.optLong("lastSeen"),
        )
    }
}

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("landeck", Context.MODE_PRIVATE)

    private val _pcs = MutableStateFlow(load())
    val pcs: StateFlow<List<Pc>> = _pcs.asStateFlow()

    private val _current = MutableStateFlow(sp.getString("current", null))
    val current: StateFlow<String?> = _current.asStateFlow()

    private fun load(): List<Pc> = runCatching {
        JSONArray(sp.getString("pcs", "[]")).objects().map(Pc::from)
    }.getOrDefault(emptyList())

    private fun save(list: List<Pc>) {
        sp.edit().putString("pcs", JSONArray(list.map { it.toJson() }).toString()).apply()
        _pcs.value = list
    }

    fun pc(id: String?): Pc? = _pcs.value.firstOrNull { it.id == id }

    fun upsert(pc: Pc) = synchronized(this) {
        save(_pcs.value.filterNot { it.id == pc.id } + pc)
    }

    fun update(id: String, f: (Pc) -> Pc) = synchronized(this) {
        val list = _pcs.value
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        val updated = f(list[i])
        if (updated != list[i]) save(list.toMutableList().also { it[i] = updated })
    }

    fun forget(id: String) = synchronized(this) {
        save(_pcs.value.filterNot { it.id == id })
        if (_current.value == id) setCurrent(_pcs.value.firstOrNull()?.id)
    }

    fun setCurrent(id: String?) {
        sp.edit().putString("current", id).apply()
        _current.value = id
    }

    var deviceName: String
        get() = sp.getString("deviceName", null) ?: defaultDeviceName()
        set(v) = sp.edit().putString("deviceName", v.trim().take(48)).apply()

    var bridge: Boolean
        get() = sp.getBoolean("bridge", false)
        set(v) = sp.edit().putBoolean("bridge", v).apply()

    var bridgeMedia: Boolean
        get() = sp.getBoolean("bridgeMedia", true)
        set(v) = sp.edit().putBoolean("bridgeMedia", v).apply()

    var bridgeAlerts: Boolean
        get() = sp.getBoolean("bridgeAlerts", true)
        set(v) = sp.edit().putBoolean("bridgeAlerts", v).apply()

    var pointerSpeed: Float
        get() = sp.getFloat("pointerSpeed", 1.4f)
        set(v) = sp.edit().putFloat("pointerSpeed", v).apply()

    var naturalScroll: Boolean
        get() = sp.getBoolean("naturalScroll", true)
        set(v) = sp.edit().putBoolean("naturalScroll", v).apply()

    var lastNotifyTs: Double
        get() = sp.getString("lastNotifyTs", "0")!!.toDoubleOrNull() ?: 0.0
        set(v) = sp.edit().putString("lastNotifyTs", v.toString()).apply()

    companion object {
        fun defaultDeviceName(): String {
            val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
            val model = Build.MODEL
            return (if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model").take(48)
        }
    }
}

// --- small org.json helpers -------------------------------------------------------------------

fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray.strings(): List<String> = (0 until length()).map { optString(it) }
fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).takeIf { has(key) }
fun JSONObject.dbl(key: String): Double? = if (has(key) && !isNull(key)) optDouble(key) else null
fun JSONObject.arr(key: String): List<JSONObject> = optJSONArray(key)?.objects().orEmpty()
fun json(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().apply {
    for ((k, v) in pairs) put(k, when (v) {
        null -> JSONObject.NULL
        is List<*> -> JSONArray(v)
        is Map<*, *> -> JSONObject(v)
        else -> v
    })
}
