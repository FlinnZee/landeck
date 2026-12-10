package com.tknirmal.landeck.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tknirmal.landeck.core.arr
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.EmptyState
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Glyph
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.LevelSlider
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.Panel
import com.tknirmal.landeck.ui.Placeholder
import com.tknirmal.landeck.ui.RemoteImage
import com.tknirmal.landeck.ui.RoundIcon
import com.tknirmal.landeck.ui.ScreenList
import com.tknirmal.landeck.ui.SectionTitle
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.Ui
import com.tknirmal.landeck.ui.call
import com.tknirmal.landeck.ui.enter
import com.tknirmal.landeck.ui.pressable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun MediaScreen(ui: Ui) {
    val link = ui.link
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<JSONObject?>(null) }
    val volumeOut = remember { Channel<Int>(Channel.CONFLATED) }
    LaunchedEffect(link) {
        // while dragging, send the newest level at most ~12 times a second
        for (v in volumeOut) {
            ui.call { it.post("/media/volume", json("value" to v)) }
            delay(80)
        }
    }
    Subscribe(link, "media")
    OnEvent(link, "media") { state = it.obj() }
    val first by rememberLoad(link) { it.api.get("/media") }
    LaunchedEffect(first) { (first as? Loaded.Ok)?.value?.let { if (state == null) state = it } }

    val s = state
    ScreenList(ui, "Media") {
        if (s == null) {
            item("ph") { Placeholder(Modifier.fillMaxWidth().aspectRatio(1f), radius = 28.dp) }
            return@ScreenList
        }
        val now = s.optJSONObject("now")
        item("now") {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().enter(0)) {
                val art = now?.optString("art")?.ifBlank { null }
                AnimatedContent(art, label = "art", transitionSpec = {
                    (fadeIn(tween(300)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(200))
                }) { a ->
                    RemoteImage(link, a, Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)), maxPx = 900) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                            Glyph("music", tint = Ld.Ink3, size = 48.dp)
                        }
                    }
                }
                Gap(22.dp)
                Text(now?.optString("title")?.ifBlank { null } ?: "Nothing playing", style = Type.Title.copy(fontSize = 22.sp),
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Gap(4.dp)
                Meta(listOfNotNull(now?.optString("artist")?.ifBlank { null }, now?.optString("app")?.ifBlank { null }).joinToString(" · ")
                    .ifBlank { "Play something on the PC and it shows up here." }, maxLines = 2)
                Gap(24.dp)
                val playing = now?.optString("status") == "playing"
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    RoundIcon("prev", size = 58.dp, iconSize = 22.dp, bg = Ld.Surface) { key(ui, scope, "prev") }
                    RoundIcon(if (playing) "pause" else "play", size = 80.dp, iconSize = 30.dp, bg = Ld.Accent, tint = Ld.AccentInk) {
                        key(ui, scope, "play_pause")
                        state = s.put("now", (now ?: JSONObject()).put("status", if (playing) "paused" else "playing"))
                    }
                    RoundIcon("next", size = 58.dp, iconSize = 22.dp, bg = Ld.Surface) { key(ui, scope, "next") }
                }
            }
        }
        item("vol") {
            Gap(30.dp)
            val muted = s.optBoolean("muted")
            Row(verticalAlignment = Alignment.CenterVertically) {
                LevelSlider(
                    value = s.optInt("volume") / 100f,
                    onChange = { v -> volumeOut.trySend((v * 100).toInt()) },
                    modifier = Modifier.weight(1f),
                    icon = if (muted) "volume-x" else "volume",
                    label = "Volume",
                    muted = muted,
                )
                Spacer(Modifier.width(10.dp))
                RoundIcon(if (muted) "volume-x" else "volume", size = 56.dp, bg = if (muted) Ld.DangerTint else Ld.Surface,
                    tint = if (muted) Ld.Danger else Ld.Ink) {
                    scope.launch { ui.call { it.post("/media/mute") }?.let { r -> state = s.put("muted", r.optBoolean("muted")) } }
                }
            }
        }
        val devices = s.arr("devices")
        if (devices.size > 1) {
            item("out-t") { Gap(26.dp); SectionTitle("Output") }
            item("out") {
                Panel(padding = androidx.compose.foundation.layout.PaddingValues(8.dp)) {
                    devices.forEach { d ->
                        val on = d.optBoolean("default")
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Ld.Raised else Ld.Surface)
                            .pressable(scale = 0.98f) {
                                scope.launch {
                                    ui.call("Switched to ${d.optString("name")}") { it.post("/media/device", json("id" to d.optString("id"))) }
                                }
                            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Glyph(if (d.optString("name").contains("head", true)) "headphones" else "volume", tint = if (on) Ld.Ink else Ld.Ink2, size = 20.dp)
                            Spacer(Modifier.width(14.dp))
                            Text(d.optString("name"), style = Type.Label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Ld.Accent))
                        }
                    }
                }
            }
        }
        val apps = s.arr("sessions").filter { it.optString("id") != "system" || it.optBoolean("active") }
        item("apps-t") { Gap(26.dp); SectionTitle("Apps") }
        if (apps.isEmpty()) item("apps-e") { Meta("No app is making sound right now.") }
        apps.forEach { a ->
            item("app-${a.optString("id")}") {
                LevelSlider(
                    value = a.optInt("volume") / 100f,
                    onChange = {},
                    onDone = { v -> scope.launch { ui.call { it.post("/media/session", json("id" to a.optString("id"), "volume" to (v * 100).toInt())) } } },
                    modifier = Modifier.padding(bottom = 10.dp),
                    height = 52.dp,
                    icon = if (a.optBoolean("muted")) "volume-x" else "music",
                    label = a.optString("name"),
                    muted = a.optBoolean("muted"),
                )
            }
        }
    }
}

private fun key(ui: Ui, scope: kotlinx.coroutines.CoroutineScope, k: String) {
    scope.launch { ui.call { it.post("/media/key", json("key" to k)) } }
}
