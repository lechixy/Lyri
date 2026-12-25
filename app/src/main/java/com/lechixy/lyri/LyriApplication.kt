package com.lechixy.lyri

import android.app.Application
import com.lechixy.lyri.data.effects.EffectsUpdater
import com.lechixy.lyri.module.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class LyriApplication : Application() {
    @Inject lateinit var effects: EffectsUpdater
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // New lyric themes from the site, ready for the next start.
        scope.launch { effects.refresh() }
    }
}
