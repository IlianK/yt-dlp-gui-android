// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires at 00:00 while overnight jobs wait (and after a reboot, to re-arm that alarm). */
class OvernightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Our own alarm carries no action; the only system broadcast accepted is the boot one.
        if (intent.action != null && intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // Creating App restores the queue, which re-arms the alarm; inside the window this starts the jobs.
        App.core.startOvernightJobs()
    }
}
