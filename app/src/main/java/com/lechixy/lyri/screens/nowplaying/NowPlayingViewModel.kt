package com.lechixy.lyri.screens.nowplaying

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lechixy.lyri.data.favorites.FavoriteId
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.timing.LyricsPublisher
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Gives the page the app's [session], the user's favourite lines and the [studio]. */
@HiltViewModel
class NowPlayingViewModel @Inject constructor(val session: NowPlayingSession, private val lines: FavoriteLines, publisher: LyricsPublisher) : ViewModel() {
    val favorites = lines.all.map { all -> all.mapTo(HashSet()) { it.id } as Set<FavoriteId> }

    internal val studio = TimingStudio(session, publisher, viewModelScope)

    fun toggleFavorite(line: FavoriteLine) {
        viewModelScope.launch { lines.toggle(line) }
    }

    override fun onCleared() = session.closeSearch()
}
