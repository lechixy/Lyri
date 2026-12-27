package com.lechixy.lyri.screens.settings

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lechixy.lyri.data.lyrics.LyricsPreferences
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.data.playback.MediaSessionSource
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackSourceState
import com.lechixy.lyri.data.settings.CoverStyle
import com.lechixy.lyri.data.settings.EdgeLightLook
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.screens.welcome.Tour
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MusicApp(val packageName: String, val label: String, val icon: ImageBitmap? = null)

/** Side of the stored app icons, in pixels: enough for the size they show at on any screen. */
private const val ICON_PX = 128

/**
 * Next allowed-app set after one switch changes. Null means every app: both "all selected"
 * and "none selected" collapse to it, since blocking every app would leave the lyrics empty.
 */
fun toggleAllowed(current: Set<String>?, every: Set<String>, packageName: String, allowed: Boolean): Set<String>? {
    val base = current ?: every
    val selected = if (allowed) base + packageName else base - packageName
    return selected.takeUnless { it.isEmpty() || it.containsAll(every) }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val sessions: MediaSessionSource,
    @ApplicationContext private val context: Context,
    private val tour: Tour = Tour(),
) : ViewModel() {
    /** Null until the stored settings are read, so the first frame doesn't flash the welcome screen. */
    val settings: StateFlow<LyriSettings?> = repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val permission = MutableStateFlow(sessions.hasPermission())
    val hasPermission: StateFlow<Boolean> = permission.asStateFlow()

    private val apps = MutableStateFlow<List<MusicApp>?>(null)
    /** Null until they are looked up. */
    val musicApps: StateFlow<List<MusicApp>?> = apps.asStateFlow()

    /** The song that plays now, as far as Lyri can see. */
    val nowPlaying: StateFlow<NowPlaying?> = sessions.state.map { (it as? PlaybackSourceState.Active)?.nowPlaying }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Notices access that was given or taken away since the last look; cheap enough to ask often. */
    fun checkAccess() {
        if (sessions.hasPermission() != permission.value) refresh()
    }

    /** Call on start: the user may have changed notification access in system settings. */
    fun refresh() {
        permission.value = sessions.hasPermission()
        sessions.refreshPermission()
        viewModelScope.launch(Dispatchers.IO) { apps.value = findMusicApps() }
    }

    private suspend fun findMusicApps(): List<MusicApp> {
        val allowed = settings.filterNotNull().first().allowedPackages.orEmpty()
        val packageManager = context.packageManager
        val browsers = packageManager.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0)
            .map { it.serviceInfo.packageName }
        val known = (browsers + sessions.activeSessionPackages() + allowed)
            .filter { it != context.packageName }
            .distinct()
        return known.map { name ->
            val label = runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString()
            }.getOrDefault(name)
            val icon = runCatching { packageManager.getApplicationIcon(name).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
            MusicApp(name, label, icon)
        }.sortedBy { it.label.lowercase() }
    }

    fun setAllowed(packageName: String, allowed: Boolean) = update { current ->
        current.copy(allowedPackages = toggleAllowed(current.allowedPackages, apps.value.orEmpty().map { it.packageName }.toSet(), packageName, allowed))
    }

    fun allowEveryApp() = update { it.copy(allowedPackages = null) }

    val lyricsPreferences: StateFlow<LyricsPreferences> = repository.lyricsPreferences.stateIn(viewModelScope, SharingStarted.Eagerly, LyricsPreferences())
    fun setLyricsProviders(order: List<LyricsProviderId>, off: Set<LyricsProviderId>) { viewModelScope.launch { repository.setLyricsProviders(order, off) } }

    fun setTunnel(enabled: Boolean) = update { it.copy(tunnel = enabled) }
    /** The view and, for the tunnel, how its [words] come; null leaves them. */
    fun setLook(tunnel: Boolean, words: TunnelWords?) = update { it.copy(tunnel = tunnel, tunnelWords = words ?: it.tunnelWords) }
    fun setTunnelSlow() = update { it.copy(tunnelSlow = true) }
    fun setWeatherSlow() = update { it.copy(weatherSlow = true) }
    fun setTunnelBackdrop(backdrop: TunnelBackdrop) = update { it.copy(tunnelBackdrop = backdrop) }
    fun setTunnelWords(words: TunnelWords) = update { it.copy(tunnelWords = words) }
    fun setStarSync(enabled: Boolean) = update { it.copy(starSync = enabled) }
    fun setEdgeLight(look: EdgeLightLook) = update {
        it.copy(edgeLight = look.style, edgeLightColor = look.color, edgeLightStrength = look.strength, edgeLightSize = look.size)
    }
    fun setTranslate(enabled: Boolean) = update { it.copy(translate = enabled) }
    fun setFullscreenInfo(shown: Boolean) = update { it.copy(fullscreenInfo = shown) }
    fun setCoverStyle(style: CoverStyle) = update { it.copy(coverStyle = style) }
    fun setTimeLeft(shown: Boolean) = update { it.copy(timeLeft = shown) }
    /** Remembers whether the music app [name] keeps its sound from being recorded. */
    fun setSilentPlayer(name: String, silent: Boolean) = update { it.copy(silentPlayers = if (silent) it.silentPlayers + name else it.silentPlayers - name) }
    fun setSongInfo(shown: Boolean) = update { it.copy(songInfo = shown) }

    /** Whether the tour was opened again from the settings. */
    val tourAgain: StateFlow<Boolean> = tour.again.asStateFlow()

    fun completeOnboarding() {
        tour.again.value = false
        update { it.copy(onboardingDone = true) }
    }

    fun restartOnboarding() {
        tour.again.value = true
    }


    private fun update(transform: (LyriSettings) -> LyriSettings) {
        viewModelScope.launch { repository.update(transform) }
    }
}
