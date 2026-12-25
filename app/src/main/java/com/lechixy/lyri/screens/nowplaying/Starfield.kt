package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/*
 * Port of lechixynext `src/components/Starfield.tsx`: three layers of small square stars that rise slowly behind the lyrics,
 * tinted by the album and sped up by the words.
 */

private class StarLayer(val count: Int, val size: Float, val speed: Float, val color: Color, val opacity: Float)

private val starLayers = listOf(
    StarLayer(190, 1f, 7f, Color(174, 191, 221), 0.48f),
    StarLayer(64, 1.6f, 14f, Color(209, 223, 255), 0.64f),
    StarLayer(23, 2.4f, 23f, Color(244, 247, 255), 0.84f),
)

/** How fast the stars fly while the music is paused: they hardly move, but never stand still. */
internal const val PAUSED_STARS = 0.07

/** The stars' positions as fractions of the sky, and how far and how fast they have flown. */
class StarMotion(seed: Int = Random.nextInt()) {
    private val random = Random(seed)
    internal val stars = starLayers.map { layer -> List(layer.count) { random.nextFloat() to random.nextFloat() } }
    internal val tints = starLayers.map { it.color }.toMutableList()
    var elapsed = 0.0; private set
    var speed = 1.0; private set

    /** Moves the stars on by [seconds], easing toward [targetSpeed] and the album's colours. */
    fun step(seconds: Double, targetSpeed: Double, album: AlbumColors?) {
        val delta = min(seconds, 0.05)
        // A pause lets them glide out instead of braking.
        speed += (targetSpeed - speed) * (1 - exp(-delta * if (targetSpeed <= PAUSED_STARS) 3.0 else 8.0))
        elapsed += delta * speed
        tint(album, (1 - exp(-delta * 3.2)).toFloat())
    }

    fun tint(album: AlbumColors?, amount: Float) = starLayers.forEachIndexed { index, layer ->
        val target = album?.list?.get(index)?.let { mixSrgb(it, Color.White, 0.31f) } ?: layer.color
        tints[index] = mixSrgb(tints[index], target, amount)
    }

    internal fun offset(layer: Int): Double = elapsed * starLayers[layer].speed
}

/** The star sky. [speed] is read on every frame. */
@Composable
fun Starfield(album: AlbumColors?, animated: Boolean, speed: () -> Double, modifier: Modifier = Modifier) {
    val motion = remember { StarMotion() }
    var frame by remember { mutableIntStateOf(0) }
    val latestAlbum by rememberUpdatedState(album)
    val latestSpeed by rememberUpdatedState(speed)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(animated, lifecycle, if (animated) null else album) {
        if (!animated) {
            motion.tint(album, 1f)
            frame++
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previous = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                motion.step((now - previous) / 1e9, latestSpeed(), latestAlbum)
                previous = now
                frame++
            }
        }
    }
    val density = LocalDensity.current.density
    Canvas(modifier) {
        frame // drawn again on every step
        val width = size.width / density
        val height = size.height / density
        if (width <= 0 || height <= 0) return@Canvas
        val share = (width * height / 800_000).coerceIn(0.3f, 1f)
        starLayers.forEachIndexed { index, layer ->
            val offset = motion.offset(index) % height
            val half = layer.size / 2
            val points = motion.stars[index].take((layer.count * share).roundToInt()).map { (x, y) ->
                Offset((x * width + half) * density, (((y * height - offset + height) % height).toFloat() + half) * density)
            }
            drawPoints(points, PointMode.Points, motion.tints[index].copy(alpha = layer.opacity), layer.size * density, StrokeCap.Square)
        }
    }
}
