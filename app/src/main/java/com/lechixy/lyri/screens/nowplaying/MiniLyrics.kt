package com.lechixy.lyri.screens.nowplaying

import androidx.compose.ui.unit.em
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.findLyricLine
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.sung.SungLayout
import com.lechixy.lyri.screens.nowplaying.sung.SungModel
import com.lechixy.lyri.screens.nowplaying.sung.SungType

/** The share of the window's height that the next line takes, or what the line being sung means. */
private const val NEXT_SHARE = 0.26f

/** The line being sung, as large as the window allows, and what it means or else the one after it. For lyrics without timing, the song's name. */
@Composable
internal fun MiniLyrics(state: NowPlayingUiState.Playing, particles: Boolean, nextLine: Boolean, accent: Color, modifier: Modifier = Modifier) {
    val frameTime = rememberFrameClock()
    val song by rememberUpdatedState(state)
    val position = remember { { song.nowPlaying.positionAt(frameTime()) - song.offsetMs } }
    val motion = rememberMotionAllowed(particles = true)
    val timed = state.lyrics as? LyricsUiState.Timed
    BoxWithConstraints(modifier) {
        val height = maxHeight
        if (timed == null || timed.rows.isEmpty()) {
            SongName(state, Modifier.align(Alignment.CenterStart), height.value)
            return@BoxWithConstraints
        }
        val rows = timed.rows
        val index by remember(rows) { derivedStateOf { findLyricLine(rows.map { it.startMs }, position()).coerceAtLeast(0) } }
        val active by remember(rows) { derivedStateOf { activeRowIndex(rows, position()) } }
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val translated = timed.translated
        val room = with(density) { (height * if (nextLine || translated.isNotEmpty()) 1 - NEXT_SHARE else 1f).toPx() }
        AnimatedContent(
            // Keyed by the song too, or the same line number of two songs would be one line.
            rows to index, Modifier.fillMaxSize(), contentKey = { (rows, index) -> System.identityHashCode(rows) to index }, label = "line",
            transitionSpec = {
                val move = tween<androidx.compose.ui.unit.IntOffset>(if (motion) 420 else 0, easing = FastOutSlowInEasing)
                ((fadeIn(tween(260, delayMillis = 60)) + slideInVertically(move) { it / 4 }) togetherWith (fadeOut(tween(180)) + slideOutVertically(move) { -it / 5 })).using(null)
            },
        ) { (shownRows, shown) ->
            val row = shownRows[shown]
            val next = shownRows.getOrNull(shown + 1)
            Column(Modifier.fillMaxSize(), Arrangement.Center) {
                when (row) {
                    is LyricRow.Line -> {
                        val type = remember(row, width, room) { fittingType(row, width, room) }
                        LoneLyricLine(row, shownRows === rows && active == shown, next?.startMs, position, timed.themes, type, accent, motion, particles, Modifier.fillMaxWidth())
                    }
                    is LyricRow.Gap -> GapDots(row, shownRows === rows && active == shown, position, accent, motion, Modifier.fillMaxWidth())
                }
                val coming = (next as? LyricRow.Line ?: shownRows.getOrNull(shown + 2) as? LyricRow.Line)?.line?.text
                val meaning = (row as? LyricRow.Line)?.meaning(translated)
                if (meaning != null) Text(
                    meaning, Modifier.fillMaxWidth().padding(top = height * 0.03f), style = lyricTextStyle(with(density) { (height * 0.1f).toSp() }, 600).copy(letterSpacing = 0.em, lineHeight = 1.15.em),
                    color = LocalContentColor.current.copy(alpha = 0.72f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                ) else if (nextLine && coming != null) Text(
                    coming, Modifier.fillMaxWidth().padding(top = height * 0.05f), style = lyricTextStyle(with(density) { (height * 0.13f).toSp() }, 600),
                    color = LocalContentColor.current.copy(alpha = 0.58f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SongName(state: NowPlayingUiState.Playing, modifier: Modifier, height: Float) {
    val density = LocalDensity.current
    Column(modifier) {
        Text(state.nowPlaying.title, style = lyricTextStyle(with(density) { (height * 0.22f).dp.toSp() }), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            state.nowPlaying.artist.orEmpty(), style = lyricTextStyle(with(density) { (height * 0.13f).dp.toSp() }, 600),
            color = LocalContentColor.current.copy(alpha = 0.68f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The largest type in which both voices of [row] fit in [width] by [height] pixels; no line of text takes over 36% of the height. */
internal fun fittingType(row: LyricRow.Line, width: Float, height: Float): SungType {
    fun heightOf(type: SungType): Float {
        val lead = row.lead?.let { SungLayout(SungModel(it.line), type, width).height } ?: 0f
        val backing = row.backing?.let { SungLayout(SungModel(it.line), type.backing(), width).height + type.backing().sizePx * 0.2f } ?: 0f
        return lead + backing
    }
    var type = SungType(maxOf(1f, height * 0.36f), 720, -0.025f, 1.25f)
    fun breaksWords(type: SungType) = SungLayout.paint(type).let { paint -> row.line.text.split(' ').any { paint.measureText(it) > width } }
    val smallest = height * 0.1f
    while (type.sizePx > smallest && (heightOf(type) > height || breaksWords(type))) type = type.copy(sizePx = type.sizePx * 0.92f)
    return type
}
