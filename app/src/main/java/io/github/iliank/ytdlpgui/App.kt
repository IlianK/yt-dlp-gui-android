// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import io.github.iliank.ytdlpgui.core.AppPaths
import io.github.iliank.ytdlpgui.engine.Engine
import kotlinx.coroutines.launch

class App : Application() {
    lateinit var core: Core
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannels()
        // Before Core: restoring the queue may start downloads, whose commands need this path.
        AppPaths.cookiesFile = java.io.File(filesDir, "cookies.txt").absolutePath
        core = Core(this)
        core.scope.launch { Engine.init(this@App) }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Download progress", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while the queue is downloading"
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_EVENTS, "Queue updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A failed download, or the queue finishing"
            },
        )
    }

    companion object {
        const val CHANNEL_PROGRESS = "progress"
        const val CHANNEL_EVENTS = "events"
        lateinit var instance: App
            private set
        val core: Core get() = instance.core
    }
}
