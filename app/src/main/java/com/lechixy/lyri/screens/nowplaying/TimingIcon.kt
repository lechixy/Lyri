package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.lechixy.lyri.data.lyrics.LyricsTiming
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed

/** A stroke of the sign, on a field of 24 by 24. It is sung from [startsAt] of the way through; with [sweeps] from left to right, or else at once. */
internal class SignStroke(val from: Float, val to: Float, val y: Float, val startsAt: Float, val sweeps: Boolean)

/** One round of the sign. */
private const val ROUND_MS = 2_600
/** The share of a round that one word, or the lighting of a line, takes. */
private const val WORD_SHARE = 0.17f
private const val LINE_SHARE = 0.07f
/** From here on all fades, to begin again. */
private const val FADES_AT = 0.86f
private const val UNSUNG = 0.34f

/** The strokes of a small page of lyrics that is sung the way [this] says, or null for lyrics that do not follow the song. */
internal val LyricsTiming.strokes: List<SignStroke>? get() = when (this) {
    LyricsTiming.Word -> listOf(SignStroke(4f, 7f, 8f, 0.02f, true), SignStroke(12f, 20f, 8f, 0.21f, true), SignStroke(4f, 11f, 16f, 0.42f, true), SignStroke(16f, 20f, 16f, 0.62f, true))
    LyricsTiming.Mixed -> listOf(SignStroke(4f, 7f, 8f, 0.02f, true), SignStroke(12f, 20f, 8f, 0.22f, true), SignStroke(4f, 20f, 16f, 0.5f, false))
    LyricsTiming.Line -> listOf(SignStroke(4f, 20f, 6f, 0.02f, false), SignStroke(4f, 20f, 12f, 0.29f, false), SignStroke(4f, 13f, 18f, 0.56f, false))
    LyricsTiming.Plain, LyricsTiming.Instrumental -> null
}

/** How much of the stroke is sung at [round] (0 to 1) of the way. */
internal fun SignStroke.sung(round: Float): Float = ((round - startsAt) / if (sweeps) WORD_SHARE else LINE_SHARE).coerceIn(0f, 1f)

/** How the lyrics follow the song, played on a small page of strokes: word after word fills up, or whole lines light at once. */
@Composable
internal fun TimingIcon(timing: LyricsTiming, color: Color, size: Dp) {
    val strokes = timing.strokes
    if (strokes == null || !rememberMotionAllowed(particles = true)) {
        Icon(painterResource(timing.icon), null, Modifier.size(size), color)
        return
    }
    val round by rememberInfiniteTransition(label = "timing sign").animateFloat(0f, 1f, infiniteRepeatable(tween(ROUND_MS, easing = LinearEasing)), label = "round")
    Canvas(Modifier.size(size)) {
        val unit = this.size.width / 24
        val fade = 1 - ((round - FADES_AT) / (1 - FADES_AT)).coerceIn(0f, 1f)
        for (stroke in strokes) {
            val y = stroke.y * unit
            val sung = stroke.sung(round)
            drawLine(color, Offset(stroke.from * unit, y), Offset(stroke.to * unit, y), 3.2f * unit, StrokeCap.Round, alpha = UNSUNG)
            if (sung <= 0) continue
            val end = if (stroke.sweeps) stroke.from + (stroke.to - stroke.from) * sung else stroke.to
            drawLine(color, Offset(stroke.from * unit, y), Offset(end * unit, y), 3.2f * unit, StrokeCap.Round, alpha = fade * if (stroke.sweeps) (sung * 4).coerceAtMost(1f) else sung)
        }
    }
}
