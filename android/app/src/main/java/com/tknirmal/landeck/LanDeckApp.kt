package com.tknirmal.landeck

import android.app.Application
import com.tknirmal.landeck.bridge.Notifications
import com.tknirmal.landeck.core.Graph

class LanDeckApp : Application() {
    lateinit var graph: Graph
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        graph = Graph(this)
        Notifications.channels(this)
    }

    companion object {
        lateinit var instance: LanDeckApp
            private set
        val graph: Graph get() = instance.graph
    }
}
