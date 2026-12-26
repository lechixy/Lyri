package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.settings.LyriSettings

/** Where Now Playing's parts stand in a recording of [width] by [height]: [beside] each other, or the words between the song and its progress. */
internal class PageRoom(val beside: Boolean, controls: Boolean, val width: Dp, val height: Dp) {
    private val text = SongTextHeight - if (controls) 0.dp else ControlsHeight + 8.dp

    /** In a low picture the song is drawn smaller as a whole, so that everything in it keeps its distance. */
    val scale = if (beside) (height / (text + 220.dp)).coerceIn(0.66f, 1f) else 1f

    /** The cover and the song's width before they are [scale]d. */
    val cover: Dp = if (beside) minOf(width * 0.36f / scale, height / scale - text, 440.dp).coerceAtLeast(56.dp) else 68.dp
    val song: Dp = if (beside) maxOf(cover, ControlsWidth) else width
    private val foot = ProgressHeight + if (controls) ControlsHeight else 0.dp
    val words: DpRect = if (beside) DpRect(song * scale + SongGap, 0.dp, width, height) else DpRect(0.dp, cover + WordsGap, width, height - foot)

    private companion object {
        /** The bar and the times under it. */
        val ProgressHeight = 46.dp
        val SongGap = 48.dp
        val WordsGap = 12.dp
    }
}

internal fun DpRect.translate(x: Dp, y: Dp) = DpRect(left + x, top + y, right + x, bottom + y)

/** Now Playing as a picture: nothing on it can be touched. The [words] get the width they may take. */
@Composable
internal fun PagePicture(
    room: PageRoom, nowPlaying: NowPlaying, settings: LyriSettings, offsetMs: Long, controls: Boolean, frameTime: () -> Long, accent: Color,
    cover: @Composable (radius: Dp, modifier: Modifier) -> Unit, words: @Composable (Dp) -> Unit,
) = Box(Modifier.fillMaxSize()) {
    val progress = @Composable {
        Box(Modifier.semantics { hideFromAccessibility() }) { Progress(nowPlaying, { nowPlaying.positionAt(frameTime()) }, frameTime, accent, timeLeft = settings.timeLeft, rolling = settings.rollingDigits) }
    }
    val buttons = @Composable { SongControls(nowPlaying, true, offsetMs, LyricsActions(), accent, Modifier.widthIn(max = 420.dp).semantics { hideFromAccessibility() }, tools = false) }
    val place = room.words
    Box(Modifier.offset(place.left, place.top).size(place.right - place.left, place.bottom - place.top), Alignment.CenterStart) { words(place.right - place.left) }
    if (room.beside) {
        val density = LocalDensity.current
        Box(Modifier.align(Alignment.CenterStart)) {
            CompositionLocalProvider(LocalDensity provides Density(density.density * room.scale, density.fontScale)) {
                SongStack(Modifier.width(room.song), nowPlaying, { cover(18.dp, Modifier.size(room.cover)) }, progress, buttons.takeIf { controls })
            }
        }
    } else {
        SongRow(Modifier.fillMaxWidth(), nowPlaying) { cover(12.dp, it) }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            progress()
            if (controls) buttons()
        }
    }
}
