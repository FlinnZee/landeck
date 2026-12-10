package com.tknirmal.landeck.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.tknirmal.landeck.core.arr
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.Gap
import com.tknirmal.landeck.ui.Ld
import com.tknirmal.landeck.ui.LevelSlider
import com.tknirmal.landeck.ui.Meta
import com.tknirmal.landeck.ui.RoundIcon
import com.tknirmal.landeck.ui.Route
import com.tknirmal.landeck.ui.Spinner
import com.tknirmal.landeck.ui.Type
import com.tknirmal.landeck.ui.Ui
import com.tknirmal.landeck.ui.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Movies from the PC. The PC repackages the file into HLS on the fly, copying HEVC/H.264 video
 * untouched (so HDR stays HDR) and only converting what the phone can't decode. The player
 * fetches segments over the same pinned connection as everything else.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(ui: Ui, r: Route.Player) {
    val link = ui.link ?: return
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var audio by remember { mutableStateOf<Int?>(null) }
    var resumeAt by remember { mutableLongStateOf(0L) }
    var controls by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var seeking by remember { mutableFloatStateOf(-1f) }
    var poke by remember { mutableIntStateOf(0) }
    var audioSheet by remember { mutableStateOf(false) }
    var aspect by remember { mutableFloatStateOf(16f / 9f) }

    val player = remember {
        ExoPlayer.Builder(context).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build()
    }

    // full screen, sideways for landscape films, screen kept awake
    DisposableEffect(Unit) {
        val act = context as? Activity
        val window = act?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) { buffering = state == Player.STATE_BUFFERING }
            override fun onPlayerError(e: PlaybackException) {
                error = if (e.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    e.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
                    "This phone can't decode that video. Try again to have the PC convert it."
                else "Playback stopped: ${e.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')}"
            }
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
                if (size.width > 0 && size.height > 0) act?.requestedOrientation =
                    if (size.width >= size.height) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
            view.keepScreenOn = false
            ctl?.show(WindowInsetsCompat.Type.systemBars())
            act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            session?.optString("session")?.let { sid -> link.graph().scope.launch { runCatching { link.api.delete("/stream/$sid") } } }
        }
    }

    fun open(transcode: Boolean = false) {
        error = null; buffering = true
        scope.launch {
            try {
                val old = session?.optString("session")
                val s = link.api.post("/stream/open", json("root" to r.root, "path" to r.path, "audio" to audio, "transcode" to transcode))
                session = s
                if (old != null) runCatching { link.api.delete("/stream/$old") }
                val factory = OkHttpDataSource.Factory(link.http)
                val src = HlsMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(link.api.url(s.getString("m3u8"))))
                player.setMediaSource(src)
                player.prepare()
                if (resumeAt > 0) player.seekTo(resumeAt)
                player.playWhenReady = true
            } catch (e: Exception) {
                error = e.message ?: "Couldn't start the stream."
            }
        }
    }

    LaunchedEffect(Unit) { open() }
    LaunchedEffect(Unit) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.takeIf { it > 0 } ?: ((session?.optDouble("duration") ?: 0.0) * 1000).toLong()
            delay(250)
        }
    }
    LaunchedEffect(controls, poke, playing) {
        if (controls && playing) { delay(3200); controls = false }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // letterbox: the surface keeps the film's own shape inside whatever the screen is
        AndroidView(factory = { SurfaceView(it).also { sv -> player.setVideoSurfaceView(sv) } },
            modifier = Modifier.align(Alignment.Center).aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f))
        Box(Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controls = !controls; poke++ },
                    onDoubleTap = { o ->
                        if (o.x < size.width / 2) player.seekBack() else player.seekForward()
                        controls = true; poke++
                    },
                )
            })
        if (buffering && error == null) Spinner(Modifier.align(Alignment.Center), size = 40.dp, color = Color.White)

        AnimatedVisibility(controls || error != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(260)), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon("chevron-left", bg = Color(0x33FFFFFF), tint = Color.White) { ui.nav.back() }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, style = Type.Label.copy(color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        session?.let { Meta(badge(it), color = Color(0xCCFFFFFF)) }
                    }
                    if ((session?.arr("audios")?.size ?: 0) > 1) RoundIcon("headphones", bg = Color(0x33FFFFFF), tint = Color.White) { audioSheet = !audioSheet }
                }
                if (error == null) Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon("prev", size = 56.dp, bg = Color(0x33FFFFFF), tint = Color.White) { player.seekBack(); poke++ }
                    Spacer(Modifier.width(28.dp))
                    RoundIcon(if (playing) "pause" else "play", size = 80.dp, iconSize = 32.dp, bg = Color.White, tint = Color.Black) {
                        if (playing) player.pause() else player.play(); poke++
                    }
                    Spacer(Modifier.width(28.dp))
                    RoundIcon("next", size = 56.dp, bg = Color(0x33FFFFFF), tint = Color.White) { player.seekForward(); poke++ }
                } else Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error!!, style = Type.Body.copy(color = Color.White))
                    Gap(16.dp)
                    Text("Try again", style = Type.Label.copy(color = Color.Black), modifier = Modifier.clip(CircleShape)
                        .background(Color.White).pressable { resumeAt = position; open(transcode = error!!.contains("decode")) }
                        .padding(horizontal = 20.dp, vertical = 12.dp))
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Row { Meta(duration(position / 1000.0), color = Color.White); Spacer(Modifier.weight(1f)); Meta(duration(duration / 1000.0), color = Color(0xCCFFFFFF)) }
                    Gap(8.dp)
                    val frac = if (seeking >= 0) seeking else if (duration > 0) position.toFloat() / duration else 0f
                    LevelSlider(frac, onChange = { seeking = it; poke++ }, onDone = { v ->
                        player.seekTo((v * duration).toLong()); seeking = -1f
                    }, height = 36.dp, label = if (seeking >= 0) duration(seeking * duration / 1000.0) else "")
                }
                if (audioSheet) Column(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(top = 72.dp, end = 16.dp)
                    .clip(RoundedCornerShape(18.dp)).background(Ld.Raised).padding(8.dp)) {
                    session?.arr("audios")?.forEach { a ->
                        val idx = a.optInt("index")
                        val label = listOf(a.optString("lang").uppercase(), a.optString("title"), a.optString("codec").uppercase(),
                            a.optInt("channels").takeIf { it > 0 }?.let { "$it ch" }).filter { !it.isNullOrBlank() }.joinToString(" · ")
                        Text(label, style = Type.Label.copy(color = if (audio == idx) Ld.Accent else Ld.Ink),
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).pressable {
                                audio = idx; audioSheet = false; resumeAt = player.currentPosition; open()
                            }.padding(horizontal = 14.dp, vertical = 12.dp))
                    }
                }
            }
        }
    }
}

private fun badge(s: JSONObject): String {
    val v = s.optJSONObject("video") ?: return ""
    val res = v.optInt("height").let { h -> when { h >= 2000 -> "4K"; h >= 1400 -> "1440p"; h >= 1000 -> "1080p"; h >= 700 -> "720p"; h > 0 -> "${h}p"; else -> "" } }
    val codec = v.optString("codec").uppercase().replace("H264", "H.264")
    val hdr = if (v.optBoolean("hdr")) " · HDR" else ""
    return if (s.optBoolean("transcode")) "Converting on the PC · $res" else "Original quality · $res $codec$hdr"
}

private fun com.tknirmal.landeck.core.PcLink.graph() = com.tknirmal.landeck.LanDeckApp.graph
