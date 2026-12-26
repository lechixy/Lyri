package com.lechixy.lyri.screens.nowplaying

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SweepGradient
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.util.lerp
import com.lechixy.lyri.data.settings.EdgeLight
import com.lechixy.lyri.data.settings.EdgeLightColor
import com.lechixy.lyri.data.settings.EdgeLightLook
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The light at the edges of Now Playing, behind the words. Like the light behind the cover it travels slowly, swells with
 * each word that is sung, and all but stops and dims while the music is paused.
 */

/** How long the colours take to go around the window once. */
private const val EDGE_ROUND_MS = 40_000.0
private const val EDGE_SWELL_MS = 6_000.0
/** Steps of the light around the window; a multiple of 8, so that one falls into every corner. */
private const val AROUND = 120
/** Steps of the light from the edge inwards. */
private const val INWARDS = 8

/** What [EdgeLightLayer] shows. [bare] while the song's details are hidden; [time] and [pulse] are read on every frame. */
internal class EdgeLightState(
    val look: EdgeLightLook,
    val bare: Boolean,
    val time: () -> Long,
    val pulse: () -> Float,
)

/** A phone is held closer and has less room beside the words, so its light is a little weaker and narrower. */
internal fun edgeShare(percent: Int, shortSideDp: Float): Float = percent / 100f * if (shortSideDp < 600) 0.8f else 1f

/** How far beyond the sides the light starts, so that its round outline goes through the corners. */
private val Beyond = 2f.pow(0.125f)

/** Where the light in the direction of [turn] (0 to 1) starts: in the corners of [size], and a little outside its sides. A sharp corner would show as a crease. */
internal fun edgePoint(turn: Float, size: Size): Offset {
    val round = auraPoint(turn) * Beyond
    return Offset(size.width / 2 * (1 + round.x), size.height / 2 * (1 + round.y))
}

/** How near [point] is to a corner of [size]: 1 in it, next to 0 half a short side away. */
internal fun cornerShare(point: Offset, size: Size): Float {
    val away = hypot(min(point.x, size.width - point.x).coerceAtLeast(0f), min(point.y, size.height - point.y).coerceAtLeast(0f)) / (size.minDimension * 0.28f)
    return exp(-away * away)
}

/** How deep the wave reaches at [turn] of the way around, 0 to 1. [flow] is its time in milliseconds. */
internal fun waveDepth(turn: Float, flow: Double): Float {
    val at = 2 * PI * turn
    val time = 2 * PI * flow / EDGE_SWELL_MS
    return (0.5 + 0.3 * sin(5 * at - time) + 0.2 * sin(3 * at + 0.6 * time)).toFloat()
}

/** The colours along the edge. White would not show on a light page. */
internal fun edgeColors(color: EdgeLightColor, album: AlbumColors, dark: Boolean): List<Color> =
    if (color == EdgeLightColor.White && dark) listOf(Color.White) else album.list

/** The colour at [turn] of the way around, gliding through [colors] and back to the first. */
internal fun edgeColor(colors: List<Color>, turn: Float): Color {
    val at = turn.mod(1f) * colors.size
    val index = at.toInt() % colors.size
    return lerp(colors[index], colors[(index + 1) % colors.size], at - at.toInt())
}

@Composable
internal fun EdgeLightLayer(state: EdgeLightState, album: AlbumColors, playing: Boolean, motion: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    val look = state.look
    if (look.style == EdgeLight.Off) return
    val clock = remember { AuraClock() }
    val colors = remember(look.color, album, dark) { edgeColors(look.color, album, dark) }
    val painter = remember { EdgePainter() }
    // With the details, and the light behind the cover, hidden, the edges carry the music alone.
    val bare by animateFloatAsState(if (state.bare) 1f else 0.62f, tween(if (motion) 600 else 0), label = "edge light")
    val view = LocalView.current
    // A layer of its own: only the light is recorded again on every frame, not the cover behind it.
    Canvas(modifier.graphicsLayer()) {
        if (motion) clock.advance(state.time(), playing)
        val pace = clock.pace.toFloat()
        val word = if (motion) state.pulse() * pace else 0f
        val shortSide = size.minDimension / density
        val strength = bare * (0.6f + 0.4f * pace) * edgeShare(look.strength, shortSide)
        val reach = edgeShare(look.size, shortSide)
        painter.run {
            if (look.style == EdgeLight.Stripe) drawStripe(colors, clock.flow, word, strength, reach, view.cornerRadius())
            else drawLight(look.style, colors, clock.flow, word, strength, reach, dark)
        }
    }
}

private class EdgePainter {
    private val turning = Matrix()
    private var shader: SweepGradient? = null
    private var shaderFor: Pair<List<Color>, Size>? = null
    private val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    // The light is a net from the edge inwards whose points have a colour each, so that it ends in nothing without a step.
    private val paint = Paint()
    private val rounds = List(AROUND) { auraPoint(it / AROUND.toFloat()) }
    private var edges = emptyList<Offset>()
    private var near = floatArrayOf()
    private var edgesFor = Size.Unspecified
    private val points = FloatArray(AROUND * (INWARDS + 1) * 2)
    private val tints = IntArray(AROUND * (INWARDS + 1))
    private val corners = ShortArray(AROUND * INWARDS * 6).also { corners ->
        var next = 0
        for (step in 0 until AROUND) for (ring in 0 until INWARDS) {
            val here = step * (INWARDS + 1) + ring
            val beside = (step + 1) % AROUND * (INWARDS + 1) + ring
            for (corner in intArrayOf(here, here + 1, beside, beside, here + 1, beside + 1)) corners[next++] = corner.toShort()
        }
    }

    fun DrawScope.drawLight(style: EdgeLight, colors: List<Color>, flow: Double, word: Float, strength: Float, reach: Float, dark: Boolean) {
        if (edgesFor != size) {
            edges = List(AROUND) { edgePoint(it / AROUND.toFloat(), size) }
            near = FloatArray(AROUND) { cornerShare(edges[it], size) }
            edgesFor = size
        }
        val wave = style == EdgeLight.Wave
        val deepest = size.minDimension * (if (wave) 0.2f else 0.3f) * reach * (1 + 0.22f * word)
        for (step in 0 until AROUND) {
            val turn = step / AROUND.toFloat()
            val edge = edges[step]
            val corner = near[step]
            val swell = waveDepth(turn, flow)
            val depth = deepest * if (wave) 0.15f + 0.85f * swell else 0.6f + 0.15f * swell + 0.25f * corner
            val alpha = strength * if (wave) 0.5f + 0.3f * word else 0.24f + 0.1f * swell + 0.24f * corner + 0.24f * word
            val round = rounds[step]
            val innerX = center.x + round.x * (center.x - depth)
            val innerY = center.y + round.y * (center.y - depth)
            val color = edgeColor(colors, turn - (flow / EDGE_ROUND_MS % 1).toFloat()).toArgb() and 0xFFFFFF
            for (ring in 0..INWARDS) {
                val index = step * (INWARDS + 1) + ring
                val inwards = ring / INWARDS.toFloat()
                points[index * 2] = lerp(edge.x, innerX, inwards)
                points[index * 2 + 1] = lerp(edge.y, innerY, inwards)
                val left = 1 - inwards * inwards
                // The wave keeps its light longer, so that its crest can be seen.
                tints[index] = ((alpha * if (wave) left else left * left).coerceIn(0f, 1f) * 255).roundToInt() shl 24 or color
            }
        }
        // Light adds up on a dark page; on a light one only paint shows.
        paint.blendMode = if (dark) BlendMode.SCREEN else BlendMode.SRC_OVER
        drawIntoCanvas {
            it.nativeCanvas.drawVertices(Canvas.VertexMode.TRIANGLES, points.size, points, 0, null, 0, tints, 0, corners, 0, corners.size, paint)
        }
    }

    fun DrawScope.drawStripe(colors: List<Color>, flow: Double, word: Float, strength: Float, reach: Float, corner: Float) {
        if (shaderFor != colors to size) {
            // The first colour comes again at the end, so that the circle closes.
            shader = SweepGradient(center.x, center.y, (colors + colors.first()).map { it.toArgb() }.toIntArray(), null)
            shaderFor = colors to size
        }
        turning.setRotate((flow / EDGE_ROUND_MS % 1 * 360).toFloat(), center.x, center.y)
        shader?.setLocalMatrix(turning)
        stripe.shader = shader
        stripe.alpha = ((0.62f + 0.38f * word) * strength * 255).toInt().coerceIn(0, 255)
        val width = ((3f + 2.5f * word) * reach).coerceAtLeast(1f) * density
        stripe.strokeWidth = width
        val radius = (corner - width / 2).coerceAtLeast(0f)
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(width / 2, width / 2, size.width - width / 2, size.height - width / 2, radius, radius, stripe) }
    }
}

/** How round the corners of the screen are, in pixels; 0 where the system does not say. */
private fun View.cornerRadius(): Float {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0f
    val insets = rootWindowInsets ?: return 0f
    return listOf(RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT)
        .maxOf { insets.getRoundedCorner(it)?.radius ?: 0 }.toFloat()
}
