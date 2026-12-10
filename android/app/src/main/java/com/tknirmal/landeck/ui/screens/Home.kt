package com.tknirmal.landeck.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tknirmal.landeck.core.LinkState
import com.tknirmal.landeck.core.arr
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.ActionTile
import com.tknirmal.landeck.ui.Bar
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Glyph
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.Panel
import com.tknirmal.landeck.ui.Placeholder
import com.tknirmal.landeck.ui.PulseDot
import com.tknirmal.landeck.ui.RemoteImage
import com.tknirmal.landeck.ui.RoundIcon
import com.tknirmal.landeck.ui.Route
import com.tknirmal.landeck.ui.ScreenList
import com.tknirmal.landeck.ui.SectionTitle
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.Ui
import com.tknirmal.landeck.ui.call
import com.tknirmal.landeck.ui.enter
import com.tknirmal.landeck.ui.pressable
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun HomeScreen(ui: Ui) {
    val link = ui.link
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<JSONObject?>(null) }
    val history = remember { mutableStateListOf<Float>() }
    var now by remember { mutableStateOf<JSONObject?>(null) }
    var unread by remember { mutableStateOf(0) }
    var running by remember { mutableStateOf<String?>(null) }
    var switcher by remember { mutableStateOf(false) }

    Subscribe(link, "stats", "nowplaying")
    OnEvent(link, "stats", "stats.history", "nowplaying", "notify") { e ->
        when (e.type) {
            "stats" -> {
                stats = e.obj()
                history.add(e.obj().optJSONObject("cpu")?.optDouble("total")?.toFloat() ?: 0f)
                while (history.size > 60) history.removeAt(0)
            }
            "stats.history" -> {
                history.clear()
                val a = e.arr()
                for (i in 0 until a.length()) history.add(a.optJSONArray(i)?.optDouble(0)?.toFloat() ?: 0f)
            }
            "nowplaying" -> now = e.data as? JSONObject
            "notify" -> unread++
        }
    }
    val info by rememberLoad(link) { it.api.get("/system/info") }
    val actions by rememberLoad(link) { it.api.get("/actions").arr("items") }

    ScreenList(ui, title = null, banner = false) {
        item("pc") { PcChip(ui, unread, onSwitch = { switcher = true }) { unread = 0; ui.nav.go(Route.Alerts) } }
        item("banner") { com.tknirmal.landeck.ui.LinkBanner(link) }
        item("pulse") { Pulse(stats, history, (info as? Loaded.Ok)?.value, Modifier.enter(0)) }
        item("deck-title") {
            Gap(20.dp)
            SectionTitle("Deck", action = "All actions") { ui.nav.go(Route.Actions) }
        }
        item("deck") {
            when (val a = actions) {
                is Loaded.Ok -> {
                    val items = a.value.take(8)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.chunked(4).forEachIndexed { row, chunk ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                chunk.forEachIndexed { col, act ->
                                    val id = act.optString("id")
                                    DeckKey(
                                        icon = act.optString("icon", "zap"), label = act.optString("label"),
                                        modifier = Modifier.weight(1f).enter(2 + row * 4 + col),
                                        busy = running == id,
                                    ) {
                                        running = id
                                        scope.launch {
                                            val body = if (act.optBoolean("confirm")) json("confirm" to true) else null
                                            val res = ui.call { api -> api.post("/actions/$id/run", body) }
                                            running = null
                                            if (res != null) {
                                                val failed = res.has("error") || (res.has("exit_code") && !res.isNull("exit_code") && res.optInt("exit_code") != 0)
                                                if (failed) ui.toaster.error(res.optString("output").lineSequence().firstOrNull()?.take(80) ?: "${act.optString("label")} failed")
                                                else ui.toaster.show(act.optString("label"), act.optString("icon", "check"))
                                            }
                                        }
                                    }
                                }
                                repeat(4 - chunk.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(4) { Placeholder(Modifier.weight(1f).height(96.dp), radius = 20.dp) }
                }
            }
        }
        now?.takeIf { it.optString("title").isNotBlank() }?.let { np ->
            item("now") {
                Gap(20.dp)
                NowCard(ui, np)
            }
        }
        stats?.let { s ->
            val disks = s.arr("disks")
            if (disks.isNotEmpty()) {
                item("drives-title") { Gap(20.dp); SectionTitle("Drives") }
                item("drives") {
                    Panel {
                        disks.forEachIndexed { i, d ->
                            if (i > 0) Gap(16.dp)
                            val pctUsed = d.optDouble("percent", 0.0)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(d.optString("mount"), style = Type.Label, modifier = Modifier.width(44.dp))
                                Bar((pctUsed / 100).toFloat(), Modifier.weight(1f), color = if (pctUsed >= 90) Ld.Danger else Ld.Ink2)
                                Spacer(Modifier.width(12.dp))
                                Text("${bytes(d.optDouble("free"))} free", style = Type.Meta, modifier = Modifier.width(92.dp), maxLines = 1)
                            }
                        }
                    }
                }
            }
            val top = s.optJSONObject("top")?.arr("cpu").orEmpty()
            if (top.isNotEmpty()) {
                item("procs-title") { Gap(20.dp); SectionTitle("Busiest right now", action = "Processes") { ui.nav.go(Route.Processes) } }
                item("procs") {
                    Panel(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                        top.take(5).forEach { p ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(p.optString("name"), style = Type.Body, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(bytes(p.optDouble("mem")), style = Type.Meta, modifier = Modifier.padding(end = 16.dp))
                                Text("${"%.1f".format(p.optDouble("cpu"))}%", style = Type.Num, modifier = Modifier.width(56.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            }
                        }
                    }
                }
            }
        }
    }
    if (switcher) PcSwitcher(ui) { switcher = false }
}

@Composable
private fun PcChip(ui: Ui, unread: Int, onSwitch: () -> Unit, onBell: () -> Unit) {
    val link = ui.link
    val st by (link?.state ?: kotlinx.coroutines.flow.MutableStateFlow(LinkState.Idle)).collectAsState()
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).pressable(scale = 0.98f, onClick = onSwitch).padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(link?.pc?.name ?: "LanDeck", style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp))
                Glyph("chevron-down", tint = Ld.Ink3, size = 20.dp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (c, t) = when (val s = st) {
                    is LinkState.Online -> Ld.Accent to "Connected · ${s.ip}"
                    is LinkState.Searching -> Ld.Ink2 to "Connecting…"
                    is LinkState.Waiting -> Ld.Warn to "Offline · retrying"
                    LinkState.Revoked -> Ld.Danger to "Removed on the PC"
                    LinkState.Idle -> Ld.Ink3 to "Idle"
                }
                PulseDot(c, st is LinkState.Searching, size = 7.dp)
                Spacer(Modifier.width(8.dp))
                AnimatedContent(t, label = "st", transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }) { Meta(it) }
            }
        }
        Box {
            RoundIcon("bell", bg = Ld.Surface, onClick = onBell)
            if (unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(10.dp).clip(CircleShape).background(Ld.Accent))
        }
    }
}

/** The PC's heartbeat: CPU over the last minute as one lit line, with the other vitals under it. */
@Composable
private fun Pulse(s: JSONObject?, history: List<Float>, info: JSONObject?, modifier: Modifier = Modifier) {
    val cpu = s?.optJSONObject("cpu")?.optDouble("total") ?: 0.0
    val shown by animateFloatAsState(cpu.toFloat(), tween(600), label = "cpu")
    Panel(modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Meta("Processor", modifier = Modifier.weight(1f))
                Meta(s?.let { "Up ${uptime(it.optDouble("uptime"))}" } ?: "")
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (s == null) "–" else "${shown.toInt()}%", style = Type.Figure)
                Spacer(Modifier.width(10.dp))
                val cores = s?.optJSONObject("cpu")?.optJSONArray("cores")?.length() ?: 0
                Meta(info?.optJSONObject("cpu")?.optString("model")?.replace("(R)", "")?.replace("(TM)", "")?.replace(Regex(" +"), " ")
                    ?: if (cores > 0) "$cores threads" else "",
                    modifier = Modifier.padding(bottom = 7.dp).weight(1f))
            }
        }
        Gap(6.dp)
        Spark(history, Modifier.fillMaxWidth().height(84.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ld.Line))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            val mem = s?.optJSONObject("mem")
            Vital("Memory", pct(mem?.optDouble("percent")),
                mem?.let { "${bytes(it.optDouble("used")).substringBefore(' ')} / ${bytes(it.optDouble("total"))}" } ?: "", Modifier.weight(1f))
            val gpu = s?.optJSONArray("gpu")?.optJSONObject(0)
            if (gpu != null) {
                val temp = gpu.optDouble("temp")
                Vital("Graphics", pct(gpu.optDouble("util")), if (!temp.isNaN()) "${temp.toInt()}°C" else gpu.optString("name").take(16), Modifier.weight(1f))
            } else {
                val bat = s?.optJSONObject("battery")
                if (bat != null) Vital("Battery", pct(bat.optDouble("percent")), if (bat.optBoolean("plugged")) "Plugged in" else "On battery", Modifier.weight(1f))
            }
            val net = s?.optJSONObject("net")
            Vital("Network", rate(net?.optDouble("down")), "up ${rate(net?.optDouble("up"))}", Modifier.weight(1.15f))
        }
        val win = s?.optString("window").orEmpty()
        if (win.isNotBlank()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ld.Line))
            Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph("layout", tint = Ld.Ink3, size = 16.dp)
                Spacer(Modifier.width(10.dp))
                Meta(win, color = Ld.Ink2)
            }
        }
    }
}

/** One key of the deck: a big rounded key with the icon, its name under it. */
@Composable
fun DeckKey(icon: String, label: String, modifier: Modifier, busy: Boolean, onClick: () -> Unit) {
    Column(modifier.pressable(enabled = !busy, scale = 0.92f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(20.dp)).background(Ld.Surface), contentAlignment = Alignment.Center) {
            if (busy) com.tknirmal.landeck.ui.Spinner(size = 20.dp) else Glyph(icon, tint = Ld.Ink, size = 22.dp)
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = Type.Meta.copy(color = Ld.Ink2), maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun Vital(label: String, value: String, sub: String, modifier: Modifier) {
    Column(modifier) {
        Meta(label)
        Text(value, style = Type.Num.copy(fontSize = 17.sp), maxLines = 1)
        Meta(sub, maxLines = 1)
    }
}

@Composable
private fun Spark(values: List<Float>, modifier: Modifier) {
    // each new sample slides the line one step left instead of jumping
    val slide = remember { Animatable(0f) }
    LaunchedEffect(values.size, values.lastOrNull()) {
        slide.snapTo(1f); slide.animateTo(0f, tween(900))
    }
    Canvas(modifier) {
        val n = 60
        val step = size.width / (n - 1)
        val pts = values.takeLast(n)
        if (pts.size < 2) {
            drawLine(Ld.Line, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1.dp.toPx())
            return@Canvas
        }
        val top = 6.dp.toPx()
        val h = size.height - top
        val startX = size.width - (pts.size - 1) * step + slide.value * step
        val line = Path()
        pts.forEachIndexed { i, v ->
            val x = startX + i * step
            val y = top + h * (1f - (v / 100f).coerceIn(0f, 1f))
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        val area = Path().apply {
            addPath(line)
            lineTo(startX + (pts.size - 1) * step, size.height)
            lineTo(startX, size.height)
            close()
        }
        clipRect {
            drawPath(area, Ld.Accent.copy(alpha = 0.09f))
            drawPath(line, Ld.Accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val lx = startX + (pts.size - 1) * step
            val ly = top + h * (1f - (pts.last() / 100f).coerceIn(0f, 1f))
            drawCircle(Ld.Accent, 3.5.dp.toPx(), Offset(lx, ly))
        }
    }
}

@Composable
private fun NowCard(ui: Ui, np: JSONObject) {
    val scope = rememberCoroutineScope()
    val playing = np.optString("status") == "playing"
    Panel(Modifier.fillMaxWidth(), onClick = { ui.nav.tab(com.tknirmal.landeck.ui.Tab.Media) },
        padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RemoteImage(ui.link, np.optString("art").ifBlank { null }, Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { Glyph("music", tint = Ld.Ink3) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(np.optString("title"), style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Meta(listOf(np.optString("artist"), np.optString("app")).filter { it.isNotBlank() }.joinToString(" · "))
            }
            RoundIcon(if (playing) "pause" else "play", bg = Ld.Raised) {
                scope.launch { ui.call { it.post("/media/key", json("key" to "play_pause")) } }
            }
            Spacer(Modifier.width(6.dp))
            RoundIcon("next", bg = Ld.Raised) { scope.launch { ui.call { it.post("/media/key", json("key" to "next")) } } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PcSwitcher(ui: Ui, onDismiss: () -> Unit) {
    val pcs by ui.graph.prefs.pcs.collectAsState()
    val current by ui.graph.prefs.current.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Ld.Surface,
        dragHandle = { Box(Modifier.padding(top = 10.dp).size(36.dp, 4.dp).clip(CircleShape).background(Ld.Outline)) }) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("Your PCs", style = Type.Heading)
            Gap(14.dp)
            pcs.forEach { pc ->
                val on = pc.id == current
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (on) Ld.Raised else Ld.Surface)
                    .pressable(scale = 0.98f) { ui.graph.select(pc.id); onDismiss() }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Glyph("monitor", tint = if (on) Ld.Ink else Ld.Ink2)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pc.name, style = Type.Label)
                        Meta("${pc.lastIp} · seen ${ago(pc.lastSeen / 1000.0)}")
                    }
                    if (on) Glyph("check", tint = Ld.Accent, size = 18.dp)
                }
                Gap(8.dp)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).pressable(scale = 0.98f) { onDismiss(); ui.nav.go(Route.Discover) }
                .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph("plus", tint = Ld.Ink2)
                Spacer(Modifier.width(14.dp))
                Text("Add another PC", style = Type.Label.copy(color = Ld.Ink2))
            }
            Gap(16.dp)
        }
    }
}
