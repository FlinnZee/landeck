package com.tknirmal.landeck.bridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.session.MediaSession
import com.tknirmal.landeck.MainActivity
import com.tknirmal.landeck.R
import org.json.JSONObject

object Notifications {
    const val LINK = "link"
    const val ALERTS = "alerts"
    const val MEDIA = "media"
    const val ID_LINK = 1
    const val ID_MEDIA = 2
    private var alertId = 100

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(LINK, "Connection", NotificationManager.IMPORTANCE_MIN).apply {
                description = "The quiet note that keeps LanDeck connected in the background"
                setShowBadge(false)
            },
            NotificationChannel(ALERTS, "PC alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Finished downloads, full disks, a busy CPU and messages from the PC"
            },
            NotificationChannel(MEDIA, "PC media", NotificationManager.IMPORTANCE_LOW).apply {
                description = "What's playing on the PC, with controls"
                setShowBadge(false)
            },
        ))
    }

    fun openApp(context: Context, open: String? = null): PendingIntent = PendingIntent.getActivity(
        context, open.hashCode(),
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (open != null) putExtra(MainActivity.EXTRA_OPEN, open) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun link(context: Context, title: String, text: String): Notification =
        Notification.Builder(context, LINK)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openApp(context))
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()

    fun alert(context: Context, n: JSONObject) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val b = Notification.Builder(context, ALERTS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(n.optString("title").ifBlank { "LanDeck" })
            .setContentText(n.optString("body"))
            .setStyle(Notification.BigTextStyle().bigText(n.optString("body")))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, "alerts"))
            .setColor(0xFF22D3EE.toInt())
        nm.notify(alertId++, b.build())
        if (alertId > 160) alertId = 100
    }

    fun media(context: Context, session: MediaSession, np: JSONObject, art: Bitmap?, actions: List<Triple<Int, String, PendingIntent>>): Notification {
        val b = Notification.Builder(context, MEDIA)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(np.optString("title"))
            .setContentText(listOf(np.optString("artist"), np.optString("app")).filter { it.isNotBlank() }.joinToString(" · "))
            .setLargeIcon(art)
            .setOngoing(np.optString("status") == "playing")
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(context))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
        actions.forEach { (icon, label, pi) ->
            b.addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(context, icon), label, pi).build())
        }
        return b.build()
    }
}
