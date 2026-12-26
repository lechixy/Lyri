package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.R
import kotlin.math.abs
import kotlin.math.exp

/** Lines as wide as sung ones usually are: the length of each word, as a share of the line's room. */
private val SkeletonLines = listOf(
    listOf(0.20f, 0.12f, 0.26f, 0.16f), listOf(0.14f, 0.24f, 0.18f), listOf(0.26f, 0.10f, 0.17f, 0.22f), listOf(0.18f, 0.30f),
    listOf(0.11f, 0.21f, 0.15f, 0.25f), listOf(0.28f, 0.16f, 0.13f), listOf(0.16f, 0.19f, 0.28f),
)
private const val WORD_GAP = 0.022f
private const val SHINE_MS = 2_100
private const val ARRIVE_MS = 900

/** A line of the skeleton: how far it is from the one being sung, negative above it, and the middle of it on the page. */
internal class SkeletonRow(val distance: Int, val middle: Float)

/** Lines [pitch] apart where [LyricsList] has them: the current one a third of the way down, and others above it only [intoSong]. */
internal fun skeletonRows(height: Float, pitch: Float, intoSong: Boolean): List<SkeletonRow> {
    if (height <= 0f || pitch <= 0f) return emptyList()
    val current = height * 0.33f
    val above = if (intoSong) (current / pitch).toInt() else 0
    return (-above..((height - current) / pitch).toInt()).map { SkeletonRow(it, current + it * pitch) }
}

/** Words of light in place of lyrics that are still loading, where the lyrics are going to be. A shine runs down them. */
@Composable
fun LyricsSkeleton(motion: Boolean, intoSong: Boolean, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.lyrics_loading)
    val type = leadType()
    val color = LocalContentColor.current
    val shine by rememberInfiniteTransition(label = "skeleton").animateFloat(0f, 1f, infiniteRepeatable(tween(SHINE_MS, easing = LinearEasing), RepeatMode.Restart), label = "shine")
    val arrived = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { arrived.animateTo(1f, tween(ARRIVE_MS, easing = LinearEasing)) }
    Canvas(modifier.semantics { contentDescription = label }) {
        val left = 24.dp.toPx()
        val room = size.width - 2 * left
        val bar = type.sizePx * 0.6f
        for (row in skeletonRows(size.height, type.sizePx * type.lineHeight + 11.2.dp.toPx(), intoSong)) {
            val far = abs(row.distance)
            // Lines rise into place one after another, from the current one on.
            val here = smooth(arrived.value * 2.2f - far * 0.16f)
            val edge = smooth(row.middle / (size.height * 0.13f)) * smooth((size.height - row.middle) / (size.height * 0.17f))
            val strength = rowAlpha(far, row.distance == 0, following = true) * edge * here
            if (strength <= 0.01f) continue
            val top = row.middle - bar / 2 + 14.dp.toPx() * (1 - here)
            /** How bright the page is at [x], from 0 to 1. */
            fun light(x: Float): Float {
                val from = (x + row.distance * 0.16f) - (shine * 2.6f - 0.6f)
                return if (motion) exp(-from * from * 22f) else 0f
            }
            var x = 0f
            for (word in SkeletonLines[row.distance.mod(SkeletonLines.size)]) {
                val stops = Array(5) { step -> (step / 4f).let { it to color.copy(alpha = (0.17f + 0.3f * light(x + word * it)) * strength) } }
                drawRoundRect(
                    Brush.horizontalGradient(*stops, startX = left + x * room, endX = left + (x + word) * room),
                    Offset(left + x * room, top), Size(word * room, bar), CornerRadius(bar * 0.36f),
                )
                x += word + WORD_GAP
            }
        }
    }
}
