package com.tknirmal.landeck.core

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(val status: Int, val error: String, message: String) : Exception(message)

val JSON_TYPE = "application/json".toMediaType()

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) { cont.resume(response) }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}

/** Like [await] but reads and parses the body on OkHttp's own thread, never the caller's. */
suspend fun Call.awaitJson(): JSONObject = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) {
            val result = runCatching { response.json() }
            if (!cont.isActive) return
            result.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}

/** Turns a response into JSON, or a friendly [ApiException] carrying the PC's own message. */
fun Response.json(): JSONObject = use { res ->
    val text = res.body.string()
    val obj = runCatching { JSONObject(text.ifBlank { "{}" }) }.getOrElse { JSONObject() }
    if (!res.isSuccessful) {
        throw ApiException(res.code, obj.optString("error", "http_${res.code}"),
            obj.optString("detail").ifBlank { "The PC answered ${res.code}." })
    }
    obj
}

/** REST calls to the PC behind a [PcLink], over its pinned connection, at whatever address it has now. */
class Api(private val link: PcLink) {
    private val client: OkHttpClient get() = link.http

    fun base(): String {
        val ip = link.address ?: throw ApiException(0, "offline", "Not connected to ${link.pc.name}.")
        return "https://${hostOf(ip)}:${link.pc.port}"
    }

    /** Module routes live under /api/v1; callers may pass "/media" or a full "/api/v1/..." link. */
    fun url(path: String): String = base() + (if (path.startsWith("/api/") || path.startsWith("/ws")) path else "/api/v1$path")

    private fun build(path: String, query: Map<String, Any?>): HttpUrl {
        val b = url(path).toHttpUrl().newBuilder()
        for ((k, v) in query) if (v != null) b.addQueryParameter(k, v.toString())
        return b.build()
    }

    /** Extra headers for every call (the terminal's session id). */
    val extraHeaders = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun req(path: String, query: Map<String, Any?> = emptyMap()) = Request.Builder()
        .url(build(path, query))
        .header("Authorization", "Bearer ${link.pc.token}")
        .header("X-LanDeck", "1")
        .apply { extraHeaders.forEach { (k, v) -> header(k, v) } }

    private suspend fun run(r: Request): JSONObject = try {
        client.newCall(r).awaitJson()
    } catch (e: ApiException) {
        if (e.status == 401) link.onUnauthorized()
        throw e
    } catch (e: IOException) {
        link.kick()
        throw ApiException(0, "offline", "Couldn't reach ${link.pc.name}.")
    }

    suspend fun get(path: String, query: Map<String, Any?> = emptyMap()) = run(req(path, query).get().build())

    suspend fun post(path: String, body: JSONObject? = null, query: Map<String, Any?> = emptyMap()) =
        run(req(path, query).post((body ?: JSONObject()).toString().toRequestBody(JSON_TYPE)).build())

    suspend fun put(path: String, body: RequestBody, query: Map<String, Any?> = emptyMap()) =
        run(req(path, query).put(body).build())

    suspend fun delete(path: String, query: Map<String, Any?> = emptyMap()) = run(req(path, query).delete().build())

    suspend fun bytes(path: String, query: Map<String, Any?> = emptyMap()): ByteArray {
        val r = if (path.startsWith("https://")) Request.Builder().url(path).build() else req(path, query).get().build()
        val res = try { client.newCall(r).await() } catch (e: IOException) {
            throw ApiException(0, "offline", "Couldn't reach ${link.pc.name}.")
        }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            res.use {
                if (!it.isSuccessful) throw ApiException(it.code, "http_${it.code}", "The PC answered ${it.code}.")
                it.body.bytes()
            }
        }
    }

    /** Opens a raw response (downloads); the caller closes it. */
    suspend fun open(pathOrUrl: String): Response {
        val u = if (pathOrUrl.startsWith("https://")) pathOrUrl else url(pathOrUrl)
        val res = try { client.newCall(Request.Builder().url(u).build()).await() } catch (e: IOException) {
            throw ApiException(0, "offline", "Couldn't reach ${link.pc.name}.")
        }
        if (!res.isSuccessful) { res.close(); throw ApiException(res.code, "http_${res.code}", "The PC answered ${res.code}.") }
        return res
    }

    companion object {
        fun hostOf(ip: String) = if (ip.contains(':')) "[$ip]" else ip
    }
}
