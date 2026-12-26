package com.lechixy.lyri.screens.nowplaying

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Visual rules of the lyric list, ported from the site's SpotifyLyrics.module.scss so the app and the site look alike.
 * Kept free of Compose so the numbers are unit tested.
 */

/** Opacity of a row [distance] rows away from the current one; all rows stay readable while the user scrolls. */
fun rowAlpha(distance: Int, active: Boolean, following: Boolean): Float = when {
    active -> 1f
    !following -> 0.85f
    distance <= 1 -> 0.55f
    distance == 2 -> 0.44f
    else -> 0.34f
}

/** Blur radius in dp of a row [distance] rows away; none on the current row or while the user scrolls. */
fun rowBlurDp(distance: Int, active: Boolean, following: Boolean): Float = when {
    active || !following -> 0f
    distance <= 1 -> 0.55f
    distance == 2 -> 1.15f
    else -> 1.9f
}

/** Brightness of gap dot [step] (0 to 2) while the gap is [progress] through: the dots light one after another. */
fun dotLight(progress: Float, step: Int): Float = ((progress * 3 - step) * 1.25f).coerceIn(0f, 1f)

/** How the dots of a gap stand together: how large they are, how far they have run into one, and how much is left to see. */
class GapPose(val scale: Float, val gather: Float, val alpha: Float)

private const val GAP_BREATH_MS = 3_600f
private const val GAP_END_MS = 760f
/** The share of the end in which the dots swell, before they run together. */
private const val GAP_SWELL = 0.42f
private const val GAP_SWELLS_TO = 1.26f

/**
 * The dots [elapsedMs] into a gap of [durationMs]: they breathe slowly, take a last deep breath as the words are about to
 * come, and run together into one that is gone when the next line starts.
 */
fun gapPose(elapsedMs: Long, durationMs: Long): GapPose {
    val end = minOf(GAP_END_MS, durationMs * 0.3f)
    val left = (durationMs - elapsedMs).toFloat()
    val breathing = durationMs - end
    if (left > end) {
        // A whole number of breaths, so that the last one is over as the end begins; a short gap has no time for one.
        val breaths = (breathing / GAP_BREATH_MS).roundToInt()
        val wave = sin(PI.toFloat() * breaths * elapsedMs / breathing)
        return GapPose(1 + 0.12f * wave * wave, 0f, 1f)
    }
    val through = (1 - left / end).coerceIn(0f, 1f)
    if (through < GAP_SWELL) return GapPose(1 + (GAP_SWELLS_TO - 1) * smooth(through / GAP_SWELL), 0f, 1f)
    val part = (through - GAP_SWELL) / (1 - GAP_SWELL)
    return GapPose(GAP_SWELLS_TO * (1 - 0.5f * part * part), smooth(part), 1 - smooth((part - 0.45f) / 0.55f))
}

internal fun smooth(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
