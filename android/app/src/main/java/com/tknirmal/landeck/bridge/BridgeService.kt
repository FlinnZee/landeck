package com.tknirmal.landeck.bridge

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.app.ServiceCompat
import com.tknirmal.landeck.LanDeckApp
import com.tknirmal.landeck.R
import com.tknirmal.landeck.core.LinkState
import com.tknirmal.landeck.core.PcLink
import com.tknirmal.landeck.core.json
import com.tknirmal.landeck.ui.Images
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * The background half of LanDeck: keeps the link to the PC alive while the app is closed, turns
 * PC alerts into notifications and mirrors what the PC is playing into the media controls.
 * The PC side is told to send slow heartbeats, so this costs very little on either end.
 */
class BridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = LanDeckApp.graph
    private var linkJob: Job? = null
    private var session: MediaSession? = null
    private var subscribed: PcLink? = null
    private var listening = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val n = Notifications.link(this, "LanDeck", "Connecting to your PC…")
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, Notifications.ID_LINK, n, type)
        scope.launch { graph.link.collectLatest { l -> follow(l) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!graph.prefs.bridge) { stopSelf(); return START_NOT_STICKY }
        val link = graph.link.value
        when (intent?.action) {
            ACT_PLAY -> key(link, "play_pause")
            ACT_NEXT -> key(link, "next")
            ACT_PREV -> key(link, "prev")
            ACT_STOP -> { graph.prefs.bridge = false; stopSelf() }
        }
        return START_STICKY
    }

    private fun key(link: PcLink?, k: String) {
        link ?: return
        scope.launch { runCatching { link.api.post("/media/key", json("key" to k)) } }
    }

    private suspend fun follow(link: PcLink?) {
        linkJob?.cancel()
        subscribed?.let { it.unsubscribe("nowplaying") }
        subscribed = null
        if (link == null) { stopSelf(); return }
        link.start(graph.scope)
        if (!graph.foreground.value) link.setBeat(25)
        if (graph.prefs.bridgeMedia) { link.subscribe("nowplaying"); subscribed = link }
        linkJob = scope.launch {
            launch {
                link.state.collect { st ->
                    val text = when (st) {
                        is LinkState.Online -> "Connected · ${st.ip}"
                        is LinkState.Searching -> "Looking for it on this network…"
                        is LinkState.Waiting -> "Offline · reconnects by itself"
                        LinkState.Revoked -> "This phone was removed on the PC"
                        LinkState.Idle -> "Paused"
                    }
                    getSystemService(NotificationManager::class.java)
                        .notify(Notifications.ID_LINK, Notifications.link(this@BridgeService, link.pc.name, text))
                    // only keep the discovery ear (and its multicast lock) open while we're looking
                    val want = st !is LinkState.Online && st != LinkState.Revoked
                    if (want != listening) {
                        listening = want
                        if (want) graph.discovery.acquire(graph.scope) else graph.discovery.release()
                    }
                }
            }
            launch {
                link.events.collect { e ->
                    when (e.type) {
                        "notify" -> {
                            val n = e.obj()
                            if (graph.prefs.bridgeAlerts && !graph.foreground.value && n.optString("kind") != "system") {
                                Notifications.alert(this@BridgeService, n)
                            }
                        }
                        "nowplaying" -> showMedia(link, e.data as? JSONObject)
                    }
                }
            }
        }
    }

    private suspend fun showMedia(link: PcLink, np: JSONObject?) {
        val nm = getSystemService(NotificationManager::class.java)
        if (np == null || np.optString("title").isBlank() || !graph.prefs.bridgeMedia) {
            nm.cancel(Notifications.ID_MEDIA)
            session?.isActive = false
            return
        }
        val s = session ?: MediaSession(this, "LanDeck").also { ms ->
            ms.setCallback(object : MediaSession.Callback() {
                override fun onPlay() = key(link, "play_pause")
                override fun onPause() = key(link, "play_pause")
                override fun onSkipToNext() = key(link, "next")
                override fun onSkipToPrevious() = key(link, "prev")
            })
            session = ms
        }
        val playing = np.optString("status") == "playing"
        val art: Bitmap? = np.optString("art").ifBlank { null }?.let { Images.load(link, it, 512)?.asAndroidBitmap() }
        s.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, np.optString("title"))
            .putString(MediaMetadata.METADATA_KEY_ARTIST, np.optString("artist"))
            .putString(MediaMetadata.METADATA_KEY_ALBUM, np.optString("album"))
            .apply { if (art != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art) }
            .build())
        s.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
            .build())
        s.isActive = true
        val actions = listOf(
            Triple(R.drawable.ic_prev, "Previous", pending(ACT_PREV)),
            Triple(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) "Pause" else "Play", pending(ACT_PLAY)),
            Triple(R.drawable.ic_next, "Next", pending(ACT_NEXT)),
        )
        nm.notify(Notifications.ID_MEDIA, Notifications.media(this, s, np, art, actions))
    }

    private fun pending(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, BridgeService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    override fun onDestroy() {
        subscribed?.unsubscribe("nowplaying")
        if (listening) graph.discovery.release()
        session?.release()
        getSystemService(NotificationManager::class.java).cancel(Notifications.ID_MEDIA)
        if (!graph.foreground.value) graph.link.value?.stop()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACT_PLAY = "com.tknirmal.landeck.PLAY"
        const val ACT_NEXT = "com.tknirmal.landeck.NEXT"
        const val ACT_PREV = "com.tknirmal.landeck.PREV"
        const val ACT_STOP = "com.tknirmal.landeck.STOP"
    }
}
