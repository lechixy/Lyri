package com.lechixy.lyri.screens.welcome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.screens.library.ROUND_MS
import com.lechixy.lyri.screens.library.ThemePreview
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.lyricTextStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Themes with a word each that shows them off. */
private val Samples = listOf(
    "love" to R.string.welcome_word_love, "dance" to R.string.welcome_word_dance,
    "dream" to R.string.welcome_word_dream, "fire" to R.string.welcome_word_fire,
)
internal val SampleThemes = Samples.map { it.first }

/** From 0 to 1 over and over; it rests at [still] without [motion]. */
@Composable
private fun loop(motion: Boolean, millis: Int, still: Float = 0.5f): State<Float> =
    if (!motion) remember(still) { mutableFloatStateOf(still) }
    else rememberInfiniteTransition(label = "art").animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing), RepeatMode.Restart), label = "loop")

/** Words sung with their effects, one after another. */
@Composable
internal fun HelloArt(styles: Map<String, ThemeStyle>, motion: Boolean, modifier: Modifier = Modifier) {
    val samples = remember(styles) { Samples.filter { it.first in styles } }
    if (samples.isEmpty()) return Box(modifier)
    var index by remember { mutableIntStateOf(0) }
    if (motion) LaunchedEffect(samples) {
        while (true) {
            delay(ROUND_MS)
            index++
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Crossfade(samples[index % samples.size], animationSpec = tween(260), label = "sample") { (theme, word) ->
            ThemePreview(stringResource(word), theme, styles.getValue(theme), particles = true, Modifier.fillMaxWidth(), height = 260.dp, background = Color.Transparent, centered = true, largest = 72.sp)
        }
    }
}

@Composable
private fun Disc(icon: Int, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(tint.copy(alpha = 0.16f), CircleShape).border(1.5.dp, tint.copy(alpha = 0.5f), CircleShape), Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size * 0.46f), tint)
    }
}

/** The song on its way from the music app to Lyri; the way closes with a tick once Lyri may see it. */
@Composable
internal fun AccessArt(granted: Boolean, tint: AlbumColors, motion: Boolean, modifier: Modifier = Modifier) {
    val flow by loop(motion, 1600)
    val joined by animateFloatAsState(if (granted) 1f else 0f, tween(if (motion) 700 else 0), label = "joined")
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Disc(R.drawable.ic_music_note, tint.secondary, 92.dp)
            Canvas(Modifier.size(104.dp, 40.dp)) {
                val middle = size.height / 2
                repeat(5) { dot ->
                    val at = (dot + flow) / 5f
                    // The dots appear at one end and are gone at the other.
                    drawCircle(tint.primary, 3.5.dp.toPx(), Offset(size.width * at, middle), alpha = sin(at * PI).toFloat() * (1 - joined))
                }
                if (joined > 0f) drawLine(
                    Brush.horizontalGradient(listOf(tint.secondary, tint.primary)), Offset(0f, middle), Offset(size.width * joined, middle), 4.dp.toPx(), StrokeCap.Round,
                )
            }
            Box {
                Disc(R.drawable.ic_nav_lyrics, tint.primary, 92.dp)
                Pop(granted, motion, Modifier.align(Alignment.BottomEnd)) { TickBadge(tint.primary, 34.dp) }
            }
        }
    }
}

@Composable
private fun Pop(visible: Boolean, motion: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible, modifier,
        enter = if (motion) fadeIn(tween(160, 380)) + scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) else fadeIn(),
        exit = fadeOut() + scaleOut(),
    ) { content() }
}

@Composable
internal fun TickBadge(color: Color, size: Dp) {
    Box(Modifier.size(size).background(color, CircleShape), Alignment.Center) { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(size * 0.62f), Color.Black) }
}

/** The chosen view in miniature: lines that flow down the page, words that fly out of the depth, or a line that builds up in the middle. */
@Composable
internal fun LookArt(look: WelcomeLook, tint: AlbumColors, motion: Boolean, modifier: Modifier = Modifier) {
    val time by loop(motion, 6400, still = 0.32f)
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.size(280.dp, 180.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.05f)).border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(28.dp))) {
            Crossfade(look, animationSpec = tween(if (motion) 420 else 0), label = "look") { shown ->
                Canvas(Modifier.fillMaxSize()) {
                    val brush = Brush.linearGradient(tint.list)
                    if (shown == WelcomeLook.Lines) buildingLine(brush, time)
                    else if (shown == WelcomeLook.Words) repeat(6) { word ->
                        val depth = (word / 6f + time * 2) % 1f
                        val scale = 0.12f + depth * depth * 1.5f
                        val angle = word * 2.4f
                        val away = depth * depth * size.width * 0.42f
                        val center = Offset(size.width / 2 + cos(angle) * away, size.height / 2 + sin(angle) * away * 0.6f)
                        val bar = Size(76.dp.toPx() * scale, 20.dp.toPx() * scale)
                        drawRoundRect(brush, center - Offset(bar.width / 2, bar.height / 2), bar, CornerRadius(bar.height / 2), alpha = sin(depth * PI).toFloat())
                    } else {
                        val widths = floatArrayOf(0.62f, 0.8f, 0.48f, 0.7f)
                        val step = 40.dp.toPx()
                        // One line moves up while the next is sung.
                        val sung = time * 4
                        val moved = (sung % 1f).let { if (it < 0.8f) 0f else ((it - 0.8f) / 0.2f).let { t -> t * t * (3 - 2 * t) } }
                        for (row in -2..3) {
                            val line = Math.floorMod(sung.toInt() + row, widths.size)
                            val near = (1 - kotlin.math.abs(row - moved)).coerceIn(0f, 1f)
                            val top = size.height / 2 - 10.dp.toPx() + (row - moved) * step
                            val bar = Size(widths[line] * (size.width - 56.dp.toPx()), 20.dp.toPx())
                            val left = 28.dp.toPx()
                            drawRoundRect(Color.White, Offset(left, top), bar, CornerRadius(bar.height / 2), alpha = 0.12f + near * 0.08f)
                            val share = if (row == 0) (sung % 1f / 0.75f).coerceAtMost(1f) else 0f
                            if (share > 0f) drawRoundRect(brush, Offset(left, top), Size((bar.width * share).coerceAtLeast(bar.height), bar.height), CornerRadius(bar.height / 2), alpha = near)
                        }
                    }
                }
            }
        }
    }
}

/** Two rows of words, as shares of the width; those of a second line are other ones. */
private val LineWords = listOf(listOf(listOf(0.2f, 0.32f, 0.16f), listOf(0.36f, 0.22f)), listOf(listOf(0.3f, 0.26f), listOf(0.16f, 0.24f, 0.28f)))

/** A line that comes word by word, stands whole for a moment and then flies past. */
private fun DrawScope.buildingLine(brush: Brush, time: Float) {
    val at = time * 2 % 2
    val rows = LineWords[at.toInt()]
    val part = at % 1f
    val leaving = ((part - 0.82f) / 0.18f).coerceIn(0f, 1f)
    val gap = 10.dp.toPx()
    val height = 24.dp.toPx()
    val count = rows.sumOf { it.size }
    var word = 0
    scale(1 + leaving * leaving * 0.9f) {
        rows.forEachIndexed { index, row ->
            var left = (size.width - row.sumOf { it.toDouble() }.toFloat() * size.width - gap * (row.size - 1)) / 2
            val middle = size.height / 2 + (index - 0.5f) * (height + gap)
            row.forEach { share ->
                val wide = share * size.width
                val come = ((part - word * 0.6f / count) / 0.09f).coerceIn(0f, 1f)
                val grown = 0.4f + 0.6f * (1 - (1 - come) * (1 - come))
                val bar = Size(wide * grown, height * grown)
                if (come > 0f) drawRoundRect(brush, Offset(left + (wide - bar.width) / 2, middle - bar.height / 2), bar, CornerRadius(bar.height / 2), alpha = come * (1 - leaving))
                left += wide + gap
                word++
            }
        }
    }
}

/** Another app with a notification and the lyrics' card over it; what is not on is only hinted at. */
@Composable
internal fun ElsewhereArt(on: Boolean, notifies: Boolean, tint: AlbumColors, motion: Boolean, modifier: Modifier = Modifier) {
    val drift by loop(motion, 5200, still = 0f)
    val shown by animateFloatAsState(if (on) 1f else 0f, if (motion) spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow) else tween(0), label = "card")
    val shape = RoundedCornerShape(28.dp)
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.size(280.dp, 180.dp).clip(shape).background(Color.White.copy(alpha = 0.05f)).border(1.dp, Color.White.copy(alpha = 0.1f), shape), Alignment.Center) {
            Column(Modifier.padding(24.dp).fillMaxSize(), Arrangement.SpaceBetween) {
                repeat(2) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { repeat(4) { Box(Modifier.size(40.dp).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))) } }
                }
            }
        }
        val told by animateFloatAsState(if (notifies) 1f else 0f, if (motion) spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow) else tween(0), label = "notification")
        Row(
            Modifier.offset(y = (-68).dp).graphicsLayer {
                translationY = (told - 1) * 10.dp.toPx()
                alpha = (0.35f + told * 0.65f).coerceIn(0f, 1f)
            }.size(212.dp, 36.dp).background(Color(0xFF15161F), RoundedCornerShape(18.dp)).border(1.5.dp, tint.tertiary.copy(alpha = 0.6f), RoundedCornerShape(18.dp)).padding(horizontal = 12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_notifications), null, Modifier.size(16.dp), tint.tertiary)
            Box(Modifier.size(120.dp, 8.dp).background(Color.White.copy(alpha = 0.3f), CircleShape))
        }
        Row(
            Modifier.offset(y = 24.dp).graphicsLayer {
                val turn = drift * 2 * PI
                translationX = (sin(turn) * 14.dp.toPx()).toFloat()
                translationY = (cos(turn) * 7.dp.toPx()).toFloat()
                scaleX = 0.88f + shown * 0.12f
                scaleY = scaleX
                alpha = (0.45f + shown * 0.55f).coerceIn(0f, 1f)
            }.background(Color(0xFF15161F), RoundedCornerShape(20.dp)).border(1.5.dp, tint.primary.copy(alpha = 0.6f), RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_music_note), null, Modifier.size(20.dp), tint.primary)
            Text(stringResource(R.string.welcome_word_dream), style = lyricTextStyle(22.sp).copy(brush = Brush.horizontalGradient(tint.list)))
        }
    }
}

/** A tick in rings that spread, or a waiting note while something is [ready] no yet. */
@Composable
internal fun ReadyArt(ready: Boolean, tint: AlbumColors, motion: Boolean, modifier: Modifier = Modifier) {
    val wave by loop(motion, 3000)
    val color by animateColorAsState(if (ready) tint.primary else tint.secondary, label = "ready")
    var landed by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { landed = true }
    val scale by animateFloatAsState(if (landed) 1f else 0.4f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), label = "land")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.height(220.dp).widthIn(max = 220.dp).fillMaxWidth()) {
            repeat(3) { ring ->
                val at = (ring / 3f + wave) % 1f
                drawCircle(color, 56.dp.toPx() + at * 52.dp.toPx(), style = Stroke(1.5.dp.toPx()), alpha = (1 - at) * 0.5f)
            }
        }
        Box(Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }) { if (ready) TickBadge(color, 112.dp) else Disc(R.drawable.ic_music_note, color, 112.dp) }
    }
}
