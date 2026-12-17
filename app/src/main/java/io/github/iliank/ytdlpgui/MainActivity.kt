// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Toc
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import io.github.iliank.ytdlpgui.core.Status
import io.github.iliank.ytdlpgui.ui.ConfirmDialog
import io.github.iliank.ytdlpgui.ui.DownloadScreen
import io.github.iliank.ytdlpgui.ui.HistoryScreen
import io.github.iliank.ytdlpgui.ui.LibraryScreen
import io.github.iliank.ytdlpgui.ui.MainViewModel
import io.github.iliank.ytdlpgui.ui.Noc
import io.github.iliank.ytdlpgui.ui.NocturneTheme
import io.github.iliank.ytdlpgui.ui.QueueScreen
import io.github.iliank.ytdlpgui.ui.Screen
import io.github.iliank.ytdlpgui.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val legacyStorage = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Noc.bg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Noc.bg.toArgb()),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            NocturneTheme { AppScaffold(vm, ::hasStorageAccess, ::requestStorageAccess) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when {
            intent?.action == Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.acceptLinkText(it) }
            intent?.getStringExtra(EXTRA_SCREEN) == "queue" -> vm.screen = Screen.Queue
        }
    }

    fun hasStorageAccess(): Boolean = try {
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    } catch (_: Exception) {
        false
    }

    fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyStorage.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    override fun onStop() {
        super.onStop()
        App.core.flush()
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
    }
}

@Composable
private fun AppScaffold(vm: MainViewModel, hasStorage: () -> Boolean, requestStorage: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    val jobs by vm.jobs.collectAsState()
    var storageOk by remember { mutableStateOf(hasStorage()) }
    // Re-checked on return from the system "All files access" screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) storageOk = hasStorage() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    Scaffold(
        containerColor = Noc.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Noc.drawer, tonalElevation = 0.dp) {
                Screen.entries.forEach { s ->
                    NavigationBarItem(
                        selected = vm.screen == s,
                        onClick = { vm.screen = s },
                        icon = {
                            val active = jobs.count { it.status == Status.RUN || it.status == Status.WAIT }
                            if (s == Screen.Queue && active > 0) {
                                BadgedBox(badge = { Badge(containerColor = Noc.accent, contentColor = Noc.bg) { Text("$active") } }) {
                                    Icon(iconOf(s), null, Modifier.size(24.dp))
                                }
                            } else Icon(iconOf(s), null, Modifier.size(24.dp))
                        },
                        label = { Text(s.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Noc.a300, selectedTextColor = Noc.a300, indicatorColor = Noc.accentSoft,
                            unselectedIconColor = Noc.muted, unselectedTextColor = Noc.muted,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (vm.screen) {
                Screen.Download -> DownloadScreen(vm, storageOk, requestStorage)
                Screen.Queue -> QueueScreen(vm)
                Screen.Library -> LibraryScreen(vm, storageOk, requestStorage)
                Screen.History -> HistoryScreen(vm)
                Screen.Settings -> SettingsScreen(vm)
            }
        }
    }
    vm.confirm?.let { c -> ConfirmDialog(c.text, c.confirmLabel, c.onConfirm, { vm.confirm = null }, c.title) }
}

private fun iconOf(s: Screen) = when (s) {
    Screen.Download -> Icons.Outlined.DownloadForOffline
    Screen.Queue -> Icons.AutoMirrored.Outlined.Toc
    Screen.Library -> Icons.Outlined.LibraryMusic
    Screen.History -> Icons.Outlined.History
    Screen.Settings -> Icons.Outlined.Settings
}
