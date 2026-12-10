package com.tknirmal.landeck.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tknirmal.landeck.core.Transfers
import com.tknirmal.landeck.core.arr
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.Bar
import com.tknirmal.landeck.ui.EmptyState
import com.tknirmal.landeck.ui.Field
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Glyph
import com.tknirmal.landeck.ui.HoldTile
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.PillButton
import com.tknirmal.landeck.ui.Placeholder
import com.tknirmal.landeck.ui.RemoteImage
import com.tknirmal.landeck.ui.RoundIcon
import com.tknirmal.landeck.ui.Route
import com.tknirmal.landeck.ui.ScreenList
import com.tknirmal.landeck.ui.Tone
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.Ui
import com.tknirmal.landeck.ui.call
import com.tknirmal.landeck.ui.enter
import com.tknirmal.landeck.ui.pressable
import kotlinx.coroutines.launch
import org.json.JSONObject

fun kindIcon(kind: String) = when (kind) {
    "dir" -> "folder"; "image" -> "image"; "video" -> "film"; "audio" -> "music"; "archive" -> "archive"
    "code" -> "code"; "text", "doc", "pdf" -> "file-text"; "exe" -> "apps"; else -> "file"
}

@Composable
fun FilesScreen(ui: Ui, r: Route.Files) {
    if (r.root == null) Roots(ui) else Folder(ui, r)
}

@Composable
private fun Roots(ui: Ui) {
    val roots by rememberLoad(ui.link) { it.api.get("/files/roots").arr("roots") }
    ScreenList(ui, "Files") {
        when (val s = roots) {
            is Loaded.Ok -> {
                val drives = s.value.filter { it.optBoolean("drive") }
                val places = s.value.filterNot { it.optBoolean("drive") }
                if (places.isNotEmpty()) {
                    item("places") {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ld.Surface).padding(vertical = 6.dp)) {
                            places.forEachIndexed { i, p ->
                                Row(Modifier.fillMaxWidth().pressable(scale = 0.985f) {
                                    ui.nav.go(Route.Files(p.optString("id"), "", p.optString("name")))
                                }.padding(horizontal = 18.dp, vertical = 14.dp).enter(i), verticalAlignment = Alignment.CenterVertically) {
                                    Glyph(placeIcon(p.optString("id")), tint = Ld.Ink2, size = 20.dp)
                                    Spacer(Modifier.width(16.dp))
                                    Text(p.optString("name"), style = Type.Body, modifier = Modifier.weight(1f))
                                    Glyph("chevron-right", tint = Ld.Ink3, size = 18.dp)
                                }
                            }
                        }
                    }
                }
                if (drives.isNotEmpty()) {
                    item("drives-t") { Gap(24.dp); Text("Drives", style = Type.Heading); Gap(10.dp) }
                    drives.forEachIndexed { i, d ->
                        item("d-${d.optString("id")}") {
                            val disk = d.optJSONObject("disk")
                            val total = disk?.optDouble("total") ?: 0.0
                            val free = disk?.optDouble("free") ?: 0.0
                            val used = if (total > 0) (1 - free / total) else 0.0
                            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).enter(i + places.size)
                                .pressable(scale = 0.985f) { ui.nav.go(Route.Files(d.optString("id"), "", d.optString("name"))) }
                                .clip(RoundedCornerShape(22.dp)).background(Ld.Surface).padding(18.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Glyph("drive", tint = Ld.Ink2, size = 20.dp)
                                    Spacer(Modifier.width(14.dp))
                                    Text(d.optString("name"), style = Type.Label, modifier = Modifier.weight(1f), maxLines = 1)
                                    Meta(d.optString("kind"))
                                }
                                if (total > 0) {
                                    Gap(14.dp)
                                    Bar(used.toFloat(), color = if (used >= 0.9) Ld.Danger else Ld.Ink2)
                                    Gap(8.dp)
                                    Meta("${bytes(free)} free of ${bytes(total)}")
                                }
                            }
                        }
                    }
                }
            }
            is Loaded.Failed -> item("err") { EmptyState("alert", "Couldn't list folders", s.message) }
            Loaded.Loading -> items(4) { Placeholder(Modifier.fillMaxWidth().height(64.dp).padding(bottom = 10.dp)) }
        }
    }
}

private fun placeIcon(id: String) = when {
    id.contains("download") -> "download"; id.contains("desktop") -> "monitor"; id.contains("picture") -> "image"
    id.contains("video") -> "film"; id.contains("music") -> "music"; id.contains("document") -> "file-text"
    else -> "folder"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Folder(ui: Ui, r: Route.Files) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<JSONObject>?>(null) }
    var picked by remember { mutableStateOf<JSONObject?>(null) }
    var progress by remember { mutableStateOf<Pair<String, Float>?>(null) }
    val listing by rememberLoad(ui.link, reload) { it.api.get("/files/list", mapOf("root" to r.root, "path" to r.path)) }
    OnEvent(ui.link, "files") { if (it.obj().optString("event") == "uploaded") reload++ }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val api = ui.link?.api ?: return@rememberLauncherForActivityResult
        scope.launch {
            var ok = 0
            for (u in uris) {
                val p = Transfers.describe(context.contentResolver, u)
                try {
                    Transfers.upload(api, context.contentResolver, p, r.root, r.path) { done, total ->
                        progress = p.name to if (total > 0) done.toFloat() / total else 0f
                    }
                    ok++
                } catch (e: Exception) {
                    ui.toaster.error("${p.name}: ${e.message}")
                }
            }
            progress = null
            if (ok > 0) ui.toaster.show(if (ok == 1) "Sent to the PC" else "Sent $ok files to the PC", "upload")
            reload++
        }
    }

    val title = if (r.path.isBlank()) r.title else r.path.substringAfterLast('/')
    ScreenList(ui, title, actions = {
        RoundIcon("search", bg = if (searching) Ld.Raised else Ld.Surface) { searching = !searching; if (!searching) { results = null; query = "" } }
        RoundIcon("upload", bg = Ld.Surface) { pick.launch(arrayOf("*/*")) }
    }) {
        if (r.path.isNotBlank()) item("crumb") { Meta(r.title + " / " + r.path.replace("/", " / "), maxLines = 2); Gap(12.dp) }
        item("search") {
            AnimatedVisibility(searching, enter = fadeIn(), exit = fadeOut()) {
                Column {
                    Field(query, { query = it }, placeholder = "Search in this folder", icon = "search",
                        ime = androidx.compose.ui.text.input.ImeAction.Search, onSubmit = {
                            if (query.isNotBlank()) scope.launch {
                                results = ui.call { it.get("/files/search", mapOf("root" to r.root, "path" to r.path, "q" to query)) }?.arr("items")
                            }
                        })
                    Gap(12.dp)
                }
            }
        }
        progress?.let { (name, f) ->
            item("prog") {
                Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(Ld.Surface).padding(16.dp)) {
                    Row { Meta("Sending $name", modifier = Modifier.weight(1f)); Meta("${(f * 100).toInt()}%") }
                    Gap(10.dp)
                    Bar(f, color = Ld.Accent)
                }
            }
        }
        val items = results ?: (listing as? Loaded.Ok)?.value?.arr("items")
        when {
            items != null && items.isEmpty() -> item("empty") {
                EmptyState("folder", if (results != null) "Nothing found" else "Empty folder",
                    if (results != null) "No names here match \"$query\"." else "Send something from your phone with the upload button.")
            }
            items != null -> {
                item("list") {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ld.Surface).padding(vertical = 4.dp)) {
                        items.forEachIndexed { i, it -> FileRow(ui, it, if (i < 14) Modifier.enter(i) else Modifier, {
                            if (it.optBoolean("dir")) ui.nav.go(Route.Files(r.root, it.optString("path"), r.title)) else picked = it
                        }) { picked = it } }
                    }
                }
                if ((listing as? Loaded.Ok)?.value?.optBoolean("truncated") == true && results == null) item("trunc") {
                    Gap(10.dp); Meta("Showing the first part of a very large folder. Search to find the rest.")
                }
            }
            listing is Loaded.Failed -> item("err") { EmptyState("alert", "Couldn't open this folder", (listing as Loaded.Failed).message) }
            else -> items(8) { Placeholder(Modifier.fillMaxWidth().height(56.dp).padding(bottom = 8.dp)) }
        }
    }

    picked?.let { f ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { picked = null }, sheetState = sheet, containerColor = Ld.Surface,
            dragHandle = { Box(Modifier.padding(top = 10.dp).size(36.dp, 4.dp).clip(CircleShape).background(Ld.Outline)) }) {
            FileSheet(ui, r, f, onDone = { picked = null; reload++ }, close = { picked = null }, onProgress = { progress = it })
        }
    }
}

@Composable
private fun FileRow(ui: Ui, f: JSONObject, modifier: Modifier, onClick: () -> Unit, onLong: () -> Unit) {
    val kind = f.optString("kind")
    Row(modifier.fillMaxWidth().pressable(scale = 0.985f, onLongClick = onLong, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val thumb = f.optString("thumb").ifBlank { null }
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Ld.Raised), contentAlignment = Alignment.Center) {
            if (thumb != null) RemoteImage(ui.link, thumb, Modifier.size(42.dp), maxPx = 128) { Glyph(kindIcon(kind), tint = Ld.Ink2, size = 19.dp) }
            else Glyph(kindIcon(kind), tint = if (kind == "dir") Ld.Ink else Ld.Ink2, size = 19.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(f.optString("name"), style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Meta(if (f.optBoolean("dir")) ago(f.optDouble("mtime")) else "${bytes(f.optDouble("size"))} · ${ago(f.optDouble("mtime"))}")
        }
        if (f.optBoolean("dir")) Glyph("chevron-right", tint = Ld.Ink3, size = 18.dp)
    }
}

@Composable
private fun FileSheet(ui: Ui, r: Route.Files, f: JSONObject, onDone: () -> Unit, close: () -> Unit, onProgress: (Pair<String, Float>?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = f.optString("name")
    val path = f.optString("path")
    val kind = f.optString("kind")
    var renaming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(name) }
    Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Ld.Raised), contentAlignment = Alignment.Center) {
                Glyph(kindIcon(kind), tint = Ld.Ink)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = Type.Heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Meta(if (f.optBoolean("dir")) "Folder" else bytes(f.optDouble("size")))
            }
        }
        Gap(20.dp)
        if (kind == "video") {
            PillButton("Play on phone", Modifier.fillMaxWidth(), icon = "play", tone = Tone.Primary) {
                close(); ui.nav.go(Route.Player(r.root!!, path, name))
            }
            Gap(10.dp)
        }
        SheetAction("external", "Open on the PC") {
            scope.launch {
                val runnable = name.substringAfterLast('.', "").lowercase() in setOf("exe", "msi", "bat", "cmd", "ps1", "lnk", "reg", "vbs", "js")
                ui.call("Opened on the PC") { it.post("/files/open", json("root" to r.root, "path" to path, "confirm" to runnable)) }
                close()
            }
        }
        SheetAction("folder", "Show in Explorer") {
            scope.launch { ui.call("Shown in Explorer") { it.post("/files/reveal", json("root" to r.root, "path" to path)) }; close() }
        }
        if (!f.optBoolean("dir")) SheetAction("download", "Save to this phone") {
            val url = f.optString("url").ifBlank { null }
            close()
            scope.launch {
                val api = ui.link?.api ?: return@launch
                try {
                    val link = url ?: api.get("/files/stat", mapOf("root" to r.root, "path" to path)).optString("url")
                    val where = Transfers.download(context, api, link, name) { done, total ->
                        onProgress(name to if (total > 0) done.toFloat() / total else 0f)
                    }
                    ui.toaster.show("Saved to $where", "download")
                } catch (e: Exception) {
                    ui.toaster.error(e.message ?: "Download failed")
                } finally { onProgress(null) }
            }
        }
        SheetAction("pencil", "Rename") { renaming = !renaming }
        AnimatedVisibility(renaming) {
            Column {
                Gap(6.dp)
                Field(newName, { newName = it }, placeholder = name, icon = "pencil", onSubmit = {
                    scope.launch { ui.call("Renamed") { it.post("/files/rename", json("root" to r.root, "path" to path, "name" to newName)) }?.let { onDone() } }
                })
                Gap(6.dp)
            }
        }
        Gap(12.dp)
        HoldTile("trash", "Move to Recycle Bin", Modifier.fillMaxWidth(), sub = "Hold to delete") {
            scope.launch { ui.call("Moved to the Recycle Bin", ) { it.post("/files/delete", json("root" to r.root, "path" to path, "confirm" to true)) }?.let { onDone() } }
        }
        Gap(20.dp)
    }
}

@Composable
private fun SheetAction(icon: String, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).pressable(scale = 0.98f, onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, tint = Ld.Ink2, size = 20.dp)
        Spacer(Modifier.width(16.dp))
        Text(label, style = Type.Body)
    }
}
