package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.screens.nowplaying.weather.GlassRain
import com.lechixy.lyri.screens.nowplaying.weather.SnowFall
import com.lechixy.lyri.screens.nowplaying.weather.WeatherProbe
import com.lechixy.lyri.screens.nowplaying.weather.realWeatherSupported
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The song's mood: when its words keep coming back to rain, fire or snow, that falls or rises behind them.
 */

/** What a song's words can bring to the page: rain on the glass, sparks, or snow. */
internal enum class Mood(val themes: Set<String>) {
    Rain(setOf("rain", "drizzle", "thunder", "flood", "droplet")),
    Sparks(setOf("fire", "spark", "heat", "hell", "explosion")),
    Snow(setOf("snow", "fallingSnow", "winter", "cold")),
}

/** A mood takes at least this many lines, and this share of them all. */
private const val MOOD_LINES = 3
private const val MOOD_SHARE = 0.08f

/** The mood that prevails in [rows]; null when none does, or two are as strong. */
internal fun songMood(rows: List<LyricRow>): Mood? {
    val lines = rows.filterIsInstance<LyricRow.Line>()
    val counts = Mood.entries.map { mood -> mood to lines.count { line -> line.cues.any { it.automatic && it.theme in mood.themes } } }.sortedByDescending { it.second }
    val (mood, count) = counts.first()
    return mood.takeIf { count >= MOOD_LINES && count >= lines.size * MOOD_SHARE && count > counts[1].second }
}

/** A number from 0 to 1 that is always the same for [seed]. */
internal fun scattered(seed: Int): Float {
    val value = sin(seed * 12.9898) * 43758.5453
    return (value - floor(value)).toFloat()
}

/** How long the weather takes to come and go. */
private const val MOOD_FADE_MS = 1_800

/** How strongly [mood] shows, gliding as it comes and goes. */
@Composable
internal fun moodStrength(mood: Mood?): State<Float> = animateFloatAsState(if (mood == null) 0f else 1f, tween(MOOD_FADE_MS), label = "mood")

/**
 * The weather of [mood]. While the music is paused it all but stands still. [time] is a running clock, read on every frame, as
 * is [falling]: how much of the rain and snow falls, from 0 to 1. What lies on the glass stays without it.
 */
@Composable
internal fun MoodLayer(
    mood: Mood?, strength: () -> Float, playing: Boolean, time: () -> Long, modifier: Modifier = Modifier,
    weather: WeatherState = WeatherState(), album: AlbumColors? = null, falling: () -> Float = { 1f },
) {
    // What fades out is the last one.
    var last by remember { mutableStateOf(mood) }
    SideEffect { if (mood != null) last = mood }
    val shown = mood ?: last ?: return
    val clock = remember { AuraClock() }
    if (weather.realistic && realWeatherSupported && shown != Mood.Sparks) {
        val runs by rememberUpdatedState(playing)
        val now by rememberUpdatedState(time)
        // Several layers may ask in a frame; only the first moves it on.
        val seconds = remember { { clock.advance(now(), runs); clock.flow / 1_000 } }
        val fading = modifier.graphicsLayer { alpha = strength() }
        if (shown == Mood.Rain) GlassRain(album, seconds, fading, weather.amount, weather.lightning, falling) else SnowFall(album, seconds, fading, weather.amount, weather.frost, falling)
        if (mood != null) weather.onSlow?.let { WeatherProbe(it) }
        return
    }
    Canvas(modifier.graphicsLayer { alpha = strength() * if (shown == Mood.Sparks) 1f else falling() }) {
        if (strength() <= 0f || shown != Mood.Sparks && falling() <= 0f) return@Canvas
        clock.advance(time(), playing)
        // Fewer on a small window.
        val share = (size.width * size.height / (density * density) / 800_000).coerceIn(0.35f, 1f)
        when (shown) {
            Mood.Rain -> drawRain(clock.flow, share)
            Mood.Sparks -> drawSparks(clock.flow, share)
            Mood.Snow -> drawSnow(clock.flow, share)
        }
    }
}

/** Where in its way particle [index] is at [flow], and how many ways it has been: each goes around in [periodMs], from a place of its own. */
internal fun wayOf(index: Int, flow: Double, periodMs: Double): Pair<Float, Int> {
    val way = flow / periodMs + scattered(index * 7 + 1)
    return (way - floor(way)).toFloat() to floor(way).toInt()
}

private val RainColor = Color(0xFFC9DDF5)

private fun DrawScope.drawRain(flow: Double, share: Float) {
    repeat((90 * share).roundToInt()) { index ->
        val near = scattered(index * 7 + 2)
        val (way, round) = wayOf(index, flow, 1_500.0 - 750 * near)
        val length = (14 + 26 * near) * density
        val y = way * (size.height + 2 * length) - length
        val x = scattered(index * 7 + 3 + round * 131) * size.width * 1.1f - y * 0.06f
        drawLine(RainColor.copy(alpha = 0.07f + 0.15f * near), Offset(x, y), Offset(x - length * 0.06f, y + length), (0.8f + 0.8f * near) * density, StrokeCap.Round)
    }
    // Drops on the glass: each grows, rests, and then runs down.
    repeat((44 * share).roundToInt()) { index ->
        val (way, round) = wayOf(index + 500, flow, 9_000.0 + 9_000 * scattered(index * 7 + 4))
        val seed = (index + 500) * 7 + round * 977
        val radius = (2.2f + 4.6f * scattered(seed + 5)) * density * (way / 0.05f).coerceAtMost(1f)
        val run = ((way - 0.7f) / 0.3f).coerceAtLeast(0f)
        val from = Offset(scattered(seed + 3) * size.width, scattered(seed + 4) * size.height * 0.85f)
        val at = from + Offset(0f, run * run * size.height * 0.5f)
        val left = 1 - run
        if (run > 0) drawLine(
            Brush.verticalGradient(listOf(Color.Transparent, RainColor.copy(alpha = 0.16f * left)), from.y, at.y.coerceAtLeast(from.y + 1)), from, at, radius * 0.9f, StrokeCap.Round,
        )
        drawCircle(RainColor.copy(alpha = 0.13f * left), radius, at)
        drawCircle(RainColor.copy(alpha = 0.26f * left), radius, at, style = Stroke(0.7f * density))
        drawCircle(Color.White.copy(alpha = 0.6f * left), radius * 0.22f, at - Offset(radius * 0.35f, radius * 0.4f))
    }
}

private val SparkYoung = Color(0xFFFFE0A3)
private val SparkOld = Color(0xFFFF5A1F)

private fun DrawScope.drawSparks(flow: Double, share: Float) {
    val flicker = 0.85f + 0.15f * sin(flow / 310).toFloat() * sin(flow / 127).toFloat()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, SparkOld.copy(alpha = 0.22f * flicker)), size.height * 0.55f, size.height))
    repeat((80 * share).roundToInt()) { index ->
        val near = scattered(index * 7 + 2)
        val (way, round) = wayOf(index, flow, 7_500.0 - 3_500 * near)
        val seed = index * 7 + round * 977
        val sway = sin(flow / (700 + 600 * near) + index).toFloat() * (6 + 14 * way) * density
        val at = Offset(scattered(seed + 3) * size.width + sway, size.height * (1.02f - way * (0.45f + 0.6f * scattered(seed + 4))))
        val glow = (1 - way) * (0.7f + 0.3f * sin(flow / 60 + index * 1.7).toFloat())
        val radius = (0.9f + 1.5f * near) * density * (1 - 0.5f * way)
        val color = lerp(SparkYoung, SparkOld, way)
        drawCircle(color.copy(alpha = 0.16f * glow), radius * 3.4f, at)
        drawCircle(color.copy(alpha = 0.9f * glow), radius, at)
    }
}

private fun DrawScope.drawSnow(flow: Double, share: Float) {
    repeat((130 * share).roundToInt()) { index ->
        val near = scattered(index * 7 + 2)
        val (way, round) = wayOf(index, flow, 21_000.0 - 12_000 * near)
        val radius = (0.9f + 2.3f * near) * density
        val sway = sin(2 * PI * flow / (5_000 + 4_000 * near) + index).toFloat() * (8 + 16 * near) * density
        val at = Offset(scattered(index * 7 + 3 + round * 131) * size.width + sway, way * (size.height + 4 * radius) - 2 * radius)
        drawCircle(Color.White.copy(alpha = 0.22f + 0.45f * near), radius, at)
    }
}
