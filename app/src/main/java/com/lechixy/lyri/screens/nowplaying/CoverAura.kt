package com.lechixy.lyri.screens.nowplaying

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.withTransform
import com.lechixy.lyri.data.lyrics.LyricRow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * The light behind the cover. Lights in the album's colours travel around its edge, two swells run through them, and all
 * of them swell with each word that is sung. While the music is paused they all but stop and dim.
 */

private const val LIGHTS = 18
/** How long the lights take to go around the cover once. */
private const val ROUND_MS = 26_000.0
/** How long the two swells take. */
private const val SWELL_MS = 7_000.0
private const val PAUSED_PACE = 0.12

/** When each word starts; a line without timed words counts as one. */
internal fun wordStarts(rows: List<LyricRow>): LongArray =
    rows.filterIsInstance<LyricRow.Line>().flatMap { row -> row.line.words?.takeIf { it.isNotEmpty() }?.map { it.startMs } ?: listOf(row.startMs) }
        .distinct().sorted().toLongArray()

/** How much the word sung at [positionMs] lights the cover, 0 to 1: up at once as it starts, then slowly down. */
internal fun wordPulse(starts: LongArray, positionMs: Long): Float {
    fun light(index: Int): Double {
        val since = (positionMs - (starts.getOrNull(index) ?: return 0.0)).toDouble()
        return min(1.0, since / 90) * exp(-since / 380)
    }
    val found = starts.binarySearch(positionMs)
    val last = if (found >= 0) found else -found - 2
    // The one before fades on until the next is brighter.
    return max(light(last), light(last - 1)).toFloat()
}

/** The point at [turn] (0 to 1) of the way around a square with round corners that reaches from -1 to 1; a circle with [round] 1. */
internal fun auraPoint(turn: Float, round: Float = 0f): Offset {
    val angle = 2 * PI * turn
    val x = cos(angle)
    val y = sin(angle)
    val reach = (x.pow(8) + y.pow(8)).pow(-0.125).let { it + (1 - it) * round }
    return Offset((x * reach).toFloat(), (y * reach).toFloat())
}

/** The time of a light: it runs with the music and all but stops while that is paused. */
internal class AuraClock {
    private var last = 0L
    /** 1 while the music plays. */
    var pace = 1.0; private set
    var flow = 0.0; private set

    fun advance(nowMs: Long, playing: Boolean) {
        val passed = if (last == 0L) 0.0 else (nowMs - last).coerceIn(0, 64).toDouble()
        last = nowMs
        pace += ((if (playing) 1.0 else PAUSED_PACE) - pace) * (1 - exp(-passed / 500))
        flow += passed * pace
    }
}

/** A light that ends in nothing: a blurred shadow stops at the edge of its bitmap, which shows on a plain backdrop. */
private fun light(color: Color) = Brush.radialGradient(
    *Array(9) { step -> (step / 8f).let { it to color.copy(alpha = (1 - it * it).pow(2)) } },
    center = Offset.Zero, radius = 1f,
)

/**
 * Lights in the colours of the [album] around what this modifies. [timeProvider] is a running clock and [pulse] the light
 * of the word being sung; both are read on every frame. Without [motion] the lights stand still. [round] is 1 around a record.
 */
@Composable
internal fun Modifier.coverAura(album: AlbumColors, playing: Boolean, motion: Boolean, timeProvider: () -> Long, pulse: () -> Float, round: () -> Float = { 0f }): Modifier {
    val clock = remember { AuraClock() }
    val lights = remember(album) { listOf(light(album.primary), light(album.secondary), light(album.tertiary)) }
    val sung by rememberUpdatedState(pulse)
    // Light adds up: a dark colour of the album must not dim the ones beside it. On a light page only paint shows.
    val blend = if (LocalContentColor.current.luminance() > 0.5f) BlendMode.Screen else BlendMode.SrcOver
    return drawBehind {
        if (motion) clock.advance(timeProvider(), playing)
        val word = if (motion) sung() * clock.pace.toFloat() else 0f
        val strength = 0.62f + 0.38f * clock.pace.toFloat()
        val side = size.minDimension
        for (index in 0 until LIGHTS) {
            val own = index / LIGHTS.toFloat()
            val point = auraPoint(own + (clock.flow / ROUND_MS % 1).toFloat(), round())
            val swell = sin(2 * PI * (2 * own - clock.flow / SWELL_MS)).toFloat()
            val reach = side * (0.24f + 0.035f * swell + 0.05f * word)
            withTransform({
                translate(center.x + point.x * size.width * 0.43f, center.y + point.y * size.height * 0.43f)
                scale(reach, reach, Offset.Zero)
            }) { drawCircle(lights[index % lights.size], 1f, Offset.Zero, ((0.3f + 0.09f * swell + 0.24f * word) * strength).coerceIn(0f, 1f), blendMode = blend) }
        }
    }
}
