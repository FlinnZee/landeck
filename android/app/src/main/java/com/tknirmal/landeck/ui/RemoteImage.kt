package com.tknirmal.landeck.ui

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.tknirmal.landeck.core.PcLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Thumbnails, app icons and album art from the PC, decoded small and kept in memory. */
object Images {
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun peek(key: String): ImageBitmap? = cache.get(key)

    suspend fun load(link: PcLink?, src: String, maxPx: Int = 512): ImageBitmap? {
        cache.get(src)?.let { return it }
        val bytes = withContext(Dispatchers.IO) {
            runCatching {
                if (src.startsWith("data:")) Base64.decode(src.substringAfter(","), Base64.DEFAULT)
                else link?.api?.bytes(if (src.startsWith("/")) link.api.url(src) else src)
            }.getOrNull()
        } ?: return null
        val bmp = withContext(Dispatchers.Default) { decode(bytes, maxPx) } ?: return null
        cache.put(src, bmp)
        return bmp
    }

    fun decode(bytes: ByteArray, maxPx: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }
}

@Composable
fun RemoteImage(
    link: PcLink?,
    src: String?,
    modifier: Modifier = Modifier,
    scale: ContentScale = ContentScale.Crop,
    maxPx: Int = 512,
    fallback: @Composable () -> Unit = {},
) {
    var bmp by remember(src) { mutableStateOf(src?.let { Images.peek(it) }) }
    LaunchedEffect(src) {
        if (src != null && bmp == null) bmp = Images.load(link, src, maxPx)
    }
    val a by animateFloatAsState(if (bmp != null) 1f else 0f, tween(260), label = "img")
    Box(modifier.background(Ld.Raised)) {
        if (bmp == null) fallback()
        bmp?.let { Image(it, null, Modifier.matchParentSize().graphicsLayer { alpha = a }, contentScale = scale) }
    }
}
