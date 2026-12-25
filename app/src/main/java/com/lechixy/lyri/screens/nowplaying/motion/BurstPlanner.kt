package com.lechixy.lyri.screens.nowplaying.motion

import com.lechixy.lyri.data.emphasis.Cue

/** A burst of the highlight [cue] on [row], started at [startedAtMs] (wall clock) and lasting [durationMs]. */
data class Burst(val row: Int, val cue: Int, val startedAtMs: Long, val durationMs: Long)

internal const val MINIMUM_BURST_MS = 300L
private const val MINIMUM_SPACING_MS = 360L
internal const val LATE_START_MS = 140L
private const val LONGEST_BURST_MS = 740L
/** The site squeezes a burst into its word however short it is; here it takes its time and plays out under the next words. */
private const val SHORTEST_BURST_MS = 620L
/** How long after its duration a burst may still move: letters set off one after another and take a little longer. */
const val BURST_TAIL_MS = 800L

/** How long the burst of a word with [remainingMs] left lasts. */
internal fun burstDurationMs(remainingMs: Long): Long = (remainingMs * 0.94).toLong().coerceIn(SHORTEST_BURST_MS, LONGEST_BURST_MS)

/**
 * The site's burst rule (SpotifyLyrics.tsx 441–452): a burst starts only when the shown highlight changes, long enough,
 * on time and apart from the previous one. It names the burst of the highlight shown now; [HighlightDirector] lets the
 * ones before it play out.
 */
class BurstPlanner {
    private var shownRow = -1
    private var shownCue = -1
    private var lastBurstMs: Long? = null
    private var current: Burst? = null

    fun update(row: Int, cue: Int, value: Cue?, elapsedMs: Long, remainingMs: Long, nowMs: Long, allowed: Boolean): Burst? {
        if (value == null || cue < 0 || remainingMs <= 0) {
            shownRow = -1
            shownCue = -1
            current = null
            return null
        }
        if (row != shownRow || cue != shownCue) {
            shownRow = row
            shownCue = cue
            val last = lastBurstMs
            val canBurst = value.particles && allowed && remainingMs >= MINIMUM_BURST_MS && elapsedMs - value.startMs < LATE_START_MS &&
                (last == null || nowMs < last || nowMs - last >= MINIMUM_SPACING_MS)
            current = if (canBurst) {
                lastBurstMs = nowMs
                Burst(row, cue, nowMs, burstDurationMs(remainingMs))
            } else null
        }
        return current
    }
}
