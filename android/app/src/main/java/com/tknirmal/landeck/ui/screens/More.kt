package com.tknirmal.landeck.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tknirmal.landeck.BuildConfig
import com.tknirmal.landeck.MainActivity
import com.tknirmal.landeck.core.LinkState
import com.tknirmal.landeck.core.Tls
import com.tknirmal.landeck.core.arr
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.ActionTile
import com.tknirmal.landeck.ui.EmptyState
import com.tknirmal.landeck.ui.Field
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Glyph
import com.tknirmal.landeck.ui.HoldTile
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.LevelSlider
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.Panel
import com.tknirmal.landeck.ui.PillButton
import com.tknirmal.landeck.ui.Placeholder
import com.tknirmal.landeck.ui.RemoteImage
import com.tknirmal.landeck.ui.RoundIcon
import com.tknirmal.landeck.ui.Route
import com.tknirmal.landeck.ui.ScreenList
import com.tknirmal.landeck.ui.SectionTitle
import com.tknirmal.landeck.ui.Segmented
import com.tknirmal.landeck.ui.SettingRow
import com.tknirmal.landeck.ui.Toggle
import com.tknirmal.landeck.ui.Tone
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.Ui
import com.tknirmal.landeck.ui.screens.DeckKey
import com.tknirmal.landeck.ui.call
import com.tknirmal.landeck.ui.enter
import com.tknirmal.landeck.ui.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

// ------------------------------------------------------------------------------------------------
// More: everything that isn't a tab

private data class Dest(val icon: String, val title: String, val sub: String, val route: Route)

@Composable
fun MoreScreen(ui: Ui) {
    val dests = listOf(
        Dest("power", "Power", "Lock, sleep, restart, shut down, timers", Route.Power),
        Dest("apps", "Apps", "Start programs and open links on the PC", Route.Apps),
        Dest("activity", "Processes", "What's running, and end what's stuck", Route.Processes),
        Dest("clipboard", "Clipboard", "Copy between phone and PC", Route.Clipboard),
        Dest("monitor", "Screen", "Watch the PC's screen live", Route.Screen),
        Dest("zap", "Actions", "Your deck of one-tap commands", Route.Actions),
        Dest("terminal", "Terminal", "Run commands, PIN protected", Route.Terminal),
        Dest("bell", "Alerts", "What the PC told you lately", Route.Alerts),
        Dest("settings", "Settings", "PCs, this phone, background connection", Route.Settings),
    )
    ScreenList(ui, "More") {
        item("list") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ld.Surface).padding(vertical = 6.dp)) {
                dests.forEachIndexed { i, d ->
                    Row(Modifier.fillMaxWidth().pressable(scale = 0.985f) { ui.nav.go(d.route) }
                        .padding(horizontal = 18.dp, vertical = 14.dp).enter(i), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(d.icon, tint = Ld.Ink2, size = 21.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.title, style = Type.Body.copy(fontSize = 16.sp))
                            Meta(d.sub)
                        }
                        Glyph("chevron-right", tint = Ld.Ink3, size = 18.dp)
                    }
                }
            }
        }
        item("credit") {
            Gap(28.dp)
            Meta("LanDeck ${BuildConfig.VERSION_NAME} · made by TK NiRMAL", modifier = Modifier.fillMaxWidth(), color = Ld.Ink3)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Power

@Composable
fun PowerScreen(ui: Ui) {
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val info by rememberLoad(ui.link, reload) { it.api.get("/power/info") }
    OnEvent(ui.link, "power") { reload++ }
    fun act(a: String, ok: String) = scope.launch { ui.call(ok) { it.post("/power/$a", json("confirm" to true)) } }
    val caps = (info as? Loaded.Ok)?.value?.optJSONObject("capabilities")
    val schedule = (info as? Loaded.Ok)?.value?.optJSONObject("schedule")

    ScreenList(ui, "Power") {
        item("quick") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("lock", "Lock", Modifier.weight(1f).enter(0)) { act("lock", "Locked") }
                ActionTile("monitor-off", "Screen off", Modifier.weight(1f).enter(1)) {
                    scope.launch { ui.call("Display off") { it.post("/power/display-off") } }
                }
                ActionTile("sun", "Screen on", Modifier.weight(1f).enter(2)) {
                    scope.launch { ui.call("Display woken") { it.post("/power/display-on") } }
                }
            }
        }
        item("hold-t") { Gap(22.dp); SectionTitle("Hold to confirm") }
        item("hold") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (caps?.optBoolean("sleep", true) != false) HoldTile("moon", "Sleep", Modifier.weight(1f), tint = Ld.Accent) { act("sleep", "Going to sleep") }
                    HoldTile("restart", "Restart", Modifier.weight(1f)) { act("restart", "Restarting") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HoldTile("power", "Shut down", Modifier.weight(1f)) { act("shutdown", "Shutting down") }
                    HoldTile("log-out", "Sign out", Modifier.weight(1f)) { act("signout", "Signing out") }
                }
                if (caps?.optBoolean("hibernate") == true) HoldTile("archive", "Hibernate", Modifier.fillMaxWidth(), tint = Ld.Accent) { act("hibernate", "Hibernating") }
            }
        }
        item("timer-t") { Gap(22.dp); SectionTitle("Timer") }
        item("timer") {
            if (schedule != null) {
                val at = schedule.optDouble("at")
                var left by remember(at) { mutableStateOf(at - System.currentTimeMillis() / 1000.0) }
                LaunchedEffect(at) { while (true) { left = at - System.currentTimeMillis() / 1000.0; delay(1000) } }
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Meta("${schedule.optString("action").replaceFirstChar { it.uppercase() }} in")
                            Text(duration(left.coerceAtLeast(0.0)), style = Type.Figure.copy(fontSize = 34.sp))
                        }
                        PillButton("Cancel", tone = Tone.Danger, icon = "x") {
                            scope.launch { ui.call("Timer cancelled") { it.delete("/power/schedule") }; reload++ }
                        }
                    }
                }
            } else {
                var action by remember { mutableIntStateOf(0) }
                val actions = listOf("shutdown", "sleep", "restart")
                Panel {
                    Segmented(listOf("Shut down", "Sleep", "Restart"), action, { action = it })
                    Gap(14.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60, 120).forEach { m ->
                            Box(Modifier.weight(1f).height(48.dp).pressable(scale = 0.94f) {
                                scope.launch {
                                    ui.call("Timer set") { it.post("/power/schedule", json("action" to actions[action], "in_minutes" to m, "confirm" to true)) }
                                    reload++
                                }
                            }.clip(RoundedCornerShape(14.dp)).background(Ld.Raised), contentAlignment = Alignment.Center) {
                                Text(if (m < 60) "$m min" else "${m / 60} h", style = Type.Label)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Apps

@Composable
fun AppsScreen(ui: Ui) {
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val apps by rememberLoad(ui.link) { it.api.get("/apps").arr("items") }
    ScreenList(ui, "Apps") {
        item("url") {
            Field(url, { url = it }, placeholder = "Open a link on the PC", icon = "globe", keyboard = KeyboardType.Uri,
                onSubmit = { if (url.isNotBlank()) scope.launch { ui.call("Opened on the PC") { it.post("/apps/open-url", json("url" to url)) }; url = "" } },
                trailing = { if (url.isNotBlank()) RoundIcon("arrow-right", size = 36.dp, iconSize = 17.dp, bg = Ld.Accent, tint = Ld.AccentInk) {
                    scope.launch { ui.call("Opened on the PC") { it.post("/apps/open-url", json("url" to url)) }; url = "" }
                } })
            Gap(10.dp)
            Field(q, { q = it }, placeholder = "Find an app", icon = "search")
            Gap(16.dp)
        }
        when (val a = apps) {
            is Loaded.Ok -> {
                val list = a.value.filter { q.isBlank() || it.optString("name").contains(q, true) }
                if (list.isEmpty()) item("e") { EmptyState("apps", "No apps match", "Try another name.") }
                list.chunked(4).forEachIndexed { r, row ->
                    item("r$r") {
                        Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { app ->
                                Column(Modifier.weight(1f).pressable(scale = 0.92f) {
                                    scope.launch { ui.call("Starting ${app.optString("name")}") { it.post("/apps/${app.optString("id")}/launch") } }
                                }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    RemoteImage(ui.link, app.optString("icon"), Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)), maxPx = 96) {
                                        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { Glyph("apps", tint = Ld.Ink3) }
                                    }
                                    Gap(8.dp)
                                    Text(app.optString("name"), style = Type.Meta.copy(color = Ld.Ink2), maxLines = 2, textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis)
                                }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            is Loaded.Failed -> item("f") { EmptyState("alert", "Couldn't list apps", a.message) }
            Loaded.Loading -> items(3) { Placeholder(Modifier.fillMaxWidth().height(88.dp).padding(bottom = 12.dp)) }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Processes

@Composable
fun ProcessesScreen(ui: Ui) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JSONObject>?>(null) }
    var sort by remember { mutableIntStateOf(0) }
    var q by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<JSONObject?>(null) }
    Subscribe(ui.link, "processes")
    OnEvent(ui.link, "processes") { rows = it.obj().arr("items") }
    val first by rememberLoad(ui.link) { it.api.get("/processes").arr("items") }
    LaunchedEffect(first) { if (rows == null) rows = (first as? Loaded.Ok)?.value }

    ScreenList(ui, "Processes") {
        item("tools") {
            Segmented(listOf("CPU", "Memory", "Name"), sort, { sort = it })
            Gap(10.dp)
            Field(q, { q = it }, placeholder = "Filter", icon = "search")
            Gap(14.dp)
        }
        target?.let { t ->
            item("kill") {
                Panel(color = Ld.Raised) {
                    Text("End ${t.optString("name")}?", style = Type.Heading)
                    Meta("PID ${t.optInt("pid")} · unsaved work in it is lost.", maxLines = 2)
                    Gap(14.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HoldTile("kill", "End task", Modifier.weight(1f)) {
                            scope.launch {
                                ui.call("Ended ${t.optString("name")}") { it.post("/processes/${t.optInt("pid")}/kill", json("confirm" to true)) }
                                target = null
                            }
                        }
                        ActionTile("x", "Keep it", Modifier.weight(1f), tint = Ld.Ink2) { target = null }
                    }
                }
                Gap(14.dp)
            }
        }
        val list = rows
        if (list == null) items(8) { Placeholder(Modifier.fillMaxWidth().height(52.dp).padding(bottom = 8.dp)) }
        else {
            val sorted = list.filter { q.isBlank() || it.optString("name").contains(q, true) }.let { l ->
                when (sort) {
                    0 -> l.sortedByDescending { it.optDouble("cpu") }
                    1 -> l.sortedByDescending { it.optDouble("mem") }
                    else -> l.sortedBy { it.optString("name").lowercase() }
                }
            }.take(150)
            item("procs") {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ld.Surface).padding(vertical = 4.dp)) {
                    sorted.forEach { p ->
                        Row(Modifier.fillMaxWidth().pressable(scale = 0.985f, onLongClick = { if (!p.optBoolean("protected")) target = p }) {
                            if (!p.optBoolean("protected")) target = p else ui.toaster.show("Windows needs this one", "shield")
                        }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.optString("name").ifBlank { "System process" }, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Meta("${p.optInt("pid")}${p.optString("user").let { if (it.isBlank()) "" else " · $it" }}")
                            }
                            Text(bytes(p.optDouble("mem")), style = Type.Meta, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
                            Text("${"%.1f".format(p.optDouble("cpu"))}%", style = Type.Num, modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Clipboard

@Composable
fun ClipboardScreen(ui: Ui) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    val items by rememberLoad(ui.link, reload) { it.api.get("/clipboard").arr("items") }
    OnEvent(ui.link, "clipboard") { reload++ }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    ScreenList(ui, "Clipboard") {
        item("send") {
            Field(text, { text = it }, placeholder = "Text to put on the PC's clipboard", icon = "clipboard", singleLine = false)
            Gap(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Paste from phone", Modifier.weight(1f), icon = "copy") {
                    text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                }
                PillButton("Send", Modifier.weight(1f), icon = "send", tone = Tone.Primary, enabled = text.isNotBlank()) {
                    scope.launch { ui.call("On the PC's clipboard") { it.post("/clipboard", json("text" to text)) }; text = "" }
                }
            }
            Gap(22.dp)
            SectionTitle("From the PC")
        }
        when (val s = items) {
            is Loaded.Ok -> {
                if (s.value.isEmpty()) item("e") { EmptyState("clipboard", "Nothing copied yet", "Copy something on the PC and it lands here.") }
                s.value.forEachIndexed { i, it ->
                    item(it.optString("id")) {
                        Panel(Modifier.fillMaxWidth().padding(bottom = 10.dp).enter(i), padding = PaddingValues(16.dp)) {
                            if (it.optString("kind") == "image") {
                                RemoteImage(ui.link, "/api/v1/clipboard/item/${it.optString("id")}/image?thumb=1",
                                    Modifier.fillMaxWidth().heightIn(max = 180.dp).height(140.dp).clip(RoundedCornerShape(14.dp)))
                            } else {
                                Text(if (it.optBoolean("secret")) "•••••• (hidden)" else it.optString("preview"), style = Type.Body,
                                    maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                            Gap(10.dp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Meta("${it.optString("origin", it.optString("source"))} · ${ago(it.optDouble("ts"))}", modifier = Modifier.weight(1f))
                                if (it.optString("kind") == "text") RoundIcon("copy", size = 36.dp, iconSize = 16.dp) {
                                    scope.launch {
                                        ui.call { api -> api.get("/clipboard/item/${it.optString("id")}") }?.let { r ->
                                            cm.setPrimaryClip(ClipData.newPlainText("LanDeck", r.optString("text")))
                                            ui.toaster.show("Copied to this phone", "copy")
                                        }
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                RoundIcon("trash", size = 36.dp, iconSize = 16.dp) {
                                    scope.launch { ui.call { api -> api.delete("/clipboard/item/${it.optString("id")}") }; reload++ }
                                }
                            }
                        }
                    }
                }
            }
            is Loaded.Failed -> item("f") { EmptyState("alert", "Couldn't load the clipboard", s.message) }
            Loaded.Loading -> items(3) { Placeholder(Modifier.fillMaxWidth().height(90.dp).padding(bottom = 10.dp)) }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Actions: the full deck

@Composable
fun ActionsScreen(ui: Ui) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf<String?>(null) }
    var output by remember { mutableStateOf<JSONObject?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val acts by rememberLoad(ui.link, reload) { it.api.get("/actions").arr("items") }
    OnEvent(ui.link, "actions") { reload++ }
    ScreenList(ui, "Actions") {
        output?.let { o ->
            item("out") {
                Panel(color = Ld.Raised) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(o.optString("label"), style = Type.Label, modifier = Modifier.weight(1f))
                        RoundIcon("x", size = 32.dp, iconSize = 15.dp, bg = Ld.Surface) { output = null }
                    }
                    Gap(8.dp)
                    Text(o.optString("output").ifBlank { "Done." }.take(2000), style = Type.Meta.copy(color = Ld.Ink2, fontFamily = FontFamily.Monospace))
                }
                Gap(14.dp)
            }
        }
        when (val a = acts) {
            is Loaded.Ok -> a.value.chunked(4).forEachIndexed { r, row ->
                item("r$r") {
                    Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEachIndexed { c, act ->
                            val id = act.optString("id")
                            DeckKey(act.optString("icon", "zap"), act.optString("label"), Modifier.weight(1f).enter(r * 4 + c), busy = running == id) {
                                running = id
                                scope.launch {
                                    val res = ui.call { api -> api.post("/actions/$id/run", if (act.optBoolean("confirm")) json("confirm" to true) else null) }
                                    running = null
                                    if (res != null) {
                                        if (res.optString("output").isNotBlank()) output = res
                                        else ui.toaster.show(act.optString("label"), act.optString("icon", "check"))
                                    }
                                }
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            is Loaded.Failed -> item("f") { EmptyState("alert", "Couldn't load actions", a.message) }
            Loaded.Loading -> items(3) { Placeholder(Modifier.fillMaxWidth().height(108.dp).padding(bottom = 10.dp)) }
        }
        item("hint") { Gap(12.dp); Meta("Add or change actions in the LanDeck admin page on the PC.", maxLines = 2) }
    }
}

// ------------------------------------------------------------------------------------------------
// Terminal

@Composable
fun TerminalScreen(ui: Ui) {
    val scope = rememberCoroutineScope()
    val link = ui.link
    val enabled = link?.feature("terminal") ?: false
    var pin by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(link?.api?.extraHeaders?.containsKey("X-Terminal-Session") == true) }
    var cmd by remember { mutableStateOf("") }
    var cwd by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf<Pair<String, String>>() }
    var run by remember { mutableStateOf<String?>(null) }
    OnEvent(link, "terminal") { e ->
        val o = e.obj()
        cwd = o.optString("cwd", cwd)
        when (o.optString("kind")) {
            "exit" -> { lines.add("meta" to "exit ${o.optInt("code")}"); run = null }
            else -> o.optString("data").lineSequence().forEach { if (it.isNotEmpty()) lines.add(o.optString("kind") to it) }
        }
        while (lines.size > 600) lines.removeAt(0)
    }
    ScreenList(ui, "Terminal") {
        if (!enabled) { item("off") { EmptyState("terminal", "Terminal is off", "Turn it on in the LanDeck admin page on the PC, and set a PIN there.") }; return@ScreenList }
        if (!unlocked) {
            item("pin") {
                Panel {
                    Text("Enter the terminal PIN", style = Type.Heading)
                    Gap(12.dp)
                    Field(pin, { pin = it.take(32) }, placeholder = "PIN", icon = "lock", keyboard = KeyboardType.NumberPassword, onSubmit = {})
                    Gap(12.dp)
                    PillButton("Unlock", Modifier.fillMaxWidth(), icon = "unlock", tone = Tone.Primary, enabled = pin.isNotBlank()) {
                        scope.launch {
                            ui.call { it.post("/terminal/unlock", json("pin" to pin)) }?.let { r ->
                                link?.api?.extraHeaders?.put("X-Terminal-Session", r.optString("session"))
                                cwd = r.optString("cwd"); unlocked = true; pin = ""
                            }
                        }
                    }
                }
            }
            return@ScreenList
        }
        item("out") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ld.Sunken).padding(14.dp).heightIn(min = 240.dp)
                .horizontalScroll(rememberScrollState())) {
                if (lines.isEmpty()) Text("Ready.", style = Type.Meta.copy(fontFamily = FontFamily.Monospace))
                lines.takeLast(300).forEach { (k, l) ->
                    Text(l, style = Type.Meta.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                        color = when (k) { "err" -> Ld.Danger; "cmd" -> Ld.Accent; "meta" -> Ld.Ink3; else -> Ld.Ink2 }), maxLines = 1, softWrap = false)
                }
            }
            Gap(10.dp)
            Meta(cwd)
            Gap(8.dp)
            Field(cmd, { cmd = it }, placeholder = "Command", icon = "terminal", onSubmit = {
                if (cmd.isNotBlank()) scope.launch {
                    lines.add("cmd" to "> $cmd")
                    ui.call { it.post("/terminal/run", json("command" to cmd, "confirm" to true)) }?.let { r -> run = r.optString("run") }
                    cmd = ""
                }
            }, trailing = {
                if (run != null) RoundIcon("stop", size = 36.dp, iconSize = 16.dp, bg = Ld.DangerTint, tint = Ld.Danger) {
                    scope.launch { ui.call { it.post("/terminal/cancel", json("run" to run)) } }
                }
            })
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Alerts

@Composable
fun AlertsScreen(ui: Ui) {
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val items by rememberLoad(ui.link, reload) { it.api.get("/notifications").arr("items") }
    OnEvent(ui.link, "notify") { reload++ }
    ScreenList(ui, "Alerts", actions = {
        RoundIcon("trash", bg = Ld.Surface) { scope.launch { ui.call("Cleared") { it.delete("/notifications") }; reload++ } }
    }) {
        when (val s = items) {
            is Loaded.Ok -> {
                if (s.value.isEmpty()) item("e") { EmptyState("bell", "All quiet", "Finished downloads, a full disk or a busy CPU will show up here.") }
                s.value.forEachIndexed { i, n ->
                    item(n.optString("id")) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).enter(i).clip(RoundedCornerShape(20.dp)).background(Ld.Surface).padding(16.dp)) {
                            val (icon, tint) = when (n.optString("kind")) {
                                "download" -> "download" to Ld.Ink
                                "alert" -> "alert" to Ld.Warn
                                "file" -> "upload" to Ld.Ink
                                "system" -> "monitor" to Ld.Ink2
                                else -> "bell" to Ld.Ink2
                            }
                            Glyph(icon, tint = tint, size = 20.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(n.optString("title"), style = Type.Label)
                                if (n.optString("body").isNotBlank()) Text(n.optString("body"), style = Type.Body.copy(color = Ld.Ink2, fontSize = 14.sp), maxLines = 3)
                                Meta(ago(n.optDouble("ts")))
                            }
                        }
                    }
                }
            }
            is Loaded.Failed -> item("f") { EmptyState("alert", "Couldn't load alerts", s.message) }
            Loaded.Loading -> items(4) { Placeholder(Modifier.fillMaxWidth().height(72.dp).padding(bottom = 8.dp)) }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Settings

@Composable
fun SettingsScreen(ui: Ui) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = ui.graph.prefs
    val pcs by prefs.pcs.collectAsState()
    var bridge by remember { mutableStateOf(prefs.bridge) }
    var alerts by remember { mutableStateOf(prefs.bridgeAlerts) }
    var media by remember { mutableStateOf(prefs.bridgeMedia) }
    var name by remember { mutableStateOf(prefs.deviceName) }
    var speed by remember { mutableStateOf(prefs.pointerSpeed) }
    var natural by remember { mutableStateOf(prefs.naturalScroll) }
    var confirmForget by remember { mutableStateOf<String?>(null) }

    ScreenList(ui, "Settings") {
        item("pcs-t") { SectionTitle("PCs", action = "Add", onAction = { ui.nav.go(Route.Discover) }) }
        pcs.forEach { pc ->
            item("pc-${pc.id}") {
                val linkHere = ui.link?.takeIf { it.pc.id == pc.id }
                val st = linkHere?.state?.collectAsState()?.value
                Panel(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph("monitor", tint = Ld.Ink2)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pc.name, style = Type.Label)
                            Meta(when (st) { is LinkState.Online -> "Connected · ${st.ip}"; null -> "${pc.lastIp} · seen ${ago(pc.lastSeen / 1000.0)}"; else -> "Not connected · ${pc.lastIp}" })
                            Meta("Security code ${Tls.securityCode(pc.fp)} · LanDeck ${pc.version}")
                        }
                    }
                    Gap(12.dp)
                    AnimatedContent(confirmForget == pc.id, label = "forget", transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }) { asking ->
                        if (asking) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Keep", Modifier.weight(1f)) { confirmForget = null }
                            PillButton("Forget", Modifier.weight(1f), tone = Tone.Danger, icon = "trash") {
                                scope.launch {
                                    runCatching { if (linkHere?.online == true) linkHere.api.post("/api/v1/me/disconnect") }
                                    ui.graph.forget(pc.id)
                                    confirmForget = null
                                }
                            }
                        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (linkHere == null) PillButton("Use this PC", Modifier.weight(1f)) { ui.graph.select(pc.id); ui.nav.tab(com.tknirmal.landeck.ui.Tab.Home) }
                            PillButton("Forget", Modifier.weight(1f), tone = Tone.Ghost, icon = "x") { confirmForget = pc.id }
                        }
                    }
                }
            }
        }
        item("bg-t") { Gap(14.dp); SectionTitle("Stay connected") }
        item("bg") {
            Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
                SettingRow("Keep a connection in the background", sub = "PC alerts and media controls arrive even when the app is closed. Uses a little battery.",
                    trailing = { Toggle(bridge, { v ->
                        bridge = v; prefs.bridge = v
                        if (v) { (context as? MainActivity)?.requestNotifications(); ui.graph.ensureBridge() } else ui.graph.stopBridge()
                    }) })
                SettingRow("PC alerts", sub = "Finished downloads, full disks, a pegged CPU, messages sent from the PC",
                    trailing = { Toggle(alerts, { alerts = it; prefs.bridgeAlerts = it }, enabled = bridge) })
                SettingRow("Media controls", sub = "What's playing on the PC, with play and skip, in your notifications",
                    trailing = { Toggle(media, { media = it; prefs.bridgeMedia = it; if (bridge) ui.graph.ensureBridge() }, enabled = bridge) })
            }
        }
        item("ph-t") { Gap(14.dp); SectionTitle("This phone") }
        item("ph") {
            Panel {
                Field(name, { name = it.take(48) }, placeholder = "Phone name", icon = "phone", onSubmit = {
                    prefs.deviceName = name
                    scope.launch { ui.call("Renamed on the PC") { it.post("/api/v1/me/rename", json("name" to name)) } }
                })
                Gap(6.dp)
                Meta("Used when pairing. Press done to rename it on the current PC too.", maxLines = 2)
            }
        }
        item("tp-t") { Gap(14.dp); SectionTitle("Touchpad") }
        item("tp") {
            Panel {
                LevelSlider(((speed - 0.5f) / 2.5f).coerceIn(0f, 1f), onChange = { speed = 0.5f + it * 2.5f },
                    onDone = { prefs.pointerSpeed = 0.5f + it * 2.5f }, icon = "pointer", label = "Pointer speed", height = 52.dp)
                SettingRow("Natural scrolling", sub = "Content follows your fingers, like on the phone",
                    trailing = { Toggle(natural, { natural = it; prefs.naturalScroll = it }) })
            }
        }
        item("about") {
            Gap(14.dp); SectionTitle("About")
            Panel {
                Text("LanDeck ${BuildConfig.VERSION_NAME}", style = Type.Label)
                Meta("Made by TK NiRMAL")
                Gap(10.dp)
                Text("Open source on GitHub", style = Type.Label.copy(color = Ld.Accent), modifier = Modifier.pressable {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/FlinnZee/landeck")))
                })
                Gap(10.dp)
                Meta("Uses OkHttp and AndroidX Media3 (Apache 2.0) and the Manrope typeface (SIL OFL 1.1).", maxLines = 3)
            }
        }
    }
}
