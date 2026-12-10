package com.tknirmal.landeck.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import com.tknirmal.landeck.core.Event
import com.tknirmal.landeck.core.LinkState
import com.tknirmal.landeck.core.PcLink
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/** Subscribe to a live topic while this screen is on, and let go when it leaves. */
@Composable
fun Subscribe(link: PcLink?, vararg topics: String) {
    DisposableEffect(link, *topics) {
        topics.forEach { link?.subscribe(it) }
        onDispose { topics.forEach { link?.unsubscribe(it) } }
    }
}

@Composable
fun OnEvent(link: PcLink?, vararg types: String, handler: (Event) -> Unit) {
    val h by rememberUpdatedState(handler)
    LaunchedEffect(link) {
        link?.events?.collect { if (it.type in types) h(it) }
    }
}

@Composable
fun isOnline(link: PcLink?): Boolean {
    val st by (link?.state ?: MutableStateFlow(LinkState.Idle)).collectAsState()
    return st is LinkState.Online
}

/**
 * Loads something from the PC when the screen opens and again every time the link comes back.
 * [key] forces a reload when it changes.
 */
@Composable
fun <T> rememberLoad(link: PcLink?, key: Any? = Unit, load: suspend (PcLink) -> T): State<Loaded<T>> {
    val online = isOnline(link)
    return produceState<Loaded<T>>(Loaded.Loading, link, online, key) {
        val l = link ?: return@produceState
        if (!online && value !is Loaded.Ok) { value = Loaded.Loading; return@produceState }
        if (!online) return@produceState
        value = try { Loaded.Ok(load(l)) } catch (e: Exception) { Loaded.Failed(e.message ?: "Couldn't load.") }
    }
}

sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>
    data class Ok<T>(val value: T) : Loaded<T>
    data class Failed(val message: String) : Loaded<Nothing>
}

// --- formatting -----------------------------------------------------------------------------

private val one = DecimalFormat("0.0")
private val whole = DecimalFormat("#,##0")

fun bytes(n: Double?): String {
    if (n == null || n.isNaN()) return "–"
    if (abs(n) < 1024) return "${n.toLong()} B"
    val units = listOf("KB", "MB", "GB", "TB", "PB")
    val e = (ln(abs(n)) / ln(1024.0)).toInt().coerceIn(1, units.size)
    val v = n / 1024.0.pow(e)
    return "${if (v >= 100) whole.format(v) else one.format(v)} ${units[e - 1]}"
}

fun bytes(n: Long?) = bytes(n?.toDouble())
fun rate(bps: Double?) = if (bps == null) "–" else bytes(bps) + "/s"
fun pct(v: Double?) = if (v == null || v.isNaN()) "–" else "${v.toInt()}%"

fun ago(epochSec: Double?): String {
    if (epochSec == null || epochSec <= 0) return "–"
    val s = (System.currentTimeMillis() / 1000.0 - epochSec).toLong()
    return when {
        s < 45 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        s < 86400 * 7 -> "${s / 86400} d ago"
        else -> java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date((epochSec * 1000).toLong()))
    }
}

fun duration(sec: Double?): String {
    if (sec == null || sec.isNaN() || sec < 0) return "–"
    val t = sec.toLong()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun uptime(sec: Double?): String {
    if (sec == null) return "–"
    val t = sec.toLong()
    val d = t / 86400; val h = (t % 86400) / 3600; val m = (t % 3600) / 60
    return when { d > 0 -> "${d}d ${h}h"; h > 0 -> "${h}h ${m}m"; else -> "${m}m" }
}
