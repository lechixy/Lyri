package com.lechixy.lyri.screens.nowplaying.sung

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import com.lechixy.lyri.data.lyrics.LyricWord
import kotlin.math.max
import kotlin.math.min

/*
 * How sung words and letters move, from the site's SpotifyLyrics.module.scss. Kept free of drawing so the numbers are
 * unit tested. Lengths are in em.
 */

/** How long a word takes to settle back down once its line is over. */
internal const val SETTLE_WORD_MS = 600f
internal const val SETTLE_LETTER_MS = 700f
internal const val SETTLE_GLOW_MS = 400f

internal val SettleWord: Easing = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1f)
internal val SettleLetter: Easing = CubicBezierEasing(0.3f, 0f, 0.2f, 1f)
internal val EaseOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)
private val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

private fun unit(value: Float) = value.coerceIn(0f, 1f)
private fun smooth(t: Float) = t * t * (3 - 2 * t)
private val LyricWord.length get() = max(1L, endMs - startMs).toFloat()

/** How far a word has risen, 0 to 1 of 0.07em: it eases up over at least 1.1 s and stays up. */
fun wordRise(word: LyricWord, positionMs: Long): Float {
    val t = unit((positionMs - word.startMs) / max(1100f, word.length))
    return 1 - (1 - t) * (1 - t)
}

/** How much letter [index] of [count] in a held word has grown (0.1 at most): in a wave across the word, and back after it. */
fun letterSwell(word: LyricWord, index: Int, count: Int, positionMs: Long): Float {
    val held = word.length
    val along = index.toFloat() / max(1, count)
    val since = (positionMs - word.startMs).toFloat()
    val weight = unit((held - 900) / 1100)
    val grow = unit((since - held * 0.35f * along) / max(1f, held * 0.5f))
    val settle = unit((since - held - 150 * along) / 700)
    return 0.1f * smooth(weight) * smooth(grow) * (1 - smooth(settle))
}

/** The glow of a held word's letters, 0 to 0.35: from 0.6 s of hold, full at 1.2 s, gone soon after the word ends. */
fun letterGlow(word: LyricWord, positionMs: Long): Float {
    val held = word.length
    val since = (positionMs - word.startMs).toFloat()
    val weight = unit((held - 600) / 600)
    val more = unit((held - 1200) / 1000)
    val up = unit(since / max(1f, held * 0.5f))
    val gone = unit((since - held) / max(1f, min(400f, held / 3)))
    return (0.25f * weight * unit(since / 220) + 0.1f * more * smooth(up)) * (1 - smooth(gone))
}

/** The emphasis level of a tapped word [t] of the way through its replay. */
fun previewLevel(t: Float): Float = when {
    t <= 0f || t >= 1f -> 0f
    t < 0.27f -> EaseOut.transform(t / 0.27f)
    t <= 0.63f -> 1f
    else -> 1 - EaseOut.transform((t - 0.63f) / 0.37f)
}

/** Where a mirage's colours have slid to [t] of the way through its burst, 0 to 1 of the overhang. */
fun mirageShift(t: Float): Float {
    val keys = floatArrayOf(0f, 0f, 0.35f, 1f, 0.55f, 0.28f, 0.72f, 1f, 1f, 0f)
    if (t <= 0f || t >= 1f) return 0f
    var i = 0
    while (t >= keys[i + 2]) i += 2
    return keys[i + 1] + (keys[i + 3] - keys[i + 1]) * EaseInOut.transform((t - keys[i]) / (keys[i + 2] - keys[i]))
}
