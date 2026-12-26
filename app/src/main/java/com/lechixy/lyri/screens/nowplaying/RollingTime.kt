package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.screens.nowplaying.motion.blurRadius
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which way a number last went. */
private class Way(var value: Long) {
    var up = true

    fun to(next: Long): Boolean {
        if (next != value) up = next > value
        value = next
        return up
    }
}

/** The characters of [text] with their places counted from the end, where the seconds stay as the rest grows longer. */
internal fun digitPlaces(text: String): List<Pair<Int, Char>> = text.mapIndexed { index, char -> text.length - 1 - index to char }

/** How far a digit travels, in its own height, and how much later each place to the left sets off. */
private const val TRAVEL = 0.52f
private const val STAGGER_MS = 45L

/** How a digit looks [arrived] (0 to 1) of the way into its place. */
internal class DigitPose(arrived: Float) {
    private val at = arrived.coerceIn(0f, 1f)
    /** How far it still is from its place. */
    val away = 1 - at
    val alpha = smooth(at / 0.8f)
    val scale = 1 - 0.26f * away
    val blur = away * away

    private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
}

/**
 * [text], in which only the digits that change move: with [rolls] the new one glides in from below, out of a blur, as the
 * old one dissolves at the top, or the other way round while [value] falls. It comes to rest without going past its place.
 * Its [style] should have digits of one width.
 */
@Composable
internal fun RollingTime(value: Long, text: String, style: TextStyle, color: Color, rolls: Boolean, modifier: Modifier = Modifier) {
    val way = remember { Way(value) }
    val from = if (way.to(value)) 1 else -1
    Row(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) {
        for ((place, char) in digitPlaces(text)) key(place) { Digit(char, from, place * STAGGER_MS, rolls, style, color) }
    }
}

@Composable
private fun Digit(char: Char, from: Int, waitMs: Long, rolls: Boolean, style: TextStyle, color: Color) {
    var shown by remember { mutableStateOf(char) }
    var leaving by remember { mutableStateOf<Char?>(null) }
    var side by remember { mutableStateOf(from) }
    val arrives = remember { Animatable(1f) }
    val leaves = remember { Animatable(1f) }
    LaunchedEffect(char, rolls) {
        if (char == shown) {
            arrives.snapTo(1f)
            leaving = null
            return@LaunchedEffect
        }
        if (rolls) {
            delay(waitMs)
            arrives.snapTo(0f)
            leaves.snapTo(0f)
            side = from
            leaving = shown
        }
        shown = char
        if (rolls) {
            launch {
                leaves.animateTo(1f, tween(260, easing = LinearEasing))
                leaving = null
            }
            // Critically damped: it slows into its place and never swings back.
            arrives.animateTo(1f, spring(1f, 170f, 0.001f))
        }
    }
    Box {
        leaving?.let { Glyph(it, { DigitPose(1 - leaves.value) }, -side, style, color) }
        Glyph(shown, { DigitPose(arrives.value) }, side, style, color)
    }
}

/** One character on its way to or from its place on the [side] below (1) or above (-1). */
@Composable
private fun Glyph(char: Char, pose: () -> DigitPose, side: Int, style: TextStyle, color: Color) = Text(
    char.toString(),
    // The layer is wider than the digit, so that its blur is not cut at the sides.
    Modifier.layout { measurable, constraints ->
        val margin = BLEED.roundToPx()
        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * margin else constraints.maxWidth))
        layout(constraints.constrainWidth(placeable.width - 2 * margin), placeable.height) { placeable.place(-margin, 0) }
    }.graphicsLayer {
        val now = pose()
        translationY = now.away * side * size.height * TRAVEL
        alpha = now.alpha
        scaleX = now.scale
        scaleY = now.scale
        val blur = blurRadius(now.blur * 3.dp.toPx())
        renderEffect = if (blurSupported && blur > 0.1f) BlurEffect(blur, blur, TileMode.Decal) else null
    }.padding(horizontal = BLEED),
    style = style, color = color, maxLines = 1, softWrap = false,
)

private val BLEED = 5.dp
