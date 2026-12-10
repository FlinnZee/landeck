package com.tknirmal.landeck.share

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tknirmal.landeck.LanDeckApp
import com.tknirmal.landeck.core.LinkState
import com.tknirmal.landeck.core.Transfers
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.Bar
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Glyph
import com.tknirmal.landeck.ui.LanDeckTheme
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.Motion
import com.tknirmal.landeck.ui.PillButton
import com.tknirmal.landeck.ui.Spinner
import com.tknirmal.landeck.ui.Tone
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.pressable
import com.tknirmal.landeck.ui.readable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** "Send to PC" in Android's share sheet: links open on the PC, text lands on its clipboard, files go to its Downloads. */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        // EXTRA_STREAM is the contract; some apps only fill ClipData or the data URI, so take those too
        val clip = intent.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
        val uris = (streams(intent) + clip + listOfNotNull(intent.data)).distinct()
        setContent { LanDeckTheme { ShareSheet(text, uris, intent.type) { finish() } } }
    }

    @Suppress("DEPRECATION")
    private fun streams(i: Intent): List<Uri> = when (i.action) {
        Intent.ACTION_SEND -> listOfNotNull(
            if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) as? Uri,
        )
        Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else i.getParcelableArrayListExtra<Parcelable>(Intent.EXTRA_STREAM)?.filterIsInstance<Uri>()).orEmpty()
        else -> emptyList()
    }
}

@Composable
private fun ShareSheet(text: String?, uris: List<Uri>, mime: String?, close: () -> Unit) {
    val graph = LanDeckApp.graph
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val link by graph.link.collectAsState()
    val pcs by graph.prefs.pcs.collectAsState()
    val state = link?.state?.collectAsState()?.value
    var phase by remember { mutableStateOf("ready") } // ready, sending, done, error
    var message by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    val picked = remember(uris) { uris.map { Transfers.describe(ctx.contentResolver, it, mime) } }
    val isUrl = text != null && Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(text)
    val rise = remember { Animatable(1f) }
    val px = with(LocalDensity.current) { 400.dp.toPx() }
    LaunchedEffect(Unit) { rise.animateTo(0f, Motion.settle()) }
    LaunchedEffect(link) { link?.start(graph.scope) }

    fun go(block: suspend () -> String) {
        phase = "sending"
        scope.launch {
            val l = link
            try {
                if (l == null) throw IllegalStateException("Pair a PC in LanDeck first.")
                withTimeoutOrNull(9_000) { l.state.first { it is LinkState.Online } }
                    ?: throw IllegalStateException("${l.pc.name} isn't reachable right now.")
                message = block()
                phase = "done"
                delay(1100)
                close()
            } catch (e: SecurityException) {
                message = "The app you shared from didn't let LanDeck read that file."
                phase = "error"
            } catch (e: Exception) {
                message = e.message ?: "Couldn't send."
                phase = "error"
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Ld.Scrim).pointerInput(Unit) { detectTapGesturesClose(close) }, contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.readable(560.dp).graphicsLayer { translationY = rise.value * px }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Ld.Surface)
                .pointerInput(Unit) {}
                .navigationBarsPadding().padding(20.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(CircleShape).background(Ld.Outline))
            Gap(16.dp)
            Text(if (pcs.isEmpty()) "No PC paired" else "Send to ${link?.pc?.name ?: "PC"}", style = Type.Heading)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (c, t) = when (state) {
                    is LinkState.Online -> Ld.Accent to "Connected"
                    is LinkState.Waiting -> Ld.Warn to "Not answering · retrying"
                    LinkState.Revoked -> Ld.Danger to "This phone was removed on the PC"
                    else -> Ld.Ink3 to "Connecting…"
                }
                Box(Modifier.size(7.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(8.dp)); Meta(t)
            }
            Gap(16.dp)
            if (picked.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ld.Raised).padding(14.dp)) {
                    picked.take(4).forEach { p ->
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Glyph("file", tint = Ld.Ink2, size = 18.dp); Spacer(Modifier.width(10.dp))
                            Text(p.name, style = Type.Label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (p.size >= 0) Meta(size(p.size))
                        }
                    }
                    if (picked.size > 4) Meta("and ${picked.size - 4} more")
                }
            } else if (text != null) {
                Text(text, style = Type.Body.copy(color = Ld.Ink2), maxLines = 4, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ld.Raised).padding(14.dp))
            }
            Gap(18.dp)
            AnimatedContent(phase, label = "share", transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }) { ph ->
                when (ph) {
                    "sending" -> Column {
                        Row(verticalAlignment = Alignment.CenterVertically) { Spinner(size = 18.dp); Spacer(Modifier.width(12.dp)); Text("Sending…", style = Type.Label) }
                        if (picked.isNotEmpty()) { Gap(12.dp); Bar(progress, color = Ld.Accent) }
                    }
                    "done" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph("check", tint = Ld.Accent); Spacer(Modifier.width(12.dp)); Text(message, style = Type.Label.copy(color = Ld.Accent))
                    }
                    else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (ph == "error") Text(message, style = Type.Label.copy(color = Ld.Danger))
                        when {
                            pcs.isEmpty() -> PillButton("Open LanDeck", Modifier.fillMaxWidth(), tone = Tone.Primary) {
                                ctx.startActivity(Intent(ctx, com.tknirmal.landeck.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); close()
                            }
                            picked.isNotEmpty() -> PillButton(if (picked.size == 1) "Send file" else "Send ${picked.size} files", Modifier.fillMaxWidth(),
                                icon = "upload", tone = Tone.Primary) {
                                go {
                                    val api = link!!.api
                                    val total = picked.sumOf { it.size.coerceAtLeast(0) }.coerceAtLeast(1)
                                    var before = 0L
                                    picked.forEach { p ->
                                        Transfers.upload(api, ctx.contentResolver, p, null, null, shared = true) { done, _ ->
                                            progress = ((before + done).toFloat() / total).coerceIn(0f, 1f)
                                        }
                                        before += p.size.coerceAtLeast(0)
                                    }
                                    if (picked.size == 1) "Saved on the PC" else "${picked.size} files saved on the PC"
                                }
                            }
                            text != null -> {
                                if (isUrl) PillButton("Open on the PC", Modifier.fillMaxWidth(), icon = "external", tone = Tone.Primary) {
                                    go { link!!.api.post("/apps/open-url", json("url" to text)); "Opened on the PC" }
                                }
                                PillButton("Copy to the PC's clipboard", Modifier.fillMaxWidth(), icon = "clipboard", tone = if (isUrl) Tone.Secondary else Tone.Primary) {
                                    go { link!!.api.post("/clipboard", json("text" to text)); "On the PC's clipboard" }
                                }
                            }
                        }
                        PillButton("Cancel", Modifier.fillMaxWidth(), tone = Tone.Ghost, onClick = close)
                    }
                }
            }
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapGesturesClose(close: () -> Unit) {
    detectTapGestures { close() }
}

private fun size(n: Long): String {
    if (n < 1024) return "$n B"
    val units = listOf("KB", "MB", "GB", "TB")
    var v = n / 1024.0; var i = 0
    while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
    return String.format(Locale.US, if (v >= 100) "%.0f %s" else "%.1f %s", v, units[i])
}
