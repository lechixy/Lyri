package com.lechixy.lyri

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lechixy.lyri.data.playback.PlaybackSource
import com.lechixy.lyri.data.playback.PlaybackSourceState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the whole app needs to know about playback, whichever page is open. */
@HiltViewModel
class PlaybackViewModel @Inject constructor(source: PlaybackSource) : ViewModel() {
    /** Whether a song is playing now; false while it is paused. */
    val playing: StateFlow<Boolean> = source.state
        .map { it is PlaybackSourceState.Active && it.nowPlaying.speed > 0f }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}
