// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Keeps the process alive while the queue works, with a progress notification, the optional wake lock,
// and the "Notify me about the queue" behaviour: a failure right away, one summary once the queue is idle.
package io.github.iliank.ytdlpgui.engine

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.iliank.ytdlpgui.App
import io.github.iliank.ytdlpgui.MainActivity
import io.github.iliank.ytdlpgui.R
import io.github.iliank.ytdlpgui.core.QueueJob
import io.github.iliank.ytdlpgui.core.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val lastStatus = HashMap<String, String>()
    private var doneSinceIdle = 0
    private var failedSinceIdle = 0
    private var lastNotified = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        startInForeground(buildProgress(App.core.queue.jobs.value))
        scope.launch {
            App.core.queue.jobs.collect { onJobs(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_ALL -> App.core.queue.pauseAll()
            ACTION_RESUME_ALL -> App.core.queue.resumeAll()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(n: Notification) {
        val type = when {
            Build.VERSION.SDK_INT >= 34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        ServiceCompat.startForeground(this, NOTIF_PROGRESS, n, type)
    }

    private fun onJobs(jobs: List<QueueJob>) {
        val notify = App.core.settings.behaviourOn("notify")
        for (j in jobs) {
            val before = lastStatus[j.id]
            if (before != null && before != j.status) {
                if (j.status == Status.DONE) doneSinceIdle++
                if (j.status == Status.ERR) {
                    failedSinceIdle++
                    if (notify) notifyEvent(j.id.hashCode(), "Download needs attention", "${j.title}: ${j.error ?: "failed"}")
                }
            }
            lastStatus[j.id] = j.status
        }
        lastStatus.keys.retainAll(jobs.map { it.id }.toSet())

        val active = jobs.any { it.status == Status.RUN || it.status == Status.WAIT }
        val runningNow = jobs.any { it.status == Status.RUN }
        holdLocks(runningNow && App.core.settings.behaviourOn("sleepwake"))
        if (!active) {
            if (notify && doneSinceIdle > 0) {
                val failed = if (failedSinceIdle > 0) " · $failedSinceIdle need attention" else ""
                notifyEvent(NOTIF_SUMMARY, "Queue finished", "$doneSinceIdle download${if (doneSinceIdle == 1) "" else "s"} landed in your library$failed")
            }
            doneSinceIdle = 0
            failedSinceIdle = 0
            stopSelfNow()
            return
        }
        // The notification is redrawn at most twice a second; progress lines arrive much faster.
        val now = System.currentTimeMillis()
        if (now - lastNotified > 500) {
            lastNotified = now
            getSystemService(NotificationManager::class.java).notify(NOTIF_PROGRESS, buildProgress(jobs))
        }
    }

    private fun buildProgress(jobs: List<QueueJob>): Notification {
        val runningJobs = jobs.filter { it.status == Status.RUN }
        val waiting = jobs.count { it.status == Status.WAIT }
        val paused = App.core.queue.globalPause.value
        val title = when {
            runningJobs.isEmpty() -> "Queue: $waiting waiting"
            runningJobs.size == 1 -> runningJobs[0].title
            else -> "${runningJobs.size} downloads running"
        }
        val speed = runningJobs.sumOf { it.speedMBs }
        val text = buildString {
            if (runningJobs.size == 1) append(runningJobs[0].stage)
            if (speed > 0) {
                if (isNotEmpty()) append(" · ")
                append(String.format(Locale.US, "%.1f MB/s", speed))
            }
            if (waiting > 0) {
                if (isNotEmpty()) append(" · ")
                append("$waiting queued")
            }
        }
        val pct = if (runningJobs.isEmpty()) 0 else (runningJobs.sumOf { it.pct } / runningJobs.size).toInt()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, "queue"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(if (paused) ACTION_RESUME_ALL else ACTION_PAUSE_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, App.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, pct, runningJobs.isEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, if (paused) "Resume all" else "Pause all", toggle)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun notifyEvent(id: Int, title: String, text: String) {
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, "queue"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, App.CHANNEL_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            getSystemService(NotificationManager::class.java).notify(id, n)
        } catch (e: SecurityException) {
            Log.w("DownloadService", "notifications not allowed", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun holdLocks(on: Boolean) {
        if (on && wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yt-dlp-gui:queue").apply { acquire(12 * 60 * 60 * 1000L) }
            wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "yt-dlp-gui:queue").apply { acquire() }
        } else if (!on && wakeLock != null) {
            wakeLock?.takeIf { it.isHeld }?.release()
            wifiLock?.takeIf { it.isHeld }?.release()
            wakeLock = null
            wifiLock = null
        }
    }

    private fun stopSelfNow() {
        running = false
        holdLocks(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        holdLocks(false)
        scope.cancel()
        App.core.flush()
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_PROGRESS = 1
        private const val NOTIF_SUMMARY = 2
        const val ACTION_PAUSE_ALL = "io.github.iliank.ytdlpgui.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "io.github.iliank.ytdlpgui.RESUME_ALL"
        @Volatile private var running = false

        fun start(context: Context) {
            if (running) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (e: Exception) {
                // Android refuses a foreground service started from the background; the queue
                // still runs while the process lives, and the next start from the app picks it up.
                Log.w("DownloadService", "couldn't start", e)
            }
        }
    }
}
