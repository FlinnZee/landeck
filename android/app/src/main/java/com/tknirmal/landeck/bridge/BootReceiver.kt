package com.tknirmal.landeck.bridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tknirmal.landeck.LanDeckApp

/** After the phone restarts (or the app updates), bring the background connection back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            LanDeckApp.graph.ensureBridge()
        }
    }
}
