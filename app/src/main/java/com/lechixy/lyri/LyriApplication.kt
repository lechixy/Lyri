package com.lechixy.lyri

import android.app.Application
import com.lechixy.lyri.data.diagnostics.CrashReports
import com.lechixy.lyri.data.effects.EffectsUpdater
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.settings.SettingsBackupManager
import com.lechixy.lyri.module.ApplicationScope
import com.lechixy.lyri.service.DownloadNotifier
import com.lechixy.lyri.widget.LineWidget
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@HiltAndroidApp
class LyriApplication : Application() {
    @Inject lateinit var effects: EffectsUpdater
    @Inject lateinit var settingsBackup: SettingsBackupManager
    @Inject lateinit var favorites: FavoriteLines
    @Inject lateinit var downloads: DownloadNotifier
    @Inject lateinit var crashReports: CrashReports
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        scope.launch(Dispatchers.IO) { crashReports.run() }
        // New lyric themes from the site, ready for the next start.
        scope.launch { effects.refresh() }
        scope.launch(Dispatchers.IO) { settingsBackup.runAutomaticBackup() }
        downloads.start()
        // The widget shows a new favourite, and lets go of one taken out, at once.
        scope.launch(Dispatchers.IO) { favorites.all.catch { }.collect { LineWidget.refresh(this@LyriApplication, it) } }
    }
}
