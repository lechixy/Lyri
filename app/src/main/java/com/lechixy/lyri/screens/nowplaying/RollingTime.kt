package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset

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

/**
 * [text], in which only the digits that change move: with [rolls] the new one springs in from below as the old one leaves
 * at the top, or the other way round while [value] falls. Its [style] should have digits of one width.
 */
@Composable
internal fun RollingTime(value: Long, text: String, style: TextStyle, color: Color, rolls: Boolean, modifier: Modifier = Modifier) {
    val way = remember { Way(value) }
    val from = if (way.to(value)) 1 else -1
    Row(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) {
        for ((place, char) in digitPlaces(text)) key(place) {
            AnimatedContent(
                char, label = "digit",
                transitionSpec = {
                    if (!rolls) EnterTransition.None togetherWith ExitTransition.None using null
                    else {
                        val move = spring<IntOffset>(0.58f, 330f)
                        (slideInVertically(move) { it * 3 / 4 * from } + fadeIn(tween(170)) + scaleIn(spring(0.6f, 330f), 0.55f)) togetherWith
                            (slideOutVertically(tween(210)) { -it * 3 / 4 * from } + fadeOut(tween(150)) + scaleOut(tween(210), 0.55f)) using SizeTransform(clip = false)
                    }
                },
            ) { Text(it.toString(), style = style, color = color, maxLines = 1, softWrap = false) }
        }
    }
}
