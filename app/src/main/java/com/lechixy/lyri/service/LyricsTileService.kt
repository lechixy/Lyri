package com.lechixy.lyri.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.util.overlayAccessPage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The switch of the floating lyrics among the quick settings. */
@AndroidEntryPoint
class LyricsTileService : TileService() {
    @Inject lateinit var settings: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onStartListening() {
        listening?.cancel()
        listening = scope.launch { settings.get(SettingsKeys.OVERLAY).collect { show(it && Settings.canDrawOverlays(this@LyricsTileService)) } }
    }

    override fun onStopListening() {
        listening?.cancel()
    }

    private fun show(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        // The page with the permission cannot show over the lock screen.
        if (!Settings.canDrawOverlays(this)) return if (isLocked) unlockAndRun(::askForAccess) else askForAccess()
        scope.launch {
            val on = !settings.get(SettingsKeys.OVERLAY).first()
            settings.set(SettingsKeys.OVERLAY, on)
            // Switched off, the service closes by itself.
            if (on) LyricsOverlayService.start(this@LyricsTileService)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun askForAccess() {
        val page = overlayAccessPage().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) startActivityAndCollapse(PendingIntent.getActivity(this, 1, page, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(page)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
