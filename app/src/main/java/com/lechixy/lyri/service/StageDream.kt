package com.lechixy.lyri.service

import android.service.dreams.DreamService
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.screens.nowplaying.NowPlayingSession
import com.lechixy.lyri.screens.nowplaying.Stage
import com.lechixy.lyri.theme.LyriTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** The stage as the system's screen saver. The user chooses it in the system's settings; any touch ends it. */
@AndroidEntryPoint
class StageDream : DreamService() {
    @Inject lateinit var session: NowPlayingSession
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var onScreen: LyricsOnScreen

    /** What Compose needs of an activity. */
    private class Host : LifecycleOwner, SavedStateRegistryOwner {
        val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry
    }

    private var host: Host? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val host = Host().also { host = it }
        val view = ComposeView(this).apply {
            setContent {
                val state by session.uiState.collectAsStateWithLifecycle()
                val look by settings.settings.collectAsStateWithLifecycle(LyriSettings())
                LyriTheme(darkTheme = true) { Stage(state, look) { isScreenBright = it } }
            }
        }
        for (owned in listOf(window.decorView, view)) {
            owned.setViewTreeLifecycleOwner(host)
            owned.setViewTreeSavedStateRegistryOwner(host)
        }
        setContentView(view)
        host.registry.currentState = Lifecycle.State.STARTED
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        onScreen.stage.value = true
        host?.registry?.currentState = Lifecycle.State.RESUMED
    }

    override fun onDreamingStopped() {
        onScreen.stage.value = false
        host?.registry?.currentState = Lifecycle.State.STARTED
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        onScreen.stage.value = false
        host?.registry?.currentState = Lifecycle.State.DESTROYED
        host = null
        super.onDetachedFromWindow()
    }
}
