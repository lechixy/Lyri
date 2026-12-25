package com.lechixy.lyri.screens.nowplaying

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Gives the page the app's [session]. */
@HiltViewModel
class NowPlayingViewModel @Inject constructor(val session: NowPlayingSession) : ViewModel() {
    override fun onCleared() = session.closeSearch()
}
