package com.lechixy.lyri.components

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.lechixy.lyri.screens.nowplaying.AlbumColors

/** What the open page shows outside its own area: behind the navigation and in the top bar. */
@Stable
class LyriChrome {
    /** Drawn over the whole window, behind the page, the navigation and the top bar. */
    var backdrop by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** Drawn over everything else in the window, with the system's bars hidden. */
    var over by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** Buttons in the top bar. */
    var actions by mutableStateOf<(@Composable RowScope.() -> Unit)?>(null)
    /** Leaves a page inside a tab, such as a settings category on a phone; null on the tab's own page. */
    var onBack by mutableStateOf<(() -> Unit)?>(null)
    /** The playing song's colours, which the app's name takes on; null for the theme's own. */
    var brand by mutableStateOf<AlbumColors?>(null)
    /** Whether [backdrop] is dark whatever the theme, so what lies on it must be light. */
    var dark by mutableStateOf(false)
    /** Hides the navigation and the system's bars; a touch brings the top bar back for a while. */
    var fullscreen by mutableStateOf(false)
    /** Whether something hangs on the top bar, which then stays also in full screen. */
    var holdsBar by mutableStateOf(false)
    /** Whether the top bar lies over the page in full screen right now. */
    var barOver by mutableStateOf(false)
}

/** Null where a page is shown on its own, as in a test; the page then draws its backdrop itself. */
val LocalLyriChrome = staticCompositionLocalOf<LyriChrome?> { null }
