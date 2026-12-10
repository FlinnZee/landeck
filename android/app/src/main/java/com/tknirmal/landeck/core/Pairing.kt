package com.tknirmal.landeck.core

import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/**
 * Pairing with a PC we've never seen. The phone asks; the PC puts a code on its own screen; the
 * person types it here. Only someone sitting at that PC can see the code, so typing it proves
 * they are. The reply carries the PC's CA, which we check against the certificate we actually
 * talked to before pinning it for good.
 */
class Pairing(private val graph: Graph, val ip: String, val port: Int, private val expectId: String? = null) {
    private val trust = Tls.FirstContact()
    private val client = Tls.client(trust)
    private val base = "https://${Api.hostOf(ip)}:$port"

    var security: String = ""
        private set
    var pcName: String = ""
        private set
    var ttl: Int = 120
        private set

    private suspend fun post(path: String, body: JSONObject): JSONObject = try {
        client.newCall(
            Request.Builder().url(base + path).header("X-LanDeck", "1")
                .post(body.toString().toRequestBody(JSON_TYPE)).build(),
        ).awaitJson()
    } catch (e: IOException) {
        throw ApiException(0, "offline", "Couldn't reach the PC at $ip.")
    }

    /** Ask the PC to show a code. Safe to call again: it re-shows the same code for this phone. */
    suspend fun request(): Pairing {
        val res = post("/api/v1/pair/request", json("name" to graph.prefs.deviceName))
        security = res.optString("security")
        val server = res.optJSONObject("server") ?: JSONObject()
        pcName = server.optString("name").ifBlank { ip }
        ttl = res.optInt("ttl", 120)
        if (expectId != null && server.optString("id") != expectId) {
            throw ApiException(0, "wrong_pc", "A different PC answered at $ip.")
        }
        return this
    }

    suspend fun confirm(code: String): Pc {
        val res = post("/api/v1/pair", json("code" to code, "name" to graph.prefs.deviceName))
        val ca = res.getString("ca")
        val server = res.getJSONObject("server")
        val fp = Tls.fingerprint(Tls.cert(ca))
        val leaf = trust.seen?.firstOrNull()
        if (!Tls.signedBy(leaf, ca) || !fp.startsWith(server.optString("fp").uppercase())) {
            throw ApiException(0, "untrusted", "The PC's certificate didn't check out. Pairing stopped for safety.")
        }
        if (security.isNotBlank() && Tls.securityCode(fp) != security.uppercase()) {
            throw ApiException(0, "untrusted", "Security codes don't match. Pairing stopped for safety.")
        }
        val pc = Pc(
            id = server.getString("id"),
            name = server.optString("name").ifBlank { pcName },
            host = server.optString("hostname"),
            port = server.optInt("port", port),
            token = res.getString("token"),
            ca = ca,
            fp = fp.take(16),
            lastIp = ip,
            ips = server.optJSONArray("ips")?.strings().orEmpty(),
            deviceId = res.optJSONObject("device")?.optString("id").orEmpty(),
            version = server.optString("version"),
            lastSeen = System.currentTimeMillis(),
        )
        graph.adopt(pc)
        return pc
    }
}
