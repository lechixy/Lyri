package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private const val STRINGS = 5
/** How often the strings play by themselves. */
private const val PLUCK_EVERY_MS = 1_150L
private const val RING_MS = 620f
private const val NOTE_MS = 3_400L
/** Plucks older than this have rung out and their notes are gone. */
private const val PLUCK_LASTS_MS = NOTE_MS
private const val MOST_PLUCKS = 14

/** String [string] pulled at [at] (0 to 1 along it) at a time of the page's clock. */
internal class Pluck(val atMs: Long, val string: Int, val at: Float)

/** The strings that lie between a finger's last place and its next, both from 0 to 1 down the instrument. */
internal fun crossedStrings(from: Float, to: Float): List<Int> =
    (0 until STRINGS).filter { (it + 0.5f) / STRINGS in minOf(from, to)..maxOf(from, to) && from != to }

/** What the strings play by themselves around [nowMs]; always the same at the same time. */
internal fun ownPlucks(nowMs: Long): List<Pluck> {
    val last = nowMs / PLUCK_EVERY_MS
    return (last - PLUCK_LASTS_MS / PLUCK_EVERY_MS..last).map { Pluck(it * PLUCK_EVERY_MS, (it * 3 % STRINGS).toInt(), 0.2f + (it * 37 % 61) / 100f) }
}

/**
 * In place of lyrics for a song without words: the strings of an instrument in the album's colours, which play along and
 * let notes go. A finger can play them too. Under them is a kind word, one of a few by the song's [title].
 */
@Composable
internal fun InstrumentalStage(title: String, album: AlbumColors, accent: Color, playing: Boolean, motion: Boolean, frameTime: () -> Long, modifier: Modifier = Modifier) {
    val messages = stringArrayResource(R.array.instrumental_titles)
    val notes = stringArrayResource(R.array.instrumental_notes)
    val pick = title.hashCode().mod(minOf(messages.size, notes.size))
    val content = LocalContentColor.current
    val time by rememberUpdatedState(frameTime)
    // While the song is paused the strings come to rest.
    val energy = animateFloatAsState(if (playing && motion) 1f else 0f, tween(900), label = "energy")
    val touched = remember { mutableStateListOf<Pluck>() }
    val note = painterResource(R.drawable.ic_music_note)
    Column(modifier.fillMaxWidth().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Canvas(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().height(190.dp).pointerInput(motion) {
                if (!motion) return@pointerInput
                awaitPointerEventScope {
                    // Only watches: the page's own gestures still work on it.
                    while (true) for (change in awaitPointerEvent(PointerEventPass.Initial).changes) {
                        if (!change.pressed) continue
                        val from = if (change.previousPressed) change.previousPosition.y else change.position.y - size.height * 0.5f / STRINGS
                        val top = size.height * NOTE_ROOM
                        fun down(y: Float) = (y - top) / (size.height - top)
                        for (string in crossedStrings(down(from), down(change.position.y))) {
                            if (touched.size >= MOST_PLUCKS) touched.removeAt(0)
                            touched += Pluck(time(), string, (change.position.x / size.width).coerceIn(0.06f, 0.94f))
                        }
                    }
                }
            },
        ) {
            val now = if (motion) time() else 0L
            val power = energy.value
            val top = size.height * NOTE_ROOM
            val pitch = (size.height - top) / STRINGS
            val own = if (power > 0f) ownPlucks(now) else emptyList()
            val colors = album.list
            for (string in 0 until STRINGS) {
                val y = top + (string + 0.5f) * pitch
                val color = colors[string % colors.size]
                val path = Path()
                for (step in 0..STEPS) {
                    val along = step / STEPS.toFloat()
                    // A slow swell runs through all the strings, and on top of it what was plucked rings out.
                    var off = 0.16f * power * sin(PI.toFloat() * along) * sin(2 * PI.toFloat() * (along * 1.4f - now % 4_200L / 4_200f + string * 0.13f))
                    fun ring(pluck: Pluck, much: Float) {
                        val since = (now - pluck.atMs).toFloat()
                        if (pluck.string != string || since < 0 || since > RING_MS * 5) return
                        val bend = sin(PI.toFloat() / 2 * if (along < pluck.at) along / pluck.at else (1 - along) / (1 - pluck.at))
                        off += much * bend * exp(-since / RING_MS) * cos(since / (13f + 2.4f * string))
                    }
                    for (pluck in own) ring(pluck, 0.3f * power)
                    for (pluck in touched) ring(pluck, 0.5f)
                    val at = Offset(along * size.width, y + off * pitch)
                    if (step == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
                }
                val line = Brush.horizontalGradient(0f to color.copy(alpha = 0f), 0.16f to color, 0.84f to color, 1f to color.copy(alpha = 0f))
                val thick = (3.4f - 0.45f * string).dp.toPx()
                drawPath(path, line, 0.16f, Stroke(thick * 4, cap = StrokeCap.Round))
                drawPath(path, line, 0.92f, Stroke(thick, cap = StrokeCap.Round))
            }
            fun rise(pluck: Pluck, much: Float) {
                val part = (now - pluck.atMs) / NOTE_MS.toFloat()
                if (part !in 0f..1f || much <= 0f) return
                val side = (20f - 5f * part).dp.toPx()
                val from = top + (pluck.string + 0.5f) * pitch
                val x = pluck.at * size.width + sin(part * 5f + pluck.at * 9f) * 12.dp.toPx()
                val y = from + (side - from) * (1 - (1 - part) * (1 - part))
                translate(x - side / 2, y - side) {
                    rotate(sin(part * 6f + pluck.at * 7f) * 14f, Offset(side / 2, side / 2)) {
                        with(note) { draw(Size(side, side), alpha = 0.85f * much * smooth(part * 6f) * (1 - smooth((part - 0.4f) / 0.6f)), colorFilter = ColorFilter.tint(colors[pluck.string % colors.size])) }
                    }
                }
            }
            for (pluck in own) rise(pluck, power)
            for (pluck in touched) rise(pluck, 1f)
        }
        Spacer(Modifier.height(22.dp))
        Text(stringResource(R.string.lyrics_instrumental), color = accent, style = lyricTextStyle(13.sp, 640).copy(letterSpacing = 0.02.em))
        Spacer(Modifier.height(6.dp))
        Text(messages[pick], Modifier.widthIn(max = 420.dp), style = lyricTextStyle(26.sp), color = content, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(notes[pick], Modifier.widthIn(max = 380.dp), style = lyricTextStyle(16.sp, 540).copy(letterSpacing = 0.em), color = content.copy(alpha = 0.68f), textAlign = TextAlign.Center)
    }
}

/** The part of the height over the strings that is left for their notes. */
private const val NOTE_ROOM = 0.36f
/** Pieces that a string is drawn in. */
private const val STEPS = 56
