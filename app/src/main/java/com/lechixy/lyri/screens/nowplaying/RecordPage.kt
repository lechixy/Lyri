package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.settings.LyriSettings

/** Where Now Playing's parts stand in a recording of [width] by [height]: [beside] each other, or the words between the song and its progress. */
internal class PageRoom(val beside: Boolean, controls: Boolean, val width: Dp, val height: Dp) {
    /** A low picture has smaller type and less air. */
    val low = height < 440.dp
    private val foot = ProgressHeight + if (controls) ControlsHeight else 0.dp
    private val text = (if (low) 60.dp else 108.dp) + foot

    val cover: Dp = if (beside) minOf(width * 0.36f, height - text, 440.dp).coerceAtLeast(56.dp) else 68.dp
    val song: Dp = if (beside) maxOf(cover, NarrowestSong) else width
    val words: DpRect = if (beside) DpRect(song + SongGap, 0.dp, width, height) else DpRect(0.dp, cover + WordsGap, width, height - foot - WordsGap)

    private companion object {
        /** The bar and the times under it. */
        val ProgressHeight = 46.dp
        val NarrowestSong = 210.dp
        val SongGap = 36.dp
        val WordsGap = 12.dp
    }
}

internal fun DpRect.translate(x: Dp, y: Dp) = DpRect(left + x, top + y, right + x, bottom + y)

/** Now Playing as a picture: nothing on it can be touched. The [words] get the width they may take. */
@Composable
internal fun PagePicture(
    room: PageRoom, nowPlaying: NowPlaying, settings: LyriSettings, offsetMs: Long, controls: Boolean, frameTime: () -> Long, accent: Color,
    cover: @Composable (radius: Dp, size: Dp) -> Unit, words: @Composable (Dp) -> Unit,
) = Box(Modifier.fillMaxSize()) {
    @Composable fun Foot() = Column(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Progress(nowPlaying, { nowPlaying.positionAt(frameTime()) }, frameTime, accent, timeLeft = settings.timeLeft, rolling = settings.rollingDigits)
        if (controls) SongControls(nowPlaying, true, offsetMs, LyricsActions(), accent, Modifier.widthIn(max = 420.dp), tools = false)
    }
    val place = room.words
    Box(Modifier.offset(place.left, place.top).size(place.right - place.left, place.bottom - place.top), Alignment.CenterStart) { words(place.right - place.left) }
    if (room.beside) Column(Modifier.align(Alignment.CenterStart).width(room.song)) {
        cover(if (room.low) 14.dp else 18.dp, room.cover)
        Spacer(Modifier.height(if (room.low) 12.dp else 24.dp))
        TrackInfo(nowPlaying, if (room.low) 19.sp else 27.sp, if (room.low) 1 else 2, Modifier.fillMaxWidth())
        Foot()
    } else {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            cover(12.dp, room.cover)
            TrackInfo(nowPlaying, 20.sp, 1, Modifier.weight(1f))
        }
        Box(Modifier.align(Alignment.BottomCenter)) { Foot() }
    }
}
