package com.tknirmal.landeck.core

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/** Phone to PC and PC to phone file copies, resumable on the PC side and chunked. */
object Transfers {
    private val OCTET = "application/octet-stream".toMediaType()

    data class Picked(val uri: Uri, val name: String, val size: Long)

    fun describe(cr: ContentResolver, uri: Uri, mimeHint: String? = null): Picked {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = -1L
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        if (size < 0) size = runCatching { cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L }.getOrDefault(-1L)
        if (!name.contains('.')) {
            // a bare media id ("1000000039") makes a useless file on the PC: give it its real extension
            val mime = runCatching { cr.getType(uri) }.getOrNull() ?: mimeHint?.takeIf { '*' !in it }
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { name = "$name.$it" }
        }
        return Picked(uri, name.replace(Regex("[\\\\/:*?\"<>|]"), "_"), size)
    }

    /** Sends one file. [root]/[path] pick the PC folder; null means the PC's upload folder. */
    suspend fun upload(
        api: Api, cr: ContentResolver, p: Picked, root: String?, path: String?, shared: Boolean = false,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): JSONObject = withContext(Dispatchers.IO) {
        val size = if (p.size >= 0) p.size else readAll(cr, p.uri).size.toLong()
        val start = api.post("/files/upload", json("name" to p.name, "size" to size, "root" to root, "path" to path))
        val id = start.getString("id")
        val chunk = start.optInt("chunk_size", 4 * 1024 * 1024)
        var offset = 0L
        try {
            cr.openInputStream(p.uri)!!.use { input ->
                val buf = ByteArray(chunk)
                while (true) {
                    coroutineContext.ensureActive()
                    var n = 0
                    while (n < chunk) {
                        val r = input.read(buf, n, chunk - n)
                        if (r < 0) break
                        n += r
                    }
                    if (n == 0) break
                    api.put("/files/upload/$id", buf.copyOf(n).toRequestBody(OCTET), mapOf("offset" to offset))
                    offset += n
                    onProgress(offset, size)
                    if (n < chunk) break
                }
            }
            api.post("/files/upload/$id/complete", null, if (shared) mapOf("toast" to 1) else emptyMap())
        } catch (e: Exception) {
            runCatching { api.delete("/files/upload/$id") }
            throw e
        }
    }

    private fun readAll(cr: ContentResolver, uri: Uri) = cr.openInputStream(uri)!!.use { it.readBytes() }

    /** Saves a PC file into the phone's Downloads. Returns a human description of where it went. */
    suspend fun download(
        context: Context, api: Api, url: String, name: String, onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): String = withContext(Dispatchers.IO) {
        api.open(url).use { res ->
            val body = res.body
            val total = body.contentLength()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                ?: "application/octet-stream"
            val (out, where, finish) = sink(context, name, mime)
            out.use { o ->
                val input = body.byteStream()
                val buf = ByteArray(256 * 1024)
                var done = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val r = input.read(buf)
                    if (r < 0) break
                    o.write(buf, 0, r)
                    done += r
                    onProgress(done, total)
                }
            }
            finish()
            where
        }
    }

    private fun sink(context: Context, name: String, mime: String): Triple<OutputStream, String, () -> Unit> {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/LanDeck")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val item = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            val out = cr.openOutputStream(item)!!
            return Triple(out, "Downloads/LanDeck") {
                cr.update(item, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            }
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "LanDeck").apply { mkdirs() }
        val f = File(dir, name)
        return Triple(f.outputStream(), f.absolutePath) {}
    }
}
