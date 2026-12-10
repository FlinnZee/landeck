package com.tknirmal.landeck.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tknirmal.landeck.core.ApiException
import com.tknirmal.landeck.core.Found
import com.tknirmal.landeck.core.Pairing
import com.tknirmal.landeck.ui.Buzz
import com.tknirmal.landeck.ui.Collapsible
import com.tknirmal.landeck.ui.Dims
import com.tknirmal.landeck.ui.Field
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Glyph
import com.tknirmal.landeck.ui.Header
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.Motion
import com.tknirmal.landeck.ui.PillButton
import com.tknirmal.landeck.ui.Route
import com.tknirmal.landeck.ui.Spinner
import com.tknirmal.landeck.ui.Tone
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.Ui
import com.tknirmal.landeck.ui.enter
import com.tknirmal.landeck.ui.pressable
import com.tknirmal.landeck.ui.readable
import com.tknirmal.landeck.ui.rememberBuzz
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// ------------------------------------------------------------------------------------------------
// Discover: the PCs on this Wi-Fi appear as they answer

@Composable
fun DiscoverScreen(ui: Ui) {
    val found by ui.graph.discovery.found.collectAsState()
    val pcs by ui.graph.prefs.pcs.collectAsState()
    val paired = pcs.map { it.id }.toSet()
    var manual by remember { mutableStateOf(false) }
    var ip by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("8765") }

    LaunchedEffect(Unit) {
        ui.graph.listen(true)
        while (isActive) {
            ui.graph.discovery.probe(rounds = 2, gapMs = 700)
            delay(2_500)
        }
    }

    val list = found.values.sortedBy { it.name.lowercase() }
    Column(
        Modifier.fillMaxSize().readable(560.dp).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = Dims.Pad),
    ) {
        if (ui.nav.stack.size > 1) Header(ui, null, back = true) else Gap(28.dp)
        Radar(Modifier.fillMaxWidth().height(200.dp), searching = list.isEmpty())
        Gap(8.dp)
        Text("Find your PC", style = Type.Title, modifier = Modifier.enter(0))
        Gap(6.dp)
        Text(
            "Start LanDeck on the PC. Any PC running it on this Wi-Fi shows up here; tap it to pair.",
            style = Type.Body.copy(color = Ld.Ink2), modifier = Modifier.enter(1),
        )
        Gap(24.dp)
        AnimatedContent(list.isEmpty(), label = "found", transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }) { empty ->
            if (empty) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ld.Surface).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Spinner(size = 18.dp, color = Ld.Ink2)
                    Spacer(Modifier.width(14.dp))
                    Text("Looking on this network…", style = Type.Body.copy(color = Ld.Ink2))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    list.forEachIndexed { i, f -> FoundRow(f, f.id in paired, Modifier.enter(i)) { pick(ui, f, f.id in paired) } }
                }
            }
        }
        Gap(20.dp)
        Text(if (manual) "Hide" else "Add by IP address", style = Type.Label.copy(color = Ld.Ink2),
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).pressable { manual = !manual }.padding(vertical = 10.dp))
        Collapsible(manual) {
            Column {
                Gap(6.dp)
                Field(ip, { ip = it.trim() }, placeholder = "192.168.1.20", icon = "globe", keyboard = KeyboardType.Uri)
                Gap(10.dp)
                Field(port, { port = it.filter(Char::isDigit).take(5) }, placeholder = "8765", icon = "link", keyboard = KeyboardType.Number)
                Gap(14.dp)
                PillButton("Connect", Modifier.fillMaxWidth(), icon = "arrow-right", tone = Tone.Primary, enabled = ip.isNotBlank()) {
                    ui.nav.go(Route.Pair(ip, port.toIntOrNull() ?: 8765, ip, null))
                }
            }
        }
        Gap(24.dp)
        Text(
            "Not showing up? Both devices need the same Wi-Fi, and Windows must treat it as a Private network.",
            style = Type.Meta,
        )
        Gap(32.dp)
    }
}

private fun pick(ui: Ui, f: Found, paired: Boolean) {
    if (paired) {
        ui.graph.select(f.id)
        ui.nav.reset(Route.Home)
    } else ui.nav.go(Route.Pair(f.ip, f.port, f.name, f.id))
}

@Composable
private fun FoundRow(f: Found, paired: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().pressable(scale = 0.98f, onClick = onClick).clip(RoundedCornerShape(22.dp))
            .background(Ld.Surface).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Ld.Raised), contentAlignment = Alignment.Center) {
            Glyph("monitor", tint = Ld.Ink, size = 22.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name.ifBlank { f.host }, style = Type.Heading.copy(fontSize = 17.sp), maxLines = 1)
            Meta("${f.ip} · LanDeck ${f.version}")
        }
        if (paired) {
            Text("Paired", style = Type.Meta.copy(color = Ld.Accent),
                modifier = Modifier.clip(CircleShape).background(Ld.AccentTint).padding(horizontal = 10.dp, vertical = 5.dp))
        } else Glyph("chevron-right", tint = Ld.Ink3, size = 20.dp)
    }
}

/** Three rings that keep opening outwards from the phone while it listens. */
@Composable
private fun Radar(modifier: Modifier, searching: Boolean) {
    val t = rememberInfiniteTransition(label = "radar")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "p")
    val dot by animateColorAsState(if (searching) Ld.Ink2 else Ld.Accent, label = "dot")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(200.dp)) {
            val maxR = size.minDimension / 2
            for (i in 0 until 3) {
                val f = ((p + i / 3f) % 1f)
                drawCircle(Ld.Outline.copy(alpha = (1f - f) * 0.9f), radius = maxR * (0.2f + 0.8f * f), style = Stroke(1.5.dp.toPx()))
            }
            drawCircle(Ld.Raised, radius = 34.dp.toPx())
        }
        Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
            Glyph("phone", tint = Ld.Ink, size = 26.dp)
            Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(9.dp).clip(CircleShape).background(dot))
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Pair: the code shows on the PC; type it here

@Composable
fun PairScreen(ui: Ui, r: Route.Pair) {
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()
    val pairing = remember(r) { Pairing(ui.graph, r.ip, r.port, r.id) }
    var phase by remember { mutableStateOf("asking") } // asking, code, checking, done, error
    var error by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var left by remember { mutableIntStateOf(120) }
    var name by remember { mutableStateOf(ui.graph.prefs.deviceName) }
    var editName by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val shake = remember { Animatable(0f) }

    suspend fun ask() {
        phase = "asking"; error = null; code = ""
        try {
            pairing.request()
            left = pairing.ttl
            phase = "code"
            buzz(Buzz.Tick)
        } catch (e: ApiException) {
            error = e.message; phase = "error"
        } catch (e: Exception) {
            android.util.Log.w("LanDeck", "pair request failed", e)
            error = "Couldn't reach ${r.name}."; phase = "error"
        }
    }

    LaunchedEffect(r) { ask() }
    LaunchedEffect(phase) {
        if (phase == "code") {
            delay(250); runCatching { focus.requestFocus() }; keyboard?.show()
            while (left > 0 && phase == "code") { delay(1000); left-- }
            if (phase == "code" && left <= 0) { error = "The code expired."; phase = "error" }
        }
    }

    fun submit() {
        if (code.length != 6 || phase != "code") return
        phase = "checking"
        scope.launch {
            try {
                if (name.isNotBlank()) ui.graph.prefs.deviceName = name
                pairing.confirm(code)
                phase = "done"
                buzz(Buzz.Confirm)
                keyboard?.hide()
                delay(900)
                ui.nav.reset(Route.Home)
            } catch (e: ApiException) {
                buzz(Buzz.Reject)
                code = ""
                if (e.error == "pairing_invalid" && left > 0) {
                    error = e.message; phase = "code"
                    shake.snapTo(0f)
                    for (x in listOf(14f, -12f, 9f, -6f, 3f, 0f)) shake.animateTo(x, tween(45))
                } else { error = e.message; phase = "error" }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().readable(560.dp).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = Dims.Pad),
    ) {
        Header(ui, null, back = true)
        Gap(8.dp)
        Text("Pair with ${pairing.pcName.ifBlank { r.name }}", style = Type.Title, maxLines = 2)
        Gap(6.dp)
        Meta("${r.ip}:${r.port}")
        Gap(28.dp)

        AnimatedContent(phase, label = "phase", transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(Motion.slide) { it / 8 }) togetherWith fadeOut(tween(120))
        }) { ph ->
            when (ph) {
                "asking" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Spinner(size = 20.dp); Spacer(Modifier.width(14.dp))
                    Text("Asking the PC for a code…", style = Type.Body.copy(color = Ld.Ink2))
                }
                "done" -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    DoneMark()
                    Gap(18.dp)
                    Text("Paired", style = Type.Heading)
                    Meta("This phone will reconnect by itself from now on.")
                }
                "error" -> Column {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ld.DangerTint).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Glyph("alert", tint = Ld.Danger, size = 20.dp); Spacer(Modifier.width(12.dp))
                        Text(error ?: "Something went wrong.", style = Type.Label.copy(color = Ld.Danger))
                    }
                    Gap(18.dp)
                    PillButton("Try again", Modifier.fillMaxWidth(), icon = "refresh", tone = Tone.Primary) { scope.launch { ask() } }
                }
                else -> Column {
                    Text("Type the code shown on the PC's screen", style = Type.Body.copy(color = Ld.Ink2))
                    Gap(16.dp)
                    Box(Modifier.graphicsLayer { translationX = shake.value * density }) {
                        CodeBoxes(code, ph == "checking")
                        BasicTextField(
                            value = code,
                            onValueChange = { v ->
                                val d = v.filter(Char::isDigit).take(6)
                                if (d.length > code.length) buzz(Buzz.Tick)
                                code = d
                                if (d.length == 6) submit()
                            },
                            modifier = Modifier.matchParentSize().focusRequester(focus).graphicsLayer { alpha = 0f },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                        )
                    }
                    Gap(16.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (ph == "checking") { Spinner(size = 14.dp, color = Ld.Ink2); Spacer(Modifier.width(8.dp)); Meta("Checking…") }
                        else Meta(error ?: "Code expires in ${left / 60}:${"%02d".format(left % 60)}", color = if (error != null) Ld.Danger else Ld.Ink3)
                    }
                    Gap(24.dp)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ld.Surface).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Glyph("shield", tint = Ld.Ink2, size = 20.dp); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Security code ${pairing.security}", style = Type.Label)
                            Meta("The box on the PC shows the same one.", maxLines = 2)
                        }
                    }
                    Gap(12.dp)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ld.Surface)
                        .pressable(scale = 0.99f) { editName = !editName }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Glyph("phone", tint = Ld.Ink2, size = 20.dp); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, style = Type.Label)
                            Meta("How the PC will list this phone")
                        }
                        Glyph("pencil", tint = Ld.Ink3, size = 18.dp)
                    }
                    Collapsible(editName) {
                        Column { Gap(10.dp); Field(name, { name = it.take(48) }, placeholder = "Phone name", icon = "phone") }
                    }
                }
            }
        }
        Gap(32.dp)
    }
}

@Composable
private fun CodeBoxes(code: String, busy: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0 until 6) {
            if (i == 3) Spacer(Modifier.width(6.dp))
            val ch = code.getOrNull(i)
            val active = i == code.length && !busy
            val border by animateColorAsState(if (active) Ld.Accent else Color.Transparent, label = "b")
            Box(
                Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(16.dp)).background(Ld.Surface)
                    .border(1.5.dp, border, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(ch != null, enter = scaleIn(Motion.bouncy(), initialScale = 0.4f) + fadeIn(), exit = fadeOut()) {
                    Text(ch?.toString() ?: "", style = Type.Figure.copy(fontSize = 30.sp), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun DoneMark() {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(520, easing = Motion.Emphasized)) }
    val s by animateFloatAsState(if (p.value > 0.5f) 1f else 0.8f, Motion.bouncy(), label = "s")
    Box(Modifier.size(96.dp).graphicsLayer { scaleX = s; scaleY = s }.clip(CircleShape).background(Ld.AccentTint),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(44.dp)) {
            val w = size.width; val h = size.height
            val a = Offset(w * 0.12f, h * 0.52f); val b = Offset(w * 0.4f, h * 0.78f); val c = Offset(w * 0.9f, h * 0.22f)
            val t = p.value
            val first = (t / 0.45f).coerceIn(0f, 1f)
            val second = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
            val stroke = 5.dp.toPx()
            drawLine(Ld.Accent, a, a + (b - a) * first, stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            if (second > 0f) drawLine(Ld.Accent, b, b + (c - b) * second, stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
