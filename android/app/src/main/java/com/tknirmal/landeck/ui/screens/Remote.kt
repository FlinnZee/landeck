package com.tknirmal.landeck.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tknirmal.landeck.core.PcLink
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.Buzz
import com.tknirmal.landeck.ui.Dims
import com.tknirmal.landeck.ui.Field
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Glyph
import com.tknirmal.landeck.ui.Header
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.LinkBanner
import com.tknirmal.landeck.ui.BarHeight
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.RoundIcon
import com.tknirmal.landeck.ui.Segmented
import com.tknirmal.landeck.ui.Spinner
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.Ui
import com.tknirmal.landeck.ui.buzz
import com.tknirmal.landeck.ui.call
import com.tknirmal.landeck.ui.pressable
import com.tknirmal.landeck.ui.readable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Batches pointer and key events and ships them over the socket about 60 times a second.
 * Mouse movement is accumulated between frames so nothing is lost and nothing floods the PC.
 */
class InputSender(private val link: PcLink?, scope: CoroutineScope) {
    private var mx = 0f
    private var my = 0f
    private var sx = 0f
    private var sy = 0f
    private val queue = ArrayList<JSONArray>()

    init {
        scope.launch {
            while (isActive) { delay(16); flush() }
        }
    }

    @Synchronized fun move(dx: Float, dy: Float) { mx += dx; my += dy }
    @Synchronized fun scroll(dx: Float, dy: Float) { sx += dx; sy += dy }
    @Synchronized fun ev(vararg parts: Any) { flushMoveLocked(); queue.add(JSONArray(parts.toList())) }
    fun click(btn: String = "left", act: String = "click") = ev("b", btn, act)
    fun key(name: String) = ev("k", name, "press")
    fun combo(vararg keys: String) = ev("c", JSONArray(keys.toList()))
    fun text(t: String) = ev("t", t)

    private fun flushMoveLocked() {
        if (mx != 0f || my != 0f) { queue.add(JSONArray(listOf("m", round2(mx), round2(my)))); mx = 0f; my = 0f }
        val ix = sx.toInt(); val iy = sy.toInt()
        if (ix != 0 || iy != 0) { queue.add(JSONArray(listOf("s", ix, iy))); sx -= ix; sy -= iy }
    }

    private fun round2(v: Float) = (v * 100).toInt() / 100.0

    fun flush() {
        val batch = synchronized(this) {
            flushMoveLocked()
            if (queue.isEmpty()) return
            val b = JSONArray(queue.toList()); queue.clear(); b
        }
        link?.send(json("type" to "input").put("ev", batch))
    }
}

@Composable
fun RemoteScreen(ui: Ui) {
    var mode by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val sender = remember(ui.link) { InputSender(ui.link, scope) }
    Column(Modifier.fillMaxSize().readable().statusBarsPadding().imePadding().padding(horizontal = Dims.Pad)) {
        Header(ui, "Remote", back = false) {
            RoundIcon("monitor", bg = Ld.Surface) { ui.nav.go(com.tknirmal.landeck.ui.Route.Screen) }
        }
        LinkBanner(ui.link)
        Segmented(listOf("Touchpad", "Keyboard"), mode, { mode = it })
        Gap(14.dp)
        AnimatedContent(mode, label = "mode", modifier = Modifier.weight(1f),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }) { m ->
            if (m == 0) Touchpad(ui, sender) else KeyboardPanel(sender)
        }
        Spacer(Modifier.height(BarHeight + 12.dp))
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun Touchpad(ui: Ui, sender: InputSender) {
    val density = LocalDensity.current.density
    val view = LocalView.current
    val speed = ui.graph.prefs.pointerSpeed
    val natural = ui.graph.prefs.naturalScroll
    var dragging by remember { mutableStateOf(false) }
    var fingers by remember { mutableStateOf(0) }
    val glow by animateColorAsState(if (fingers > 0) Ld.Raised else Ld.Surface, label = "pad")
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(28.dp)).background(glow)
                .pointerInput(speed, natural) {
                    var lastTapUp = 0L
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false)
                        val downAt = System.currentTimeMillis()
                        val start = first.position
                        var maxPointers = 1
                        var moved = 0f
                        var lastT = first.uptimeMillis
                        // second tap that is held and dragged = click-and-drag
                        val dragMode = downAt - lastTapUp < 260
                        if (dragMode) { sender.click("left", "down"); dragging = true; view.buzz(Buzz.Tick) }
                        fingers = 1
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            fingers = pressed.size
                            maxPointers = maxOf(maxPointers, pressed.size)
                            if (pressed.isEmpty()) break
                            if (ev.type == PointerEventType.Move) {
                                val dt = (ev.changes.first().uptimeMillis - lastT).coerceAtLeast(1)
                                lastT = ev.changes.first().uptimeMillis
                                if (pressed.size == 1 && maxPointers == 1) {
                                    val d = pressed[0].positionChange() / density
                                    moved += abs(d.x) + abs(d.y)
                                    val v = hypot(d.x, d.y) / dt
                                    val gain = speed * (1f + 1.4f * min(2.5f, maxOf(0f, v - 0.12f))) * 1.6f
                                    sender.move(d.x * gain, d.y * gain)
                                } else if (pressed.size >= 2) {
                                    var ax = 0f; var ay = 0f
                                    pressed.forEach { val p = it.positionChange() / density; ax += p.x; ay += p.y }
                                    ax /= pressed.size; ay /= pressed.size
                                    moved += abs(ax) + abs(ay)
                                    val k = 3f * (if (natural) 1f else -1f)
                                    sender.scroll(-ax * k, ay * k)
                                }
                                pressed.forEach { it.consume() }
                            }
                        }
                        fingers = 0
                        val held = System.currentTimeMillis() - downAt
                        if (dragging) { sender.click("left", "up"); dragging = false }
                        else if (moved < 6f && held < 280) {
                            if (maxPointers >= 2) { sender.click("right"); view.buzz(Buzz.Tick) }
                            else { sender.click("left"); lastTapUp = System.currentTimeMillis() }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val a by animateFloatAsState(if (fingers > 0) 0f else 1f, tween(250), label = "hint")
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer { alpha = a }) {
                Glyph("mouse", tint = Ld.Ink3, size = 28.dp)
                Gap(10.dp)
                Meta("Tap to click · two fingers to scroll", color = Ld.Ink3)
                Meta("Two-finger tap for right click · tap then drag to select", color = Ld.Ink3)
            }
        }
        Gap(12.dp)
        Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MouseButton("Left", Modifier.weight(1f), sender, "left")
            MouseButton("Middle", Modifier.weight(0.6f), sender, "middle")
            MouseButton("Right", Modifier.weight(1f), sender, "right")
        }
    }
}

@Composable
private fun MouseButton(label: String, modifier: Modifier, sender: InputSender, btn: String) {
    var down by remember { mutableStateOf(false) }
    val view = LocalView.current
    val bg by animateColorAsState(if (down) Ld.Pressed else Ld.Surface, label = "mb")
    val s by animateFloatAsState(if (down) 0.96f else 1f, label = "ms")
    Box(
        modifier.fillMaxSize().graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(20.dp)).background(bg)
            .pointerInput(btn) {
                awaitEachGesture {
                    awaitFirstDown()
                    down = true; view.buzz(Buzz.Tap)
                    sender.click(btn, "down")
                    do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed })
                    sender.click(btn, "up")
                    down = false
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = Type.Label.copy(color = Ld.Ink2)) }
}

private val SPECIAL = listOf(
    "Esc" to "esc", "Tab" to "tab", "Enter" to "enter", "Bksp" to "backspace", "Del" to "del",
    "Home" to "home", "End" to "end", "PgUp" to "pgup", "PgDn" to "pgdn",
)
private val COMBOS = listOf(
    "Copy" to listOf("ctrl", "c"), "Paste" to listOf("ctrl", "v"), "Cut" to listOf("ctrl", "x"),
    "Undo" to listOf("ctrl", "z"), "Select all" to listOf("ctrl", "a"), "Switch app" to listOf("alt", "tab"),
    "Close" to listOf("alt", "f4"), "Desktop" to listOf("win", "d"), "Task view" to listOf("win", "tab"),
    "Run" to listOf("win", "r"), "Explorer" to listOf("win", "e"), "Snip" to listOf("win", "shift", "s"),
    "New tab" to listOf("ctrl", "t"), "Close tab" to listOf("ctrl", "w"), "Find" to listOf("ctrl", "f"),
    "Save" to listOf("ctrl", "s"),
)

@Composable
private fun KeyboardPanel(sender: InputSender) {
    var text by remember { mutableStateOf("") }
    var live by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Field(
            value = text,
            onChange = { v ->
                if (live) {
                    // type as you go: send what was added, backspace what was removed
                    val common = v.commonPrefixWith(text).length
                    repeat(text.length - common) { sender.key("backspace") }
                    val added = v.substring(common)
                    if (added.isNotEmpty()) sender.text(added)
                }
                text = v
            },
            placeholder = if (live) "Type here, it appears on the PC" else "Write, then send",
            icon = "keyboard",
            singleLine = false,
            ime = ImeAction.Send,
            onSubmit = { if (!live && text.isNotEmpty()) { sender.text(text); text = "" } else sender.key("enter") },
            trailing = {
                RoundIcon(if (live) "send" else "send", size = 38.dp, iconSize = 18.dp,
                    bg = if (live) Ld.Raised else Ld.Accent, tint = if (live) Ld.Ink2 else Ld.AccentInk) {
                    if (live) { sender.key("enter"); text = "" } else if (text.isNotEmpty()) { sender.text(text); text = "" }
                }
            },
        )
        Gap(10.dp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            Meta(if (live) "Live typing" else "Send on enter", modifier = Modifier.weight(1f))
            com.tknirmal.landeck.ui.Toggle(live, { live = it; text = "" })
        }
        Gap(18.dp)
        Text("Keys", style = Type.Heading)
        Gap(10.dp)
        FlowKeys(SPECIAL.map { it.first }) { i -> sender.key(SPECIAL[i].second) }
        Gap(14.dp)
        Arrows(sender)
        Gap(18.dp)
        Text("Shortcuts", style = Type.Heading)
        Gap(10.dp)
        FlowKeys(COMBOS.map { it.first }) { i -> sender.combo(*COMBOS[i].second.toTypedArray()) }
        Gap(18.dp)
        Text("Function keys", style = Type.Heading)
        Gap(10.dp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items((1..12).toList()) { n -> Key("F$n", Modifier.width(56.dp)) { sender.key("f$n") } }
        }
        Gap(18.dp)
        Text("Media", style = Type.Heading)
        Gap(10.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("prev" to "media_prev", "play" to "media_play_pause", "next" to "media_next",
                "volume-x" to "volume_mute", "volume" to "volume_up").forEach { (icon, key) ->
                Box(Modifier.weight(1f).height(52.dp).pressable(scale = 0.92f) { sender.key(key) }.clip(RoundedCornerShape(16.dp))
                    .background(Ld.Surface), contentAlignment = Alignment.Center) { Glyph(icon, tint = Ld.Ink2, size = 20.dp) }
            }
        }
        Gap(20.dp)
    }
}

@Composable
private fun FlowKeys(labels: List<String>, onKey: (Int) -> Unit) {
    // simple wrapping rows of three
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.chunked(3).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { c, l -> Key(l, Modifier.weight(1f)) { onKey(r * 3 + c) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Key(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(48.dp).pressable(scale = 0.92f, onClick = onClick).clip(RoundedCornerShape(14.dp)).background(Ld.Surface),
        contentAlignment = Alignment.Center) { Text(label, style = Type.Label.copy(color = Ld.Ink)) }
}

@Composable
private fun Arrows(sender: InputSender) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Key("↑", Modifier.width(72.dp)) { sender.key("up") }
        Gap(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("←", Modifier.width(72.dp)) { sender.key("left") }
            Key("↓", Modifier.width(72.dp)) { sender.key("down") }
            Key("→", Modifier.width(72.dp)) { sender.key("right") }
        }
    }
}

// --------------------------------------------------------------------------------------------
// live screen: JPEG frames over the socket, tap to click where you tap

@Composable
fun ScreenViewScreen(ui: Ui) {
    val link = ui.link
    val scope = rememberCoroutineScope()
    val sender = remember(link) { InputSender(link, scope) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var frameSize by remember { mutableStateOf(IntSize(16, 9)) }
    var stats by remember { mutableStateOf("") }
    var preset by remember { mutableStateOf(1) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val monitors by rememberLoad(link) { it.api.get("/screen/monitors") }
    val presets = listOf("saver", "balanced", "sharp")
    val online = isOnline(link)

    var restart by remember { mutableStateOf(0) }
    // Ask for frames only once we're listening for them; otherwise the first frames can slip past
    // and the PC (which waits for acks) would sit there thinking the phone fell behind.
    LaunchedEffect(link, preset, online, restart) {
        if (link == null || !online) return@LaunchedEffect
        link.frames.onSubscription {
            link.send(json("type" to "screen.start", "monitor" to 1, "fps" to 10, "preset" to presets[preset], "cursor" to true))
        }.collect { bytes ->
            if (bytes.size < 20) return@collect
            val head = ByteBuffer.wrap(bytes, 0, 20).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { head.get(it) }
            if (String(magic) != "LDF1") return@collect
            val seq = head.int; val t = head.double
            val w = head.short.toInt() and 0xFFFF; val h = head.short.toInt() and 0xFFFF
            val bmp = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 20, bytes.size - 20)?.asImageBitmap() }
            if (bmp != null) { frame = bmp; frameSize = IntSize(w, h) }
            link.send(json("type" to "screen.ack", "seq" to seq, "t" to t))
        }
    }
    DisposableEffect(link) { onDispose { link?.send(json("type" to "screen.stop")) } }
    OnEvent(link, "screen.stopped") { if (online) restart++ }
    OnEvent(link, "screen.stats", "screen.error") { e ->
        if (e.type == "screen.stats") stats = "${e.obj().optInt("fps")} fps · ${bytes(e.obj().optDouble("bytes"))}"
        else ui.toaster.error(e.obj().optString("detail", "Screen view stopped."))
    }

    fun toPc(p: Offset): Pair<Int, Int>? {
        val mon = (monitors as? Loaded.Ok)?.value?.optJSONArray("monitors")?.optJSONObject(0) ?: return null
        if (box.width == 0) return null
        // the image is fitted into the box, then zoomed/panned around the centre
        val fit = min(box.width / frameSize.width.toFloat(), box.height / frameSize.height.toFloat())
        val dw = frameSize.width * fit * scale; val dh = frameSize.height * fit * scale
        val left = (box.width - dw) / 2 + pan.x; val top = (box.height - dh) / 2 + pan.y
        val fx = ((p.x - left) / dw).coerceIn(0f, 1f); val fy = ((p.y - top) / dh).coerceIn(0f, 1f)
        return (mon.optInt("left") + fx * mon.optInt("width")).toInt() to (mon.optInt("top") + fy * mon.optInt("height")).toInt()
    }

    Column(Modifier.fillMaxSize().background(Ld.Ground).statusBarsPadding()) {
        Column(Modifier.padding(horizontal = Dims.Pad)) {
            Header(ui, "Screen", back = true) {
                Meta(stats)
            }
            LinkBanner(link)
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).background(Ld.Sunken).onSizeChanged { box = it }
                .pointerInput(Unit) {
                    detectTransformGestures { _, p, z, _ ->
                        scale = (scale * z).coerceIn(1f, 5f)
                        pan = if (scale == 1f) Offset.Zero else pan + p
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        val t0 = System.currentTimeMillis()
                        var multi = false; var travel = 0f
                        do {
                            val e = awaitPointerEvent()
                            if (e.changes.size > 1) multi = true
                            travel += e.changes.sumOf { (abs(it.positionChange().x) + abs(it.positionChange().y)).toDouble() }.toFloat()
                        } while (e.changes.any { it.pressed })
                        val held = System.currentTimeMillis() - t0
                        if (!multi && travel < 12f) {
                            val pc = toPc(d.position) ?: return@awaitEachGesture
                            sender.ev("a", pc.first, pc.second)
                            sender.click(if (held > 450) "right" else "left")
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val f = frame
            if (f == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spinner(); Gap(12.dp); Meta("Waiting for the first frame…")
            } else Image(f, null, Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y
            }, contentScale = ContentScale.Fit)
        }
        Row(Modifier.fillMaxWidth().padding(Dims.Pad).navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Segmented(listOf("Saver", "Balanced", "Sharp"), preset, { preset = it }) }
            Spacer(Modifier.width(10.dp))
            RoundIcon("camera", bg = Ld.Surface) {
                scope.launch { ui.call("Screenshot saved on the PC") { it.post("/screen/shot/save") } }
            }
        }
    }
}
