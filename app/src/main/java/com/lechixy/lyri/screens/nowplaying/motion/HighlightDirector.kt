package com.lechixy.lyri.screens.nowplaying.motion

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.emphasis.activeCue
import com.lechixy.lyri.screens.nowplaying.sung.RunningBurst

private const val CONNECTOR = "connector"

/** How long a highlight takes to light up when [remainingMs] of it are left. */
fun onsetMs(remainingMs: Long): Float = minOf(185f, remainingMs * 0.48f)

/**
 * Decides which symbols run on the lines. One serves the whole list, so the spacing between bursts spans line changes.
 * A burst starts with its highlight and always plays to its end, also when the song has moved on to the next word or line.
 * A connecting word ("and", "with") draws its trail every time it is lit, whatever the burst rules say.
 */
class HighlightDirector {
    private class Run(val row: Int, val cue: Int, val startedAtMs: Long, val durationMs: Float) {
        val endMs get() = startedAtMs + durationMs.toLong() + BURST_TAIL_MS
    }

    private val planner = BurstPlanner()
    private val runs = ArrayDeque<Run>()
    private var row = -1
    private var shown: Cue? = null

    /** No highlight is shown now, so the next one is a new one. What is running plays on. */
    fun clear() {
        planner.update(-1, -1, null, 0, 0, 0, allowed = false)
        shown = null
        row = -1
    }

    /** The bursts to draw on row [index], the current one, at song time [positionMs] and clock time [nowMs]; the newest is last. */
    fun frame(
        index: Int, cues: List<Cue>, styles: Map<String, ThemeStyle>, rowEndMs: Long, nextStartMs: Long?,
        positionMs: Long, nowMs: Long, allowed: Boolean, suspended: Boolean,
    ): List<RunningBurst> {
        if (suspended || !allowed) runs.clear()
        val cue = if (suspended) null else activeCue(cues, positionMs, rowEndMs, nextStartMs)
        if (cue == null) {
            clear()
            return running(index, nowMs)
        }
        val number = cues.indexOfFirst { it === cue }
        val remaining = minOf(cue.endMs, rowEndMs, nextStartMs ?: Long.MAX_VALUE) - positionMs
        val isNew = row != index || shown !== cue
        row = index
        shown = cue
        val burst = planner.update(index, number, cue, positionMs, remaining, nowMs, allowed)
        if (isNew && allowed) {
            if (styles[cue.theme]?.motion == CONNECTOR) start(Run(index, number, nowMs, onsetMs(remaining) * 1.9f))
            else if (burst != null) start(Run(index, number, burst.startedAtMs, burst.durationMs.toFloat()))
        }
        return running(index, nowMs)
    }

    /** What still runs on row [index], also after its line is over. */
    fun running(index: Int, nowMs: Long): List<RunningBurst> {
        runs.removeAll { nowMs >= it.endMs }
        if (runs.none { it.row == index }) return emptyList()
        return runs.filter { it.row == index }.map { RunningBurst(it.cue, (nowMs - it.startedAtMs).toFloat(), it.durationMs) }
    }

    /** How long row [index] still has something running. */
    fun remainingMs(index: Int, nowMs: Long): Long = runs.filter { it.row == index }.maxOfOrNull { it.endMs - nowMs }?.coerceAtLeast(0) ?: 0

    private fun start(run: Run) {
        runs.removeAll { it.row == run.row && it.cue == run.cue }
        runs += run
    }
}
